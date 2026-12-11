package com.notebelle.app

import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.notebelle.core.data.LinkRepository
import com.notebelle.core.data.OrganizationRepository
import com.notebelle.core.data.VersionRepository
import com.notebelle.core.data.db.NoteBelleDatabase
import com.notebelle.core.designsystem.theme.NoteBelleTheme
import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.ObjectPayload
import com.notebelle.engine.document.DocumentStore
import com.notebelle.feature.editor.EditorRoute
import com.notebelle.feature.editor.EditorViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

// M4a: import PDF → pagine impilate con sequenza bloccata; sblocco; rendering
// adattivo (bucket geometrici); navigazione TOC/pagina.
@RunWith(AndroidJUnit4::class)
class PdfImportM4Test {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var vm: EditorViewModel
    private lateinit var docId: String

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, NoteBelleDatabase::class.java)
            .allowMainThreadQueries()
            .setDriver(BundledSQLiteDriver())
            .addCallback(NoteBelleDatabase.CALLBACK).build()
        val orgRepo = OrganizationRepository(
            db.organizationDao(), db.tagDao(), db.favoriteDao(), db.searchDao(), db.versionDao(), db.linkDao(),
        )
        val store = DocumentStore(context.filesDir.resolve("m4-${System.nanoTime()}"))
        vm = EditorViewModel(
            store, orgRepo, VersionRepository(db.versionDao(), context),
            LinkRepository(db.linkDao()), com.notebelle.core.data.AppPreferences(context), context,
        )
        docId = runBlocking {
            val nb = orgRepo.createNotebook("M4")
            val sec = orgRepo.createSection(nb.id, "PDF")
            orgRepo.createDocument(sec.id, "M4", CanvasType.INFINITE).id
        }
        rule.setContent {
            NoteBelleTheme(darkTheme = true) {
                EditorRoute(documentId = docId, onBack = {}, viewModel = vm)
            }
        }
        rule.waitUntil(8_000) { vm.uiState.value.sessionReady }
        rule.waitForIdle()
    }

    private fun samplePdf(pages: Int): Uri {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val doc = PdfDocument()
        for (i in 0 until pages) {
            val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, i + 1).create())
            page.canvas.drawText("Pagina $i", 40f, 80f, android.graphics.Paint().apply { textSize = 24f })
            doc.finishPage(page)
        }
        val file = java.io.File(context.cacheDir, "m4-sample-${System.nanoTime()}.pdf")
        file.outputStream().use { doc.writeTo(it) }
        doc.close()
        return Uri.fromFile(file)
    }

    private fun pdfPages() = vm.allObjects().filter { it.payload is ObjectPayload.PdfPagePayload }

    @Test
    fun importStacksPagesWithLockedSequenceThenUnlock() {
        vm.importPdf(samplePdf(3))
        rule.waitUntil(8_000) { pdfPages().size == 3 }
        rule.waitForIdle()
        val pages = pdfPages().sortedBy { (it.payload as ObjectPayload.PdfPagePayload).pageIndex }
        assertEquals(listOf(0, 1, 2), pages.map { (it.payload as ObjectPayload.PdfPagePayload).pageIndex })
        // Impilate verticali con gap; stessa sequenza bloccata.
        val ys = pages.map { it.transform.ty }
        assertTrue(ys[1] > ys[0] && ys[2] > ys[1])
        assertTrue(pages.all { it.locked })
        assertEquals(1, pages.map { it.groupId }.toSet().size)
        assertNotNull(pages[0].groupId)
        assertTrue(vm.hasLockedPdfPages())
        // Le annotazioni restano possibili: un tratto sopra la pagina bloccata.
        vm.setTool(com.notebelle.feature.editor.EditorTool.Ink(com.notebelle.core.model.BrushType.PEN))
        vm.addRulerStroke(100f, 100f, 300f, 100f)
        rule.waitForIdle()
        assertEquals(1, vm.allObjects().count { it.payload is ObjectPayload.StrokePayload })
        // Sblocco: pagine indipendenti, niente gruppo.
        vm.unlockPdfSequence()
        rule.waitForIdle()
        assertFalse(vm.hasLockedPdfPages())
        assertTrue(pdfPages().all { !it.locked && it.groupId == null })
    }

    @Test
    fun adaptiveRenderBucketsGrowWithZoomAndCachePeekHits() {
        vm.importPdf(samplePdf(2))
        rule.waitUntil(8_000) { pdfPages().size == 2 }
        rule.waitForIdle()
        val page = pdfPages().first()
        val p = page.payload as ObjectPayload.PdfPagePayload
        val low = vm.pdfPageBitmap(p.assetId, p.pageIndex, p.width, 2f)
        assertNotNull(low)
        // Regressione flicker dezoom: durante zoom/pan il bucket corrente può mancare
        // ma peekAny deve fornire una bitmap stale (niente placeholder/flicker).
        assertNotNull(vm.pdfPagePeekAny(p.assetId, p.pageIndex))
        // Scala 3 = bucket 1 (~18MB): sta nella cache 32MB insieme al bucket 0 (~8MB).
        // Una scala troppo alta produrrebbe una bitmap > cache, evicta subito → peek null.
        val high = vm.pdfPageBitmap(p.assetId, p.pageIndex, p.width, 3f)
        assertNotNull(high)
        assertTrue("bucket alto deve rendere più px: ${high!!.width} vs ${low!!.width}", high.width > low.width)
        // peek alla stessa scala colpisce la cache (nessun re-render).
        assertNotNull(vm.pdfPagePeek(p.assetId, p.pageIndex, 3f))
    }

    @Test
    fun jumpToPdfPageMovesCamera() {
        vm.importPdf(samplePdf(2))
        rule.waitUntil(8_000) { pdfPages().size == 2 }
        rule.waitForIdle()
        val before = vm.uiState.value.panY
        vm.jumpToPdfPage(1)
        rule.waitForIdle()
        assertTrue("panY deve cambiare verso pagina 2: $before -> ${vm.uiState.value.panY}", vm.uiState.value.panY != before)
    }
}