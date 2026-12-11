package com.notebelle.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BoundsTest {

    @Test
    fun intersectsOverlapping() {
        assertTrue(Bounds(0f, 0f, 10f, 10f).intersects(Bounds(5f, 5f, 15f, 15f)))
    }

    @Test
    fun intersectsTouchingEdge() {
        assertTrue(Bounds(0f, 0f, 10f, 10f).intersects(Bounds(10f, 0f, 20f, 10f)))
    }

    @Test
    fun doesNotIntersectDisjoint() {
        assertFalse(Bounds(0f, 0f, 10f, 10f).intersects(Bounds(11f, 0f, 20f, 10f)))
    }

    @Test
    fun containsPoint() {
        val bounds = Bounds(0f, 0f, 10f, 10f)
        assertTrue(bounds.contains(5f, 5f))
        assertFalse(bounds.contains(11f, 5f))
    }

    @Test
    fun expandGrowsAllSides() {
        assertEquals(Bounds(-2f, -2f, 12f, 12f), Bounds(0f, 0f, 10f, 10f).expand(2f))
    }

    @Test
    fun ofPointsComputesAabbWithMargin() {
        val points = listOf(StrokePoint(1f, 5f, 0), StrokePoint(3f, 2f, 1))
        assertEquals(Bounds(0f, 1f, 4f, 6f), Bounds.ofPoints(points, margin = 1f))
    }
}
