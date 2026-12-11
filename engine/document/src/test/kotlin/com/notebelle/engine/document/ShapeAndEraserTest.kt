package com.notebelle.engine.document

import com.notebelle.core.model.BrushSpec
import com.notebelle.core.model.BrushType
import com.notebelle.core.model.InkToolType
import com.notebelle.core.model.Layer
import com.notebelle.core.model.ShapeKind
import com.notebelle.core.model.StrokeData
import com.notebelle.core.model.StrokePoint
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ShapeRecognizerTest {

    private fun stroke(points: List<Pair<Float, Float>>): StrokeData = StrokeData(
        id = "s",
        brush = BrushSpec(BrushType.PEN, 0xFF000000.toInt(), 3f),
        points = points.mapIndexed { i, (x, y) -> StrokePoint(x, y, i * 8L, 0.5f) },
        toolType = InkToolType.STYLUS,
    )

    @Test
    fun recognizesStraightLine() {
        val pts = (0..40).map { Pair(it * 5f, 10f + (it % 2) * 0.5f) }
        val r = ShapeRecognizer.recognize(stroke(pts))
        assertNotNull(r)
        assertEquals(ShapeKind.LINE, r!!.kind)
    }

    @Test
    fun recognizesCircle() {
        val pts = (0..60).map {
            val a = it / 60f * 2 * Math.PI.toFloat()
            Pair(200f + 80f * cos(a), 200f + 80f * sin(a))
        }
        val r = ShapeRecognizer.recognize(stroke(pts))
        assertNotNull(r)
        assertEquals(ShapeKind.ELLIPSE, r!!.kind)
    }

    @Test
    fun recognizesRectangle() {
        val pts = mutableListOf<Pair<Float, Float>>()
        // quattro lati con punti intermedi
        for (i in 0..20) pts.add(Pair(100f + i * 5f, 100f))
        for (i in 0..20) pts.add(Pair(200f, 100f + i * 5f))
        for (i in 0..20) pts.add(Pair(200f - i * 5f, 200f))
        for (i in 0..20) pts.add(Pair(100f, 200f - i * 5f))
        pts.add(Pair(100f, 100f))
        val r = ShapeRecognizer.recognize(stroke(pts))
        assertNotNull(r)
        assertEquals(ShapeKind.RECT, r!!.kind)
        assertEquals(100f, r.width, 8f)
        assertEquals(100f, r.height, 8f)
    }

    @Test
    fun perfectCircleHasEqualSidesAndRealBounds() {
        val pts = (0..60).map {
            val a = it / 60f * 2 * Math.PI.toFloat()
            Pair(200f + 80f * cos(a), 200f + 80f * sin(a))
        }
        val r = ShapeRecognizer.recognize(stroke(pts))
        assertNotNull(r)
        assertEquals(ShapeKind.ELLIPSE, r!!.kind)
        assertEquals(r.width, r.height, 0.01f)
        assertEquals(160f, r.width, 2f)
        assertEquals(120f, r.transform.tx, 2f)
        assertEquals(120f, r.transform.ty, 2f)
    }

    @Test
    fun slightlyOvalStrokeSnapsToPerfectCircle() {
        // ratio 1.15, dentro la banda 0.80-1.25 -> cerchio perfetto (w == h)
        val pts = (0..60).map {
            val a = it / 60f * 2 * Math.PI.toFloat()
            Pair(300f + 92f * cos(a), 200f + 80f * sin(a))
        }
        val r = ShapeRecognizer.recognize(stroke(pts))
        assertNotNull(r)
        assertEquals(ShapeKind.ELLIPSE, r!!.kind)
        assertEquals(r.width, r.height, 0.01f)
        assertEquals(172f, r.width, 2f)
    }

    @Test
    fun elongatedEllipseKeepsExactBoundingBox() {
        // ratio ~1.39, fuori banda -> ellisse con larghezza/altezza esatte
        val pts = (0..72).map {
            val a = it / 72f * 2 * Math.PI.toFloat()
            Pair(300f + 100f * cos(a), 200f + 72f * sin(a))
        }
        val r = ShapeRecognizer.recognize(stroke(pts))
        assertNotNull(r)
        assertEquals(ShapeKind.ELLIPSE, r!!.kind)
        assertEquals(200f, r.width, 2f)
        assertEquals(144f, r.height, 2f)
        assertEquals(200f, r.transform.tx, 2f)
        assertEquals(128f, r.transform.ty, 2f)
    }

    @Test
    fun wideEllipseIsRecognizedAsEllipse() {
        // ratio 2.0: ellisse netta, non deve essere scartata né diventare cerchio
        val pts = (0..96).map {
            val a = it / 96f * 2 * Math.PI.toFloat()
            Pair(300f + 120f * cos(a), 200f + 60f * sin(a))
        }
        val r = ShapeRecognizer.recognize(stroke(pts))
        assertNotNull(r)
        assertEquals(ShapeKind.ELLIPSE, r!!.kind)
        assertEquals(240f, r.width, 2f)
        assertEquals(120f, r.height, 2f)
    }

    @Test
    fun veryWideEllipseIsRecognizedAsEllipse() {
        // ratio 3.0: anche le ellissi molto allungate devono passare il gate
        val pts = (0..96).map {
            val a = it / 96f * 2 * Math.PI.toFloat()
            Pair(350f + 150f * cos(a), 200f + 50f * sin(a))
        }
        val r = ShapeRecognizer.recognize(stroke(pts))
        assertNotNull(r)
        assertEquals(ShapeKind.ELLIPSE, r!!.kind)
        assertEquals(300f, r.width, 2f)
        assertEquals(100f, r.height, 2f)
    }

    @Test
    fun handDrawnEllipseWithJitterIsRecognized() {
        val pts = (0..96).map {
            val a = it / 96f * 2 * Math.PI.toFloat()
            val j = if (it == 0 || it == 96) 0f else sin(it * 2.3f) * 2f
            Pair(300f + 120f * cos(a) + j, 200f + 60f * sin(a) - j)
        }
        val r = ShapeRecognizer.recognize(stroke(pts))
        assertNotNull(r)
        assertEquals(ShapeKind.ELLIPSE, r!!.kind)
        assertEquals(240f, r.width, 6f)
        assertEquals(120f, r.height, 6f)
    }

    @Test
    fun handDrawnSquareStaysRectangle() {
        // Il gate ellisse normalizzato non deve rubare i quadrati a mano.
        val v = listOf(Pair(100f, 100f), Pair(200f, 100f), Pair(200f, 200f), Pair(100f, 200f))
        val pts = mutableListOf<Pair<Float, Float>>()
        for (e in 0..3) {
            val a = v[e]
            val b = v[(e + 1) % 4]
            for (i in 0 until 20) {
                val t = i / 20f
                val jitter = if (i == 0) 0f else sin(i * 1.9f) * 1.2f
                pts.add(
                    Pair(
                        a.first + (b.first - a.first) * t + jitter,
                        a.second + (b.second - a.second) * t - jitter,
                    ),
                )
            }
        }
        pts.add(v[0])
        val r = ShapeRecognizer.recognize(stroke(pts))
        assertNotNull(r)
        assertEquals(ShapeKind.RECT, r!!.kind)
        assertEquals(100f, r.width, 4f)
        assertEquals(100f, r.height, 4f)
    }

    @Test
    fun recognizesHandDrawnTriangle() {
        val v = listOf(Pair(100f, 220f), Pair(220f, 220f), Pair(160f, 100f))
        val pts = mutableListOf<Pair<Float, Float>>()
        for (e in 0..2) {
            val a = v[e]
            val b = v[(e + 1) % 3]
            for (i in 0 until 18) {
                val t = i / 18f
                val jitter = if (i == 0) 0f else sin(i * 1.7f) * 1.2f
                pts.add(
                    Pair(
                        a.first + (b.first - a.first) * t + jitter,
                        a.second + (b.second - a.second) * t - jitter,
                    ),
                )
            }
        }
        pts.add(v[0])
        val r = ShapeRecognizer.recognize(stroke(pts))
        assertNotNull(r)
        assertEquals(ShapeKind.TRIANGLE, r!!.kind)
        assertEquals(120f, r.width, 4f)
        assertEquals(120f, r.height, 4f)
        assertEquals(100f, r.transform.tx, 4f)
        assertEquals(100f, r.transform.ty, 4f)
    }

    @Test
    fun recognizesArrowWithHead() {
        val pts = mutableListOf<Pair<Float, Float>>()
        for (i in 0..30) pts.add(Pair(100f + i * 6f, 200f))
        pts.add(Pair(256f, 176f))
        pts.add(Pair(280f, 200f))
        pts.add(Pair(256f, 224f))
        val r = ShapeRecognizer.recognize(stroke(pts))
        assertNotNull(r)
        assertEquals(ShapeKind.ARROW, r!!.kind)
        // La punta deve cadere sull'apice reale (280,200) -> width=180, height=0,
        // non sulla coda dell'aletta (256,224).
        assertEquals(180f, r.width, 0.5f)
        assertEquals(0f, r.height, 0.5f)
    }

    @Test
    fun rejectsScribble() {
        val pts = (0..50).map { Pair(100f + (it * 37 % 120), 100f + (it * 53 % 110)) }
        assertNull(ShapeRecognizer.recognize(stroke(pts)))
    }

    @Test
    fun rejectsTooShort() {
        assertNull(ShapeRecognizer.recognize(stroke(listOf(Pair(0f, 0f), Pair(5f, 5f)))))
    }
}

