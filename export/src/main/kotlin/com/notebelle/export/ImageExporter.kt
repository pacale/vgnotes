package com.notebelle.export

import android.graphics.Bitmap
import android.graphics.Canvas
import com.notebelle.core.model.Scene
import com.notebelle.engine.document.AssetStore
import com.notebelle.engine.pdf.PdfManager
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import kotlin.math.min

/**
 * Esportazione immagine PNG ad alta qualità (singola pagina o stitch verticale
 * multi-pagina entro limiti di memoria sicuri).
 */
object ImageExporter {

    private const val MAX_STITCHED_HEIGHT_PX = 6000
    private const val PAGE_GAP_PX = 24

    fun exportPng(
        scene: Scene,
        assets: AssetStore,
        pdfManager: PdfManager,
        output: OutputStream,
        dpi: Int = 150,
        includeBackground: Boolean = true,
        selectedPageIndices: Set<Int>? = null,
    ): ExportResult {
        val pages = ScenePageRasterizer.computeExportPages(scene, selectedPageIndices)
        val rendered = ArrayList<Bitmap>(pages.size)
        var totalHeight = 0
        var maxWidth = 1
        try {
            for ((index, spec) in pages.withIndex()) {
                val bmp = ScenePageRasterizer.rasterizePage(
                    scene = scene,
                    page = spec,
                    assets = assets,
                    pdfManager = pdfManager,
                    dpi = dpi,
                    includeBackground = includeBackground,
                )
                if (index > 0 && totalHeight + PAGE_GAP_PX + bmp.height > MAX_STITCHED_HEIGHT_PX) {
                    bmp.recycle()
                    break
                }
                rendered.add(bmp)
                maxWidth = maxOf(maxWidth, bmp.width)
                totalHeight += bmp.height + if (index > 0) PAGE_GAP_PX else 0
            }

            val finalBitmap = if (rendered.size == 1) {
                rendered[0]
            } else {
                Bitmap.createBitmap(maxWidth, totalHeight.coerceAtLeast(1), Bitmap.Config.ARGB_8888).also { combined ->
                    val canvas = Canvas(combined)
                    canvas.drawColor(0xFFE5E7EB.toInt())
                    var y = 0f
                    for (bmp in rendered) {
                        val x = (maxWidth - bmp.width) / 2f
                        canvas.drawBitmap(bmp, x, y, null)
                        y += bmp.height + PAGE_GAP_PX
                    }
                }
            }

            try {
                val baos = ByteArrayOutputStream()
                finalBitmap.compress(Bitmap.CompressFormat.PNG, 100, baos)
                val bytes = baos.toByteArray()
                output.write(bytes)
                output.flush()
                return ExportResult(
                    bytesWritten = bytes.size.toLong(),
                    pageCount = min(rendered.size, pages.size),
                    mimeType = "image/png",
                )
            } finally {
                if (rendered.size > 1 && !finalBitmap.isRecycled) finalBitmap.recycle()
            }
        } finally {
            rendered.forEach { if (!it.isRecycled) it.recycle() }
        }
    }
}
