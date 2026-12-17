package com.notebelle.feature.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiWebViewMediaHelperTest {

    @Test
    fun resolvesImageOnlyAcceptTypes() {
        val filter = AiWebFileChooserHelper.resolveMimeTypes(
            acceptTypes = arrayOf("image/*"),
            extensionToMime = { null },
        )
        assertEquals("image/*", filter.primaryType)
        assertTrue(filter.extraMimeTypes.isEmpty())
        assertTrue(filter.acceptsImages)
    }

    @Test
    fun resolvesCommaSeparatedExtensionsAndMimeTypes() {
        val filter = AiWebFileChooserHelper.resolveMimeTypes(
            acceptTypes = arrayOf(".png,.jpg,application/pdf,.docx"),
            extensionToMime = { null },
        )
        assertEquals("*/*", filter.primaryType)
        assertEquals(
            listOf(
                "image/png",
                "image/jpeg",
                "application/pdf",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            ),
            filter.extraMimeTypes,
        )
        assertTrue(filter.acceptsImages)
    }

    @Test
    fun fallsBackToWildcardWhenUnknownCodeExtensionPresent() {
        val filter = AiWebFileChooserHelper.resolveMimeTypes(
            acceptTypes = arrayOf(".pdf,.py,.kt"),
            extensionToMime = { null },
        )
        assertEquals("*/*", filter.primaryType)
        assertTrue(filter.extraMimeTypes.isEmpty())
        assertTrue(filter.acceptsImages)
    }

    @Test
    fun pdfOnlyFilterDoesNotOfferCamera() {
        val filter = AiWebFileChooserHelper.resolveMimeTypes(
            acceptTypes = arrayOf("application/pdf"),
            extensionToMime = { null },
        )
        assertEquals("application/pdf", filter.primaryType)
        assertTrue(filter.extraMimeTypes.isEmpty())
        assertFalse(filter.acceptsImages)
    }

    @Test
    fun emptyOrWildcardAcceptTypesAllowAll() {
        val filter = AiWebFileChooserHelper.resolveMimeTypes(
            acceptTypes = arrayOf(""),
            extensionToMime = { null },
        )
        assertEquals("*/*", filter.primaryType)
        assertTrue(filter.extraMimeTypes.isEmpty())
        assertTrue(filter.acceptsImages)
    }
}