class StrokeSplitTest {

    private fun stroke(): StrokeData = StrokeData(
        id = "s",
        brush = BrushSpec(BrushType.PEN, 0xFF000000.toInt(), 2f),
        points = (0..20).map { StrokePoint(it * 5f, 0f, it * 8L, 0.5f) },
        toolType = InkToolType.STYLUS,
    )

    @Test
    fun splitRemovesMiddleAndKeepsTwoFragments() {
        // cancella attorno a x=50 (punti 9,10,11 con radius 6)
        val fragments = StrokeGeometry.split(stroke(), listOf(Pair(50f, 0f)), 6f)
        assertEquals(2, fragments.size)
        assertTrue(fragments.all { it.points.size >= 2 })
        assertTrue(fragments[0].points.last().x < 44f)
        assertTrue(fragments[1].points.first().x > 56f)
    }

    @Test
    fun splitNoEraseReturnsOriginal() {
        val s = stroke()
        val result = StrokeGeometry.split(s, listOf(Pair(500f, 500f)), 6f)
        assertEquals(1, result.size)
        assertEquals(s.id, result[0].id)
    }

    @Test
    fun splitEraseAllReturnsEmpty() {
        val centers = (0..20).map { Pair(it * 5f, 0f) }
        assertTrue(StrokeGeometry.split(stroke(), centers, 10f).isEmpty())
    }

