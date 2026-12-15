package com.notebelle.imports.pptx

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.AbsoluteSizeSpan
import android.text.style.AlignmentSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipFile
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

data class PptxConversionResult(
    val pdfFile: File,
    val slideCount: Int,
    val pageTexts: Map<Int, String>,
)

/**
 * Converte una presentazione PowerPoint (.pptx) in un PDF vettoriale 100% offline
 * usando il backend nativo Android `android.graphics.pdf.PdfDocument`:
 * - Mantiene proporzioni reali della slide (16:9, 4:3, ecc.), sfondi, riquadri, testo formattato
 *   vettoriale (ricercabile e selezionabile!), immagini ritagliate/scalate e tabelle.
 * - Zero cloud, zero dipendenze pesanti, gestione bitmap anti-OOM.
 */
object PptxToPdfConverter {

    private const val MAX_IMAGE_DECODE_DIM = 2048

    suspend fun convertToPdf(
        pptxFile: File,
        outputPdfFile: File,
        onProgress: (currentSlide: Int, totalSlides: Int) -> Unit = { _, _ -> },
    ): PptxConversionResult = withContext(Dispatchers.IO) {
        val presentation = PptxParser.parse(pptxFile)
        if (presentation.slides.isEmpty()) {
            throw IllegalStateException(
                if (java.util.Locale.getDefault().language.equals("it", ignoreCase = true)) {
                    "La presentazione PPTX non contiene slide leggibili."
                } else {
                    "This PPTX presentation contains no readable slides."
                },
            )
        }

        val pageW = presentation.widthPt.roundToInt().coerceIn(320, 2400)
        val pageH = presentation.heightPt.roundToInt().coerceIn(240, 2400)
        val pageTexts = LinkedHashMap<Int, String>(presentation.slides.size)

        val pdf = PdfDocument()
        try {
            ZipFile(pptxFile).use { zip ->
                val total = presentation.slides.size
                presentation.slides.forEachIndexed { idx, slide ->
                    coroutineContext.ensureActive()
                    onProgress(idx + 1, total)
                    val info = PdfDocument.PageInfo.Builder(pageW, pageH, idx + 1).create()
                    val page = pdf.startPage(info)
                    val canvas = page.canvas
                    renderSlide(canvas, slide, zip, pageW.toFloat(), pageH.toFloat())
                    pdf.finishPage(page)
                    pageTexts[idx] = slide.plainText
                }
            }

            outputPdfFile.parentFile?.mkdirs()
            val tmp = File(outputPdfFile.parentFile, "${outputPdfFile.name}.tmp")
            FileOutputStream(tmp).use { out ->
                pdf.writeTo(out)
                out.flush()
            }
            if (!tmp.renameTo(outputPdfFile)) {
                tmp.copyTo(outputPdfFile, overwrite = true)
                tmp.delete()
            }
        } finally {
            pdf.close()
        }

        PptxConversionResult(
            pdfFile = outputPdfFile,
            slideCount = presentation.slides.size,
            pageTexts = pageTexts,
        )
    }

    private fun renderSlide(
        canvas: Canvas,
        slide: PptxSlide,
        zip: ZipFile,
        pageW: Float,
        pageH: Float,
    ) {
        // 1. Sfondo slide
        canvas.drawColor(slide.backgroundColorArgb ?: Color.WHITE)
        val bgImgPath = slide.backgroundImageZipPath
        if (bgImgPath != null) {
            decodeZipBitmap(zip, bgImgPath)?.let { bmp ->
                try {
                    val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                    canvas.drawBitmap(bmp, null, RectF(0f, 0f, pageW, pageH), p)
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
            }
        }

        // 2. Elementi in z-order
        for (el in slide.elements) {
            when (el) {
                is PptxElement.Shape -> drawShape(canvas, el)
                is PptxElement.Image -> drawImage(canvas, el, zip)
                is PptxElement.Table -> drawTable(canvas, el)
            }
        }
    }

    private fun drawShape(canvas: Canvas, shape: PptxElement.Shape) {
        val save = canvas.save()
        if (kotlin.math.abs(shape.rotationDeg) > 0.1f) {
            canvas.rotate(shape.rotationDeg, shape.x + shape.w / 2f, shape.y + shape.h / 2f)
        }
        val rect = RectF(shape.x, shape.y, shape.x + shape.w, shape.y + shape.h)

        val fillPaint = shape.fillColorArgb?.let { col ->
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = col
            }
        }
        val strokePaint = shape.strokeColorArgb?.let { col ->
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                color = col
                strokeWidth = shape.strokeWidthPt
                strokeCap = Paint.Cap.ROUND
            }
        }

