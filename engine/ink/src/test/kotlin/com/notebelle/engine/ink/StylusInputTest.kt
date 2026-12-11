package com.notebelle.engine.ink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StylusInputTest {

    @Test
    fun gammaLinearAtOne() {
        assertEquals(0.3f, StylusInput.applyGamma(0.3f, 1.0f), 1e-4f)
        assertEquals(0f, StylusInput.applyGamma(0f, 1.0f), 1e-4f)
        assertEquals(1f, StylusInput.applyGamma(1f, 1.0f), 1e-4f)
    }

    @Test
    fun gammaLowBoostsLightPressure() {
        // gamma < 1 → pressioni leggere più alte (più sensibile).
        assertTrue(StylusInput.applyGamma(0.2f, 0.5f) > 0.2f)
    }

    @Test
    fun gammaHighTapersLightPressure() {
        // gamma > 1 → pressioni leggere più basse (più graduale).
        assertTrue(StylusInput.applyGamma(0.2f, 2.0f) < 0.2f)
    }

    @Test
    fun gammaClampedRangeAndEndpoints() {
        // gamma fuori range viene clampato; endpoint 0/1 invariati.
        assertEquals(StylusInput.applyGamma(0.2f, 0.5f), StylusInput.applyGamma(0.2f, 0.1f), 1e-4f)
        assertEquals(StylusInput.applyGamma(0.2f, 2.0f), StylusInput.applyGamma(0.2f, 9f), 1e-4f)
        assertEquals(0f, StylusInput.applyGamma(0f, 2.0f), 1e-4f)
        assertEquals(1f, StylusInput.applyGamma(1f, 0.5f), 1e-4f)
    }

    @Test
    fun pressureClampedToUnit() {
        assertEquals(1f, StylusInput.applyGamma(1.5f, 1.0f), 1e-4f)
        assertEquals(0f, StylusInput.applyGamma(-0.2f, 1.0f), 1e-4f)
    }

    @Test
    fun stylusCapabilitiesMergeIsMonotonic() {
        val initial = StylusCapabilities()
        assertFalse(initial.allDetected)

        val afterDown = initial.merge(pressure = true, tilt = true, buttons = false)
        assertTrue(afterDown.hasPressure)
        assertTrue(afterDown.hasTilt)
        assertFalse(afterDown.hasButtons)
        assertFalse(afterDown.allDetected)

        // Hover / rilascio pulsante riportano pressure=false, buttons=false: non devono mai resettare.
        val afterHover = afterDown.merge(pressure = false, tilt = false, buttons = false)
        assertEquals(afterDown, afterHover)

        val afterButton = afterHover.merge(pressure = false, tilt = false, buttons = true)
        assertTrue(afterButton.allDetected)
        assertEquals(afterButton, afterButton.merge(pressure = false, tilt = false, buttons = false))
    }

    @Test
    fun hoverCursorRadiusForEraserIsScreenConstantAcrossZoom() {
        val rZoom1 = StylusInput.hoverCursorRadiusPx(
            isEraserActive = true,
            isInkActive = false,
            eraserSizeDp = 24f,
            brushSizeWorld = 4f,
            zoom = 1f,
            density = 2f,
        )
        val rZoom3 = StylusInput.hoverCursorRadiusPx(
            isEraserActive = true,
            isInkActive = false,
            eraserSizeDp = 24f,
            brushSizeWorld = 4f,
            zoom = 3f,
            density = 2f,
        )
        assertEquals(24f, rZoom1!!, 1e-4f)
        assertEquals(rZoom1, rZoom3!!, 1e-4f)
    }

    @Test
    fun hoverCursorRadiusForEraserTailOverridesInkAndNonInkTools() {
        val rWhileInk = StylusInput.hoverCursorRadiusPx(
            isEraserActive = true,
            isInkActive = true,
            eraserSizeDp = 30f,
            brushSizeWorld = 4f,
            zoom = 2f,
            density = 2f,
        )
        val rWhileSelect = StylusInput.hoverCursorRadiusPx(
            isEraserActive = true,
            isInkActive = false,
            eraserSizeDp = 30f,
            brushSizeWorld = 4f,
            zoom = 2f,
            density = 2f,
        )
        assertEquals(30f, rWhileInk!!, 1e-4f)
        assertEquals(30f, rWhileSelect!!, 1e-4f)
    }

    @Test
    fun hoverCursorRadiusForInkScalesWithZoomAndDensity() {
        val r1 = StylusInput.hoverCursorRadiusPx(
            isEraserActive = false,
            isInkActive = true,
            eraserSizeDp = 24f,
            brushSizeWorld = 4f,
            zoom = 1f,
            density = 2f,
        )
        val r3 = StylusInput.hoverCursorRadiusPx(
            isEraserActive = false,
            isInkActive = true,
            eraserSizeDp = 24f,
            brushSizeWorld = 4f,
            zoom = 3f,
            density = 2f,
        )
        assertEquals(4f, r1!!, 1e-4f)
        assertEquals(12f, r3!!, 1e-4f)
    }

    @Test
    fun hoverCursorRadiusIsNullForNonInkNonEraserTools() {
        assertNull(
            StylusInput.hoverCursorRadiusPx(
                isEraserActive = false,
                isInkActive = false,
                eraserSizeDp = 24f,
                brushSizeWorld = 4f,
                zoom = 1f,
                density = 2f,
            ),
        )
    }

    @Test
    fun velocityToPressureBoundsAndMonotonicity() {
        assertNull(StylusInput.velocityToPressure(10f, 0L))
        assertNull(StylusInput.velocityToPressure(10f, -5L))

        val slow = StylusInput.velocityToPressure(1f, 100L)!! // 10 px/s
        val medium = StylusInput.velocityToPressure(100f, 100L)!! // 1000 px/s
        val fast = StylusInput.velocityToPressure(500f, 100L)!! // 5000 px/s

        assertEquals(1f, slow, 1e-4f)
        assertTrue(medium < slow && medium > fast)
        assertEquals(0.15f, fast, 1e-4f)
    }
}
