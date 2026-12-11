package com.notebelle.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class AffineTransformTest {

    @Test
    fun identityLeavesPointUnchanged() {
        val t = AffineTransform.IDENTITY
        assertEquals(3f, t.applyX(3f, 7f), 0f)
        assertEquals(7f, t.applyY(3f, 7f), 0f)
    }

    @Test
    fun translationApplies() {
        val t = AffineTransform(tx = 10f, ty = -5f)
        assertEquals(13f, t.applyX(3f, 7f), 0f)
        assertEquals(2f, t.applyY(3f, 7f), 0f)
    }

    @Test
    fun compositionAppliesRightFirst() {
        val scale = AffineTransform(a = 2f, d = 2f)
        val translate = AffineTransform(tx = 10f, ty = 10f)
        val combined = translate * scale
        assertEquals(16f, combined.applyX(3f, 0f), 1e-4f)
        assertEquals(10f, combined.applyY(3f, 0f), 1e-4f)
    }

    @Test
    fun inverseRoundTripsPoint() {
        val t = AffineTransform.rotation(0.7f) * AffineTransform.scale(2f, 3f)
        val moved = AffineTransform.translation(15f, -8f) * t
        val inverse = moved.inverse()!!
        val x = 12f
        val y = -4f
        assertEquals(x, inverse.applyX(moved.applyX(x, y), moved.applyY(x, y)), 1e-3f)
        assertEquals(y, inverse.applyY(moved.applyX(x, y), moved.applyY(x, y)), 1e-3f)
    }

    @Test
    fun degenerateTransformHasNoInverse() {
        assertEquals(null, AffineTransform(a = 0f, b = 0f, c = 0f, d = 0f).inverse())
        assertEquals(null, AffineTransform(a = 2f, b = 4f, c = 1f, d = 2f).inverse())
    }

    @Test
    fun rotationQuadrant() {
        val r = AffineTransform.rotation((Math.PI / 2).toFloat())
        assertEquals(0f, r.applyX(1f, 0f), 1e-4f)
        assertEquals(1f, r.applyY(1f, 0f), 1e-4f)
    }

    @Test
    fun applyToBoundsEnvelopesRotatedCorners() {
        val r = AffineTransform.rotation((Math.PI / 4).toFloat())
        val b = r.applyToBounds(Bounds(0f, 0f, 2f, 2f))
        val expected = (2f * Math.sqrt(2.0) / 2).toFloat()
        assertEquals(-expected, b.minX, 1e-3f)
        assertEquals(0f, b.minY, 1e-3f)
        assertEquals(expected, b.maxX, 1e-3f)
        assertEquals(2f * expected, b.maxY, 1e-3f)
    }
}
