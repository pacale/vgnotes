package com.notebelle.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class SceneObjectTest {

    @Test
    fun textBoundsUseMeasuredSize() {
        val obj = SceneObject("t", ObjectPayload.TextPayload("ciao", 16f, 0xFF000000.toInt(), 120f, 40f))
        assertEquals(Bounds(0f, 0f, 120f, 40f), obj.bounds())
    }

    @Test
    fun imageBoundsUseDisplaySize() {
        val obj = SceneObject("i", ObjectPayload.ImagePayload("asset-1", 300f, 200f))
        assertEquals(Bounds(0f, 0f, 300f, 200f), obj.bounds())
    }

    @Test
    fun lineShapeNormalizesNegativeDeltas() {
        val obj = SceneObject(
            "l",
            ObjectPayload.ShapePayload(ShapeKind.LINE, -50f, -30f, 0xFF000000.toInt(), 2f),
        )
        assertEquals(Bounds(-50f, -30f, 0f, 0f), obj.bounds())
    }

    @Test
    fun tableBoundsMultiplyCells() {
        val obj = SceneObject("tb", ObjectPayload.TablePayload(3, 4, 100f, 40f))
        assertEquals(Bounds(0f, 0f, 400f, 120f), obj.bounds())
    }

    @Test
    fun frameBoundsUseSize() {
        val obj = SceneObject("f", ObjectPayload.FramePayload("Cornice", 500f, 300f, 0xFF888888.toInt()))
        assertEquals(Bounds(0f, 0f, 500f, 300f), obj.bounds())
    }

    @Test
    fun connectorLocalBoundsArePlaceholder() {
        val obj = SceneObject("c", ObjectPayload.ConnectorPayload("a", "b", 0xFF000000.toInt(), 2f))
        assertEquals(Bounds(0f, 0f, 0f, 0f), obj.bounds())
    }

    @Test
    fun transformedBoundsApplyTranslation() {
        val obj = SceneObject(
            "i",
            ObjectPayload.ImagePayload("a", 100f, 50f),
            transform = AffineTransform.translation(20f, 30f),
        )
        assertEquals(Bounds(20f, 30f, 120f, 80f), obj.transformedBounds())
    }

    @Test
    fun transformedBoundsApplyScale() {
        val obj = SceneObject(
            "i",
            ObjectPayload.ImagePayload("a", 100f, 50f),
            transform = AffineTransform.scale(2f, 3f),
        )
        assertEquals(Bounds(0f, 0f, 200f, 150f), obj.transformedBounds())
    }
}