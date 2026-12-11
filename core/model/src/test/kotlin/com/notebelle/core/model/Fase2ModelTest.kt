package com.notebelle.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Fase2ModelTest {

    @Test
    fun toolMemoryRoundTripPreservesAllToolsAndPatterns() {
        val original = ToolMemoryState(
            brushes = mapOf(
                BrushType.PEN to ToolBrushMemory(colorArgb = 0xFFD32F2F.toInt(), size = 6.5f, opacity = 0.9f, pattern = StrokePattern.FOUNTAIN),
                BrushType.PENCIL to ToolBrushMemory(colorArgb = 0xFF222222.toInt(), size = 3.2f, opacity = 0.75f, pattern = StrokePattern.DASHED),
                BrushType.HIGHLIGHTER to ToolBrushMemory(colorArgb = 0xFF00ACC1.toInt(), size = 18f, opacity = 0.35f, pattern = StrokePattern.SOLID),
            ),
            eraserSize = 36f,
        )
        val encoded = ToolMemoryCodec.encode(original)
        val decoded = ToolMemoryCodec.decode(encoded)
        assertEquals(original, decoded)
    }

    @Test
    fun toolMemoryHandlesBlankOrCorruptData() {
        assertEquals(ToolMemoryState(), ToolMemoryCodec.decode(""))
        assertEquals(ToolMemoryState(), ToolMemoryCodec.decode("corrupt-entry=abc"))
    }

    @Test
    fun arcMenuCodecDeduplicatesAndEnforcesBounds() {
        val custom = listOf(
            ArcMenuAction.PEN,
            ArcMenuAction.BOOKMARKS,
            ArcMenuAction.ERASER,
            ArcMenuAction.PEN, // duplicate
            ArcMenuAction.UNDO,
        )
        val decoded = ArcMenuConfigCodec.decode(ArcMenuConfigCodec.encode(custom))
        assertEquals(
            listOf(ArcMenuAction.PEN, ArcMenuAction.BOOKMARKS, ArcMenuAction.ERASER, ArcMenuAction.UNDO),
            decoded,
        )

        // Too few falls back to defaults
        val tooFew = ArcMenuConfigCodec.decode("PEN,ERASER")
        assertEquals(ArcMenuConfigCodec.defaults(), tooFew)

        // Too many caps at MAX_ITEMS (8)
        val all = ArcMenuAction.entries.joinToString(",") { it.name }
        assertEquals(ArcMenuConfigCodec.MAX_ITEMS, ArcMenuConfigCodec.decode(all).size)
    }

    @Test
    fun stylusButtonActionSupportsArcMenu() {
        assertEquals(StylusButtonAction.ARC_MENU, StylusButtonAction.fromStored("ARC_MENU"))
        assertTrue(Bookmark.PALETTE.isNotEmpty())
    }
}
