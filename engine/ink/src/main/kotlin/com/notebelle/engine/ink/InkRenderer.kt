@file:SuppressLint("RestrictedApi")

package com.notebelle.engine.ink

import android.annotation.SuppressLint
import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import androidx.ink.brush.StockBrushes
import androidx.ink.brush.StockTextureBitmapStore
import androidx.ink.brush.TextureBitmapStore
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import com.notebelle.core.model.StrokePattern
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sin

class InkRenderer(resources: Resources) {

    private val stockStore = StockTextureBitmapStore(resources)
    val textureStore: TextureBitmapStore = TextureBitmapStore { clientTextureId ->
        stockStore[clientTextureId]?.also { bmp ->
            if (!bmp.hasMipMap()) bmp.setHasMipMap(true)
        }
    }
    val renderer: CanvasStrokeRenderer = CanvasStrokeRenderer.create(textureStore)
    private val offscreenRenderer: CanvasStrokeRenderer = CanvasStrokeRenderer.create(textureStore)

    fun preloadTextures() {
        stockStore.preloadStockBrushesTextures(StockBrushes.pencilUnstable)
        textureStore[StockBrushes.pencilUnstableBackgroundTextureId]
    }

    fun drawStroke(canvas: Canvas, rs: RenderStroke, matrix: Matrix) {
        drawWith(renderer, canvas, rs, matrix)
    }

    fun drawStrokeOffscreen(canvas: Canvas, rs: RenderStroke, matrix: Matrix) {
        synchronized(offscreenRenderer) {
            drawWith(offscreenRenderer, canvas, rs, matrix)
        }
    }

    private fun drawWith(
        targetRenderer: CanvasStrokeRenderer,
        canvas: Canvas,
        rs: RenderStroke,
        matrix: Matrix,
    ) {
        val save = canvas.save()
        when (rs.pattern) {
            StrokePattern.SOLID -> targetRenderer.draw(canvas, rs.stroke, matrix)
            StrokePattern.DASHED -> drawPatternedPath(canvas, rs, dotted = false)
            StrokePattern.DOTTED -> drawPatternedPath(canvas, rs, dotted = true)
            StrokePattern.FOUNTAIN -> drawFountainStroke(canvas, rs)
        }
        canvas.restoreToCount(save)
    }

    // Il chiamante applica già `canvas.withMatrix(matrix)` prima di chiamare drawStroke/drawStrokeOffscreen
    // (contratto di CanvasStrokeRenderer): qui disegniamo direttamente in coordinate mondo,
    // senza ri-concatenare `matrix` (evita il doppio spostamento/scala e il disallineamento con la gomma).
    private fun drawPatternedPath(
        canvas: Canvas,
        rs: RenderStroke,
        dotted: Boolean,
    ) {
        val pts = rs.sourcePoints
        if (pts.isEmpty()) return
        val alpha = (rs.brushOpacity * 255f).toInt().coerceIn(0, 255)
        val argb = (rs.brushColorArgb and 0x00FFFFFF) or (alpha shl 24)
        val w = rs.brushSize.coerceAtLeast(1f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = argb
            style = Paint.Style.STROKE
            strokeWidth = w
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            pathEffect = if (dotted) {
                DashPathEffect(floatArrayOf(0.4f, w * 2.1f), 0f)
            } else {
                DashPathEffect(floatArrayOf(w * 3.0f, w * 2.0f), 0f)
            }
        }
        if (pts.size == 1) {
            paint.style = Paint.Style.FILL
            paint.pathEffect = null
            canvas.drawCircle(pts[0].x, pts[0].y, w * 0.5f, paint)
            return
        }
        val path = Path().apply {
            moveTo(pts[0].x, pts[0].y)
            for (i in 1 until pts.size - 1) {
                val midX = (pts[i].x + pts[i + 1].x) * 0.5f
                val midY = (pts[i].y + pts[i + 1].y) * 0.5f
                quadTo(pts[i].x, pts[i].y, midX, midY)
            }
            lineTo(pts.last().x, pts.last().y)
        }
        canvas.drawPath(path, paint)
    }

    /**
     * Stilografica / calligrafica: modula la larghezza del tratto in base all'angolo
     * rispetto a una punta italica inclinata a 45° (tratti discendenti pieni, tratti
     * diagonali/ascendenti sottili) combinata con la pressione reale del pennino.
     */
    private fun drawFountainStroke(
        canvas: Canvas,
        rs: RenderStroke,
    ) {
        drawFountainRibbon(
            canvas = canvas,
            pts = rs.sourcePoints,
            baseW = rs.brushSize.coerceAtLeast(1f),
            colorArgb = rs.brushColorArgb,
            opacity = rs.brushOpacity,
        )
    }

