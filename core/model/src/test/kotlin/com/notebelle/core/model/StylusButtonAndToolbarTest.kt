package com.notebelle.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StylusButtonAndToolbarTest {

    @Test
    fun stylusButtonActionParsesLegacyAndNewValues() {
        assertEquals(StylusButtonAction.ERASER_HOLD, StylusButtonAction.fromStored("ERASER"))
        assertEquals(StylusButtonAction.ERASER_HOLD, StylusButtonAction.fromStored("ERASER_HOLD"))
        assertEquals(StylusButtonAction.TOGGLE_ERASER, StylusButtonAction.fromStored("TOGGLE_ERASER"))
        assertEquals(StylusButtonAction.LASSO, StylusButtonAction.fromStored("LASSO"))
        assertEquals(StylusButtonAction.UNDO, StylusButtonAction.fromStored("UNDO"))
        assertEquals(StylusButtonAction.REDO, StylusButtonAction.fromStored("REDO"))
        assertEquals(StylusButtonAction.NEXT_TOOL, StylusButtonAction.fromStored("NEXT_TOOL"))
        assertEquals(StylusButtonAction.NONE, StylusButtonAction.fromStored("NONE"))
        assertEquals(StylusButtonAction.NONE, StylusButtonAction.fromStored(null))
        assertEquals(StylusButtonAction.NONE, StylusButtonAction.fromStored("UNKNOWN"))
    }

    @Test
    fun toolbarDefaultsIncludeImportPdfVisibleAndNormalized() {
        val defaults = ToolbarConfigCodec.defaults()
        val importItem = defaults.firstOrNull { it.action == ToolbarAction.IMPORT_PDF }
        assertTrue("IMPORT_PDF mancante nei default toolbar", importItem != null && importItem.visible)

        // Configurazione legacy salvata prima di IMPORT_PDF: normalize deve aggiungerlo visibile.
        val legacyJson = ToolbarConfigCodec.encode(
            defaults.filter { it.action != ToolbarAction.IMPORT_PDF },
        )
        val decoded = ToolbarConfigCodec.decode(legacyJson)
        assertTrue(decoded.any { it.action == ToolbarAction.IMPORT_PDF && it.visible })
    }
}
