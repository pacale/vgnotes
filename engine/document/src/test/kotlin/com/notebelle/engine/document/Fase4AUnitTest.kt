package com.notebelle.engine.document

import com.notebelle.core.model.AffineTransform
import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.Scene
import com.notebelle.core.model.SceneObject
import com.notebelle.core.model.ShapeKind
import com.notebelle.core.model.StrokePoint
import com.notebelle.core.model.Template
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Fase4AUnitTest {

    @Test
    fun scribbleDetectorDetectsBackAndForthAndIgnoresNormalLine() {
        val scribble = mutableListOf<StrokePoint>()
        var t = 0L
        // 5 passate avanti e indietro in un rettangolo 80x30
        val xs = listOf(0f, 80f, 5f, 78f, 4f, 82f)
        for (i in 0 until xs.size - 1) {
            val x0 = xs[i]
            val x1 = xs[i + 1]
            val y0 = i * 5f
            val y1 = (i + 1) * 5f
            for (step in 0..4) {
                val u = step / 4f
                scribble += StrokePoint(x0 + (x1 - x0) * u, y0 + (y1 - y0) * u, t)
                t += 8L
            }
        }
        assertTrue("Scarabocchio avanti-indietro deve essere rilevato", ScribbleEraseDetector.isScribble(scribble))

        val normalLine = (0..15).map { i -> StrokePoint(i * 10f, i * 2f, i * 8L) }
        assertFalse("Linea normale non deve attivare scribble-to-erase", ScribbleEraseDetector.isScribble(normalLine))

        // Parola in corsivo ("mmmmmm" / "minimo"): tante anse su e giù procedendo verso destra
        val cursive = mutableListOf<StrokePoint>()
        var ct = 0L
        for (step in 0..120) {
            val u = step / 120f
            val x = u * 160f + 4f * kotlin.math.sin(step * 0.9f)
            val y = 50f + 16f * kotlin.math.sin(step * 0.9f)
            cursive += StrokePoint(x, y, ct)
            ct += 8L
        }
        assertFalse("Scrittura in corsivo non deve MAI attivare scribble-to-erase", ScribbleEraseDetector.isScribble(cursive))
    }

    @Test
    fun extendedShapesRoundTripAndHitTest() {
        val diamond = SceneObject(
            id = "d1",
            payload = ObjectPayload.ShapePayload(
                kind = ShapeKind.DIAMOND,
                width = 100f,
                height = 100f,
                strokeColorArgb = 0xFF1B5FAA.toInt(),
                strokeWidth = 3f,
                fillColorArgb = 0x481B5FAA,
                dashed = true,
            ),
            transform = AffineTransform.IDENTITY,
        )
        val poly = SceneObject(
            id = "p1",
            payload = ObjectPayload.ShapePayload(
                kind = ShapeKind.POLYLINE,
                width = 120f,
                height = 80f,
                strokeColorArgb = 0xFFD32F2F.toInt(),
                strokeWidth = 2f,
                dashed = false,
                points = listOf(0f to 0f, 60f to 20f, 120f to 80f),
            ),
            transform = AffineTransform.translation(10f, 10f),
        )
        val scene = Scene(
            documentId = "doc-4a",
            canvasType = CanvasType.PAGED,
            objects = listOf(diamond, poly),
            template = Template.ISOMETRIC,
        )
        val decoded = SceneCodec.decode(SceneCodec.encode(scene))
        assertEquals(Template.ISOMETRIC, decoded.template)
        val dOut = decoded.objects[0].payload as ObjectPayload.ShapePayload
        assertEquals(ShapeKind.DIAMOND, dOut.kind)
        assertTrue(dOut.dashed)
        assertEquals(0x481B5FAA, dOut.fillColorArgb)
        val pOut = decoded.objects[1].payload as ObjectPayload.ShapePayload
        assertEquals(ShapeKind.POLYLINE, pOut.kind)
        assertEquals(3, pOut.points.size)

        val byId = mapOf(diamond.id to diamond, poly.id to poly)
        assertTrue(ObjectGeometry.hitTest(diamond, 50f, 50f, 4f, byId))
        assertFalse(ObjectGeometry.hitTest(diamond, 5f, 5f, 2f, byId))
    }

    @Test
    fun newBackgroundsAndPlannersGenerateExpectedContent() {
        assertNotNull(TemplateGenerator.backgroundFor(Template.ISOMETRIC))
        assertNotNull(TemplateGenerator.backgroundFor(Template.STAFF))
        assertTrue(TemplateGenerator.objectsFor(Template.PLANNER_DAILY).size >= 3)
        assertTrue(TemplateGenerator.objectsFor(Template.PLANNER_WEEKLY).size >= 2)
        assertTrue(TemplateGenerator.objectsFor(Template.PLANNER_MONTHLY).size >= 2)
    }
}
