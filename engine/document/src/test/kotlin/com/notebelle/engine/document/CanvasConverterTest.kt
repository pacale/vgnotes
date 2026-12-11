package com.notebelle.engine.document

import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.PageSetup
import com.notebelle.core.model.Scene
import com.notebelle.core.model.SceneObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CanvasConverterTest {

    private val setup = PageSetup(width = 800f, height = 1130f, gap = 40f)

    private fun sceneWith(vararg objects: SceneObject): Scene =
        Scene(documentId = "doc", objects = objects.toList())

    @Test
    fun infiniteToPagedAssignsPagesByCenter() {
        val first = Fixtures.obj("a", 0f, 100f)
        val second = Fixtures.obj("b", 0f, 2000f)
        val converted = CanvasConverter.convert(sceneWith(first, second), CanvasType.PAGED, setup)

        assertEquals(CanvasType.PAGED, converted.canvasType)
        assertEquals(setup, converted.pageSetup)
        assertEquals(2, converted.objects.size)
        assertEquals(0f, converted.objects[0].transform.ty, 0f)
        assertEquals(40f, converted.objects[1].transform.ty, 0f)
    }

    @Test
    fun pagedToInfiniteRoundTripPreservesTransforms() {
        val objects = listOf(
            Fixtures.obj("a", 10f, 100f),
            Fixtures.obj("b", 20f, 2000f),
            Fixtures.obj("c", 30f, 3500f),
        )
        val original = sceneWith(*objects.toTypedArray())
        val paged = CanvasConverter.convert(original, CanvasType.PAGED, setup)
        val back = CanvasConverter.convert(paged, CanvasType.INFINITE)

        assertEquals(CanvasType.INFINITE, back.canvasType)
        assertNull(back.pageSetup)
        assertEquals(original.objects, back.objects)
    }

    @Test
    fun strokeCrossingPageBoundaryStaysWhole() {
        val stroke = Fixtures.stroke("cross", 0f, 1100f, pointCount = 40)
        val obj = SceneObject("cross", ObjectPayload.StrokePayload(stroke))
        val converted = CanvasConverter.convert(sceneWith(obj), CanvasType.PAGED, setup)

        assertEquals(1, converted.objects.size)
        val convertedStroke = (converted.objects[0].payload as ObjectPayload.StrokePayload).stroke
        assertEquals(stroke.points, convertedStroke.points)
    }

    @Test
    fun lockedObjectsAreConvertedButKeepLock() {
        val locked = Fixtures.obj("locked", 0f, 2000f).copy(locked = true)
        val converted = CanvasConverter.convert(sceneWith(locked), CanvasType.PAGED, setup)
        assertTrue(converted.objects[0].locked)
        assertEquals(40f, converted.objects[0].transform.ty, 0f)
    }

    @Test
    fun pagedToPagedIsNoOp() {
        val objects = listOf(Fixtures.obj("a"), Fixtures.obj("b", 0f, 2000f))
        val original = sceneWith(*objects.toTypedArray())
        val paged = CanvasConverter.convert(original, CanvasType.PAGED, setup)
        val again = CanvasConverter.convert(paged, CanvasType.PAGED, setup)
        assertEquals(CanvasType.PAGED, again.canvasType)
        assertEquals(paged.objects, again.objects)
    }

    @Test
    fun pagedFirstPageToInfiniteKeepsObjects() {
        // Oggetto in pagina 0 (y=0): la conversione a INFINITE non trasla (gap*0).
        val original = Scene(documentId = "doc", canvasType = CanvasType.PAGED, pageSetup = setup, objects = listOf(Fixtures.obj("a")))
        val converted = CanvasConverter.convert(original, CanvasType.INFINITE)
        assertEquals(CanvasType.INFINITE, converted.canvasType)
        assertEquals(original.objects, converted.objects)
    }

    @Test
    fun emptySceneConverts() {
        val converted = CanvasConverter.convert(Scene(documentId = "empty"), CanvasType.PAGED, setup)
        assertEquals(CanvasType.PAGED, converted.canvasType)
        assertTrue(converted.objects.isEmpty())
    }

    @Test
    fun sameTypeIsNoOp() {
        val original = sceneWith(Fixtures.obj("a"))
        assertEquals(original, CanvasConverter.convert(original, CanvasType.INFINITE))
    }

    @Test
    fun negativeCoordinatesClampToFirstPage() {
        val obj = Fixtures.obj("neg", 0f, -500f)
        val converted = CanvasConverter.convert(sceneWith(obj), CanvasType.PAGED, setup)
        assertEquals(0f, converted.objects[0].transform.ty, 0f)
    }
}
