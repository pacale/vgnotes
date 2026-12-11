package com.notebelle.app

import android.graphics.Bitmap
import android.graphics.PointF
import android.os.SystemClock
import android.view.MotionEvent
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
import com.notebelle.core.model.PaperColor
import com.notebelle.core.model.SceneObject
import com.notebelle.core.model.ShapeKind
import com.notebelle.core.model.StrokeData
import com.notebelle.core.model.StrokePoint
import com.notebelle.core.model.Template
import com.notebelle.engine.document.DocumentStore
import com.notebelle.engine.ink.InkStrokeCache
import com.notebelle.feature.editor.EditorRoute
import com.notebelle.feature.editor.EditorTool
import com.notebelle.feature.editor.EditorViewModel
import com.notebelle.feature.editor.EraserMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RenderingStabilityTest {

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
        val store = DocumentStore(context.filesDir.resolve("render-stab-${System.nanoTime()}"))
        vm = EditorViewModel(
            store, orgRepo, VersionRepository(db.versionDao(), context),
            LinkRepository(db.linkDao()), com.notebelle.core.data.AppPreferences(context), context,
        )
        docId = runBlocking {
            val nb = orgRepo.createNotebook("Render")
            val sec = orgRepo.createSection(nb.id, "Stability")
            orgRepo.createDocument(sec.id, "Check", CanvasType.INFINITE).id
        }
        rule.setContent {
            NoteBelleTheme(darkTheme = true) {
                EditorRoute(documentId = docId, onBack = {}, viewModel = vm)
            }
        }
        rule.waitUntil(8_000) { vm.uiState.value.sessionReady }
        if (vm.uiState.value.shapeRecognitionEnabled) vm.toggleShapeRecognition()
        vm.applyBackground(Template.BLANK)
        vm.setPaperColor(PaperColor.DARK)
        if (!vm.uiState.value.focusMode) vm.toggleFocusMode()
        vm.setPenBoxVisible(false)
        vm.closeSubToolbar()
        rule.waitForIdle()
    }

    private fun density(): Float = rule.activity.resources.displayMetrics.density

    private fun shot(): Bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()

    private fun dev(a: Int, b: Int) = maxOf(
        kotlin.math.abs(((a shr 16) and 0xFF) - ((b shr 16) and 0xFF)),
        kotlin.math.abs(((a shr 8) and 0xFF) - ((b shr 8) and 0xFF)),
        kotlin.math.abs((a and 0xFF) - (b and 0xFF)),
    )

    private fun differs(a: Int, b: Int, threshold: Int = 18) = dev(a, b) > threshold

    private fun avg(bmp: Bitmap, cx: Int, cy: Int, r: Int): Int {
        var rs = 0L
        var gs = 0L
        var bs = 0L
        var n = 0
        for (y in (cy - r)..(cy + r)) {
            for (x in (cx - r)..(cx + r)) {
                val p = bmp.getPixel(x, y)
                rs += (p shr 16) and 0xFF
                gs += (p shr 8) and 0xFF
                bs += p and 0xFF
                n++
            }
        }
        return ((rs / n).toInt() shl 16) or ((gs / n).toInt() shl 8) or (bs / n).toInt()
    }

    private fun hasInkAround(bmp: Bitmap, cx: Int, cy: Int, rx: Int, ry: Int, bg: Int, threshold: Int = 20): Boolean {
        for (y in (cy - ry)..(cy + ry)) {
            for (x in (cx - rx)..(cx + rx)) {
                if (x in 0 until bmp.width && y in 0 until bmp.height && differs(bmp.getPixel(x, y), bg, threshold)) {
                    return true
                }
            }
        }
        return false
    }

    @Test
    fun inkStrokeCacheLruPreservesInstancesAcrossWindowChanges() {
        val cache = InkStrokeCache()
        val s1 = SceneObject(
            id = "s1",
            payload = ObjectPayload.StrokePayload(
                StrokeData(
                    id = "s1",
                    brush = BrushSpec(BrushType.PEN, 0xFFFFFFFF.toInt(), 4f, 1f),
                    points = listOf(StrokePoint(0f, 0f, 0L, 0.5f), StrokePoint(50f, 10f, 10L, 0.5f)),
                    toolType = InkToolType.STYLUS,
                ),
            ),
            z = 1,
        )
        val s2 = SceneObject(
            id = "s2",
            payload = ObjectPayload.StrokePayload(
                StrokeData(
                    id = "s2",
                    brush = BrushSpec(BrushType.PENCIL, 0xFF1B5FAA.toInt(), 8f, 1f),
                    points = listOf(StrokePoint(200f, 0f, 0L, 0.5f), StrokePoint(260f, 10f, 10L, 0.5f)),
                    toolType = InkToolType.STYLUS,
                ),
            ),
            z = 2,
        )
        val primed = cache.prime(s1)
        assertNotNull(primed)
        val initial = cache.sync(listOf(s1, s2))
        assertEquals(2, initial.size)
        assertSame(primed, initial[0])

        // Simula uscita temporanea di s2 dalla finestra visibile e successivo rientro:
        // l'istanza in LRU deve restare identica (`===`).
        cache.sync(listOf(s1))
        val restored = cache.sync(listOf(s1, s2))
        assertEquals(2, restored.size)
        assertSame(initial[0], restored[0])
        assertSame(initial[1], restored[1])

        // Solo pruneDeleted elimina davvero s2.
        cache.pruneDeleted(setOf(s1.id))
        val afterPrune = cache.sync(listOf(s1, s2))
        assertSame(initial[0], afterPrune[0])
        assertNotSame(initial[1], afterPrune[1])
    }

    @Test
    fun infiniteCanvasZoomOutHasNoPopInOnFirstFrame() {
        vm.setTool(EditorTool.Ink(BrushType.PEN))
        vm.setColor(0xFFFFFFFF.toInt())
        vm.setBrushSize(8f)
        vm.closeSubToolbar()
        rule.waitForIdle()

        for (sx in listOf(400f, 1200f, 2000f, 2400f)) {
            StylusInput.injectStroke(listOf(PointF(sx - 60f, 800f), PointF(sx, 800f), PointF(sx + 60f, 800f)))
        }
        SystemClock.sleep(900)
        rule.waitForIdle()

        val before = shot()
        val bg = before.getPixel(1500, 1200)
        assertTrue("tratto sx=2000 assente prima dello zoom", hasInkAround(before, 2000, 800, 15, 25, bg))
        assertTrue("tratto sx=2400 assente prima dello zoom", hasInkAround(before, 2400, 800, 15, 25, bg))
        before.recycle()

        // Zoom-in 2x attorno a (400, 800) spingendo 2000 e 2400 ben fuori viewport.
        vm.onGesture(400f, 800f, 0f, 0f, 2f)
        SystemClock.sleep(900)
        rule.waitForIdle()

        // Zoom-out istantaneo 0.5x con clock bloccato: il PRIMISSIMO frame deve già
        // mostrare 1200, 2000 e 2400 grazie a visibleStrokesFor (zero pop-in).
        rule.mainClock.autoAdvance = false
        try {
            rule.runOnUiThread {
                vm.onGesture(400f, 800f, 0f, 0f, 0.5f)
            }
            rule.mainClock.advanceTimeBy(48)
            rule.waitForIdle()
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            // Lascia tempo a RenderThread/SurfaceFlinger di fare swap del 1° frame
            // mentre il clock Compose resta congelato su quel frame.
            SystemClock.sleep(80)
            val firstFrame = shot()
            val bgFirst = firstFrame.getPixel(1500, 1200)
            val vis1200 = hasInkAround(firstFrame, 1200, 800, 20, 30, bgFirst)
            val vis2000 = hasInkAround(firstFrame, 2000, 800, 20, 30, bgFirst)
            val vis2400 = hasInkAround(firstFrame, 2400, 800, 20, 30, bgFirst)
            firstFrame.recycle()
            assertTrue("frame zoom-out non ancora presentato (sx=1200 assente)", vis1200)
            assertTrue("pop-in al 1° frame su sx=2000 in zoom-out", vis2000)
            assertTrue("pop-in al 1° frame su sx=2400 in zoom-out", vis2400)
        } finally {
            rule.mainClock.autoAdvance = true
        }
    }

    @Test
    fun bluePencilMultiPassReleaseAndZoomStableOnDarkPaper() {
        vm.setTool(EditorTool.Ink(BrushType.PENCIL))
        vm.setColor(0xFF1B5FAA.toInt())
        vm.setBrushSize(12f)
        vm.setBrushOpacity(1f)
        vm.closeSubToolbar()
        rule.waitForIdle()

        StylusInput.injectStroke(listOf(PointF(700f, 600f), PointF(1000f, 600f), PointF(1300f, 600f)))
        SystemClock.sleep(1200)
        rule.waitForIdle()
        val b1 = shot()
        val firstPassTone = avg(b1, 1000, 600, 8)
        b1.recycle()

        val releaseFrames = ArrayList<Int>()
        StylusInput.injectStroke(listOf(PointF(700f, 600f), PointF(1000f, 600f), PointF(1300f, 600f)))
        repeat(8) {
            rule.waitForIdle()
            val frame = shot()
            releaseFrames.add(avg(frame, 1000, 600, 8))
            frame.recycle()
        }
        SystemClock.sleep(1200)
        rule.waitForIdle()
        val settled = shot()
        val restTone = avg(settled, 1000, 600, 8)
        settled.recycle()

        assertTrue(
            "accumulo matita blu non persistente: pass1=${Integer.toHexString(firstPassTone)} rest=${Integer.toHexString(restTone)}",
            dev(firstPassTone, restTone) >= 3,
        )
        val releaseDelta = releaseFrames.maxOf { dev(it, restTone) }
        assertTrue("sbalzo matita blu al rilascio: maxDev=$releaseDelta", releaseDelta <= 10)

        // Zoom-in e zoom-out centrati su (1000, 600) con confronto gesture vs assestato.
        rule.mainClock.autoAdvance = false
        try {
            vm.onGesture(1000f, 600f, 0f, 0f, 1.6f)
            rule.mainClock.advanceTimeBy(64)
            rule.waitForIdle()
            val duringIn = shot().let { bmp -> avg(bmp, 1000, 600, 8).also { bmp.recycle() } }
            rule.mainClock.autoAdvance = true
            SystemClock.sleep(900)
            rule.waitForIdle()
            val settledIn = shot().let { bmp -> avg(bmp, 1000, 600, 8).also { bmp.recycle() } }
            assertTrue("stacco matita blu in zoom-in: dev=${dev(duringIn, settledIn)}", dev(duringIn, settledIn) <= 12)

            rule.mainClock.autoAdvance = false
            vm.onGesture(1000f, 600f, 0f, 0f, 0.40625f) // 1.6 * 0.40625 = 0.65x
            rule.mainClock.advanceTimeBy(64)
            rule.waitForIdle()
            val duringOut = shot().let { bmp -> avg(bmp, 1000, 600, 8).also { bmp.recycle() } }
            rule.mainClock.autoAdvance = true
            SystemClock.sleep(900)
            rule.waitForIdle()
            val settledOut = shot().let { bmp -> avg(bmp, 1000, 600, 8).also { bmp.recycle() } }
            assertTrue("stacco matita blu in zoom-out: dev=${dev(duringOut, settledOut)}", dev(duringOut, settledOut) <= 12)
        } finally {
            rule.mainClock.autoAdvance = true
        }
    }

    @Test
    fun nonHighlighterShapeRespectsOpacityAndShortArrowHasNoOvershoot() {
        val d = density()
        vm.setTool(EditorTool.Ink(BrushType.PEN))
        vm.setColor(0xFFFFFFFF.toInt())
        vm.setBrushSize(8f)
        vm.setBrushOpacity(0.4f)
        vm.closeSubToolbar()
        rule.waitForIdle()

        vm.addShape(ShapeKind.RECT, 300f, 250f, 500f, 400f)
        rule.waitUntil(8_000) { vm.allObjects().size == 1 }
        SystemClock.sleep(800)
        rule.waitForIdle()

        val rectBmp = shot()
        val paper = rectBmp.getPixel(1500, 1200)
        val borderPixel = rectBmp.getPixel((400f * d).toInt(), (250f * d).toInt())
        rectBmp.recycle()
        val borderMaxChannel = maxOf(
            (borderPixel shr 16) and 0xFF,
            (borderPixel shr 8) and 0xFF,
            borderPixel and 0xFF,
        )
        assertTrue(
            "forma Penna op=0.4 deve restare visibile su carta scura: border=${Integer.toHexString(borderPixel)} paper=${Integer.toHexString(paper)}",
            differs(borderPixel, paper, 20),
        )
        assertTrue(
            "forma Penna op=0.4 non deve essere opaca 100%: maxChannel=$borderMaxChannel",
            borderMaxChannel < 180,
        )

        // Freccia cortissima (14 world px) con spessore 6: nessuna sbordatura dietro la coda (300, 500).
        vm.setBrushOpacity(1f)
        vm.setBrushSize(6f)
        vm.addShape(ShapeKind.ARROW, 300f, 500f, 314f, 500f)
        rule.waitUntil(8_000) { vm.allObjects().size == 2 }
        SystemClock.sleep(800)
        rule.waitForIdle()

        val arrowBmp = shot()
        val paper2 = arrowBmp.getPixel(1500, 1200)
        val overshootPixel = arrowBmp.getPixel((300f * d - 20f).toInt(), (500f * d).toInt())
        arrowBmp.recycle()
        assertTrue(
            "freccia corta non deve sbordare dietro la coda: overshoot=${Integer.toHexString(overshootPixel)} paper=${Integer.toHexString(paper2)}",
            dev(overshootPixel, paper2) <= 6,
        )
    }

    @Test
    fun eraserToolAcceptsPointerTypeEraser() {
        vm.setTool(EditorTool.Ink(BrushType.PEN))
        vm.setColor(0xFFFFFFFF.toInt())
        vm.setBrushSize(8f)
        vm.closeSubToolbar()
        rule.waitForIdle()

        StylusInput.injectStroke(listOf(PointF(600f, 800f), PointF(1000f, 800f), PointF(1400f, 800f)))
        rule.waitUntil(8_000) { vm.allObjects().size == 1 }

        vm.setTool(EditorTool.Eraser)
        vm.setEraserMode(EraserMode.STROKE)
        vm.setEraserSize(40f)
        vm.closeSubToolbar()
        rule.waitForIdle()

        val panX0 = vm.uiState.value.panX
        val panY0 = vm.uiState.value.panY
        StylusInput.injectStroke(
            listOf(PointF(950f, 740f), PointF(1000f, 800f), PointF(1050f, 860f)),
            toolType = MotionEvent.TOOL_TYPE_ERASER,
        )
        rule.waitUntil(8_000) { vm.allObjects().isEmpty() }
        assertEquals(panX0, vm.uiState.value.panX, 0.5f)
        assertEquals(panY0, vm.uiState.value.panY, 0.5f)
    }
}
