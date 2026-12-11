package com.notebelle.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class CanvasTypeTest {

    @Test
    fun canvasTypesAreTwoWithStableNames() {
        assertEquals(
            listOf("INFINITE", "PAGED"),
            CanvasType.entries.map { it.name },
        )
    }

    @Test
    fun valueOfRoundTrip() {
        CanvasType.entries.forEach { type ->
            assertEquals(type, CanvasType.valueOf(type.name))
        }
    }

    @Test
    fun fromNameMigratesLegacyTypes() {
        assertEquals(CanvasType.INFINITE, CanvasType.fromName("BOARD"))
        assertEquals(CanvasType.INFINITE, CanvasType.fromName("MIXED"))
        assertEquals(CanvasType.INFINITE, CanvasType.fromName("INFINITE"))
        assertEquals(CanvasType.INFINITE, CanvasType.fromName("sconosciuto"))
        assertEquals(CanvasType.PAGED, CanvasType.fromName("PAGED"))
        // Legacy GRID_PAGES → PAGED (il layout Griglia è impostato nel codec).
        assertEquals(CanvasType.PAGED, CanvasType.fromName("GRID_PAGES"))
    }
}