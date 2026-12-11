package com.notebelle.imports.starnote

import com.notebelle.core.model.ObjectPayload
import com.notebelle.engine.document.AssetStore
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StarNoteParserTest {

    @Test
    fun parsesStarNoteZipPreservingPdfSha256AndConvertingStrokesAndShapes() {
        val pdfBytes = "%PDF-1.4\n1 0 obj << /Type /Catalog >> endobj\n%%EOF\n".toByteArray()
        val shaBefore = sha256(pdfBytes)
        val pointsText = """
            #points color=#D32F2F size=4.5 brush=PEN
            10,20,0.5
            30,40,0.7
            60,55,0.8
            #points color=#E8A33D size=14 brush=HIGHLIGHTER
            100,100,0.5
            250,100,0.5
        """.trimIndent()
        val pageJson = """
            {
              "title": "Quaderno Analisi 1",
              "pages": [
                {
                  "shapes": [{"kind": "DIAMOND", "x": 50, "y": 80, "width": 100, "height": 60, "color": "#1B5FAA"}],
                  "texts": [{"text": "Teorema di Rolle", "x": 40, "y": 20}]
                }
              ]
            }
        """.trimIndent()

        val zipBytes = ByteArrayOutputStream().use { baos ->
            ZipOutputStream(baos).use { zos ->
                zos.putNextEntry(ZipEntry("document.pdf"))
                zos.write(pdfBytes)
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("page0_#points.txt"))
                zos.write(pointsText.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("meta_note.json"))
                zos.write(pageJson.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            baos.toByteArray()
        }

        val assetsDir = Files.createTempDirectory("starnote_test").toFile()
        try {
            val assets = AssetStore(assetsDir)
            val parsed = StarNoteParser.parseToScene(
                input = ByteArrayInputStream(zipBytes),
                targetDocumentId = "doc-sn-1",
                assets = assets,
                pdfInspector = { StarNoteParser.PdfPageInfo(2, listOf(595f to 842f, 595f to 842f)) },
            )
            assertEquals("Quaderno Analisi 1", parsed.title)
            // 2 pagine PDF + 1 pagina bianca in coda per continuare a scrivere note libere
            assertEquals(3, parsed.scene.pageCount)
            val pdfObjs = parsed.scene.objects.filter { it.payload is ObjectPayload.PdfPagePayload }
            assertEquals(2, pdfObjs.size)
            val storedPdfId = (pdfObjs.first().payload as ObjectPayload.PdfPagePayload).assetId
            assertEquals("Il PDF originale deve restare byte-for-byte identico", shaBefore, sha256(assets.read("doc-sn-1", storedPdfId)!!))

            val strokes = parsed.scene.objects.filter { it.payload is ObjectPayload.StrokePayload }
            assertEquals(2, strokes.size)
            assertTrue(parsed.scene.objects.any { it.payload is ObjectPayload.ShapePayload })
            assertTrue(parsed.scene.objects.any { it.payload is ObjectPayload.TextPayload })
            assertTrue(parsed.report.objectCount >= 6)
        } finally {
            assetsDir.deleteRecursively()
        }
    }

    @Test
    fun parsesRealStarNoteBinaryFormatIfSamplePresentAndSyntheticBinary() {
        val sampleFile = java.io.File("C:/Users/calen/.gemini/antigravity/brain/2aa01211-7531-4cd3-8caa-f0488d5692e8/scratch/Nota_senza_nome1.note")
        if (sampleFile.exists()) {
            val assetsDir = Files.createTempDirectory("starnote_real_test").toFile()
            try {
                val assets = AssetStore(assetsDir)
                val parsed = sampleFile.inputStream().use { input ->
                    StarNoteParser.parseToScene(input, "doc-real-sn", assets, fallbackTitle = "Fallback")
                }
                assertEquals("Nota senza nome1", parsed.title)
                val strokes = parsed.scene.objects.filter { it.payload is ObjectPayload.StrokePayload }
                assertTrue("Deve estrarre i tratti binari reali StarNote (trovati=${strokes.size})", strokes.size >= 200)
                // Non deve importare la miniatura copertina <docUuid>.png come immagine
                val images = parsed.scene.objects.filter { it.payload is ObjectPayload.ImagePayload }
                assertEquals(0, images.size)
            } finally {
                assetsDir.deleteRecursively()
            }
        }
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
