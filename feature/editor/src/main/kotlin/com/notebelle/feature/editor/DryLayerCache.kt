package com.notebelle.feature.editor

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.core.graphics.withMatrix
import com.notebelle.core.model.Bounds
import com.notebelle.engine.ink.InkRenderer
import com.notebelle.engine.ink.RenderStroke

private val DRY_BLIT_PAINT = Paint(Paint.FILTER_BITMAP_FLAG)
private val SRC_COPY_PAINT = Paint().apply {
    xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC)
}

// Cache raster del contenuto statico (dry ink): il pan è un singolo blit per frame,
// la rigenerazione avviene off-main-thread quando camera o contenuto cambiano oltre
// il margine. Combina doppio buffer ping-pong (`bitmap` + `spareBitmap`, 0 allocazioni
// native a regime) con `retired` (grace di 1 frame + recycle esplicito su cambio
// dimensioni/clear per tenere il PSS nativo piatto).
internal class DryLayerCache {
    @Volatile var disposed = false
    var bitmap: Bitmap? = null
    private var spareBitmap: Bitmap? = null
    private var retired: Bitmap? = null
    internal val blitMatrix = Matrix()
    var panX = 0f
    var panY = 0f
    var zoom = 0f
    var width = 0
    var height = 0
    var strokesRef: List<RenderStroke>? = null
    var erasePreview: Set<String> = emptySet()
    var rendering = false
    // Sequenza della scena rasterizzata: se diversa da quella corrente il bitmap
    // è stale (contenuto modificato) e non va disegnato → niente ghost.
    var sceneSeq = -1L
    // Id degli oggetti già rasterizzati nel bitmap: i tratti nuovi non ancora
    // in cache vengono disegnati subito in vettoriale (niente latenza wet→dry).
    var renderedIds: Set<String> = emptySet()
    // Tratti in handoff wet→dry: esclusi dal bitmap finché il wet li mostra,
    // così non c'è doppia sovrapposizione (sbalzo di tonalità del traslucido).
    var handoffPending: Set<String> = emptySet()

    fun takeSpare(viewportWidth: Int, viewportHeight: Int): Bitmap? {
        val targetW = viewportWidth + 2 * MARGIN_PX
        val targetH = viewportHeight + 2 * MARGIN_PX
        val s = spareBitmap
        spareBitmap = null
        if (s == null || s.isRecycled) return null
        return if (s.isMutable && s.width == targetW && s.height == targetH) {
            s
        } else {
            s.recycle()
            null
        }
    }

    fun commitBitmap(next: Bitmap): Bitmap? {
        if (disposed) {
            if (!next.isRecycled) next.recycle()
            return null
        }
        retired?.recycle()
        retired = null
        val prev = bitmap
        bitmap = next
        if (prev != null && prev !== next && !prev.isRecycled) {
            if (prev.isMutable && prev.width == next.width && prev.height == next.height) {
                spareBitmap?.takeIf { it !== prev && it !== next && !it.isRecycled }?.recycle()
                spareBitmap = prev
            } else {
                retired = prev
            }
        }
        return retired
    }

    fun recycleIfRetired(target: Bitmap?) {
        if (target != null && target === retired && target !== bitmap && target !== spareBitmap) {
            retired = null
            if (!target.isRecycled) target.recycle()
        }
    }

    fun clearBitmaps(): Bitmap? {
        spareBitmap?.takeIf { !it.isRecycled }?.recycle()
        spareBitmap = null
        retired?.takeIf { !it.isRecycled }?.recycle()
        val prev = bitmap
        retired = prev
        bitmap = null
        return prev
    }

    fun clear() {
        disposed = true
        spareBitmap?.takeIf { !it.isRecycled }?.recycle()
        spareBitmap = null
        retired?.takeIf { !it.isRecycled }?.recycle()
        retired = null
        bitmap?.takeIf { !it.isRecycled }?.recycle()
        bitmap = null
        strokesRef = null
        renderedIds = emptySet()
        handoffPending = emptySet()
        erasePreview = emptySet()
        sceneSeq = -1L
    }