    @Test
    fun splitCutsSparseHighlighterStroke() {
        // Due soli punti distanti: senza densify la gomma passava in mezzo.
        val sparse = StrokeData(
            id = "hl",
            brush = BrushSpec(BrushType.HIGHLIGHTER, 0xFFFFFF00.toInt(), 24f),
            points = listOf(StrokePoint(0f, 0f, 0L, 0.5f), StrokePoint(200f, 0f, 16L, 0.5f)),
            toolType = InkToolType.STYLUS,
        )
        val fragments = StrokeGeometry.split(sparse, listOf(Pair(100f, 0f)), 6f)
        assertEquals(2, fragments.size)
        assertTrue(fragments[0].points.last().x < 94f)
        assertTrue(fragments[1].points.first().x > 106f)
    }

    @Test
    fun splitCutIsExactAtZoomOutRadius() {
        // Zoom-out: raggio mondo grande. Il taglio deve cadere ESATTAMENTE sul
        // bordo della gomma; il vecchio campionamento con passo r/2 quantizzava
        // gli estremi di decine di unità mondo (visibili come imprecisione).
        val s = StrokeData(
            id = "s",
            brush = BrushSpec(BrushType.PEN, 0xFF000000.toInt(), 2f),
            points = listOf(StrokePoint(0f, 0f, 0L, 0.5f), StrokePoint(1000f, 0f, 8000L, 0.5f)),
            toolType = InkToolType.STYLUS,
        )
        val radius = 100f
        val frags = StrokeGeometry.split(s, listOf(Pair(500f, 0f)), radius)
        assertEquals(2, frags.size)
        val r = radius + 1f
        assertEquals(0f, frags[0].points.first().x, 0.001f)
        assertEquals(500f - r, frags[0].points.last().x, 0.01f)
        assertEquals(500f + r, frags[1].points.first().x, 0.01f)
        assertEquals(1000f, frags[1].points.last().x, 0.001f)
    }

    @Test
    fun splitCutIsExactOnDiagonal() {
        val s = StrokeData(
            id = "d",
            brush = BrushSpec(BrushType.PEN, 0xFF000000.toInt(), 2f),
            points = listOf(StrokePoint(0f, 0f, 0L, 0.5f), StrokePoint(100f, 100f, 800L, 0.5f)),
            toolType = InkToolType.STYLUS,
        )
        val frags = StrokeGeometry.split(s, listOf(Pair(50f, 50f)), 10f)
        assertEquals(2, frags.size)
        val r = 11f
        val off = r / kotlin.math.sqrt(2f)
        assertEquals(50f - off, frags[0].points.last().x, 0.01f)
        assertEquals(50f - off, frags[0].points.last().y, 0.01f)
        assertEquals(50f + off, frags[1].points.first().x, 0.01f)
        assertEquals(50f + off, frags[1].points.first().y, 0.01f)
    }

