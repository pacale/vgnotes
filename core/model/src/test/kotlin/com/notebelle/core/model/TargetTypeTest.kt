package com.notebelle.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class TargetTypeTest {

    @Test
    fun targetTypesArePolymorphicWithStableNames() {
        assertEquals(
            listOf("NOTEBOOK", "SECTION", "DOCUMENT", "OBJECT"),
            TargetType.entries.map { it.name },
        )
    }
}
