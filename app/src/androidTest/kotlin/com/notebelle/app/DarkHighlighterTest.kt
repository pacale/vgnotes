package com.notebelle.app

import android.graphics.Bitmap
import android.graphics.PointF
import android.os.SystemClock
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
import com.notebelle.core.model.BrushType
import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.ShapeKind
import com.notebelle.core.model.Template
import com.notebelle.engine.document.DocumentStore
import com.notebelle.feature.editor.EditorRoute
import com.notebelle.feature.editor.EditorTool
import com.notebelle.feature.editor.EditorViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

// Scenario reale del tablet: tema SCURO. Con MULTIPLY l'evidenziatore su carta
// scura diventava quasi nero ("tratto pieno") e la tonalità cambiava tra bitmap
// raster e fallback vettoriale. Qui si verifica che sia traslucido e stabile.
@RunWith(AndroidJUnit4::class)
class DarkHighlighterTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var vm: EditorViewModel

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
        val store = DocumentStore(context.filesDir.resolve("dark-${System.nanoTime()}"))
        vm = EditorViewModel(
            store, orgRepo, VersionRepository(db.versionDao(), context),
            LinkRepository(db.linkDao()), com.notebelle.core.data.AppPreferences(context), context,
        )
        val docId = runBlocking {
            val nb = orgRepo.createNotebook("Dark")
            val sec = orgRepo.createSection(nb.id, "HL")
            orgRepo.createDocument(sec.id, "Dark HL", CanvasType.INFINITE).id
        }
        rule.setContent {
            NoteBelleTheme(darkTheme = true) {
                EditorRoute(documentId = docId, onBack = {}, viewModel = vm)
            }
        }
        rule.waitUntil(8_000) { vm.uiState.value.sessionReady }
        if (vm.uiState.value.shapeRecognitionEnabled) vm.toggleShapeRecognition()
        vm.applyBackground(Template.BLANK)
        // Tema scuro: carta scura (il default carta segue il tema in creazione).
        vm.setPaperColor(com.notebelle.core.model.PaperColor.DARK)
        if (!vm.uiState.value.focusMode) vm.toggleFocusMode()
        vm.closeSubToolbar()
        vm.setTool(EditorTool.Ink(BrushType.HIGHLIGHTER))
        vm.setColor(0xFFE8A33D.toInt())
        vm.setBrushSize(28f)
        vm.closeSubToolbar()
        rule.waitForIdle()
    }

    private fun shot(): Bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()

    private fun dev(a: Int, b: Int) = maxOf(
        kotlin.math.abs(((a shr 16) and 0xFF) - ((b shr 16) and 0xFF)),
        kotlin.math.abs(((a shr 8) and 0xFF) - ((b shr 8) and 0xFF)),
        kotlin.math.abs((a and 0xFF) - (b and 0xFF)),
    )

    @Test
    fun highlighterIsTranslucentAndStableOnDarkPaper() {
        StylusInput.injectStroke(listOf(PointF(600f, 600f), PointF(1000f, 600f), PointF(1400f, 600f)))
        SystemClock.sleep(1200)
        rule.waitForIdle()
        val rest = shot()
        val paper = rest.getPixel(1500, 1200)
        val strokeTone = rest.getPixel(1000, 600)
        rest.recycle()
        val hex = { c: Int -> "#${Integer.toHexString(c)}" }
        // Traslucido: il tratto deve essere PIÙ CHIARO della carta scura (colore
        // che schiarisce), non più scuro/nero come produceva il multiply.
        assertTrue(
            "evidenziatore spento su carta scura: carta=${hex(paper)} tratto=${hex(strokeTone)}",
            ((strokeTone shr 16) and 0xFF) > ((paper shr 16) and 0xFF) + 30,
        )

        // Linea dritta da hold-to-shape con lo stesso pennello.
        vm.commitHeldShape(
            ShapeKind.LINE, 400f, 0f,
            com.notebelle.core.model.AffineTransform.translation(300f, 450f),
            0xFFE8A33D.toInt(), 28f, BrushType.HIGHLIGHTER, vm.uiState.value.brushOpacity,
        )
        rule.waitForIdle()
        SystemClock.sleep(1000)
        val withShape = shot()
        // Campione dentro la banda ma fuori dalla riga di selezione: per una
        // LINEA il bbox ha altezza zero, quindi bordo blu e maniglie N/S cadono
        // esattamente su y=900 e contaminerebbero la misura.
        val shapeTone = withShape.getPixel(780, 880)
        withShape.recycle()
        assertTrue(
            "linea hold-to-shape opaca su carta scura: tratto=${hex(strokeTone)} linea=${hex(shapeTone)}",
            dev(strokeTone, shapeTone) <= 10,
        )

        // Durante il drag la tonalità non deve cambiare.
        val shapeObj = vm.allObjects().first { it.payload is ObjectPayload.ShapePayload }
        vm.select(shapeObj.id)
        vm.beginTransform()
        vm.previewMove(10f, 0f)
        rule.waitForIdle()
        SystemClock.sleep(700)
        val drag = shot()
        val dragTone = drag.getPixel(800, 880)
        drag.recycle()
        vm.cancelTransform()
        rule.waitForIdle()
        assertEquals(
            "tonalità cambiata durante il drag: riposo=${hex(shapeTone)} drag=${hex(dragTone)}",
            shapeTone, dragTone,
        )
    }

    // Anteprima hold-to-shape: mentre la punta è ferma la linea deve avere la
    // stessa opacità del tratto libero (non un pennarello pieno).
    @Test
    fun holdPreviewKeepsHighlighterOpacity() {
        StylusInput.injectStroke(listOf(PointF(600f, 600f), PointF(1000f, 600f), PointF(1400f, 600f)))
        SystemClock.sleep(1200)
        rule.waitForIdle()
        val ref = shot()
        val refTone = ref.getPixel(1000, 600)
        ref.recycle()

        var previewTone = 0
        rule.mainClock.autoAdvance = false
        StylusInput.injectStrokeWithHold(
            listOf(PointF(600f, 900f), PointF(1000f, 900f), PointF(1400f, 900f)),
            holdMs = 900L,
            duringHold = {
                rule.mainClock.advanceTimeBy(2900)
                rule.waitForIdle()
                val b = shot()
                previewTone = b.getPixel(1000, 900)
                b.recycle()
            },
        )
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        val hex = { c: Int -> "#${Integer.toHexString(c)}" }
        assertTrue(
            "anteprima hold opaca: tratto=${hex(refTone)} anteprima=${hex(previewTone)}",
            previewTone != 0 && dev(refTone, previewTone) <= 12,
        )
    }

    // Nessun buco al rilascio: il tratto è visibile già nei frame subito dopo
    // che la punta si solleva (transizione wet→dry sincronizzata).
    @Test
    fun strokeIsVisibleImmediatelyAtRelease() {
        vm.setTool(EditorTool.Ink(BrushType.PEN))
        vm.setColor(0xFFE8A33D.toInt())
        vm.closeSubToolbar()
        rule.waitForIdle()
        StylusInput.injectStroke(listOf(PointF(600f, 1200f), PointF(1000f, 1200f), PointF(1400f, 1200f)))
        var missing = 0
        repeat(5) {
            rule.waitForIdle()
            val b = shot()
            val paper = b.getPixel(1500, 1400)
            if (dev(b.getPixel(1000, 1200), paper) < 20) missing++
            b.recycle()
        }
        assertEquals("tratto assente in $missing frame subito dopo il rilascio", 0, missing)
    }

    private fun avg(bmp: Bitmap, cx: Int, cy: Int, r: Int): Int {
        var rs = 0L; var gs = 0L; var bs = 0L; var n = 0
        for (y in (cy - r)..(cy + r)) for (x in (cx - r)..(cx + r)) {
            val p = bmp.getPixel(x, y)
            rs += (p shr 16) and 0xFF; gs += (p shr 8) and 0xFF; bs += p and 0xFF; n++
        }
        return ((rs / n).toInt() shl 16) or ((gs / n).toInt() shl 8) or (bs / n).toInt()
    }

    @Test
    fun pencilToneStableWhileHighlighting() {
        vm.setTool(EditorTool.Ink(BrushType.PENCIL))
        vm.setColor(0xFF222222.toInt())
        vm.setBrushSize(8f)
        vm.closeSubToolbar()
        rule.waitForIdle()
        StylusInput.injectStroke(listOf(PointF(600f, 600f), PointF(1000f, 600f), PointF(1400f, 600f)))
        SystemClock.sleep(1500)
        rule.waitForIdle()
        val base = shot()
        val pencilRest = avg(base, 1000, 600, 12)
        base.recycle()
        vm.setTool(EditorTool.Ink(BrushType.HIGHLIGHTER))
        vm.setColor(0xFFE8A33D.toInt())
        vm.setBrushSize(28f)
        vm.closeSubToolbar()
        rule.waitForIdle()
        var pencilDuringWet = 0
        rule.mainClock.autoAdvance = false
        StylusInput.injectStrokeWithHold(
            listOf(PointF(600f, 1000f), PointF(1000f, 1000f), PointF(1400f, 1000f)),
            holdMs = 900L,
            duringHold = {
                rule.mainClock.advanceTimeBy(2900)
                rule.waitForIdle()
                val b = shot()
                pencilDuringWet = avg(b, 1000, 600, 12)
                b.recycle()
            },
        )
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        val during = shot()
        val pencilDuring = avg(during, 1000, 600, 12)
        during.recycle()
        SystemClock.sleep(1500)
        rule.waitForIdle()
        val after = shot()
        val pencilAfter = avg(after, 1000, 600, 12)
        after.recycle()
        val hex = { c: Int -> "#${Integer.toHexString(c)}" }
        assertTrue("matita cambia durante evidenziatore wet: rest=${hex(pencilRest)} wet=${hex(pencilDuringWet)}", dev(pencilRest, pencilDuringWet) <= 6)
        assertTrue("matita cambia dopo commit: rest=${hex(pencilRest)} during=${hex(pencilDuring)}", dev(pencilRest, pencilDuring) <= 6)
        assertTrue("matita cambia dopo regen: rest=${hex(pencilRest)} after=${hex(pencilAfter)}", dev(pencilRest, pencilAfter) <= 6)
    }

    @Test
    fun pencilToneAtRelease() {
        vm.setTool(EditorTool.Ink(BrushType.PENCIL))
        vm.setColor(0xFF999999.toInt())
        vm.setBrushSize(10f)
        vm.closeSubToolbar()
        rule.waitForIdle()
        StylusInput.injectStroke(listOf(PointF(600f, 600f), PointF(1000f, 600f), PointF(1400f, 600f)))
        SystemClock.sleep(1500)
        rule.waitForIdle()
        val ref = shot(); val restTone = avg(ref, 1000, 600, 10); ref.recycle()
        var maxDev = 0
        StylusInput.injectStroke(listOf(PointF(600f, 900f), PointF(1000f, 900f), PointF(1400f, 900f)))
        repeat(6) {
            rule.waitForIdle()
            val b = shot()
            val t = avg(b, 1000, 900, 10)
            maxDev = maxOf(maxDev, dev(restTone, t))
            b.recycle()
        }
        SystemClock.sleep(1200)
        rule.waitForIdle()
        val settled = shot(); val settledTone = avg(settled, 1000, 900, 10); settled.recycle()
        // Nessun sbalzo di tonalità nei frame al rilascio (overlap wet+dry o
        // differenza di compositing wet/dry): la deviazione resta nel rumore del
        // grain. Con front-buffer + overlap lo sbalzo era visibile a occhio.
        assertTrue("sbalzo tonalità matita al rilascio: maxDev=$maxDev (rest vs frame)", maxDev <= 10)
        assertTrue("tonalità matita settled diversa dal riferimento: dev=${dev(restTone, settledTone)}", dev(restTone, settledTone) <= 10)
    }

    // Accumulo realistico su più passate SOVRAPPOSTE senza flicker al rilascio.
    // Il bug multi-passata: al commit il collector bumpa sceneSeq e il layer dry
    // ricadeva nel fallback saveLayer che ri-componeva TUTTA la matita accumulata
    // sottostante, sbalzandone la tonalità per la durata della regen async. Qui la
    // seconda passata insiste sulla stessa area: deve depositare grafite (accumulo)
    // e ogni frame al rilascio deve coincidere col tono assestato, senza escursioni.
    @Test
    fun pencilAccumulationNoFlickerOnOverlap() {
        vm.setTool(EditorTool.Ink(BrushType.PENCIL))
        vm.setColor(0xFF999999.toInt())
        vm.setBrushSize(12f)
        vm.closeSubToolbar()
        rule.waitForIdle()
        // Prima passata: si deposita e si asciuga (layer dry stabile).
        StylusInput.injectStroke(listOf(PointF(600f, 600f), PointF(1000f, 600f), PointF(1400f, 600f)))
        SystemClock.sleep(1500)
        rule.waitForIdle()
        val first = shot(); val firstTone = avg(first, 1000, 600, 12); first.recycle()
        // Seconda passata SULLA STESSA area.
        val frames = ArrayList<Int>()
        StylusInput.injectStroke(listOf(PointF(600f, 600f), PointF(1000f, 600f), PointF(1400f, 600f)))
        repeat(8) {
            rule.waitForIdle()
            val b = shot(); frames.add(avg(b, 1000, 600, 12)); b.recycle()
        }
        SystemClock.sleep(1200)
        rule.waitForIdle()
        val settled = shot(); val settledTone = avg(settled, 1000, 600, 12); settled.recycle()
        val hex = { c: Int -> "#${Integer.toHexString(c)}" }
        // Accumulo: la passata sovrapposta cambia la tonalità (grafite depositata).
        assertTrue(
            "nessun accumulo sulla passata sovrapposta: first=${hex(firstTone)} settled=${hex(settledTone)}",
            dev(firstTone, settledTone) >= 3,
        )
        // Nessun flicker: dopo il rilascio il tratto B è già presente, quindi ogni
        // frame deve coincidere col tono assestato A+B. Un'escursione transitoria
        // (saveLayer che ri-compone A, o doppio disegno wet+dry) supera il rumore.
        val maxDev = frames.maxOf { dev(it, settledTone) }
        assertTrue("flicker al rilascio su passata sovrapposta: maxDev=$maxDev (frame vs settled)", maxDev <= 10)
    }

    // Accumulo PERMANENTE + stabilità allo zoom: due passate sovrapposte devono
    // restare accumulate a riposo (bitmap) e la tonalità non deve saltare tra il
    // frame durante lo zoom e quello assestato (niente switch software→HWUI/LOD).
    @Test
    fun pencilZoomStableAndAccumulationPermanent() {
        vm.setTool(EditorTool.Ink(BrushType.PENCIL))
        vm.setColor(0xFF999999.toInt())
        vm.setBrushSize(12f)
        vm.closeSubToolbar()
        rule.waitForIdle()
        StylusInput.injectStroke(listOf(PointF(600f, 600f), PointF(1000f, 600f), PointF(1400f, 600f)))
        SystemClock.sleep(1500); rule.waitForIdle()
        val b1 = shot(); val single = avg(b1, 1000, 600, 6); b1.recycle()
        StylusInput.injectStroke(listOf(PointF(600f, 600f), PointF(1000f, 600f), PointF(1400f, 600f)))
        SystemClock.sleep(1500); rule.waitForIdle()
        val b2 = shot(); val rest = avg(b2, 1000, 600, 6); b2.recycle()
        val hex = { c: Int -> "#${Integer.toHexString(c)}" }
        assertTrue(
            "accumulo non permanente a riposo: single=${hex(single)} rest=${hex(rest)}",
            dev(single, rest) >= 3,
        )
        // Zoom attivo: il dry resta sul bitmap software (blit in scala), stesso grain.
        rule.mainClock.autoAdvance = false
        vm.onGesture(1000f, 600f, 0f, 0f, 1.5f)
        rule.mainClock.advanceTimeBy(100)
        rule.waitForIdle()
        val b3 = shot(); val during = avg(b3, 1000, 600, 6); b3.recycle()
        rule.mainClock.autoAdvance = true
        SystemClock.sleep(1500); rule.waitForIdle()
        val b4 = shot(); val settled = avg(b4, 1000, 600, 6); b4.recycle()
        assertTrue(
            "flicker allo zoom: during=${hex(during)} settled=${hex(settled)} dev=${dev(during, settled)}",
            dev(during, settled) <= 10,
        )
    }
}
