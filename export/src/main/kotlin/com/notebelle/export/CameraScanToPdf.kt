package com.notebelle.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import com.notebelle.core.model.l10nText
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import java.io.ByteArrayOutputStream
import kotlin.math.min

/**
 * Scanner documento fotocamera → PDF A4 (100% offline, zero dipendenze Play Services).
 * Migliora contrasto/punto di bianco per rendere leggibili fogli cartacei fotografati
 * e produce un PDF A4 pronto per l'importazione nell'editor (annotabile + indicizzabile OCR).
 */
object CameraScanToPdf {

    private const val MAX_SCAN_DIM = 2200

    fun enhanceScanBitmap(source: Bitmap): Bitmap {
        val scale = min(1f, MAX_SCAN_DIM.toFloat() / maxOf(source.width, source.height).coerceAtLeast(1))
        val targetW = (source.width * scale).toInt().coerceAtLeast(1)
        val targetH = (source.height * scale).toInt().coerceAtLeast(1)
        val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val contrast = 1.24f
        val brightness = 10f
        val translate = (-0.5f * contrast + 0.5f) * 255f + brightness
        val matrix = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, translate,
                0f, contrast, 0f, 0f, translate,
                0f, 0f, contrast, 0f, translate,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(matrix)
        }
        canvas.drawBitmap(source, null, android.graphics.RectF(0f, 0f, targetW.toFloat(), targetH.toFloat()), paint)
        return out
    }

    fun bitmapsToPdfBytes(
        context: Context,
        bitmaps: List<Bitmap>,
        enhance: Boolean = true,
    ): ByteArray {
        require(bitmaps.isNotEmpty()) { l10nText(it = "Nessuna immagine da convertire in PDF", en = "No images to convert to PDF") }
        runCatching { PDFBoxResourceLoader.init(context.applicationContext) }
        val doc = PDDocument()
        try {
            for (raw in bitmaps) {
                val processed = if (enhance) enhanceScanBitmap(raw) else raw
                try {
                    val landscape = processed.width > processed.height
                    val pageRect = if (landscape) {
                        PDRectangle(PDRectangle.A4.height, PDRectangle.A4.width)
                    } else {
                        PDRectangle.A4
                    }
                    val page = PDPage(pageRect)
                    doc.addPage(page)
                    val img = JPEGFactory.createFromImage(doc, processed, 0.88f)
                    val margin = 16f
                    val availW = pageRect.width - margin * 2f
                    val availH = pageRect.height - margin * 2f
                    val ratio = min(availW / processed.width.toFloat(), availH / processed.height.toFloat())
                    val drawW = processed.width * ratio
                    val drawH = processed.height * ratio
                    val dx = (pageRect.width - drawW) / 2f
                    val dy = (pageRect.height - drawH) / 2f
                    PDPageContentStream(doc, page).use { cs ->
                        cs.drawImage(img, dx, dy, drawW, drawH)
                    }
                } finally {
                    if (enhance && processed !== raw && !processed.isRecycled) {
                        processed.recycle()
                    }
                }
            }
            val baos = ByteArrayOutputStream()
            doc.save(baos)
            return baos.toByteArray()
        } finally {
            runCatching { doc.close() }
        }
    }
}
