package com.notebelle.feature.library

import com.notebelle.core.model.AffineTransform
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.SceneObject
import com.notebelle.core.model.ShapeKind
import com.notebelle.engine.document.AssetStore
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VgLibAndExcalidrawTest {

    @Test
    fun stemPackSeededAndVgLibRoundTripPreservesObjectsAndRemapsIds() {
        val dir = Files.createTempDirectory("vglib_test").toFile()
        val assetsRoot = Files.createTempDirectory("vglib_assets").toFile()
        try {
            val store = LibraryStore(dir)
            val initial = store.listItems()
            assertTrue("Il pacchetto STEM deve avere almeno 6 elementi", initial.size >= 6)
            assertTrue(initial.any { it.category == "STEM" && it.name.contains("cartesiani") })

            val docAssets = AssetStore(assetsRoot)
            val savedImgAsset = docAssets.save("doc1", byteArrayOf(1, 2, 3, 4), "png")
            val custom = store.saveSelection(
                name = "Schema Custom",
                category = "Fisica",
                objects = listOf(
                    SceneObject(
                        id = "orig-1",
                        payload = ObjectPayload.ShapePayload(ShapeKind.DIAMOND, 80f, 60f, 0xFF1B5FAA.toInt(), 3f, dashed = true),
                        transform = AffineTransform.translation(100f, 100f),
                    ),
                    SceneObject(
                        id = "orig-img",
                        payload = ObjectPayload.ImagePayload(savedImgAsset, 100f, 80f),
                        transform = AffineTransform.translation(200f, 100f),
                    ),
                ),
                sourceDocumentId = "doc1",
                sourceAssets = docAssets,
            )

            // Export .vglib -> import in uno store pulito
            val baos = ByteArrayOutputStream()
            val exportedCount = store.exportVgLib(listOf(custom), baos)
            assertEquals(1, exportedCount)

            val dir2 = Files.createTempDirectory("vglib_test2").toFile()
            val store2 = LibraryStore(dir2)
            val imported = store2.importVgLib(ByteArrayInputStream(baos.toByteArray()))
            assertEquals(1, imported.size)
            assertEquals("Schema Custom", imported[0].name)
            assertEquals("Fisica", imported[0].category)

            // Istanziazione su canvas rimappa UUID e copia asset nel documento target
            val placed = store2.instantiateForCanvas(
                item = imported[0],
                centerX = 500f,
                centerY = 400f,
                baseZ = 10,
                layerId = null,
                targetDocumentId = "doc2",
                targetAssets = docAssets,
            )
            assertEquals(2, placed.size)
            assertNotEquals("orig-1", placed[0].id)
            val placedImg = placed[1].payload as ObjectPayload.ImagePayload
            assertTrue(docAssets.file("doc2", placedImg.assetId).exists())
            dir2.deleteRecursively()
        } finally {
            dir.deleteRecursively()
            assetsRoot.deleteRecursively()
        }
    }

    @Test
    fun excalidrawV2JsonParsesDiamondLineFreedrawAndText() {
        val sample = """
            {
              "type": "excalidrawlib",
              "version": 2,
              "libraryItems": [
                {
                  "id": "item-1",
                  "status": "published",
                  "name": "Blocco Logico",
                  "elements": [
                    {
                      "type": "diamond",
                      "x": 10, "y": 20, "width": 100, "height": 80,
                      "strokeColor": "#1e1e1e", "backgroundColor": "#a5d8ff",
                      "strokeWidth": 2, "strokeStyle": "dashed", "opacity": 100
                    },
                    {
                      "type": "arrow",
                      "x": 110, "y": 60, "width": 80, "height": 0,
                      "strokeColor": "#e03131", "strokeWidth": 2,
                      "points": [[0, 0], [80, 0]]
                    },
                    {
                      "type": "freedraw",
                      "x": 0, "y": 0, "width": 30, "height": 10,
                      "strokeColor": "#2f9e44", "strokeWidth": 3,
                      "points": [[0, 0], [15, 5], [30, 10]]
                    },
                    {
                      "type": "text",
                      "x": 30, "y": 45, "width": 60, "height": 20,
                      "text": "Test", "fontSize": 16, "strokeColor": "#1e1e1e"
                    }
                  ]
                }
              ]
            }
        """.trimIndent()
        val parsed = ExcalidrawLibParser.parse(sample)
        assertEquals(1, parsed.size)
        assertEquals("Blocco Logico", parsed[0].name)
        assertEquals(4, parsed[0].objects.size)
        val dia = parsed[0].objects[0].payload as ObjectPayload.ShapePayload
        assertEquals(ShapeKind.DIAMOND, dia.kind)
        assertTrue(dia.dashed)
        assertTrue(dia.fillColorArgb != null)
        val arr = parsed[0].objects[1].payload as ObjectPayload.ShapePayload
        assertEquals(ShapeKind.ARROW, arr.kind)
        assertTrue(parsed[0].objects[2].payload is ObjectPayload.StrokePayload)
        assertTrue(parsed[0].objects[3].payload is ObjectPayload.TextPayload)
    }
}
