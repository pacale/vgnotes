package com.notebelle.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PenBoxCodecTest {

    @Test
    fun roundTripPreservesBoxesAndPresets() {
        val boxes = listOf(
            PenBox("b1", "Studio", PenPresetCodec.defaults()),
            PenBox("b2", "Vuoto", emptyList()),
        )
        val decoded = PenBoxCodec.decode(PenBoxCodec.encode(boxes))
        assertEquals(boxes, decoded)
    }

    @Test
    fun decodeToleratesInvalidInput() {
        assertTrue(PenBoxCodec.decode("").isEmpty())
        assertTrue(PenBoxCodec.decode("   ").isEmpty())
        assertTrue(PenBoxCodec.decode("non-json").isEmpty())
    }

    @Test
    fun migrationKeepsLegacyPresetsInFirstBox() {
        val legacy = listOf(PenPreset("p1", "Mia penna", BrushType.PEN, 0xFF112233.toInt(), 6f, 0.8f))
        val boxes = PenBoxCodec.resolve("", PenPresetCodec.encode(legacy))
        assertEquals(1, boxes.size)
        assertEquals(PenBoxCodec.DEFAULT_BOX_NAME, boxes[0].name)
        assertEquals(legacy, boxes[0].presets)
    }

    @Test
    fun migrationFallsBackToDefaultsWhenLegacyEmpty() {
        val boxes = PenBoxCodec.resolve("", "")
        assertEquals(1, boxes.size)
        assertEquals(PenPresetCodec.defaults(), boxes[0].presets)
    }

    @Test
    fun resolvePrefersPersistedBoxesOverLegacy() {
        val persisted = listOf(PenBox("b9", "Persistito", emptyList()))
        val boxes = PenBoxCodec.resolve(PenBoxCodec.encode(persisted), "ignored-legacy")
        assertEquals(persisted, boxes)
    }

    @Test
    fun activePresetsFallsBackToFirstBox() {
        val boxes = listOf(PenBox("b1", "A", PenPresetCodec.defaults()), PenBox("b2", "B", emptyList()))
        assertEquals(PenPresetCodec.defaults(), PenBoxCodec.activePresets(boxes, "b1"))
        assertEquals(PenPresetCodec.defaults(), PenBoxCodec.activePresets(boxes, "missing"))
        assertTrue(PenBoxCodec.activePresets(emptyList(), "x").isEmpty())
    }

    @Test
    fun nameClampedToLimit() {
        assertEquals(16, PenBoxCodec.clampName("x".repeat(40)).length)
        assertEquals("Nome", PenBoxCodec.clampName("  Nome  "))
    }

    @Test
    fun limitsAreEightBoxesSixteenPresets() {
        assertEquals(8, PenBoxCodec.MAX_BOXES)
        assertEquals(16, PenBoxCodec.MAX_PRESETS)
    }
}