    companion object {
        /**
         * Disegna un tratto stilografico/calligrafico come un UNICO poligono chiuso continuo
         * (nastro a spessore variabile con smussatura angolo 45° + pressione + curve quadTo).
         * Essendo un solo `drawPath(FILL)`, a bassa opacità l'alpha viene applicato UNA sola volta
         * senza sovrapposizioni tra segmenti né effetto "sfere".
         */
        fun drawFountainRibbon(
            canvas: Canvas,
            pts: List<com.notebelle.core.model.StrokePoint>,
            baseW: Float,
            colorArgb: Int,
            opacity: Float,
        ) {
            if (pts.isEmpty()) return
            val alpha = (opacity * 255f).toInt().coerceIn(0, 255)
            val argb = (colorArgb and 0x00FFFFFF) or (alpha shl 24)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = argb
                style = Paint.Style.FILL
            }
            val clean = ArrayList<com.notebelle.core.model.StrokePoint>(pts.size)
            clean.add(pts[0])
            for (i in 1 until pts.size) {
                val prev = clean.last()
                val cur = pts[i]
                val dx = cur.x - prev.x
                val dy = cur.y - prev.y
                if (dx * dx + dy * dy >= 0.35f) clean.add(cur)
            }
            val n = clean.size
            if (n == 1) {
                canvas.drawCircle(clean[0].x, clean[0].y, baseW * 0.55f, paint)
                return
            }

            val nibAngle = (PI / 4.0).toFloat()
            val rawHalf = FloatArray(n)
            val nxArr = FloatArray(n)
            val nyArr = FloatArray(n)

            for (i in 0 until n) {
                val pPrev = clean[(i - 1).coerceAtLeast(0)]
                val pNext = clean[(i + 1).coerceAtMost(n - 1)]
                var tx = pNext.x - pPrev.x
                var ty = pNext.y - pPrev.y
                val len = kotlin.math.hypot(tx.toDouble(), ty.toDouble()).toFloat()
                if (len < 1e-4f) {
                    tx = 1f; ty = 0f
                } else {
                    tx /= len; ty /= len
                }
                nxArr[i] = -ty
                nyArr[i] = tx
                val segAngle = atan2(ty.toDouble(), tx.toDouble()).toFloat()
                val angleFactor = 0.32f + 1.02f * abs(sin((segAngle - nibAngle).toDouble())).toFloat()
                val p = clean[i].pressure
                val pFactor = if (p >= 0f) (0.58f + 0.72f * p.coerceIn(0f, 1f)) else 1.0f
                rawHalf[i] = (baseW * 0.5f * angleFactor * pFactor).coerceIn(baseW * 0.14f, baseW * 1.05f)
            }

            val half = FloatArray(n) { i ->
                val a = rawHalf[(i - 1).coerceAtLeast(0)]
                val b = rawHalf[i]
                val c = rawHalf[(i + 1).coerceAtMost(n - 1)]
                (a + 2f * b + c) * 0.25f
            }

            val leftX = FloatArray(n) { i -> clean[i].x + nxArr[i] * half[i] }
            val leftY = FloatArray(n) { i -> clean[i].y + nyArr[i] * half[i] }
            val rightX = FloatArray(n) { i -> clean[i].x - nxArr[i] * half[i] }
            val rightY = FloatArray(n) { i -> clean[i].y - nyArr[i] * half[i] }

            val path = Path()
            path.moveTo(leftX[0], leftY[0])
            for (i in 1 until n - 1) {
                val mx = (leftX[i] + leftX[i + 1]) * 0.5f
                val my = (leftY[i] + leftY[i + 1]) * 0.5f
                path.quadTo(leftX[i], leftY[i], mx, my)
            }
            path.lineTo(leftX[n - 1], leftY[n - 1])

            val endTx = nyArr[n - 1]
            val endTy = -nxArr[n - 1]
            val endR = half[n - 1]
            path.quadTo(
                clean[n - 1].x + endTx * endR * 1.15f,
                clean[n - 1].y + endTy * endR * 1.15f,
                rightX[n - 1],
                rightY[n - 1],
            )

            for (i in n - 2 downTo 1) {
                val mx = (rightX[i] + rightX[i - 1]) * 0.5f
                val my = (rightY[i] + rightY[i - 1]) * 0.5f
                path.quadTo(rightX[i], rightY[i], mx, my)
            }
            path.lineTo(rightX[0], rightY[0])

            val startTx = -nyArr[0]
            val startTy = nxArr[0]
            val startR = half[0]
            path.quadTo(
                clean[0].x + startTx * startR * 1.15f,
                clean[0].y + startTy * startR * 1.15f,
                leftX[0],
                leftY[0],
            )
            path.close()
            canvas.drawPath(path, paint)
        }
    }
}
