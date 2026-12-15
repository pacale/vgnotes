package com.notebelle.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.LruCache
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.ceil
import kotlin.math.max
import ru.noties.jlatexmath.JLatexMathAndroid
import ru.noties.jlatexmath.JLatexMathDrawable

/**
 * Renderer LaTeX 100% offline su Android Canvas basato su JLatexMath-Android.
 * - Zero WebView, nitido ad alta risoluzione (renderizzato a 3× per pan/zoom ed export PDF/PNG).
 * - Cache LRU in memoria per chiave `(latex, fontSize, colorArgb)` per restare fluidi a 120 Hz.
 * - Thread-safe: `init(context)` è idempotente e può essere chiamato all'avvio o on-demand.
 */
object LatexFormulaRenderer {

    private const val RENDER_OVERSAMPLE = 3f
    private const val MAX_BITMAP_DIM_PX = 2048

    private val initialized = AtomicBoolean(false)

    data class RenderResult(
        val bitmap: Bitmap?,
        val worldWidth: Float,
        val worldHeight: Float,
        val errorMessage: String? = null,
    )

    private val cache = object : LruCache<String, RenderResult>(96) {
        override fun sizeOf(key: String, value: RenderResult): Int = 1
    }

    fun init(context: Context) {
        if (initialized.compareAndSet(false, true)) {
            runCatching { JLatexMathAndroid.init(context.applicationContext) }
        }
    }

    private fun cacheKey(latex: String, fontSize: Float, colorArgb: Int): String =
        "${latex.trim()}|${(fontSize * 10f).toInt()}|$colorArgb"

    /**
     * Renderizza la formula LaTeX e restituisce la bitmap ad alta risoluzione e le dimensioni
     * naturali in unità mondo (coerenti con `TextPayload.fontSize`).
     */
    fun render(
        context: Context?,
        latex: String,
        fontSize: Float,
        colorArgb: Int,
    ): RenderResult {
        if (context != null) init(context)
        val clean = latex.trim()
        if (clean.isEmpty()) {
            return RenderResult(null, 80f, 36f, errorMessage = com.notebelle.core.model.l10nText("Formula vuota", "Empty formula"))
        }
        val key = cacheKey(clean, fontSize, colorArgb)
        cache.get(key)?.let { cached ->
            if (cached.bitmap == null || !cached.bitmap.isRecycled) return cached
        }

        val clampedFont = fontSize.coerceIn(10f, 120f)
        val result = try {
            val drawable = JLatexMathDrawable.builder(clean)
                .textSize(clampedFont * RENDER_OVERSAMPLE)
                .color(colorArgb)
                .padding((6f * RENDER_OVERSAMPLE).toInt())
                .background(Color.TRANSPARENT)
                .align(JLatexMathDrawable.ALIGN_LEFT)
                .build()

            val rawW = max(1, drawable.intrinsicWidth)
            val rawH = max(1, drawable.intrinsicHeight)
            val worldW = max(24f, rawW / RENDER_OVERSAMPLE)
            val worldH = max(20f, rawH / RENDER_OVERSAMPLE)

            val scaleDown = minOf(
                1f,
                MAX_BITMAP_DIM_PX.toFloat() / rawW.toFloat(),
                MAX_BITMAP_DIM_PX.toFloat() / rawH.toFloat(),
            )
            val bmpW = max(1, ceil(rawW * scaleDown).toInt())
            val bmpH = max(1, ceil(rawH * scaleDown).toInt())
            val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            if (scaleDown < 0.999f) {
                c.scale(scaleDown, scaleDown)
            }
            drawable.setBounds(0, 0, rawW, rawH)
            drawable.draw(c)
            RenderResult(bmp, worldW, worldH, errorMessage = null)
        } catch (t: Throwable) {
            val msg = t.message?.take(120) ?: "Sintassi LaTeX non valida"
            RenderResult(null, max(100f, clean.length * clampedFont * 0.52f), clampedFont * 1.6f, errorMessage = msg)
        }

        cache.put(key, result)
        return result
    }

    /** Misura le dimensioni naturali in unità mondo per un oggetto `FormulaPayload`. */
    fun measureWorldSize(
        context: Context?,
        latex: String,
        fontSize: Float,
        colorArgb: Int,
    ): Pair<Float, Float> {
        val res = render(context, latex, fontSize, colorArgb)
        return Pair(res.worldWidth, res.worldHeight)
    }

    /**
     * Disegna una `FormulaPayload` nel suo rettangolo locale `[0,0]-[width,height]` su [canvas].
     * Usato sia da `ObjectRenderer` (editor) sia da `ScenePageRasterizer` (export PDF/PNG).
     */
    fun drawIntoLocalBox(
        context: Context?,
        canvas: Canvas,
        latex: String,
        fontSize: Float,
        colorArgb: Int,
        width: Float,
        height: Float,
    ) {
        val res = render(context, latex, fontSize, colorArgb)
        val bmp = res.bitmap
        val dst = RectF(0f, 0f, width.coerceAtLeast(1f), height.coerceAtLeast(1f))
        if (bmp != null && !bmp.isRecycled) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(bmp, null, dst, paint)
        } else {
            // Fallback leggibile se la formula contiene sintassi errata: non crasha mai.
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(28, 211, 47, 47)
                style = Paint.Style.FILL
            }
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(180, 211, 47, 47)
                style = Paint.Style.STROKE
                strokeWidth = 1.5f
            }
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(183, 28, 28)
                textSize = fontSize.coerceIn(12f, 24f)
                typeface = android.graphics.Typeface.MONOSPACE
            }
            canvas.drawRoundRect(dst, 6f, 6f, bgPaint)
            canvas.drawRoundRect(dst, 6f, 6f, borderPaint)
            canvas.drawText(latex.take(40), 8f, height * 0.65f, textPaint)
        }
    }

    fun clearCache() {
        cache.evictAll()
    }
}