    companion object {
        // 320 px (~160 dp) per lato: riduce ~24% la RAM nativa per buffer (da 37.6 MB
        // a 28.7 MB su 2560x1600) mantenendo ampio margine per pan/zoom fluidi.
        const val MARGIN_PX = 320

        fun renderLayer(
            strokes: List<RenderStroke>,
            panX: Float,
            panY: Float,
            zoom: Float,
            density: Float,
            viewportWidth: Int,
            viewportHeight: Int,
            inkRenderer: InkRenderer,
            reuse: Bitmap? = null,
        ): Bitmap {
            val width = viewportWidth + 2 * MARGIN_PX
            val height = viewportHeight + 2 * MARGIN_PX
            val bitmap = if (reuse != null && !reuse.isRecycled && reuse.isMutable &&
                reuse.width == width && reuse.height == height
            ) {
                reuse.eraseColor(Color.TRANSPARENT)
                reuse
            } else {
                Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            }
            val canvas = android.graphics.Canvas(bitmap)
            val k = zoom * density
            val matrix = Matrix()
            matrix.setScale(k, k)
            matrix.postTranslate(panX + MARGIN_PX, panY + MARGIN_PX)
            val window = Bounds(
                minX = (-panX - MARGIN_PX) / k,
                minY = (-panY - MARGIN_PX) / k,
                maxX = (viewportWidth + MARGIN_PX - panX) / k,
                maxY = (viewportHeight + MARGIN_PX - panY) / k,
            )
            canvas.withMatrix(matrix) {
                for (renderStroke in strokes) {
                    if (renderStroke.bounds.intersects(window)) {
                        inkRenderer.drawStrokeOffscreen(canvas, renderStroke, matrix)
                    }
                }
            }
            return bitmap
        }

        // Commit incrementale: copia il bitmap esistente nel buffer di riserva (o
        // alloca se assente) e disegna SOLO i tratti nuovi. Il contenuto già rasterizzato
        // (es. matita accumulata) resta bit-identico senza re-shader né allocazioni da ~29 MB.
        fun renderIncremental(
            base: Bitmap,
            strokes: List<RenderStroke>,
            panX: Float,
            panY: Float,
            zoom: Float,
            density: Float,
            viewportWidth: Int,
            viewportHeight: Int,
            inkRenderer: InkRenderer,
            reuse: Bitmap? = null,
        ): Bitmap {
            val bitmap = if (reuse != null && reuse !== base && !reuse.isRecycled && reuse.isMutable &&
                reuse.width == base.width && reuse.height == base.height
            ) {
                android.graphics.Canvas(reuse).drawBitmap(base, 0f, 0f, SRC_COPY_PAINT)
                reuse
            } else {
                base.copy(Bitmap.Config.ARGB_8888, true)
            }
            if (strokes.isEmpty()) return bitmap
            val canvas = android.graphics.Canvas(bitmap)
            val k = zoom * density
            val matrix = Matrix()
            matrix.setScale(k, k)
            matrix.postTranslate(panX + MARGIN_PX, panY + MARGIN_PX)
            val window = Bounds(
                minX = (-panX - MARGIN_PX) / k,
                minY = (-panY - MARGIN_PX) / k,
                maxX = (viewportWidth + MARGIN_PX - panX) / k,
                maxY = (viewportHeight + MARGIN_PX - panY) / k,
            )
            canvas.withMatrix(matrix) {
                for (renderStroke in strokes) {
                    if (renderStroke.bounds.intersects(window)) {
                        inkRenderer.drawStrokeOffscreen(canvas, renderStroke, matrix)
                    }
                }
            }
            return bitmap
        }
    }
}

internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawDryLayer(
    cache: DryLayerCache,
    panX: Float,
    panY: Float,
    zoom: Float,
) {
    val bitmap = cache.bitmap?.takeIf { !it.isRecycled } ?: return
    val scaleRatio = zoom / cache.zoom
    val margin = DryLayerCache.MARGIN_PX
    val left = panX - (margin + cache.panX) * scaleRatio
    val top = panY - (margin + cache.panY) * scaleRatio
    drawIntoCanvas { canvas ->
        val matrix = cache.blitMatrix
        matrix.setScale(scaleRatio, scaleRatio)
        matrix.postTranslate(left, top)
        canvas.nativeCanvas.drawBitmap(bitmap, matrix, DRY_BLIT_PAINT)
    }
}