    @Test
    fun splitMergesOverlappingEraseCenters() {
        val s = StrokeData(
            id = "m",
            brush = BrushSpec(BrushType.PEN, 0xFF000000.toInt(), 2f),
            points = listOf(StrokePoint(0f, 0f, 0L, 0.5f), StrokePoint(1000f, 0f, 8000L, 0.5f)),
            toolType = InkToolType.STYLUS,
        )
        // Due centri sovrapposti: un'unica interruzione, non due frammenti spuri.
        val frags = StrokeGeometry.split(s, listOf(Pair(300f, 0f), Pair(340f, 0f)), 30f)
        assertEquals(2, frags.size)
        assertEquals(269f, frags[0].points.last().x, 0.01f)
        assertEquals(371f, frags[1].points.first().x, 0.01f)
    }

    @Test
    fun straightStrokeIsResampledAndKeepsEndpoints() {
        val brush = BrushSpec(BrushType.HIGHLIGHTER, 0xFFE8A33D.toInt(), 20f, 0.4f)
        val data = StrokeGeometry.straightStroke("hl", brush, 10f, 20f, 410f, 20f)
        assertTrue("punti insufficienti per il motore Ink: ${data.points.size}", data.points.size >= 3)
        assertEquals(10f, data.points.first().x, 0.001f)
        assertEquals(410f, data.points.last().x, 0.001f)
        assertEquals(20f, data.points.first().y, 0.001f)
        assertEquals(BrushType.HIGHLIGHTER, data.brush.type)
        assertEquals(0.4f, data.brush.opacity, 0.0001f)
    }
}

class SwapAndLayersOpTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun swapIsSingleUndoableEntry() {
        val store = DocumentStore(tmp.root)
        val session = store.open("doc")
        val a = Fixtures.obj("a")
        session.add(listOf(a))
        val b = Fixtures.obj("b")
        session.swap(listOf(a), listOf(b))
        assertEquals(listOf("b"), session.scene.value.objects.map { it.id })
        session.undo()
        assertEquals(listOf("a"), session.scene.value.objects.map { it.id })
        session.redo()
        assertEquals(listOf("b"), session.scene.value.objects.map { it.id })
        session.close()
    }

    @Test
    fun layersOpUndoableAndReplayed() {
        val store = DocumentStore(tmp.root)
        val first = store.open("doc")
        val l1 = Layer("l1", "Livello 1", 0)
        first.layers(emptyList(), listOf(l1))
        val l2 = Layer("l2", "Livello 2", 1)
        first.layers(listOf(l1), listOf(l1, l2))
        first.close()

        val second = store.open("doc")
        assertEquals(2, second.scene.value.layers.size)
        second.undo()
        assertEquals(1, second.scene.value.layers.size)
        assertEquals("Livello 1", second.scene.value.layers[0].name)
        second.close()
    }

    @Test
    fun swapCodecRoundTrip() {
        val entry = JournalEntry(1L, 10L, JournalOp.Swap(listOf(Fixtures.obj("a")), listOf(Fixtures.obj("b"))))
        assertEquals(entry, JournalCodec.decode(JournalCodec.encode(entry)))
    }

    @Test
    fun layersCodecRoundTrip() {
        val entry = JournalEntry(2L, 20L, JournalOp.Layers(emptyList(), listOf(Layer("l", "Nome", 3, false, true))))
        assertEquals(entry, JournalCodec.decode(JournalCodec.encode(entry)))
    }

    @Test
    fun layersOpWithReassignedObjectsUndoRestoresBothLayerAndObjectLayerId() {
        val store = DocumentStore(tmp.root)
        val session = store.open("doc-layers-atomic")
        val l1 = Layer("l1", "Livello 1", 0)
        val l2 = Layer("l2", "Livello 2", 1)
        session.layers(emptyList(), listOf(l1, l2))
        val objOnL2 = Fixtures.obj("o2").copy(layerId = "l2")
        session.add(listOf(objOnL2))
        val reassigned = objOnL2.copy(layerId = "l1")
        session.layers(listOf(l1, l2), listOf(l1), listOf(objOnL2), listOf(reassigned))
        assertEquals(listOf("l1"), session.scene.value.layers.map { it.id })
        assertEquals("l1", session.scene.value.objects.first().layerId)

        // Un singolo Undo deve ripristinare SIA il livello l2 SIA layerId="l2" sull'oggetto.
        session.undo()
        assertEquals(listOf("l1", "l2"), session.scene.value.layers.map { it.id })
        assertEquals("l2", session.scene.value.objects.first().layerId)

        session.redo()
        assertEquals(listOf("l1"), session.scene.value.layers.map { it.id })
        assertEquals("l1", session.scene.value.objects.first().layerId)
        session.close()
    }
}