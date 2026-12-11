package com.notebelle.engine.pdf

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PdfPageTextDiskCacheTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun roundTripAndInvalidatesWhenPdfChanges() {
        val docDir = tmp.newFolder("doc-1")
        val pdfFile = tmp.newFile("sample.pdf")
        pdfFile.writeBytes(byteArrayOf(1, 2, 3, 4))

        assertNull(PdfPageTextDiskCache.load(docDir, "asset-1", pdfFile))

        val pages = mapOf(
            0 to "Introduzione ai thread e processi",
            1 to "Sincronizzazione mutex e semafori",
            12 to "Accenti italiani: àèìòù € — emoji",
        )
        PdfPageTextDiskCache.save(docDir, "asset-1", pdfFile, pages)

        val loaded = PdfPageTextDiskCache.load(docDir, "asset-1", pdfFile)
        assertEquals(pages, loaded)

        // Modifica la lunghezza del file PDF -> la cache deve invalidarsi automaticamente.
        pdfFile.writeBytes(byteArrayOf(1, 2, 3, 4, 5, 6))
        assertNull(PdfPageTextDiskCache.load(docDir, "asset-1", pdfFile))
    }

    @Test
    fun corruptCacheReturnsNullSafely() {
        val docDir = tmp.newFolder("doc-2")
        val pdfFile = tmp.newFile("corrupt.pdf")
        pdfFile.writeBytes(byteArrayOf(9, 9, 9))
        File(docDir, "pdf_text_asset-2.bin").writeBytes(byteArrayOf(0, 1, 2, 3))
        assertNull(PdfPageTextDiskCache.load(docDir, "asset-2", pdfFile))
    }
}
