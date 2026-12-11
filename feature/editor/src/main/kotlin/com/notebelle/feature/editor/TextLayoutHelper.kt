package com.notebelle.feature.editor

import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.notebelle.core.model.TextAlignment
import kotlin.math.ceil
import kotlin.math.max

/**
 * Unico helper condiviso tra misura (EditorViewModel) e rendering (ObjectRenderer)
 * per i box di testo, così larghezza, accapo, allineamento e stili coincidono al pixel.
 */
object TextLayoutHelper {
    const val MIN_FONT_SIZE = 8f
    const val MAX_FONT_SIZE = 144f
    const val DEFAULT_FONT_SIZE = 22f
    const val MIN_TEXT_WIDTH = 48f
    const val DEFAULT_TEXT_BOX_WIDTH = 280f
    const val MAX_TEXT_BOX_WIDTH = 2400f
    const val TEXT_MAX_AUTO_WIDTH = 420f
    const val LINE_SPACING_MULT = 1.2f

    fun buildLayout(
        text: String,
        fontSize: Float,
        colorArgb: Int,
        width: Float,
        bold: Boolean = false,
        italic: Boolean = false,
        underline: Boolean = false,
        alignment: TextAlignment = TextAlignment.LEFT,
    ): StaticLayout {
        val style = (if (bold) Typeface.BOLD else 0) or (if (italic) Typeface.ITALIC else 0)
        // TextPaint dedicato per layout: un'istanza condivisa corrompe StaticLayout
        // cacheadi quando colore/stile variano o su thread di rendering diversi.
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = fontSize.coerceIn(MIN_FONT_SIZE, MAX_FONT_SIZE)
            color = colorArgb
            typeface = Typeface.defaultFromStyle(style)
            isUnderlineText = underline
        }
        val layoutAlign = when (alignment) {
            TextAlignment.LEFT -> Layout.Alignment.ALIGN_NORMAL
            TextAlignment.CENTER -> Layout.Alignment.ALIGN_CENTER
            TextAlignment.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
        }
        val widthPx = max(1, ceil(width).toInt())
        return StaticLayout.Builder
            .obtain(text, 0, text.length, paint, widthPx)
            .setAlignment(layoutAlign)
            .setLineSpacing(0f, LINE_SPACING_MULT)
            .setIncludePad(false)
            .build()
    }

    fun measure(
        text: String,
        fontSize: Float,
        bold: Boolean = false,
        italic: Boolean = false,
        underline: Boolean = false,
        alignment: TextAlignment = TextAlignment.LEFT,
        fixedWidth: Float? = null,
        maxAutoWidth: Float = TEXT_MAX_AUTO_WIDTH,
    ): Pair<Float, Float> {
        val clampedSize = fontSize.coerceIn(MIN_FONT_SIZE, MAX_FONT_SIZE)
        val minW = maxOf(MIN_TEXT_WIDTH, clampedSize * 1.5f)
        if (fixedWidth != null) {
            val w = fixedWidth.coerceIn(minW, MAX_TEXT_BOX_WIDTH)
            val layout = buildLayout(text, clampedSize, 0, w, bold, italic, underline, alignment)
            val h = maxOf(layout.height.toFloat(), clampedSize * LINE_SPACING_MULT)
            return Pair(w, h)
        }
        val boundW = maxAutoWidth.coerceIn(minW, MAX_TEXT_BOX_WIDTH)
        val probe = buildLayout(text, clampedSize, 0, boundW, bold, italic, underline, alignment)
        var maxLineW = 0f
        for (i in 0 until probe.lineCount) {
            maxLineW = maxOf(maxLineW, probe.getLineWidth(i))
        }
        val w = (maxLineW + 6f).coerceIn(minW, boundW)
        val finalLayout = if (w < boundW - 1f) {
            buildLayout(text, clampedSize, 0, w, bold, italic, underline, alignment)
        } else {
            probe
        }
        val h = maxOf(finalLayout.height.toFloat(), clampedSize * LINE_SPACING_MULT)
        return Pair(w, h)
    }
}
