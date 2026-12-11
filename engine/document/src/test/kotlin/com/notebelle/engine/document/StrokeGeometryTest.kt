package com.notebelle.engine.document

import com.notebelle.core.model.BrushSpec
import com.notebelle.core.model.BrushType
import com.notebelle.core.model.StrokeData
import com.notebelle.core.model.StrokePoint
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StrokeGeometryTest {

    private val horizontal = StrokeData(
        id = "h",
        brush = BrushSpec(BrushType.PEN, 0xFF000000.toInt(), 2f),
        points = listOf(StrokePoint(0f, 0f, 0), StrokePoint(10f, 0f, 10)),
    )

    @Test
    fun hitsNearSegment() {
        assertTrue(StrokeGeometry.hitTest(horizontal, 5f, 1f, radius = 0.5f))
    }

    @Test
    fun missesFarFromSegment() {
        assertFalse(StrokeGeometry.hitTest(horizontal, 5f, 3f, radius = 0.5f))
    }

    @Test
    fun hitsBeyondEndpointWithinRadius() {
        assertTrue(StrokeGeometry.hitTest(horizontal, 11f, 0f, radius = 0.5f))
        assertFalse(StrokeGeometry.hitTest(horizontal, 12f, 0f, radius = 0.5f))
    }

    @Test
    fun singlePointStrokeHitsByDistance() {
        val dot = horizontal.copy(points = listOf(StrokePoint(5f, 5f, 0)))
        assertTrue(StrokeGeometry.hitTest(dot, 5.5f, 5f, radius = 0.5f))
        assertFalse(StrokeGeometry.hitTest(dot, 8f, 5f, radius = 0.5f))
    }

    @Test
    fun broadPhaseIncludesStrokeThickness() {
        // Il raggio effettivo è radius + spessore/2: con un evidenziatore spesso
        // il colpo fuori dalla bounding box geometrica deve comunque passare.
        val thick = horizontal.copy(brush = BrushSpec(BrushType.HIGHLIGHTER, 0xFFFFFF00.toInt(), 24f))
        assertTrue(StrokeGeometry.hitTest(thick, 5f, 10f, radius = 0.5f))
        assertFalse(StrokeGeometry.hitTest(thick, 5f, 13f, radius = 0.5f))
    }

    @Test
    fun hitsWithZoomOutWorldRadius() {
        // Zoom-out: il raggio schermo viene convertito in mondo (8 / 0.25 = 32).
        assertTrue(StrokeGeometry.hitTest(horizontal, 5f, 20f, radius = 32f))
        assertFalse(StrokeGeometry.hitTest(horizontal, 5f, 40f, radius = 32f))
    }
}
