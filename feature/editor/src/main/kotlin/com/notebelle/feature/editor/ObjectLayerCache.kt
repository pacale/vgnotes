package com.notebelle.feature.editor

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.core.graphics.withMatrix
import com.notebelle.core.model.Bounds
import com.notebelle.core.model.SceneObject
import com.notebelle.engine.document.ObjectGeometry

private val OBJECT_BLIT_PAINT = Paint(Paint.FILTER_BITMAP_FLAG)

// Cache raster degli oggetti non-inchiostro: singolo buffer attivo + `retired` con
// grace di 1 frame e recycle esplicito (evita 29 MB extra di spareBitmap idle sui PDF
// multi-pagina), con MARGIN_PX=256 (~26 MB vs 37.6 MB) e blit scalato fluido in zoom.
internal class ObjectLayerCache {
    @Volatile var disposed = false
    var bitmap: Bitmap? = null
    private var retired: Bitmap? = null
    internal val blitMatrix = Matrix()
    var panX = 0f
    var panY = 0f
    var zoom = 0f
    var width = 0
    var height = 0
    var objectsRef: List<SceneObject>? = null
    // Sequenza della scena rasterizzata: se diversa da quella corrente il bitmap
    // è stale (contenuto modificato/cancellato) e non va disegnato → niente ghost.
    var sceneSeq = -1L
    var previewActive = false
    var editingTextId: String? = null
    var selection: Set<String> = emptySet()
    var erasePreview: Set<String> = emptySet()
    var darkPaper = false
    var assetVersion = 0
    var rendering = false

    fun commitBitmap(next: Bitmap): Bitmap? {
        if (disposed) {
            if (!next.isRecycled) next.recycle()
            return null
        }
        retired?.takeIf { it !== next && !it.isRecycled }?.recycle()
        val prev = bitmap
        retired = prev
        bitmap = next
        return prev
    }

    fun recycleIfRetired(target: Bitmap?) {
        if (target != null && target === retired && target !== bitmap) {
            retired = null
            if (!target.isRecycled) target.recycle()
        }
    }

    fun clearBitmaps(): Bitmap? {
        retired?.takeIf { !it.isRecycled }?.recycle()
        val prev = bitmap
        retired = prev
        bitmap = null
        return prev
    }

    fun clear() {
        disposed = true
        retired?.takeIf { !it.isRecycled }?.recycle()
        retired = null
        bitmap?.takeIf { !it.isRecycled }?.recycle()
        bitmap = null
        objectsRef = null
        selection = emptySet()
        erasePreview = emptySet()
        editingTextId = null
        sceneSeq = -1L
    }

    companion object {
        const val MARGIN_PX = 320

        fun renderLayer(
            objects: List<SceneObject>,
            panX: Float,
            panY: Float,
            zoom: Float,
            density: Float,
            viewportWidth: Int,
            viewportHeight: Int,
            renderer: ObjectRenderer,
            darkPaper: Boolean = false,
        ): Bitmap {
            val width = viewportWidth + 2 * MARGIN_PX
            val height = viewportHeight + 2 * MARGIN_PX
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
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
            val byId = objects.associateBy { it.id }
            canvas.withMatrix(matrix) {
                for (obj in objects.sortedBy { it.z }) {
                    if (ObjectGeometry.boundsOf(obj, byId).intersects(window)) {
                        renderer.draw(canvas, obj, byId, darkPaper = darkPaper, scalePxPerWorld = k, visibleWorld = window)
                    }
                }
            }
            return bitmap
        }
    }
}

internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawObjectLayer(
    cache: ObjectLayerCache,
    panX: Float,
    panY: Float,
    zoom: Float,
) {
    val bitmap = cache.bitmap?.takeIf { !it.isRecycled } ?: return
    val scaleRatio = zoom / cache.zoom
    val margin = ObjectLayerCache.MARGIN_PX
    val left = panX - (margin + cache.panX) * scaleRatio
    val top = panY - (margin + cache.panY) * scaleRatio
    drawIntoCanvas { canvas ->
        val matrix = cache.blitMatrix
        matrix.setScale(scaleRatio, scaleRatio)
        matrix.postTranslate(left, top)
        canvas.nativeCanvas.drawBitmap(bitmap, matrix, OBJECT_BLIT_PAINT)
    }
}