        when (shape.kind) {
            PptxShapeKind.LINE -> {
                val p = strokePaint ?: Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    color = 0xFF44546A.toInt()
                    strokeWidth = shape.strokeWidthPt
                }
                canvas.drawLine(rect.left, rect.top, rect.right, rect.bottom, p)
            }
            PptxShapeKind.ROUND_RECT -> {
                val r = minOf(rect.width(), rect.height()) * 0.12f
                fillPaint?.let { canvas.drawRoundRect(rect, r, r, it) }
                strokePaint?.let { canvas.drawRoundRect(rect, r, r, it) }
            }
            PptxShapeKind.ELLIPSE -> {
                fillPaint?.let { canvas.drawOval(rect, it) }
                strokePaint?.let { canvas.drawOval(rect, it) }
            }
            PptxShapeKind.TRIANGLE -> {
                val path = Path().apply {
                    moveTo(rect.centerX(), rect.top)
                    lineTo(rect.right, rect.bottom)
                    lineTo(rect.left, rect.bottom)
                    close()
                }
                fillPaint?.let { canvas.drawPath(path, it) }
                strokePaint?.let { canvas.drawPath(path, it) }
            }
            PptxShapeKind.RECT -> {
                fillPaint?.let { canvas.drawRect(rect, it) }
                strokePaint?.let { canvas.drawRect(rect, it) }
            }
        }

        if (shape.paragraphs.isNotEmpty() && rect.width() > 8f && rect.height() > 8f) {
            val padX = minOf(8f, rect.width() * 0.06f)
            val padY = minOf(6f, rect.height() * 0.08f)
            drawParagraphs(
                canvas = canvas,
                paragraphs = shape.paragraphs,
                left = rect.left + padX,
                top = rect.top + padY,
                width = (rect.width() - padX * 2f).coerceAtLeast(8f),
                height = (rect.height() - padY * 2f).coerceAtLeast(8f),
            )
        }
        canvas.restoreToCount(save)
    }

    private fun drawParagraphs(
        canvas: Canvas,
        paragraphs: List<PptxParagraph>,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
    ) {
        fun buildLayout(scale: Float): StaticLayout {
            val sb = SpannableStringBuilder()
            paragraphs.forEachIndexed { idx, para ->
                val pStart = sb.length
                val indentStr = if (para.indentLevel > 0) "  ".repeat(para.indentLevel) else ""
                val firstRun = para.runs.firstOrNull()
                if (indentStr.isNotEmpty() || !para.bulletPrefix.isNullOrEmpty()) {
                    val prefix = indentStr + (para.bulletPrefix ?: "")
                    val bStart = sb.length
                    sb.append(prefix)
                    if (firstRun != null) {
                        val sz = (firstRun.fontSizePt * scale).roundToInt().coerceAtLeast(6)
                        sb.setSpan(AbsoluteSizeSpan(sz, false), bStart, sb.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                        sb.setSpan(ForegroundColorSpan(firstRun.colorArgb), bStart, sb.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                }
                for (run in para.runs) {
                    val rStart = sb.length
                    sb.append(run.text)
                    val rEnd = sb.length
                    val sz = (run.fontSizePt * scale).roundToInt().coerceAtLeast(6)
                    sb.setSpan(AbsoluteSizeSpan(sz, false), rStart, rEnd, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                    sb.setSpan(ForegroundColorSpan(run.colorArgb), rStart, rEnd, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                    val style = when {
                        run.bold && run.italic -> Typeface.BOLD_ITALIC
                        run.bold -> Typeface.BOLD
                        run.italic -> Typeface.ITALIC
                        else -> Typeface.NORMAL
                    }
                    if (style != Typeface.NORMAL) {
                        sb.setSpan(StyleSpan(style), rStart, rEnd, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                    if (run.underline) {
                        sb.setSpan(UnderlineSpan(), rStart, rEnd, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                }
                val align = when (para.alignment) {
                    PptxTextAlign.CENTER -> Layout.Alignment.ALIGN_CENTER
                    PptxTextAlign.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
                    else -> Layout.Alignment.ALIGN_NORMAL
                }
                if (sb.length > pStart) {
                    sb.setSpan(AlignmentSpan.Standard(align), pStart, sb.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                if (idx < paragraphs.lastIndex) {
                    sb.append('\n')
                }
            }
            val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 16f * scale
                color = 0xFF1F2328.toInt()
            }
            return StaticLayout.Builder.obtain(sb, 0, sb.length, tp, max(1, width.roundToInt()))
                .setLineSpacing(2f, 1.12f)
                .setIncludePad(false)
                .build()
        }

        // Se il testo sborda verticalmente dal riquadro, scala leggermente verso il basso per non troncarlo
        var scale = 1f
        var layout = buildLayout(scale)
        while (layout.height > height * 1.08f && scale > 0.58f) {
            scale -= 0.10f
            layout = buildLayout(scale)
        }
        canvas.save()
        canvas.clipRect(left, top, left + width, top + height + 6f)
        canvas.translate(left, top)
        layout.draw(canvas)
        canvas.restore()
    }

    private fun drawImage(canvas: Canvas, img: PptxElement.Image, zip: ZipFile) {
        val bmp = decodeZipBitmap(zip, img.mediaZipPath) ?: return
        try {
            val save = canvas.save()
            if (kotlin.math.abs(img.rotationDeg) > 0.1f) {
                canvas.rotate(img.rotationDeg, img.x + img.w / 2f, img.y + img.h / 2f)
            }
            val srcL = (bmp.width * img.cropLeft).roundToInt().coerceIn(0, bmp.width - 1)
            val srcT = (bmp.height * img.cropTop).roundToInt().coerceIn(0, bmp.height - 1)
            val srcR = (bmp.width * (1f - img.cropRight)).roundToInt().coerceIn(srcL + 1, bmp.width)
            val srcB = (bmp.height * (1f - img.cropBottom)).roundToInt().coerceIn(srcT + 1, bmp.height)
            val src = Rect(srcL, srcT, srcR, srcB)
            val dst = RectF(img.x, img.y, img.x + img.w, img.y + img.h)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(bmp, src, dst, paint)
            canvas.restoreToCount(save)
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
    }

    private fun drawTable(canvas: Canvas, table: PptxElement.Table) {
        if (table.rows.isEmpty() || table.colWidthsPt.isEmpty()) return
        val totalRawH = table.rows.sumOf { it.heightPt.toDouble() }.toFloat().coerceAtLeast(1f)
        val scaleY = if (table.h > 4f && totalRawH > table.h * 1.15f) table.h / totalRawH else 1f
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
            color = 0xFFCBD2D9.toInt()
        }
        var curY = table.y
        for (row in table.rows) {
            val rh = (row.heightPt * scaleY).coerceAtLeast(16f)
            var colIdx = 0
            var curX = table.x
            for (cell in row.cells) {
                val span = cell.gridSpan.coerceAtLeast(1)
                var cw = 0f
                for (k in 0 until span) {
                    cw += table.colWidthsPt.getOrElse(colIdx + k) { table.colWidthsPt.last() }
                }
                val rect = RectF(curX, curY, curX + cw, curY + rh)
                cell.fillColorArgb?.let { fill ->
                    val fp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.FILL
                        color = fill
                    }
                    canvas.drawRect(rect, fp)
                }
                canvas.drawRect(rect, borderPaint)
                if (cell.paragraphs.isNotEmpty() && cw > 6f) {
                    drawParagraphs(canvas, cell.paragraphs, curX + 4f, curY + 3f, cw - 8f, rh - 6f)
                }
                curX += cw
                colIdx += span
            }
            curY += rh
        }
    }

    private fun decodeZipBitmap(zip: ZipFile, mediaPath: String): Bitmap? {
        val entry = zip.getEntry(mediaPath) ?: return null
        val lower = mediaPath.lowercase()
        if (lower.endsWith(".wmf") || lower.endsWith(".emf") || lower.endsWith(".svg")) return null
        return runCatching {
            val bytes = zip.getInputStream(entry).use { it.readBytes() }
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
            if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return@runCatching null
            var sample = 1
            val maxDim = max(boundsOpts.outWidth, boundsOpts.outHeight)
            while (maxDim / sample > MAX_IMAGE_DECODE_DIM) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
        }.getOrNull()
    }
}
