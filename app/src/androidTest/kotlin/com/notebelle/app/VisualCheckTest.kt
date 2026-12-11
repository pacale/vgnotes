package com.notebelle.app

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.PointF
import android.os.SystemClock
import android.provider.MediaStore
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
import com.notebelle.feature.editor.SelectMode
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

// Verifica visiva automatizzata: screenshot reali + misure sui pixel (spessore
// bande, bounding box inchiostro, assenza di residui). Tema chiaro e focus mode
// forzati: world→screen = world * zoom * density, senza UI sovrapposta.
@RunWith(AndroidJUnit4::class)
class VisualCheckTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var vm: EditorViewModel
    private lateinit var store: DocumentStore
    private var docId: String = ""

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
        store = DocumentStore(context.filesDir.resolve("vis-${System.nanoTime()}"))
        vm = EditorViewModel(
            store, orgRepo, VersionRepository(db.versionDao(), context),
            LinkRepository(db.linkDao()), com.notebelle.core.data.AppPreferences(context), context,
        )
        docId = runBlocking {
            val nb = orgRepo.createNotebook("Vis")
            val sec = orgRepo.createSection(nb.id, "Check")
            orgRepo.createDocument(sec.id, "Visual", CanvasType.INFINITE).id
        }
        rule.mainClock.autoAdvance = true
        rule.setContent {
            NoteBelleTheme(darkTheme = false) {
                EditorRoute(documentId = docId, onBack = {}, viewModel = vm)
            }
        }
        rule.waitUntil(8_000) { vm.uiState.value.sessionReady }
        if (vm.uiState.value.shapeRecognitionEnabled) vm.toggleShapeRecognition()
        vm.applyBackground(Template.BLANK)
        if (!vm.uiState.value.focusMode) vm.toggleFocusMode()
        // Il Pen Box è visibile anche in focus mode (riapertura garantita): per le
        // misure pixel serve un canvas pulito senza UI sovrapposta → lo nascondo.
        vm.setPenBoxVisible(false)
        vm.closeSubToolbar()
        rule.waitForIdle()
    }

    private fun center() = PointF(1280f, 800f)

    private fun density() = rule.activity.resources.displayMetrics.density

    @Test
    fun captureTools() {
        val c = center()
        StylusInput.injectStroke(listOf(PointF(c.x - 300, c.y - 200), PointF(c.x - 100, c.y - 220), PointF(c.x + 100, c.y - 180)))
        SystemClock.sleep(900)
        capture("pen")

        vm.setTool(EditorTool.Ink(BrushType.HIGHLIGHTER))
        vm.setColor(0xFFE8A33D.toInt())
        vm.closeSubToolbar()
        rule.waitForIdle()
        SystemClock.sleep(400)
        StylusInput.injectStroke(listOf(PointF(c.x - 300, c.y), PointF(c.x, c.y), PointF(c.x + 300, c.y)))
        SystemClock.sleep(900)
        capture("highlighter")

        vm.setTool(EditorTool.Ink(BrushType.PEN))
        vm.toggleRuler()
        rule.waitForIdle()
        SystemClock.sleep(400)
        StylusInput.injectStroke(listOf(PointF(c.x - 300, c.y + 200), PointF(c.x - 100, c.y + 230), PointF(c.x + 100, c.y + 190), PointF(c.x + 300, c.y + 210)))
        SystemClock.sleep(900)
        capture("ruler")

        vm.setTool(EditorTool.Eraser)
        vm.closeSubToolbar()
        rule.waitForIdle()
        vm.onErasePoint(c.x - 200, c.y - 200)
        vm.onErasePoint(c.x, c.y)
        rule.waitForIdle()
        SystemClock.sleep(500)
        capture("eraser_preview")
        vm.onEraseEnd()
    }

    // Forme: bbox reale (quadrato non minuscolo), cerchio vs ellisse, triangolo,
    // punta freccia allineata e non troncata.
    @Test
    fun captureRecognizedShapes() {
        vm.setColor(0xFF1A1A1A.toInt())
        vm.setBrushSize(6f)
        rule.waitForIdle()
        val k = vm.uiState.value.zoom * density()
        fun wx(x: Float) = (x - vm.uiState.value.panX) / k
        fun wy(y: Float) = (y - vm.uiState.value.panY) / k
        vm.addShape(ShapeKind.RECT, wx(620f), wy(380f), wx(880f), wy(640f))
        vm.addShape(ShapeKind.ELLIPSE, wx(960f), wy(380f), wx(1220f), wy(640f))
        vm.addShape(ShapeKind.ELLIPSE, wx(1300f), wy(420f), wx(1700f), wy(600f))
        vm.addShape(ShapeKind.TRIANGLE, wx(1780f), wy(380f), wx(2040f), wy(640f))
        vm.addShape(ShapeKind.ARROW, wx(620f), wy(800f), wx(1220f), wy(800f))
        vm.addShape(ShapeKind.LINE, wx(620f), wy(950f), wx(1220f), wy(1050f))
        rule.waitForIdle()
        capture("geometry_shapes")
        assertEquals(6, vm.allObjects().size)

        val bmp = screenshot()
        val bg = bmp.getPixel(1500, 1200)
        val square = inkBounds(bmp, 560, 320, 940, 700, bg)
        assertNotNull(square)
        val sw = square!![2] - square[0]
        val sh = square[3] - square[1]
        assertTrue("quadrato deforme: ${sw}x$sh", kotlin.math.abs(sw - sh) <= 8)
        assertTrue("quadrato minuscolo: ${sw}x$sh", sw in 250..300)
        val arrow = inkBounds(bmp, 560, 700, 1300, 900, bg)
        assertNotNull(arrow)
        assertTrue("punta freccia troncata/sfasata: maxX=${arrow!![2]}", arrow[2] in 1210..1245)
        val head = inkBounds(bmp, 1100, 700, 1260, 900, bg)
        assertNotNull(head)
        assertTrue("testa freccia senza baffi: h=${head!![3] - head[1]}", head[3] - head[1] >= 20)
        bmp.recycle()
    }

    // Anteprima e commit usano lo stesso pennello Ink: la banda deve coincidere
    // in spessore e centro (niente cap round geometrico né spessore diverso).
    @Test
    fun highlighterPreviewThicknessMatchesRelease() {
        vm.setTool(EditorTool.Ink(BrushType.HIGHLIGHTER))
        vm.setColor(0xFFE8A33D.toInt())
        vm.setBrushSize(28f)
        if (!vm.uiState.value.highlighterStraightLine) vm.toggleHighlighterStraightLine()
        vm.closeSubToolbar()
        rule.waitForIdle()
        SystemClock.sleep(400)
        val y = 900
        var preview: Bitmap? = null
        StylusInput.injectStrokeWithHold(
            listOf(PointF(700f, y.toFloat()), PointF(1100f, y.toFloat()), PointF(1700f, y.toFloat())),
            holdMs = 300L,
            duringHold = {
                rule.waitForIdle()
                SystemClock.sleep(500)
                preview = screenshot()
                save(preview!!, "hl_preview")
            },
        )
        assertEquals(1, vm.allObjects().size)
        // Il layer dry si rigenera in modo asincrono: si attende la comparsa.
        waitForInkAt(1200, y)
        val released = screenshot()
        save(released, "hl_released")
        val bg = released.getPixel(1500, 1200)
        val previewThickness = bandHeight(preview!!, 1200, y - 120, y + 120, bg)
        val releasedThickness = bandHeight(released, 1200, y - 120, y + 120, bg)
        assertTrue("anteprima senza tratto: $previewThickness", previewThickness > 0)
        assertTrue("rilascio senza tratto: $releasedThickness", releasedThickness > 0)
        assertEquals(
            "spessore anteprima=$previewThickness diverso dal rilascio=$releasedThickness",
            previewThickness.toFloat(), releasedThickness.toFloat(), 2f,
        )
        val pc = bandCenter(preview!!, 1200, y - 120, y + 120, bg)
        val rc = bandCenter(released, 1200, y - 120, y + 120, bg)
        assertEquals("banda sfalsata: anteprima=$pc rilascio=$rc", pc, rc, 1.5f)
        preview!!.recycle()
        released.recycle()
    }

    // Gli evidenziatori già presenti non devono scurirsi quando se ne rilascia
    // uno nuovo (il fallback vettoriale compone in un layer isolato).
    @Test
    fun existingHighlightersDoNotDarkenOnNewRelease() {
        vm.setTool(EditorTool.Ink(BrushType.HIGHLIGHTER))
        vm.setColor(0xFFE8A33D.toInt())
        vm.setBrushSize(28f)
        vm.closeSubToolbar()
        rule.waitForIdle()
        StylusInput.injectStroke(listOf(PointF(600f, 600f), PointF(1000f, 600f), PointF(1400f, 600f)))
        waitForInkAt(1000, 600)
        val base = screenshot()
        val baseline = base.getPixel(1000, 600)
        base.recycle()
        StylusInput.injectStroke(listOf(PointF(600f, 1000f), PointF(1000f, 1000f), PointF(1400f, 1000f)))
        var worst = 0
        for (i in 0 until 14) {
            SystemClock.sleep(120)
            rule.waitForIdle()
            val b = screenshot()
            val p = b.getPixel(1000, 600)
            val dev = maxOf(
                kotlin.math.abs(((p shr 16) and 0xFF) - ((baseline shr 16) and 0xFF)),
                kotlin.math.abs(((p shr 8) and 0xFF) - ((baseline shr 8) and 0xFF)),
                kotlin.math.abs((p and 0xFF) - (baseline and 0xFF)),
            )
            worst = maxOf(worst, dev)
            b.recycle()
        }
        val final = screenshot()
        save(final, "hl_no_darkening")
        final.recycle()
        assertTrue("evidenziatore esistente scurito di $worst livelli", worst <= 6)
    }

    // Il ridimensionamento non deve mai alterare lo spessore del bordo.
    @Test
    fun shapeBorderThicknessSurvivesResize() {
        vm.setColor(0xFF1A1A1A.toInt())
        vm.setBrushSize(6f)
        rule.waitForIdle()
        val d = density()
        vm.addShape(ShapeKind.RECT, 300f, 300f, 500f, 460f)
        rule.waitForIdle()
        SystemClock.sleep(700)
        val before = screenshot()
        val bg = before.getPixel(1500, 1200)
        // Bordo superiore a y = 300 * d: spessore atteso 6 * d.
        val t0 = bandHeight(before, (400f * d).toInt(), (300f * d - 40f).toInt(), (300f * d + 40f).toInt(), bg)
        before.recycle()
        assertTrue("bordo non visibile: $t0", t0 > 0)

        val obj = vm.allObjects().first { it.payload is ObjectPayload.ShapePayload }
        vm.select(obj.id)
        vm.beginTransform()
        vm.previewResize(300f, 300f, 1.8f, 1.8f)
        vm.commitTransform()
        rule.waitForIdle()
        SystemClock.sleep(900)
        val after = screenshot()
        save(after, "shape_resize_border")
        val t1 = bandHeight(after, (400f * d).toInt(), (300f * d - 40f).toInt(), (300f * d + 40f).toInt(), after.getPixel(1500, 1200))
        after.recycle()
        assertEquals("spessore bordo cambiato col resize: $t0 -> $t1", t0.toFloat(), t1.toFloat(), 1.5f)
    }

    // Il path del lazo deve sparire anche quando la gesture viene annullata
    // (secondo dito / palm rejection), non solo al rilascio normale.
    @Test
    fun lassoPathIsClearedOnCancel() {
        vm.setTool(EditorTool.Select)
        vm.setSelectMode(SelectMode.LASSO)
        vm.closeSubToolbar()
        rule.waitForIdle()
        val path = listOf(
            PointF(700f, 500f), PointF(1100f, 480f), PointF(1500f, 600f),
            PointF(1400f, 900f), PointF(900f, 950f), PointF(700f, 700f),
        )
        StylusInput.injectStrokeThenSecondFinger(path, PointF(1900f, 1200f))
        SystemClock.sleep(800)
        rule.waitForIdle()
        val bmp = screenshot()
        save(bmp, "lasso_cancel")
        val bg = bmp.getPixel(1500, 1200)
        val residue = inkBounds(bmp, 400, 300, 2200, 1300, bg)
        bmp.recycle()
        assertNull("path del lazo rimasto sul canvas: ${residue?.toList()}", residue)
    }

    // Cancellazione multipla in una passata: nessun fantasma a schermo, senza
    // dover zoomare/pannare per forzare la rigenerazione della cache oggetti.
    @Test
    fun massEraseLeavesNoGhostWithoutZoom() {
        vm.setColor(0xFF1A1A1A.toInt())
        vm.setBrushSize(6f)
        rule.waitForIdle()
        val d = density()
        vm.addShape(ShapeKind.RECT, 300f, 330f, 400f, 370f)
        vm.addShape(ShapeKind.RECT, 500f, 330f, 600f, 370f)
        vm.addShape(ShapeKind.ELLIPSE, 700f, 330f, 800f, 370f)
        rule.waitForIdle()
        SystemClock.sleep(900)
        val before = screenshot()
        assertNotNull(
            "oggetti non visibili prima della cancellazione",
            inkBounds(before, 500, 600, 1800, 800, before.getPixel(1500, 1200)),
        )
        before.recycle()
        vm.setTool(EditorTool.Eraser)
        vm.setEraserMode(com.notebelle.feature.editor.EraserMode.STROKE)
        vm.setEraserSize(80f)
        vm.closeSubToolbar()
        rule.waitForIdle()
        val y = 350f * d
        StylusInput.injectStroke((0..12).map { PointF(500f + it * 120f, y) })
        SystemClock.sleep(400)
        rule.waitForIdle()
        assertTrue("oggetti non eliminati: ${vm.allObjects().size}", vm.allObjects().isEmpty())
        // Attendi che anche le liste di rendering si siano assestate (collector
        // della scena + refreshVisible sono async): misurare prima produce un
        // falso "fantasma" dovuto allo stato transitorio, non al rendering.
        rule.waitUntil(8_000) {
            vm.uiState.value.renderObjects.isEmpty() && vm.uiState.value.renderStrokes.isEmpty()
        }
        rule.waitForIdle()
        SystemClock.sleep(400)
        val after = screenshot()
        save(after, "mass_erase_no_ghost")
        val residue = inkBounds(after, 500, 600, 1800, 800, after.getPixel(1500, 1200))
        after.recycle()
        assertNull("fantasmi dopo cancellazione multipla: ${residue?.toList()}", residue)
    }

    // Rotazione rigida: un tratto orizzontale ruotato di 90° deve avere la stessa
    // "spessore" in verticale (niente shear/scaling errato sugli assi).
    @Test
    fun rotationIsRigidAndPreservesThickness() {
        vm.setTool(EditorTool.Ink(BrushType.HIGHLIGHTER))
        vm.setColor(0xFFE8A33D.toInt())
        vm.setBrushSize(28f)
        vm.closeSubToolbar()
        rule.waitForIdle()
        StylusInput.injectStroke(listOf(PointF(600f, 800f), PointF(1000f, 800f), PointF(1400f, 800f)))
        waitForInkAt(1000, 800)
        val before = screenshot()
        val bg = before.getPixel(1500, 1200)
        val h0 = bandHeight(before, 1000, 680, 920, bg)
        before.recycle()
        assertTrue("tratto non visibile: $h0", h0 > 0)

        val obj = vm.allObjects().first()
        val ob = com.notebelle.engine.document.ObjectGeometry.boundsOf(
            obj, vm.allObjects().associateBy { it.id },
        )
        vm.select(obj.id)
        vm.beginTransform()
        // Centro reale del tratto in coord mondo: (500, 400).
        vm.previewRotate(500f, 400f, (Math.PI / 2).toFloat())
        vm.commitTransform()
        rule.waitForIdle()
        SystemClock.sleep(900)
        val after = screenshot()
        save(after, "rotation_rigid")
        val w1 = bandWidth(after, 800, 880, 1120, after.getPixel(1500, 1200))
        after.recycle()
        assertTrue("tratto scomparso dopo la rotazione: $w1", w1 > 0)

        // Riferimento: tratto verticale NATIVO con lo stesso pennello. La punta
        // stock dell'evidenziatore è ANISOTROPA (orizzontale e verticale hanno
        // spessore diverso anche senza transform): la rotazione viene quindi
        // verificata sulla geometria (lunghezza e centro), non sullo spessore.
        vm.clearSelection()
        StylusInput.injectStroke(listOf(PointF(1800f, 600f), PointF(1800f, 800f), PointF(1800f, 1000f)))
        waitForInkAt(1800, 800)
        val native = screenshot()
        val w2 = bandWidth(native, 800, 1680, 1920, native.getPixel(1500, 1200))
        native.recycle()
        // Geometria rigida: a 90° width e height si scambiano (bordo incluso).
        val rotated = vm.allObjects().first { it.id == obj.id }
        val rb = com.notebelle.engine.document.ObjectGeometry.boundsOf(
            rotated, vm.allObjects().associateBy { it.id },
        )
        assertEquals("lunghezza non preservata: ${rb.maxY - rb.minY}", ob.maxX - ob.minX, rb.maxY - rb.minY, 2f)
        assertEquals("spessore geometrico non preservato", ob.maxY - ob.minY, rb.maxX - rb.minX, 2f)
        assertEquals("centro non preservato (cx)", (ob.minX + ob.maxX) / 2f, (rb.minX + rb.maxX) / 2f, 2f)
        assertEquals("centro non preservato (cy)", (ob.minY + ob.maxY) / 2f, (rb.minY + rb.maxY) / 2f, 2f)
        assertTrue(
            "spessore fuori dal range anisotropo del pennello: ruotato=$w1 " +
                "nativoVerticale=$w2 orizzontale=$h0",
            w1 in (minOf(w2, h0) - 12)..(maxOf(w2, h0) + 12),
        )
    }

    // La tonalità dell'evidenziatore deve restare identica in ogni stato:
    // disegno, selezione, spostamento, deselezione, zoom (redraw dei layer).
    @Test
    fun highlighterToneIsStableAcrossStates() {
        vm.setTool(EditorTool.Ink(BrushType.HIGHLIGHTER))
        vm.setColor(0xFFE8A33D.toInt())
        vm.setBrushSize(28f)
        vm.closeSubToolbar()
        rule.waitForIdle()
        StylusInput.injectStroke(listOf(PointF(600f, 800f), PointF(1000f, 800f), PointF(1400f, 800f)))
        waitForInkAt(1000, 800)
        val samples = mutableListOf<Pair<String, Int>>()
        fun sample(tag: String) {
            rule.waitForIdle()
            SystemClock.sleep(400)
            val b = screenshot()
            samples.add(tag to b.getPixel(1000, 800))
            b.recycle()
        }
        sample("disegnato")
        val obj = vm.allObjects().first()
        vm.select(obj.id)
        sample("selezionato")
        vm.beginTransform()
        vm.previewMove(0f, 0f)
        vm.commitTransform()
        sample("spostato")
        vm.clearSelection()
        sample("deselezionato")
        vm.onGesture(1000f, 800f, 0f, 0f, 1.6f)
        sample("zoomato")
        val ref = samples[0].second
        val worst = samples.maxOf { (_, p) ->
            maxOf(
                kotlin.math.abs(((p shr 16) and 0xFF) - ((ref shr 16) and 0xFF)),
                kotlin.math.abs(((p shr 8) and 0xFF) - ((ref shr 8) and 0xFF)),
                kotlin.math.abs((p and 0xFF) - (ref and 0xFF)),
            )
        }
        val bmp = screenshot()
        save(bmp, "hl_tone_states")
        bmp.recycle()
        assertTrue(
            "tonalità instabile: deviazione=$worst campioni=" +
                samples.joinToString { "${it.first}=#${Integer.toHexString(it.second)}" },
            worst <= 6,
        )
    }

    // Linea evidenziatore da hold-to-shape: stessa tonalità del tratto a mano
    // libera, sia a riposo sia durante il trascinamento.
    @Test
    fun highlighterShapeToneMatchesFreehandAndSurvivesDrag() {
        vm.setTool(EditorTool.Ink(BrushType.HIGHLIGHTER))
        vm.setColor(0xFFE8A33D.toInt())
        vm.setBrushSize(28f)
        vm.closeSubToolbar()
        rule.waitForIdle()
        StylusInput.injectStroke(listOf(PointF(600f, 600f), PointF(1000f, 600f), PointF(1400f, 600f)))
        waitForInkAt(1000, 600)
        // Stesso commit del gesto hold-to-shape (pennello e opacità dell'evidenziatore).
        vm.commitHeldShape(
            ShapeKind.LINE, 400f, 0f,
            com.notebelle.core.model.AffineTransform.translation(300f, 450f),
            0xFFE8A33D.toInt(), 28f, BrushType.HIGHLIGHTER, 0.4f,
        )
        rule.waitForIdle()
        SystemClock.sleep(1000)
        val rest = screenshot()
        save(rest, "hl_shape_rest")
        val strokeTone = rest.getPixel(1000, 600)
        val shapeTone = dominantInkTone(rest, 500, 800, 1600, 1000)
        rest.recycle()

        val shapeObj = vm.allObjects().first { it.payload is ObjectPayload.ShapePayload }
        vm.select(shapeObj.id)
        vm.beginTransform()
        vm.previewMove(10f, 0f)
        rule.waitForIdle()
        SystemClock.sleep(600)
        val drag = screenshot()
        save(drag, "hl_shape_drag")
        val dragTone = dominantInkTone(drag, 500, 800, 1600, 1000)
        drag.recycle()
        vm.cancelTransform()
        rule.waitForIdle()

        fun dev(a: Int, b: Int) = maxOf(
            kotlin.math.abs(((a shr 16) and 0xFF) - ((b shr 16) and 0xFF)),
            kotlin.math.abs(((a shr 8) and 0xFF) - ((b shr 8) and 0xFF)),
            kotlin.math.abs((a and 0xFF) - (b and 0xFF)),
        )
        val hex = { c: Int -> "#${Integer.toHexString(c)}" }
        assertTrue(
            "linea hold-to-shape non traslucida: tratto=${hex(strokeTone)} forma=${hex(shapeTone)}",
            dev(strokeTone, shapeTone) <= 8,
        )
        assertTrue(
            "tonalità schiarita durante il drag: riposo=${hex(shapeTone)} drag=${hex(dragTone)}",
            dev(shapeTone, dragTone) <= 8,
        )
    }

    // Tonalità dominante dell'inchiostro in una regione, escludendo il fondo e
    // il blu dell'overlay di selezione (riquadro/maniglie): altrimenti il
    // campionamento durante il drag misura la selezione, non il tratto.
    private fun dominantInkTone(bmp: Bitmap, left: Int, top: Int, right: Int, bottom: Int): Int {
        val bg = bmp.getPixel(1500, 1200)
        val counts = HashMap<Int, Int>()
        for (y in top until bottom step 2) {
            for (x in left until right step 2) {
                val p = bmp.getPixel(x, y)
                if (!differs(p, bg)) continue
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                // blu selezione ~ (27,95,170)
                if (kotlin.math.abs(r - 27) < 40 && kotlin.math.abs(g - 95) < 40 && kotlin.math.abs(b - 170) < 40) continue
                counts[p] = (counts[p] ?: 0) + 1
            }
        }
        return counts.maxByOrNull { it.value }?.key ?: 0
    }

    // Smart guides tratteggiate con snap leggero durante lo spostamento.
    @Test
    fun captureSmartGuidesWhileMoving() {
        vm.setColor(0xFF1A1A1A.toInt())
        vm.setBrushSize(5f)
        vm.addShape(ShapeKind.RECT, 700f, 400f, 950f, 600f)
        vm.addShape(ShapeKind.RECT, 1300f, 700f, 1550f, 900f)
        rule.waitForIdle()
        val moving = vm.allObjects().first { it.transform.tx == 1300f }
        vm.select(moving.id)
        vm.beginTransform()
        vm.previewMove(-100f, -295f)
        rule.waitForIdle()
        capture("smart_guides")
        assertTrue("nessuna smart guide durante il move", vm.uiState.value.guides.isNotEmpty())
        vm.commitTransform()
        rule.waitForIdle()
        val moved = vm.allObjects().first { it.id == moving.id }
        assertEquals(400f, moved.transform.ty, 1f)
    }

    @Test
    fun zoomInWriteZoomOutKeepsContent() {
        vm.setColor(0xFF1A1A1A.toInt())
        vm.setBrushSize(6f)
        rule.waitForIdle()
        for (sx in listOf(400f, 1200f, 2000f, 2400f)) {
            StylusInput.injectStroke(listOf(PointF(sx - 60, 800f), PointF(sx, 800f), PointF(sx + 60, 800f)))
        }
        rule.waitForIdle()
        SystemClock.sleep(800)
        val before = screenshot()
        val bg = before.getPixel(1500, 1200)
        assertTrue("tratto sx2000 assente prima", differs(before.getPixel(2000, 800), bg))
        assertTrue("tratto sx2400 assente prima", differs(before.getPixel(2400, 800), bg))
        before.recycle()
        vm.onGesture(400f, 800f, 0f, 0f, 2f)
        rule.waitForIdle()
        SystemClock.sleep(400)
        StylusInput.injectStroke(listOf(PointF(1100f, 800f), PointF(1280f, 800f), PointF(1460f, 800f)))
        rule.waitForIdle()
        SystemClock.sleep(400)
        vm.onGesture(400f, 800f, 0f, 0f, 0.5f)
        rule.waitForIdle()
        SystemClock.sleep(1200)
        val after = screenshot()
        val bg2 = after.getPixel(1500, 1200)
        val n2000 = differs(after.getPixel(2000, 800), bg2)
        val n2400 = differs(after.getPixel(2400, 800), bg2)
        save(after, "zoom_after")
        after.recycle()
        assertTrue("tratto sx2000 scomparso dopo zoom-out", n2000)
        assertTrue("tratto sx2400 scomparso dopo zoom-out", n2400)
    }

    private fun capture(name: String) {
        rule.waitForIdle()
        SystemClock.sleep(700)
        val bmp = screenshot()
        save(bmp, name)
        bmp.recycle()
    }

    private fun screenshot(): Bitmap =
        InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()

    // Cattura il fondale delle sub-toolbar (Ink + pannello Astucci) in chiaro e scuro
    // per verifica visiva dell'uniformità col contenitore principale.
    @Test
    fun captureSubToolbarBackgrounds() {
        if (vm.uiState.value.focusMode) vm.toggleFocusMode()
        vm.setPenBoxVisible(true)
        vm.setTool(EditorTool.Ink(BrushType.PEN))
        rule.waitForIdle(); SystemClock.sleep(600)
        save(screenshot(), "subbar_ink_light")
        vm.openPenBoxSubToolbar()
        rule.waitForIdle(); SystemClock.sleep(600)
        save(screenshot(), "subbar_penbox_light")
    }

    private fun save(bmp: Bitmap, name: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        FileOutputStream(File(context.filesDir, "vis_$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        // Copia durevole in galleria: a fine run gli APK vengono disinstallati e
        // i file interni dell'app (screenshot inclusi) spariscono. Nome UNICO per
        // run: un nome fisso collide ("Failed to build unique file") quando il file
        // fisico esiste già da run precedenti con owner diverso dopo reinstallazione.
        // Il nome interno in filesDir resta stabile; in galleria si aggiunge il timestamp.
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "vis_${name}_${System.currentTimeMillis()}.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/NoteBelleVis")
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        if (uri != null) {
            context.contentResolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun waitForInkAt(x: Int, y: Int, timeoutMs: Long = 8000) {
        var waited = 0
        while (waited < timeoutMs) {
            rule.waitForIdle()
            val b = screenshot()
            val hit = differs(b.getPixel(x, y), b.getPixel(1500, 1200))
            b.recycle()
            if (hit) return
            SystemClock.sleep(150)
            waited += 150
        }
    }

    private fun differs(p: Int, bg: Int): Boolean {
        val r = (p shr 16) and 0xFF
        val g = (p shr 8) and 0xFF
        val b = p and 0xFF
        return kotlin.math.abs(r - ((bg shr 16) and 0xFF)) > 24 ||
            kotlin.math.abs(g - ((bg shr 8) and 0xFF)) > 24 ||
            kotlin.math.abs(b - (bg and 0xFF)) > 24
    }

    // Limiti [minX, minY, maxX, maxY] dei pixel diversi dal fondo nella regione.
    private fun inkBounds(bmp: Bitmap, left: Int, top: Int, right: Int, bottom: Int, bg: Int): IntArray? {
        var minX = Int.MAX_VALUE
        var minY = Int.MAX_VALUE
        var maxX = -1
        var maxY = -1
        for (y in top until bottom) {
            for (x in left until right) {
                if (differs(bmp.getPixel(x, y), bg)) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        return if (maxX < 0) null else intArrayOf(minX, minY, maxX, maxY)
    }

    private fun bandHeight(bmp: Bitmap, x: Int, top: Int, bottom: Int, bg: Int): Int {
        var count = 0
        for (y in top until bottom) if (differs(bmp.getPixel(x, y), bg)) count++
        return count
    }

    private fun bandCenter(bmp: Bitmap, x: Int, top: Int, bottom: Int, bg: Int): Float {
        var first = -1
        var last = -1
        for (y in top until bottom) {
            if (differs(bmp.getPixel(x, y), bg)) {
                if (first < 0) first = y
                last = y
            }
        }
        return if (first < 0) -1f else (first + last) / 2f
    }

    // Spessore orizzontale della banda su una riga (per tratti ruotati in verticale).
    private fun bandWidth(bmp: Bitmap, y: Int, left: Int, right: Int, bg: Int): Int {
        var count = 0
        for (x in left until right) if (differs(bmp.getPixel(x, y), bg)) count++
        return count
    }
}
