package com.notebelle.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolbarConfigCodecTest {

    @Test
    fun defaultsIncludeAllToolbarActionsVisible() {
        val defaults = ToolbarConfigCodec.defaults()
        assertEquals(ToolbarAction.entries, defaults.map { it.action })
        assertTrue(defaults.all { it.visible })
    }

    @Test
    fun encodeAndDecodePreservesCustomOrderAndVisibility() {
        val moved = ToolbarConfigCodec.move(ToolbarConfigCodec.defaults(), ToolbarAction.ERASER, -2)
        val hidden = ToolbarConfigCodec.setVisible(moved, ToolbarAction.IMAGE, visible = false)
        val encoded = ToolbarConfigCodec.encode(hidden)
        val decoded = ToolbarConfigCodec.decode(encoded)

        assertEquals(hidden, decoded)
        assertEquals(ToolbarAction.ERASER, decoded[1].action)
        assertFalse(decoded.first { it.action == ToolbarAction.IMAGE }.visible)
    }

    @Test
    fun decodeAppendsMissingActionsAndDeduplicates() {
        val partial = """[{"action":"SELECT","visible":true},{"action":"PEN","visible":false},{"action":"SELECT","visible":false}]"""
        val decoded = ToolbarConfigCodec.decode(partial)

        assertEquals(ToolbarAction.entries.size, decoded.size)
        assertEquals(ToolbarAction.SELECT, decoded[0].action)
        assertTrue(decoded[0].visible)
        assertEquals(ToolbarAction.PEN, decoded[1].action)
        assertFalse(decoded[1].visible)
    }

    @Test
    fun setVisibleKeepsAtLeastOneToolVisible() {
        var list = ToolbarConfigCodec.defaults()
        ToolbarAction.entries.forEach { action ->
            list = ToolbarConfigCodec.setVisible(list, action, visible = false)
        }
        assertEquals(1, list.count { it.visible })
        assertEquals(ToolbarAction.entries.last(), list.first { it.visible }.action)
    }
}
