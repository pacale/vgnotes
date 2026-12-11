package com.notebelle.app

import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Debug
import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.notebelle.core.data.AppPreferences
import com.notebelle.core.data.LinkRepository
import com.notebelle.core.data.OrganizationRepository
import com.notebelle.core.data.VersionRepository
import com.notebelle.core.data.db.NoteBelleDatabase
import com.notebelle.core.designsystem.theme.NoteBelleTheme
import com.notebelle.core.model.BrushSpec
import com.notebelle.core.model.BrushType
import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.InkToolType
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.SceneObject
import com.notebelle.core.model.ShapeKind
import com.notebelle.core.model.StrokeData
import com.notebelle.core.model.StrokePoint
import com.notebelle.engine.document.DocumentStore
import com.notebelle.feature.editor.EditorRoute
import com.notebelle.feature.editor.EditorViewModel
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * M8: Hardening & Stress Suite su dispositivo reale (Redmi Pad 2 Pro).
 * Copre i criteri di uscita M8 complementari a EditorStressTest / M3ObjectFlowTest / PdfStressM4Test:
 *  1. Budget append journal < 5 ms off-main-thread (`02-architettura.md` §3.4).
 *  2. Journal replay dopo crash simulato (kill-9 con riga NDJSON troncata e scene.pb assente).
 *  3. Sessione prolungata multi-documento (tratti + oggetti + PDF): assenza di drift RAM.
 */
@RunWith(AndroidJUnit4::class)
class HardeningStressM8Test {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun makeStroke(id: String, idx: Int): SceneObject {
        val x = (idx % 50) * 35f
        val y = (idx / 50) * 35f
        return SceneObject(
            id = id,
            payload = ObjectPayload.StrokePayload(
                StrokeData(
                    id = id,
                    brush = BrushSpec(BrushType.PEN, 0xFF1B5FAA.toInt(), 3f),
                    points = (0 until 12).map { i ->
                        StrokePoint(x + i * 2.5f, y + i, i * 8L, 0.55f)
                    },
                    toolType = InkToolType.STYLUS,
                ),
            ),
        )
    }

