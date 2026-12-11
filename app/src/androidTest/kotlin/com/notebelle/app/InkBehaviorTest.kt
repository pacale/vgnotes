package com.notebelle.app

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
import com.notebelle.core.model.BrushSpec
import com.notebelle.core.model.BrushType
import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.InkToolType
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.ShapeKind
import com.notebelle.core.model.StrokeData
import com.notebelle.core.model.StrokePoint
import com.notebelle.engine.document.DocumentStore
import com.notebelle.engine.ink.InkBrushes
import com.notebelle.engine.ink.InkStrokeBridge
import com.notebelle.feature.editor.EditorRoute
import com.notebelle.feature.editor.EditorTool
import com.notebelle.feature.editor.EditorViewModel
import com.notebelle.feature.editor.EraserMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

// Suite comportamentale automatizzata: gesti reali iniettati (penna, hold,
// jitter, maniglie, zoom estremo) e asserzioni matematiche su modello e
// trasformazioni. Nessuna verifica manuale richiesta per questi invarianti.
@RunWith(AndroidJUnit4::class)
class InkBehaviorTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var vm: EditorViewModel
    private lateinit var store: DocumentStore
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
        store = DocumentStore(context.filesDir.resolve("ink-beh-${System.nanoTime()}"))
        vm = EditorViewModel(
            store, orgRepo, VersionRepository(db.versionDao(), context),
            LinkRepository(db.linkDao()), com.notebelle.core.data.AppPreferences(context), context,
        )
        docId = runBlocking {
            val nb = orgRepo.createNotebook("Ink")
            val sec = orgRepo.createSection(nb.id, "Behavior")
            orgRepo.createDocument(sec.id, "Behavior", CanvasType.INFINITE).id
        }
        rule.mainClock.autoAdvance = true
        rule.setContent {
            NoteBelleTheme(darkTheme = false) {
                EditorRoute(documentId = docId, onBack = {}, viewModel = vm)
            }
        }
        rule.waitUntil(8_000) { vm.uiState.value.sessionReady }
        // Focus mode: canvas a tutta finestra, world→screen = world * zoom * density.
        if (!vm.uiState.value.focusMode) vm.toggleFocusMode()
        vm.closeSubToolbar()
        // Il delay hold è persistito in DataStore (singleton di processo): va
        // fissato esplicitamente per isolare i test dalle classi precedenti.
        setHoldDelayAndWait(300)
        rule.waitForIdle()
    }

    private fun selectTool() {
        vm.setTool(EditorTool.Select)
        vm.setSelectMode(com.notebelle.feature.editor.SelectMode.ARROW)
        vm.closeSubToolbar()
        rule.waitForIdle()
    }

    // Hold-to-shape nei test: il monitor di quiete confronta SystemClock.uptimeMillis()
    // (tempo reale) ma il suo delay() gira sul clock virtuale di Compose. Durante la
    // pausa vanno fatti avanzare entrambi, altrimenti lo snap non scatta mai.
    private fun injectHold(pts: List<PointF>, holdMs: Long, jitter: List<PointF> = emptyList()) {
        rule.mainClock.autoAdvance = false
        StylusInput.injectStrokeWithHold(
            pts, holdMs = holdMs,
            // Margine oltre holdMs: il monitor può essere nel mezzo di un delay
            // calcolato con il valore PRECEDENTE di holdDelayMs (max 750 ms).
            duringHold = { rule.mainClock.advanceTimeBy(holdMs + 2000) },
            jitterAfterHold = jitter,
        )
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
    }

    // DataStore è async e singleton di processo: si attende il valore PERSISTITO,
    // altrimenti il collector può riemettere quello vecchio e inquinare il test
    // (e le classi successive, se un test fallisce a metà).
    private fun setHoldDelayAndWait(ms: Int) {
        vm.setHoldDelayMs(ms)
        val prefs = com.notebelle.core.data.AppPreferences(
            InstrumentationRegistry.getInstrumentation().targetContext,
        )
        runBlocking { prefs.holdDelayMs.first { it == ms } }
        rule.waitUntil(8_000) { vm.uiState.value.holdDelayMs == ms }
        rule.waitForIdle()
    }

    private fun density() = rule.activity.resources.displayMetrics.density

    private fun shapes() = vm.allObjects().filter { it.payload is ObjectPayload.ShapePayload }

    private fun strokes() = vm.allObjects().filter { it.payload is ObjectPayload.StrokePayload }

    private fun linePoints(x0: Float, y0: Float, x1: Float, y1: Float, n: Int = 24): List<PointF> =
        (0..n).map { PointF(x0 + (x1 - x0) * it / n, y0 + (y1 - y0) * it / n) }

    // 1. Evidenziatore a mano libera: MAI raddrizzato senza hold, anche se il
    //    tratto è quasi dritto. Il vecchio timer post-rilascio lo sostituiva.
    @Test
    fun freehandHighlighterIsNeverStraightenedWithoutHold() {
        vm.setTool(EditorTool.Ink(BrushType.HIGHLIGHTER))
        vm.closeSubToolbar()
        assertFalse(vm.uiState.value.highlighterStraightLine)
        rule.waitForIdle()
        val zigzag = listOf(
            PointF(700f, 800f), PointF(800f, 700f), PointF(900f, 800f),
            PointF(1000f, 700f), PointF(1100f, 800f),
        )
        StylusInput.injectStroke(zigzag)
        SystemClock.sleep(1500)
        rule.waitForIdle()
        assertTrue("forma indesiderata: ${shapes().size}", shapes().isEmpty())
        assertEquals(1, strokes().size)
        val pts = (strokes()[0].payload as ObjectPayload.StrokePayload).stroke.points
        val a = pts.first()
        val b = pts.last()
        val maxDev = pts.maxOf {
            kotlin.math.abs((it.x - a.x) * (b.y - a.y) - (it.y - a.y) * (b.x - a.x)) /
                kotlin.math.hypot(b.x - a.x, b.y - a.y)
        }
        assertTrue("tratto raddrizzato: deviazione=$maxDev", maxDev > 10f)
    }

    // 2. Hold-to-shape con evidenziatore: la forma resta traslucida (multiply),
    //    non diventa una linea opaca da penna.
    @Test
    fun holdHighlighterLineKeepsTranslucency() {
        vm.setTool(EditorTool.Ink(BrushType.HIGHLIGHTER))
        vm.closeSubToolbar()
        val opacity = vm.uiState.value.brushOpacity
        rule.waitForIdle()
        // Hold-to-shape: penna appoggiata, quiete oltre la soglia, rilascio.
        injectHold(linePoints(700f, 800f, 1300f, 800f), holdMs = 900L)
        val objs = vm.allObjects()
        assertTrue(
            "hold non ha prodotto nulla: oggetti=${objs.size} " +
                "payload=${objs.map { it.payload::class.simpleName }} " +
                "holdDelay=${vm.uiState.value.holdDelayMs} recogn=${vm.uiState.value.shapeRecognitionEnabled} " +
                "tool=${vm.uiState.value.tool}",
            objs.isNotEmpty(),
        )
        rule.waitUntil(8_000) { shapes().isNotEmpty() }
        val shape = shapes()[0].payload as ObjectPayload.ShapePayload
        assertEquals(ShapeKind.LINE, shape.kind)
        assertEquals(BrushType.HIGHLIGHTER, shape.brushType)
        assertEquals(opacity, shape.opacity, 0.001f)
        assertTrue("opacità persa: ${shape.opacity}", shape.opacity < 1f)
    }

    // 3. Durata hold-to-shape: persistita, propagata all'editor e rispettata
    //    dal riconoscimento con gesto reale.
    @Test
    fun holdDelayIsConfigurableAndPersisted() {
        // La durata scelta nelle Impostazioni è persistita e raggiunge lo stato
        // dell'editor (verifica deterministica, senza dipendere dal clock di test).
        setHoldDelayAndWait(1500)
        assertEquals(1500, vm.uiState.value.holdDelayMs)
        setHoldDelayAndWait(200)
        assertEquals(200, vm.uiState.value.holdDelayMs)
        // Con delay breve, una quiete sufficientemente lunga riconosce la linea.
        injectHold(linePoints(700f, 900f, 1300f, 900f), holdMs = 900L)
        rule.waitUntil(8_000) { shapes().isNotEmpty() }
        assertEquals(ShapeKind.LINE, (shapes()[0].payload as ObjectPayload.ShapePayload).kind)
        setHoldDelayAndWait(300)
    }

    // Cerchio con hold: bbox reale del tratto disegnato e UN solo oggetto
    // (mai il doppio tratto libero + forma).
    @Test
    fun holdCircleKeepsRealBoundingBoxAndNoDuplicate() {
        val pts = (0..48).map {
            val a = it / 48f * 2 * Math.PI.toFloat()
            PointF(1280f + 150f * kotlin.math.cos(a), 800f + 150f * kotlin.math.sin(a))
        }
        injectHold(pts, holdMs = 900L)
        rule.waitUntil(8_000) { shapes().isNotEmpty() }
        val shape = shapes()[0].payload as ObjectPayload.ShapePayload
        assertEquals(ShapeKind.ELLIPSE, shape.kind)
        assertEquals(150f, shape.width, 12f)
        assertEquals(shape.width, shape.height, 1f)
        assertEquals("doppio tratto: ${vm.allObjects().size}", 1, vm.allObjects().size)
        assertTrue(strokes().isEmpty())
    }

    // 4. Quadrato hold-to-shape con micro-movimenti della punta dopo lo snap:
    //    non deve collassare a puntino (bbox reale conservata).
    @Test
    fun heldSquareDoesNotCollapseOnPenJitter() {
        val pts = mutableListOf<PointF>()
        val corners = listOf(
            PointF(700f, 600f), PointF(1100f, 600f), PointF(1100f, 1000f), PointF(700f, 1000f),
        )
        for (e in 0..3) {
            val a = corners[e]
            val b = corners[(e + 1) % 4]
            for (i in 0 until 12) {
                pts.add(PointF(a.x + (b.x - a.x) * i / 12f, a.y + (b.y - a.y) * i / 12f))
            }
        }
        pts.add(corners[0])
        injectHold(
            pts, holdMs = 900L,
            jitter = listOf(PointF(706f, 604f), PointF(698f, 601f), PointF(703f, 606f)),
        )
        rule.waitUntil(8_000) { shapes().isNotEmpty() }
        val shape = shapes()[0].payload as ObjectPayload.ShapePayload
        assertEquals(ShapeKind.RECT, shape.kind)
        // 400 px schermo / density 2 = 200 unità mondo per lato.
        assertTrue("quadrato collassato: ${shape.width}x${shape.height}", shape.width > 150f)
        assertTrue("quadrato collassato: ${shape.width}x${shape.height}", shape.height > 150f)
        assertEquals(200f, shape.width, 25f)
        assertEquals(200f, shape.height, 25f)
    }

    // 5. Trascinamento dell'interno: SPOSTAMENTO puro, nessuna deformazione.
    @Test
    fun dragInsideShapeMovesWithoutDeforming() {
        val rect = addRect(300f, 300f, 200f, 160f)
        selectTool()
        vm.select(rect.id)
        rule.waitForIdle()
        val before = rect.payload as ObjectPayload.ShapePayload
        // Centro del rettangolo in coord schermo (world * density).
        val d = density()
        StylusInput.injectStroke(
            listOf(PointF(400f * d, 380f * d), PointF(450f * d, 380f * d), PointF(450f * d, 380f * d)),
        )
        SystemClock.sleep(600)
        rule.waitForIdle()
        val after = vm.allObjects().first { it.id == rect.id }
        val payload = after.payload as ObjectPayload.ShapePayload
        assertEquals(before.width, payload.width, 0.01f)
        assertEquals(before.height, payload.height, 0.01f)
        assertEquals(1f, after.transform.a, 0.001f)
        assertEquals(1f, after.transform.d, 0.001f)
        // Traslazione pura verso destra; il delta esatto dipende da zoom/density
        // effettivi del canvas, l'invariante è "spostato e non deformato".
        assertTrue("non spostato: tx=${after.transform.tx}", after.transform.tx > 310f)
        assertTrue("spostamento eccessivo: tx=${after.transform.tx}", after.transform.tx < 420f)
    }

    // 6. Maniglia laterale con grab fuori centro e drag verticale: l'altro asse
    //    NON deve esplodere (prima il denominatore era l'offset di grab).
    @Test
    fun sideHandleDragDoesNotStretchOtherAxis() {
        val rect = addRect(300f, 300f, 200f, 160f)
        selectTool()
        vm.select(rect.id)
        rule.waitForIdle()
        val d = density()
        // Maniglia E in (500, 380) mondo; grab 6 px schermo sotto il centro.
        val grabX = 500f * d
        val grabY = 380f * d + 6f
        StylusInput.injectStroke(
            listOf(PointF(grabX, grabY), PointF(grabX, grabY + 60f), PointF(grabX, grabY + 140f)),
        )
        SystemClock.sleep(600)
        rule.waitForIdle()
        val after = vm.allObjects().first { it.id == rect.id }
        assertEquals("asse Y deformato: d=${after.transform.d}", 1f, after.transform.d, 0.001f)
        assertEquals("asse X deformato: a=${after.transform.a}", 1f, after.transform.a, 0.001f)
    }

    // 7. Maniglia d'angolo: scala proporzionale (a == d), spessore preservato.
    @Test
    fun cornerHandleResizeIsProportionalAndKeepsStrokeWidth() {
        val rect = addRect(300f, 300f, 200f, 160f)
        selectTool()
        vm.select(rect.id)
        rule.waitForIdle()
        val d = density()
        val before = rect.payload as ObjectPayload.ShapePayload
        // Angolo SE in (500,460) mondo, trascinato verso fuori di 100 px.
        StylusInput.injectStroke(
            listOf(
                PointF(500f * d, 460f * d),
                PointF(500f * d + 60f, 460f * d + 60f),
                PointF(500f * d + 100f, 460f * d + 100f),
            ),
        )
        SystemClock.sleep(600)
        rule.waitForIdle()
        val after = vm.allObjects().first { it.id == rect.id }
        assertTrue("scala non proporzionale: a=${after.transform.a} d=${after.transform.d}",
            kotlin.math.abs(after.transform.a - after.transform.d) < 0.01f)
        assertTrue("non ridimensionato: a=${after.transform.a}", after.transform.a > 1.1f)
        assertEquals(before.strokeWidth, (after.payload as ObjectPayload.ShapePayload).strokeWidth, 0.001f)
    }

    // 8. Gomma intera a zoom estremo (0.1): il colpo deve andare a segno.
    @Test
    fun eraserHitsAtExtremeZoomOut() {
        addWorldStroke(400f, 400f, 600f, 400f)
        val d = density()
        // Zoom-out intorno al centro del tratto: resta sotto la punta.
        vm.onGesture(500f * d, 400f * d, 0f, 0f, 0.1f)
        rule.waitForIdle()
        assertEquals(0.1f, vm.uiState.value.zoom, 0.001f)
        vm.setTool(EditorTool.Eraser)
        vm.setEraserMode(EraserMode.STROKE)
        vm.closeSubToolbar()
        rule.waitForIdle()
        val state = vm.uiState.value
        val k = state.zoom * d
        val sx = 500f * k + state.panX
        val sy = 400f * k + state.panY
        StylusInput.injectStroke(listOf(PointF(sx, sy), PointF(sx + 6f, sy)))
        SystemClock.sleep(700)
        rule.waitForIdle()
        assertTrue("gomma a zoom 0.1 non ha cancellato: ${vm.allObjects().size}", vm.allObjects().isEmpty())
    }

    // 9. Gomma a frammenti a zoom estremo: taglio parziale, non eliminazione.
    @Test
    fun fragmentEraserCutsAtExtremeZoomOut() {
        addWorldStroke(400f, 400f, 600f, 400f)
        val d = density()
        vm.onGesture(500f * d, 400f * d, 0f, 0f, 0.1f)
        rule.waitForIdle()
        vm.setTool(EditorTool.Eraser)
        vm.setEraserMode(EraserMode.FRAGMENT)
        // A zoom 0.1 il raggio mondo è (size/2)/zoom: con size 8 → 40 unità,
        // abbastanza piccolo per tagliare solo il centro del tratto (200 unità).
        vm.setEraserSize(8f)
        vm.closeSubToolbar()
        rule.waitForIdle()
        val state = vm.uiState.value
        val k = state.zoom * d
        val sx = 500f * k + state.panX
        val sy = 400f * k + state.panY
        StylusInput.injectStroke(listOf(PointF(sx, sy), PointF(sx + 4f, sy)))
        SystemClock.sleep(700)
        rule.waitForIdle()
        val objs = vm.allObjects()
        assertTrue("tratto eliminato interamente invece che tagliato", objs.isNotEmpty())
        assertTrue("attesi frammenti", objs.all { it.payload is ObjectPayload.StrokePayload })
        assertTrue("attesi almeno 2 frammenti: ${objs.size}", objs.size >= 2)
    }

    private fun addRect(x: Float, y: Float, w: Float, h: Float): com.notebelle.core.model.SceneObject {
        vm.addShape(ShapeKind.RECT, x, y, x + w, y + h)
        rule.waitUntil(8_000) { shapes().isNotEmpty() }
        return shapes().last()
    }

    // 14. Dopo una selezione col LAZO le maniglie di ridimensionamento e rotazione
    //     sono attive esattamente come con la freccia.
    @Test
    fun lassoSelectionExposesResizeHandles() {
        val rect = addRect(300f, 300f, 200f, 160f)
        vm.setTool(EditorTool.Select)
        vm.setSelectMode(com.notebelle.feature.editor.SelectMode.LASSO)
        vm.closeSubToolbar()
        rule.waitForIdle()
        vm.selectByLasso(listOf(280f to 280f, 520f to 280f, 520f to 480f, 280f to 480f))
        rule.waitForIdle()
        assertTrue("lazo non ha selezionato", rect.id in vm.uiState.value.selection)
        assertNotNull(vm.uiState.value.selectionBounds)
        val d = density()
        // Maniglia SE in (500,460) mondo, trascinata verso fuori.
        StylusInput.injectStroke(
            listOf(
                PointF(500f * d, 460f * d),
                PointF(500f * d + 80f, 460f * d + 80f),
                PointF(500f * d + 120f, 460f * d + 120f),
            ),
        )
        SystemClock.sleep(600)
        rule.waitForIdle()
        val after = vm.allObjects().first { it.id == rect.id }
        assertTrue("maniglie non attive col lazo: a=${after.transform.a}", after.transform.a > 1.1f)
        assertEquals("scaling non proporzionale col lazo", after.transform.a, after.transform.d, 0.01f)
    }

    // 15. Dopo il lazo, trascinando DENTRO il riquadro (anche sul vuoto tra i
    //     tratti) si sposta l'intero gruppo, come con la freccia.
    @Test
    fun lassoSelectionDragInsideBoundsMovesGroup() {
        val a = addRect(300f, 300f, 100f, 80f)
        vm.addShape(ShapeKind.RECT, 500f, 300f, 600f, 380f)
        rule.waitUntil(8_000) { shapes().size == 2 }
        val b = shapes().first { it.id != a.id }
        vm.setTool(EditorTool.Select)
        vm.setSelectMode(com.notebelle.feature.editor.SelectMode.LASSO)
        vm.closeSubToolbar()
        rule.waitForIdle()
        vm.selectByLasso(listOf(280f to 280f, 620f to 280f, 620f to 400f, 280f to 400f))
        rule.waitForIdle()
        assertEquals(2, vm.uiState.value.selection.size)
        val d = density()
        // Punto dentro il riquadro ma sul vuoto tra i due rettangoli (x=450 mondo).
        StylusInput.injectStroke(
            listOf(PointF(450f * d, 340f * d), PointF(490f * d, 340f * d), PointF(510f * d, 340f * d)),
        )
        SystemClock.sleep(600)
        rule.waitForIdle()
        val afterA = vm.allObjects().first { it.id == a.id }
        val afterB = vm.allObjects().first { it.id == b.id }
        assertTrue("gruppo non spostato: tx=${afterA.transform.tx}", afterA.transform.tx > 310f)
        assertEquals("i due oggetti non si muovono insieme", afterA.transform.tx - 300f, afterB.transform.tx - 500f, 1f)
        assertEquals("deformazione durante il drag", 1f, afterA.transform.a, 0.001f)
    }

    private fun addWorldStroke(x0: Float, y0: Float, x1: Float, y1: Float) {
        val data = StrokeData(
            "s", BrushSpec(BrushType.PEN, 0xFF000000.toInt(), 4f),
            (0..40).map { StrokePoint(x0 + (x1 - x0) * it / 40f, y0 + (y1 - y0) * it / 40f, it * 8L, 0.5f) },
            InkToolType.STYLUS,
        )
        vm.onStrokesFinished(listOf(InkStrokeBridge.toInkStroke(data)))
        rule.waitUntil(8_000) { strokes().isNotEmpty() }
    }

    private fun addWorldHighlighter(x0: Float, y0: Float, x1: Float, y1: Float) {
        val data = StrokeData(
            "h", BrushSpec(BrushType.HIGHLIGHTER, 0xFFE8A33D.toInt(), 20f, 0.4f),
            (0..40).map { StrokePoint(x0 + (x1 - x0) * it / 40f, y0 + (y1 - y0) * it / 40f, it * 8L, 0.5f) },
            InkToolType.STYLUS,
        )
        vm.onStrokesFinished(listOf(InkStrokeBridge.toInkStroke(data)))
        rule.waitUntil(8_000) { strokes().isNotEmpty() }
    }

    // 10. Il pennello evidenziatore sopravvive al round-trip wet→dry: typeOf
    //     confrontava famiglie Ink sempre diverse e ricadeva su PEN (linea opaca).
    @Test
    fun highlighterBrushSurvivesWetToDryRoundTrip() {
        assertEquals(BrushType.HIGHLIGHTER, InkBrushes.typeOf(InkBrushes.familyFor(BrushType.HIGHLIGHTER)))
        assertEquals(BrushType.PENCIL, InkBrushes.typeOf(InkBrushes.familyFor(BrushType.PENCIL)))
        vm.setTool(EditorTool.Ink(BrushType.HIGHLIGHTER))
        vm.closeSubToolbar()
        rule.waitForIdle()
        StylusInput.injectStroke(
            listOf(PointF(700f, 700f), PointF(900f, 720f), PointF(1100f, 700f), PointF(1300f, 720f)),
        )
        rule.waitUntil(8_000) { strokes().isNotEmpty() }
        val brush = (strokes()[0].payload as ObjectPayload.StrokePayload).stroke.brush
        assertEquals("evidenziatore degradato a penna", BrushType.HIGHLIGHTER, brush.type)
        assertTrue("opacità persa: ${brush.opacity}", brush.opacity < 1f)
    }

    // 11. La freccia seleziona anche tratti liberi ed evidenziatore (non solo forme).
    @Test
    fun arrowToolSelectsFreehandAndHighlighterStrokes() {
        addWorldStroke(400f, 400f, 600f, 400f)
        addWorldHighlighter(400f, 500f, 600f, 500f)
        val penId = strokes().first { it.transform == com.notebelle.core.model.AffineTransform.IDENTITY &&
            (it.payload as ObjectPayload.StrokePayload).stroke.brush.type == BrushType.PEN }.id
        val hlId = strokes().first { (it.payload as ObjectPayload.StrokePayload).stroke.brush.type == BrushType.HIGHLIGHTER }.id
        selectTool()
        val d = density()
        StylusInput.injectStroke(listOf(PointF(500f * d, 400f * d), PointF(500f * d, 400f * d)))
        SystemClock.sleep(500)
        rule.waitForIdle()
        assertTrue("tratto di penna non selezionato", penId in vm.uiState.value.selection)
        vm.clearSelection()
        StylusInput.injectStroke(listOf(PointF(500f * d, 500f * d), PointF(500f * d, 500f * d)))
        SystemClock.sleep(500)
        rule.waitForIdle()
        assertTrue("evidenziatore non selezionato", hlId in vm.uiState.value.selection)
    }

    // 12. Durante lo spostamento il contenuto renderizzato segue la selezione:
    //     bbox dell'inchiostro e riquadro di selezione restano agganciati.
    @Test
    fun selectionBoxStaysAttachedWhileMoving() {
        addWorldStroke(400f, 400f, 600f, 400f)
        val obj = strokes()[0]
        selectTool()
        vm.select(obj.id)
        val original = vm.uiState.value.renderStrokes.first { it.objectId == obj.id }.bounds
        vm.beginTransform()
        vm.previewMove(60f, 25f)
        rule.waitForIdle()
        val rs = vm.uiState.value.renderStrokes.first { it.objectId == obj.id }
        val sel = vm.uiState.value.selectionBounds
        assertNotNull(sel)
        assertEquals("inchiostro non traslato con la preview", original.minX + 60f, rs.bounds.minX, 1f)
        assertEquals("riquadro scollegato dall'inchiostro", rs.bounds.minX, sel!!.minX, 1f)
        assertEquals(rs.bounds.maxX, sel.maxX, 1f)
        vm.cancelTransform()
        rule.waitForIdle()
        val restored = vm.uiState.value.renderStrokes.first { it.objectId == obj.id }
        assertEquals("cancel non ripristina l'inchiostro", original.minX, restored.bounds.minX, 1f)
    }

    // 13. Rotazione attorno al centro geometrico reale: il centro non si sposta.
    @Test
    fun rotationPivotsOnRealCenter() {
        val rect = addRect(300f, 300f, 200f, 160f)
        selectTool()
        vm.select(rect.id)
        rule.waitForIdle()
        val before = vm.uiState.value.selectionBounds!!
        val cx = (before.minX + before.maxX) / 2f
        val cy = (before.minY + before.maxY) / 2f
        vm.beginTransform()
        vm.previewRotate(cx, cy, (Math.PI / 2).toFloat())
        rule.waitForIdle()
        val after = vm.uiState.value.selectionBounds!!
        assertEquals("perno errato: cx", cx, (after.minX + after.maxX) / 2f, 1.5f)
        assertEquals("perno errato: cy", cy, (after.minY + after.maxY) / 2f, 1.5f)
        // 90°: le dimensioni si scambiano (aspect ratio preservato).
        assertEquals(before.maxX - before.minX, after.maxY - after.minY, 1.5f)
        assertEquals(before.maxY - before.minY, after.maxX - after.minX, 1.5f)
        vm.cancelTransform()
    }
}
