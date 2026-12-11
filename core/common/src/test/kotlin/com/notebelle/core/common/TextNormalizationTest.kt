package com.notebelle.core.common

import org.junit.Assert.assertEquals
import org.junit.Test

class TextNormalizationTest {

    @Test
    fun lowercasesAndTrims() {
        assertEquals("ciao", normalizeForSearch("  CIAO  "))
    }

    @Test
    fun stripsDiacritics() {
        assertEquals("perche", normalizeForSearch("perché"))
    }

    @Test
    fun blankInputBecomesEmpty() {
        assertEquals("", normalizeForSearch("   "))
    }
}