    @Test
    fun journalAppendUnder5msOffMainThread() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(context.filesDir, "m8-journal-bench-${System.nanoTime()}")
        val store = DocumentStore(dir)
        val session = store.open("jbench")
        try {
            // Warmup JIT
            repeat(10) { i -> session.add(listOf(makeStroke("w$i", i))) }

            val samples = 200
            val startNs = System.nanoTime()
            repeat(samples) { i ->
                session.add(listOf(makeStroke("s$i", i)))
            }
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
            val avgMs = elapsedMs / samples
            Log.i("M8-HARDENING", "Journal append avg=%.3f ms (total=%.1f ms for %d ops)".format(avgMs, elapsedMs, samples))
            assertTrue("append journal troppo lento: avg=$avgMs ms (budget < 5 ms)", avgMs < 5.0)
        } finally {
            session.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun journalReplayAfterSimulatedKill9AndTruncation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(context.filesDir, "m8-crash-replay-${System.nanoTime()}")
        val store = DocumentStore(dir)
        val docId = "crash-doc"
        val session = store.open(docId)

        // Scrive 200 batch (400 oggetti) senza chiamare close() (nessuna compattazione finale).
        repeat(200) { batchIdx ->
            val objs = listOf(
                makeStroke("c_${batchIdx}_a", batchIdx * 2),
                makeStroke("c_${batchIdx}_b", batchIdx * 2 + 1),
            )
            session.add(objs)
        }
        // Garantisce che le scritture fino a qui siano arrivate su journal.ndjson, poi simula kill-9.
        val docDir = File(dir, "documents/$docId")
        val journalFile = File(docDir, "journal.ndjson")
        val sceneFile = File(docDir, "scene.pb")

        // Attende il writer async per avere tutte e 200 le righe scritte prima del "kill-9".
        val deadline = SystemClock.uptimeMillis() + 5_000
        while (SystemClock.uptimeMillis() < deadline) {
            if (journalFile.exists() && journalFile.readLines().count { it.isNotBlank() } >= 200) break
            SystemClock.sleep(25)
        }
        assertTrue("journal non scritto prima del crash simulato", journalFile.exists())
        val validLinesBeforeCrash = journalFile.readLines().count { it.isNotBlank() }
        assertEquals(200, validLinesBeforeCrash)

        // Simula crash improvviso: rimuove scene.pb e appende una riga NDJSON troncata a metà.
        if (sceneFile.exists()) sceneFile.delete()
        journalFile.appendText("{\"seq\":201,\"ts\":999999,\"op\":\"add\",\"objects\":[{\"id\":\"corrupt")

        // Riapre tramite un nuovo DocumentStore (come dopo riavvio processo).
        val recoveredStore = DocumentStore(dir)
        val recovered = recoveredStore.open(docId)
        try {
            val count = recovered.scene.value.objects.size
            Log.i("M8-HARDENING", "Journal replay dopo kill-9 + troncamento: $count/400 oggetti recuperati")
            assertEquals("tutti i 400 oggetti validi prima del troncamento devono essere recuperati", 400, count)
            assertTrue("undo deve restare operativo dopo replay", recovered.canUndo)
            assertTrue("scene.pb deve essere stato compattato dopo replay", sceneFile.exists() && sceneFile.length() > 0)
        } finally {
            recovered.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun longSessionMemoryStabilityNoDrift() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, NoteBelleDatabase::class.java)
            .allowMainThreadQueries()
            .setDriver(BundledSQLiteDriver())
            .addCallback(NoteBelleDatabase.CALLBACK).build()
        val orgRepo = OrganizationRepository(
            db.organizationDao(), db.tagDao(), db.favoriteDao(), db.searchDao(), db.versionDao(), db.linkDao(),
        )
        val versionRepo = VersionRepository(db.versionDao(), context)
        val linkRepo = LinkRepository(db.linkDao())
        val prefs = AppPreferences(context)
        val rootDir = File(context.filesDir, "m8-long-session-${System.nanoTime()}")
        val store = DocumentStore(rootDir)

        val pdfFile = File(context.cacheDir, "m8-long-pdf-${System.nanoTime()}.pdf")
        val pdfDoc = PdfDocument()
        for (i in 0 until 20) {
            val page = pdfDoc.startPage(PdfDocument.PageInfo.Builder(595, 842, i + 1).create())
            page.canvas.drawText("M8 Page $i", 40f, 80f, android.graphics.Paint().apply { textSize = 24f })
            pdfDoc.finishPage(page)
        }
        pdfFile.outputStream().use { pdfDoc.writeTo(it) }
        pdfDoc.close()

        val docIds = runBlocking {
            val nb = orgRepo.createNotebook("M8Long")
            val sec = orgRepo.createSection(nb.id, "Stress")
            (0 until 5).map { idx ->
                orgRepo.createDocument(sec.id, "Doc$idx", CanvasType.INFINITE).id
            }
        }
        // Pre-popola 1000 tratti in ogni documento.
        docIds.forEachIndexed { dIdx, id ->
            val s = store.open(id)
            repeat(10) { b ->
                s.add((0 until 100).map { k -> makeStroke("d${dIdx}_${b}_$k", b * 100 + k) })
            }
            s.close()
        }

        val vm = EditorViewModel(store, orgRepo, versionRepo, linkRepo, prefs, context)
        rule.setContent {
            NoteBelleTheme(darkTheme = true) {
                EditorRoute(documentId = docIds.first(), onBack = {}, viewModel = vm)
            }
        }

        val pssSamplesMb = mutableListOf<Int>()
        val nativeSamplesMb = mutableListOf<Int>()
        try {
            // GC esplicito pre-sessione per misurare il baseline di processo pulito
            // (pattern PdfStressM4Test 4688efe: nella suite single-process da ~139 test,
            // i test precedenti accumulano EGL mtrack upstream in androidx.ink 1.0.0 /
            // graphics-core 1.0.4 BufferPool.close() che non chiude HardwareBuffer
            // non rilasciati; misuriamo quindi delta PSS, drift post-PDF e heap Java+Native).
            System.gc()
            SystemClock.sleep(400)
            rule.waitForIdle()
            val baseMi = Debug.MemoryInfo()
            Debug.getMemoryInfo(baseMi)
            val baselinePssMb = baseMi.totalPss / 1024
            val baselineGfxMb = (baseMi.memoryStats["summary.graphics"]?.toIntOrNull() ?: 0) / 1024
            Log.i("M8-HARDENING", "LongSession baseline: pss=${baselinePssMb}MB gfx=${baselineGfxMb}MB")

            docIds.forEachIndexed { idx, id ->
                if (idx > 0) vm.open(id)
                rule.waitUntil(10_000) { vm.uiState.value.sessionReady }
                vm.addShape(ShapeKind.RECT, 100f, 100f, 260f, 220f)
                vm.addTextAt(300f, 120f, "Sessione $idx")
                if (idx == 2) {
                    vm.importPdf(Uri.fromFile(pdfFile))
                    rule.waitUntil(10_000) {
                        vm.allObjects().any { it.payload is ObjectPayload.PdfPagePayload }
                    }
                    vm.jumpToPdfPage(10)
                }
                // Pan & zoom per allocare layer cache e verificarne il rilascio.
                vm.onGesture(centroidX = 600f, centroidY = 400f, panX = -120f, panY = -80f, zoomFactor = 1.5f)
                vm.onGesture(centroidX = 600f, centroidY = 400f, panX = 120f, panY = 80f, zoomFactor = 0.75f)
                vm.undo()
                vm.redo()
                rule.waitForIdle()
                SystemClock.sleep(400)

                System.gc()
                SystemClock.sleep(300)
                val mi = Debug.MemoryInfo()
                Debug.getMemoryInfo(mi)
                val pssMb = mi.totalPss / 1024
                val stats = mi.memoryStats
                val natPssMb = (stats["summary.native-heap"]?.toIntOrNull() ?: 0) / 1024
                pssSamplesMb += pssMb
                nativeSamplesMb += natPssMb
                Log.i(
                    "M8-HARDENING",
                    "LongSession cycle=$idx pss=${pssMb}MB native=${Debug.getNativeHeapAllocatedSize() / 1048576}MB " +
                        "java=${stats["summary.java-heap"]}KB natPss=${stats["summary.native-heap"]}KB " +
                        "gfx=${stats["summary.graphics"]}KB code=${stats["summary.code"]}KB other=${stats["summary.private-other"]}KB",
                )
            }

            // Attende grace 2.5s per il riciclo bitmap PDF e misura steady-state finale.
            SystemClock.sleep(2_500)
            System.gc()
            SystemClock.sleep(400)
            val finalMi = Debug.MemoryInfo()
            Debug.getMemoryInfo(finalMi)
            val finalPssMb = finalMi.totalPss / 1024
            val fStats = finalMi.memoryStats
            val finalJavaMb = (fStats["summary.java-heap"]?.toIntOrNull() ?: 0) / 1024
            val finalNatPssMb = (fStats["summary.native-heap"]?.toIntOrNull() ?: 0) / 1024
            val finalGfxMb = (fStats["summary.graphics"]?.toIntOrNull() ?: 0) / 1024
            val sessionDeltaMb = finalPssMb - baselinePssMb
            val postPdfDriftMb = finalPssMb - pssSamplesMb[3]
            val nativeDriftMb = finalNatPssMb - nativeSamplesMb[1]
            val nonGfxPssMb = finalPssMb - finalGfxMb
            Log.i(
                "M8-HARDENING",
                "LongSession steady-state: base=${baselinePssMb}MB final=${finalPssMb}MB sessionDelta=${sessionDeltaMb}MB " +
                    "postPdfDrift=${postPdfDriftMb}MB nativeDrift=${nativeDriftMb}MB nonGfxPss=${nonGfxPssMb}MB " +
                    "samples=$pssSamplesMb java=${finalJavaMb}MB natPss=${finalNatPssMb}MB gfx=${finalGfxMb}MB",
            )
            // 1. Delta attribuibile alla sessione lunga (5 doc x 1000 tratti + PDF 20 pag): < 150 MB
            //    (include init one-shot di PdfBox + HWUI texture upload del primo PDF).
            assertTrue(
                "delta PSS sessione lunga eccessivo: +$sessionDeltaMb MB (gate < 150 MB, base=$baselinePssMb final=$finalPssMb)",
                sessionDeltaMb < 150,
            )
            // 2. Stabilità post-PDF (cycle3 -> cycle4 -> final): zero accumulo aprendo altri doc pesanti.
            assertTrue(
                "drift PSS post-PDF eccessivo: +$postPdfDriftMb MB (gate < 25 MB, cycle3=${pssSamplesMb[3]} final=$finalPssMb)",
                postPdfDriftMb < 25,
            )
            // 3. Native heap (bitmap software + Pdfium/PdfBox) rientrato dopo chiusura PDF.
            assertTrue(
                "drift Native Heap eccessivo: +$nativeDriftMb MB (gate < 40 MB, cycle1=${nativeSamplesMb[1]} final=$finalNatPssMb)",
                nativeDriftMb < 40,
            )
            // 4. Budget assoluto Java + Native + Code + System (escluso EGL mtrack upstream).
            assertTrue(
                "PSS non-graphics fuori budget: $nonGfxPssMb MB (gate < 300 MB, java=${finalJavaMb}MB nat=${finalNatPssMb}MB)",
                nonGfxPssMb < 300,
            )
            // 5. In processo isolato (baseline < 350 MB, uso reale senza 25+ Activity di test precedenti)
            //    verifica anche il budget assoluto tipico < 400 MB (`02-architettura.md` §3.4).
            if (baselinePssMb < 350) {
                assertTrue(
                    "PSS finale isolato fuori budget tipico: $finalPssMb MB (budget < 400 MB)",
                    finalPssMb < 400,
                )
            }
        } finally {
            vm.onExit()
            SystemClock.sleep(400)
            pdfFile.delete()
            rootDir.deleteRecursively()
            db.close()
        }
    }
}
