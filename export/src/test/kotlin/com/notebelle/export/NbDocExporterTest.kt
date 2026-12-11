package com.notebelle.export

import com.notebelle.core.model.AffineTransform
import com.notebelle.core.model.BrushSpec
import com.notebelle.core.model.BrushType
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.Scene
import com.notebelle.core.model.SceneObject
import com.notebelle.core.model.StrokeData
import com.notebelle.core.model.StrokePattern
import com.notebelle.core.model.StrokePoint
import com.notebelle.engine.document.AssetStore
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NbDocExporterTest {

    @Test
    fun nbDocArchiveRoundTripsSceneStrokesAndAssets() {
        val root = Files.createTempDirectory("nbdoc-test").toFile()
        try {
            val assets = AssetStore(root)
            val originalBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2, 3, 4)
            val imgAssetId = assets.save("doc-src", originalBytes, "png")

            val scene = Scene(
                documentId = "doc-src",
                objects = listOf(
                    SceneObject(
                        id = "stroke-fountain",
                        payload = ObjectPayload.StrokePayload(
                            StrokeData(
                                id = "stroke-fountain",
                                brush = BrushSpec(
                                    type = BrushType.PEN,
                                    colorArgb = 0xFF1B5FAA.toInt(),
                                    size = 5f,
                                    opacity = 1f,
                                    pattern = StrokePattern.FOUNTAIN,
                                ),
                                points = listOf(StrokePoint(0f, 0f, 0L, 0.5f), StrokePoint(80f, 40f, 30L, 0.9f)),
                            ),
                        ),
                        transform = AffineTransform.IDENTITY,
                        z = 1,
                    ),
                    SceneObject(
                        id = "text-1",
                        payload = ObjectPayload.TextPayload("Appunti Fisica", 20f, 0xFF000000.toInt(), 200f, 32f),
                        transform = AffineTransform.translation(10f, 60f),
                        z = 2,
                    ),
                    SceneObject(
                        id = "img-1",
                        payload = ObjectPayload.ImagePayload(imgAssetId, 120f, 80f),
                        transform = AffineTransform.translation(10f, 120f),
                        z = 3,
                    ),
                ),
            )

            val baos = ByteArrayOutputStream()
            val exportRes = NbDocExporter.exportNbDoc(scene, "Fisica I", assets, baos)
            assertTrue(exportRes.bytesWritten > 0)

            val imported = NbDocExporter.importNbDoc(
                input = ByteArrayInputStream(baos.toByteArray()),
                targetDocumentId = "doc-dst",
                assets = assets,
            )
            assertEquals("Fisica I", imported.title)
            assertEquals(3, imported.scene.objects.size)
            assertEquals(1, imported.importedAssetIds.size)

            val importedStroke = imported.scene.objects[0].payload as ObjectPayload.StrokePayload
            assertEquals(StrokePattern.FOUNTAIN, importedStroke.stroke.brush.pattern)

            val importedImg = imported.scene.objects[2].payload as ObjectPayload.ImagePayload
            val restoredBytes = assets.read("doc-dst", importedImg.assetId)
            assertArrayEquals(originalBytes, restoredBytes)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun infiniteCanvasExportsAsSingleContinuousPageFittedToContent() {
        val scene = Scene(
            documentId = "doc-inf",
            canvasType = com.notebelle.core.model.CanvasType.INFINITE,
            objects = listOf(
                SceneObject(
                    id = "s1",
                    payload = ObjectPayload.StrokePayload(
                        StrokeData(
                            id = "s1",
                            brush = BrushSpec(BrushType.PEN, 0xFF000000.toInt(), 4f, 1f),
                            points = listOf(StrokePoint(100f, 100f, 0L, 0.5f), StrokePoint(1100f, 300f, 20L, 0.5f)),
                        ),
                    ),
                    transform = AffineTransform.IDENTITY,
                    z = 1,
                ),
            ),
        )
        val pages = ScenePageRasterizer.computeExportPages(scene)
        assertEquals(1, pages.size)
        val b = pages[0].bounds
        val w = b.maxX - b.minX
        val h = b.maxY - b.minY
        // Deve seguire l'aspetto orizzontale del contenuto (~1080x280), NON forzare A4 verticale 595x842!
        assertTrue("Expected landscape single page, got ${w}x${h}", w > 1000f && h < 500f)
    }
}
