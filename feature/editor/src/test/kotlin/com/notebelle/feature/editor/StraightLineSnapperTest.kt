package com.notebelle.feature.editor

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class StraightLineSnapperTest {

    private fun pointAt(startX: Float, startY: Float, len: Float, angleDeg: Double): Pair<Float, Float> {
        val rad = Math.toRadians(angleDeg)
        return Pair(
            startX + (len * cos(rad)).toFloat(),
            startY + (len * sin(rad)).toFloat(),
        )
    }

    @Test
    fun snapsHorizontallyWhenWithinEnterThreshold() {
        val (ex, ey) = pointAt(100f, 200f, 200f, 3.5)
        val res = StraightLineSnapper.snap(100f, 200f, ex, ey, StraightSnapAxis.NONE)
        assertEquals(StraightSnapAxis.HORIZONTAL, res.axis)
        assertEquals(ex, res.endX, 0.001f)
        assertEquals(200f, res.endY, 0.001f)
    }

    @Test
    fun snapsHorizontallyRightToLeft() {
        val (ex, ey) = pointAt(300f, 200f, 200f, 177.0)
        val res = StraightLineSnapper.snap(300f, 200f, ex, ey, StraightSnapAxis.NONE)
        assertEquals(StraightSnapAxis.HORIZONTAL, res.axis)
        assertEquals(ex, res.endX, 0.001f)
        assertEquals(200f, res.endY, 0.001f)
    }

    @Test
    fun snapsVerticallyWhenWithinEnterThreshold() {
        val (ex, ey) = pointAt(150f, 50f, 250f, 93.0)
        val res = StraightLineSnapper.snap(150f, 50f, ex, ey, StraightSnapAxis.NONE)
        assertEquals(StraightSnapAxis.VERTICAL, res.axis)
        assertEquals(150f, res.endX, 0.001f)
        assertEquals(ey, res.endY, 0.001f)
    }

    @Test
    fun hysteresisHoldsSnapUntilExitThresholdThenReleasesSmoothly() {
        // A 7° (tra ENTER 5° e EXIT 8.5°): se già agganciato resta bloccato orizzontale
        val (hx, hy) = pointAt(100f, 200f, 200f, 7.0)
        val held = StraightLineSnapper.snap(100f, 200f, hx, hy, StraightSnapAxis.HORIZONTAL)
        assertEquals(StraightSnapAxis.HORIZONTAL, held.axis)
        assertEquals(200f, held.endY, 0.001f)

        // Ma da libero (NONE) a 7° NON si aggancia ancora
        val freeAt7 = StraightLineSnapper.snap(100f, 200f, hx, hy, StraightSnapAxis.NONE)
        assertEquals(StraightSnapAxis.NONE, freeAt7.axis)
        assertEquals(hy, freeAt7.endY, 0.001f)

        // Oltre EXIT_DEG (10°): si libera e segue la punta
        val (rx, ry) = pointAt(100f, 200f, 200f, 10.0)
        val released = StraightLineSnapper.snap(100f, 200f, rx, ry, StraightSnapAxis.HORIZONTAL)
        assertEquals(StraightSnapAxis.NONE, released.axis)
        assertEquals(rx, released.endX, 0.001f)
        assertEquals(ry, released.endY, 0.001f)
    }

    @Test
    fun doesNotSnapBelowMinimumDistance() {
        val res = StraightLineSnapper.snap(100f, 200f, 108f, 201f, StraightSnapAxis.NONE, minDistancePx = 18f)
        assertEquals(StraightSnapAxis.NONE, res.axis)
        assertEquals(108f, res.endX, 0.001f)
        assertEquals(201f, res.endY, 0.001f)
    }
}
