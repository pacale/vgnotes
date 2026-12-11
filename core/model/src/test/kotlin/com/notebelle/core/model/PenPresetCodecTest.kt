package com.notebelle.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PenPresetCodecTest {

    @Test
    fun roundTripPreservesPresets() {
        val presets = listOf(
            PenPreset("a", "Penna", BrushType.PEN, 0xFF112233.toInt(), 5f, 1f),
            PenPreset("b", "Evidenziatore", BrushType.HIGHLIGHTER, 0xFFE8A33D.toInt(), 20f, 0.4f),
        )
        val decoded = PenPresetCodec.decode(PenPresetCodec.encode(presets))
        assertEquals(presets, decoded)
    }

    @Test
    fun decodeEmptyOrInvalidReturnsEmpty() {
        assertTrue(PenPresetCodec.decode("").isEmpty())
        assertTrue(PenPresetCodec.decode("   ").isEmpty())
        assertTrue(PenPresetCodec.decode("non-json").isEmpty())
    }

    @Test
    fun straightLineRoundTripAndLegacyDefault() {
        val presets = listOf(
            PenPreset("s", "Evid. dritto", BrushType.HIGHLIGHTER, 0xFFE8A33D.toInt(), 20f, 0.4f, straightLine = true),
            PenPreset("f", "Evid. libero", BrushType.HIGHLIGHTER, 0xFFE8A33D.toInt(), 20f, 0.4f, straightLine = false),
        )
        val decoded = PenPresetCodec.decode(PenPresetCodec.encode(presets))
        assertEquals(presets, decoded)
        assertTrue(decoded[0].straightLine)
        assertTrue(!decoded[1].straightLine)
        // JSON legacy senza il campo straightLine → default false (retrocompatibile).
        val legacy = """[{"id":"x","name":"Vecchio","brushType":"PEN","colorArgb":-1,"size":4.0,"opacity":1.0}]"""
        val old = PenPresetCodec.decode(legacy)
        assertEquals(1, old.size)
        assertTrue(!old[0].straightLine)
    }

    @Test
    fun defaultsAreSensible() {
        val defaults = PenPresetCodec.defaults()
        assertTrue("default tra 4 e 8 preset", defaults.size in 4..8)
        assertTrue(defaults.any { it.brushType == BrushType.PEN })
        assertTrue(defaults.any { it.brushType == BrushType.PENCIL })
        assertTrue(defaults.any { it.brushType == BrushType.HIGHLIGHTER })
        assertTrue(defaults.all { it.size > 0f && it.opacity in 0.05f..1f })
    }
}