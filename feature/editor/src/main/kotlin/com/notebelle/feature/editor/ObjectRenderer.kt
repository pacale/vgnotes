package com.notebelle.feature.editor

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.os.Looper
import android.text.StaticLayout
import android.text.TextPaint
import android.util.LruCache
import androidx.core.graphics.withMatrix
import com.notebelle.core.model.AffineTransform
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.SceneObject
import com.notebelle.core.model.ShapeKind
import com.notebelle.core.model.TextAlignment
import com.notebelle.engine.document.ObjectGeometry
import java.io.File
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Rendering vettoriale/raster degli oggetti non-inchiostro. Usato sia dalla
// cache raster (ObjectLayerCache) sia per l'overlay live delle trasformazioni.
// Tutti i Paint usati nei draw sono locali per chiamata così `ObjectLayerCache`
// (Dispatchers.Default) e fallback sul Main thread restano completamente thread-safe.
// Sorgente bitmap pagine PDF (cache adattiva in :engine:pdf). peek = già pronta;
// load = render sincrono (off-main). Il request async è gestito dal renderer.
internal interface PdfPageSource {
    fun peek(assetId: String, pageIndex: Int, scalePxPerWorld: Float): Bitmap?
    fun load(assetId: String, pageIndex: Int, worldWidth: Float, scalePxPerWorld: Float): Bitmap?
    // Ultima bitmap cached per la pagina a QUALSIASI bucket (transienti zoom/pan).
    fun peekAny(assetId: String, pageIndex: Int): Bitmap?
    fun prefetchAround(assetId: String, pageIndex: Int, worldWidth: Float, scalePxPerWorld: Float) {}
}

internal class ObjectRenderer(
    private val assetFile: (String) -> File?,
    private val onAssetReady: () -> Unit = {},
    private val pdfSource: PdfPageSource? = null,
) {

    private data class TextKey(
        val text: String,
        val fontSize: Float,
        val color: Int,
        val widthPx: Int,
        val bold: Boolean,
        val italic: Boolean,
        val underline: Boolean,
        val alignment: TextAlignment,
    )

    private val textCache = HashMap<TextKey, StaticLayout>()
    // Tetto adattivo in KB (24 MB su tablet 4 GB, 48 MB su tablet 6–12 GB)
    private val imageCache = object : LruCache<String, Bitmap>(adaptiveImageCacheKb()) {
        override fun sizeOf(key: String, value: Bitmap): Int = max(1, value.allocationByteCount / 1024)
    }
    @Volatile private var disposed = false
    private val inFlightAssets = HashSet<String>()
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun dispose() {
        disposed = true
        ioScope.cancel()
        val cached = imageCache.snapshot().values.toList()
        imageCache.evictAll()
        cached.forEach { if (!it.isRecycled) it.recycle() }
        synchronized(textCache) { textCache.clear() }
        synchronized(inFlightAssets) { inFlightAssets.clear() }
    }

    private companion object {
        private fun adaptiveImageCacheKb(): Int {
            val maxHeap = Runtime.getRuntime().maxMemory()
            return if (maxHeap in 1L..320L * 1024 * 1024) 24 * 1024 else 48 * 1024
        }
    }

    fun draw(
        canvas: Canvas,
        obj: SceneObject,
        byId: Map<String, SceneObject>,
        preview: Map<String, AffineTransform> = emptyMap(),
        darkPaper: Boolean = false,
        scalePxPerWorld: Float = 2f,
        visibleWorld: com.notebelle.core.model.Bounds? = null,
    ) {
        if (obj.hidden) return
        val payload = obj.payload
        if (payload is ObjectPayload.ConnectorPayload) {
            drawConnector(canvas, payload, byId, preview)
            return
        }
        val transform = preview[obj.id] ?: obj.transform
        if (payload is ObjectPayload.ShapePayload) {
            drawShape(canvas, payload, transform)
            return
        }
        canvas.withMatrix(transform.toAndroidMatrix()) {
            when (payload) {
                is ObjectPayload.TextPayload -> drawText(canvas, payload)
                is ObjectPayload.ImagePayload -> drawImage(canvas, payload)
                is ObjectPayload.PdfPagePayload -> drawPdfPage(canvas, payload, scalePxPerWorld, transform, visibleWorld)
                is ObjectPayload.TablePayload -> drawTable(canvas, payload, darkPaper)
                is ObjectPayload.FramePayload -> drawFrame(canvas, payload)
                is ObjectPayload.FormulaPayload -> com.notebelle.export.LatexFormulaRenderer.drawIntoLocalBox(
                    context = null,
                    canvas = canvas,
                    latex = payload.latex,
                    fontSize = payload.fontSize,
                    colorArgb = payload.colorArgb,
                    width = payload.width,
                    height = payload.height,
                )
                else -> Unit
            }
        }
    }

    private fun drawText(canvas: Canvas, payload: ObjectPayload.TextPayload) {
        layoutFor(payload).draw(canvas)
    }

    private fun layoutFor(payload: ObjectPayload.TextPayload): StaticLayout {
        val widthPx = max(1, ceil(payload.width).toInt())
        val key = TextKey(
            text = payload.text,
            fontSize = payload.fontSize,
            color = payload.colorArgb,
            widthPx = widthPx,
            bold = payload.bold,
            italic = payload.italic,
            underline = payload.underline,
            alignment = payload.alignment,
        )
        return synchronized(textCache) {
            textCache.getOrPut(key) {
                if (textCache.size > 512) textCache.clear()
                TextLayoutHelper.buildLayout(
                    text = payload.text,
                    fontSize = payload.fontSize,
                    colorArgb = payload.colorArgb,
                    width = widthPx.toFloat(),
                    bold = payload.bold,
                    italic = payload.italic,
                    underline = payload.underline,
                    alignment = payload.alignment,
                )
            }
        }
    }

    private fun drawImage(canvas: Canvas, payload: ObjectPayload.ImagePayload) {
        val cached = imageCache.get(payload.assetId)
        val bitmap = if (cached != null) {
            cached
        } else if (Looper.myLooper() == Looper.getMainLooper()) {
            // Sul Main thread (fallback vettoriale) evita I/O bloccante: mostra il
            // placeholder e decodifica una tantum offscreen.
            scheduleAssetDecode(payload.assetId)
            null
        } else {
            decodeAssetSync(payload.assetId)
        }
        if (bitmap == null || bitmap.isRecycled) {
            val placeholderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x22888888
                style = Paint.Style.FILL
            }
            canvas.drawRect(0f, 0f, payload.width, payload.height, placeholderPaint)
            return
        }
        val imagePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(bitmap, null, RectF(0f, 0f, payload.width, payload.height), imagePaint)
    }

    private fun drawPdfPage(
        canvas: Canvas,
        payload: ObjectPayload.PdfPagePayload,
        scale: Float,
        transform: AffineTransform,
        visibleWorld: com.notebelle.core.model.Bounds?,
    ) {
        val src = pdfSource
        val bitmap = if (Looper.myLooper() == Looper.getMainLooper()) {
            // Durante zoom/pan il bucket di scala cambia a ogni frame: usa prima il
            // bucket esatto, poi l'ultima bitmap cached (scala stale) senza mai mostrare
            // flash di colore; intanto precarica le pagine adiacenti in background.
            val exact = src?.peek(payload.assetId, payload.pageIndex, scale)?.takeIf { !it.isRecycled }
            if (exact != null) {
                schedulePdfPrefetch(payload, scale)
                exact
            } else {
                val fallback = src?.peekAny(payload.assetId, payload.pageIndex)?.takeIf { !it.isRecycled }
                if (src != null) schedulePdfRender(payload, scale)
                fallback
            }
        } else {
            val loaded = src?.peek(payload.assetId, payload.pageIndex, scale)?.takeIf { !it.isRecycled }
                ?: src?.load(payload.assetId, payload.pageIndex, payload.width, scale)?.takeIf { !it.isRecycled }
            if (loaded != null) schedulePdfPrefetch(payload, scale)
            loaded
        }
        if (bitmap == null || bitmap.isRecycled) {
            // Fondo bianco opaco identico alla carta del PDF (evita flash grigi/scuri o
            // righe della carta sottostante mentre la pagina viene decodificata off-main).
            val placeholderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE
                style = Paint.Style.FILL
            }
            canvas.drawRect(0f, 0f, payload.width, payload.height, placeholderPaint)
            return
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (!bitmap.isRecycled) {
            canvas.drawBitmap(bitmap, null, RectF(0f, 0f, payload.width, payload.height), paint)
        }
    }

    private fun schedulePdfRender(payload: ObjectPayload.PdfPagePayload, scale: Float) {
        if (disposed) return
        val key = "${payload.assetId}:${payload.pageIndex}"
        synchronized(inFlightAssets) {
            if (!inFlightAssets.add(key)) return
        }
        ioScope.launch {
            try {
                val bmp = pdfSource?.load(payload.assetId, payload.pageIndex, payload.width, scale)
                if (bmp != null && !disposed) {
                    withContext(Dispatchers.Main) { onAssetReady() }
                }
                if (!disposed) {
                    pdfSource?.prefetchAround(payload.assetId, payload.pageIndex, payload.width, scale)
                }
            } finally {
                synchronized(inFlightAssets) { inFlightAssets.remove(key) }
            }
        }
    }

    private fun schedulePdfPrefetch(payload: ObjectPayload.PdfPagePayload, scale: Float) {
        if (disposed) return
        val key = "prefetch:${payload.assetId}:${payload.pageIndex}"
        synchronized(inFlightAssets) {
            if (!inFlightAssets.add(key)) return
        }
        ioScope.launch {
            try {
                if (!disposed) {
                    pdfSource?.prefetchAround(payload.assetId, payload.pageIndex, payload.width, scale)
                }
            } finally {
                synchronized(inFlightAssets) { inFlightAssets.remove(key) }
            }
        }
    }

    private fun scheduleAssetDecode(assetId: String) {
        synchronized(inFlightAssets) {
            if (!inFlightAssets.add(assetId)) return
        }
        ioScope.launch {
            try {
                val decoded = decodeAssetSync(assetId)
                if (decoded != null) {
                    withContext(Dispatchers.Main) {
                        onAssetReady()
                    }
                }
            } finally {
                synchronized(inFlightAssets) { inFlightAssets.remove(assetId) }
            }
        }
    }

    private fun decodeAssetSync(assetId: String): Bitmap? {
        if (disposed) return null
        imageCache.get(assetId)?.takeIf { !it.isRecycled }?.let { return it }
        val file = assetFile(assetId) ?: return null
        if (!file.exists()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > 2048 || bounds.outHeight / sample > 2048) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val raw = BitmapFactory.decodeFile(file.absolutePath, options) ?: return null
        val orientation = runCatching {
            android.media.ExifInterface(file.absolutePath).getAttributeInt(
                android.media.ExifInterface.TAG_ORIENTATION,
                android.media.ExifInterface.ORIENTATION_NORMAL,
            )
        }.getOrDefault(android.media.ExifInterface.ORIENTATION_NORMAL)
        val bitmap = applyExifOrientation(raw, orientation)
        if (disposed) {
            if (!bitmap.isRecycled) bitmap.recycle()
            return null
        }
        imageCache.put(assetId, bitmap)
        return bitmap
    }

    private fun applyExifOrientation(src: Bitmap, orientation: Int): Bitmap {
        val m = Matrix()
        when (orientation) {
            android.media.ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
            android.media.ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
            android.media.ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
            android.media.ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
            android.media.ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
            android.media.ExifInterface.ORIENTATION_TRANSPOSE -> {
                m.postRotate(90f)
                m.postScale(-1f, 1f)
            }
            android.media.ExifInterface.ORIENTATION_TRANSVERSE -> {
                m.postRotate(270f)
                m.postScale(-1f, 1f)
            }
            else -> return src
        }
        return runCatching {
            val rotated = Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
            if (rotated !== src) src.recycle()
            rotated
        }.getOrDefault(src)
    }

    // Forme: la geometria viene trasformata (path.transform), ma lo spessore del
    // contorno è applicato DOPO, nello spazio schermo: ridimensionare un oggetto
    // non altera MAI lo strokeWidth del bordo. Quando opacity < 1f la forma (bordo,
    // punta ed eventuale riempimento) è composta dentro un saveLayer stretto sui
    // suoi bounds, evitando giunzioni sovrapposte e alocazioni full-screen.
    private fun drawShape(canvas: Canvas, payload: ObjectPayload.ShapePayload, transform: AffineTransform) {
        val matrix = transform.toAndroidMatrix()
        val outline = shapeOutlinePath(payload)
        outline.transform(matrix)
        val head = if (payload.kind == ShapeKind.ARROW) {
            arrowHeadPath(payload).also { it.transform(matrix) }
        } else {
            null
        }
        val opacity = payload.opacity.coerceIn(0f, 1f)
        val useLayer = opacity < 0.999f
        val save = canvas.save()
        val layer = if (useLayer) {
            val layerBounds = RectF()
            outline.computeBounds(layerBounds, true)
            if (head != null) {
                val headBounds = RectF()
                head.computeBounds(headBounds, true)
                layerBounds.union(headBounds)
            }
            val pad = payload.strokeWidth + 4f
            layerBounds.inset(-pad, -pad)
            val layerPaint = Paint().apply {
                alpha = (opacity * 255).toInt().coerceIn(0, 255)
            }
            canvas.saveLayer(layerBounds, layerPaint)
        } else {
            -1
        }
        val shapePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeCap = if (payload.kind == ShapeKind.LINE || payload.kind == ShapeKind.ARROW) {
                Paint.Cap.ROUND
            } else {
                Paint.Cap.BUTT
            }
            strokeJoin = Paint.Join.ROUND
        }
        payload.fillColorArgb?.let {
            shapePaint.style = Paint.Style.FILL
            shapePaint.color = it
            canvas.drawPath(outline, shapePaint)
        }
        shapePaint.style = Paint.Style.STROKE
        shapePaint.strokeWidth = payload.strokeWidth
        shapePaint.color = payload.strokeColorArgb
        if (payload.dashed) {
            val w = payload.strokeWidth.coerceAtLeast(1.5f)
            shapePaint.pathEffect = android.graphics.DashPathEffect(floatArrayOf(w * 3.2f, w * 2.2f), 0f)
        }
        canvas.drawPath(outline, shapePaint)
        shapePaint.pathEffect = null
        head?.let {
            shapePaint.style = Paint.Style.FILL
            canvas.drawPath(it, shapePaint)
        }
        if (layer >= 0) canvas.restoreToCount(layer)
        canvas.restoreToCount(save)
    }

    private fun effectiveArrowHeadLen(p: ObjectPayload.ShapePayload): Float {
        val len = hypot(p.width, p.height)
        return minOf(max(10f, p.strokeWidth * 4.5f), len * 0.65f).coerceAtLeast(1f)
    }

    private fun shapeOutlinePath(p: ObjectPayload.ShapePayload): android.graphics.Path {
        val path = android.graphics.Path()
        when (p.kind) {
            ShapeKind.RECT -> path.addRect(0f, 0f, p.width, p.height, android.graphics.Path.Direction.CW)
            ShapeKind.ELLIPSE -> path.addOval(0f, 0f, p.width, p.height, android.graphics.Path.Direction.CW)
            ShapeKind.TRIANGLE -> {
                path.moveTo(p.width / 2f, 0f)
                path.lineTo(p.width, p.height)
                path.lineTo(0f, p.height)
                path.close()
            }
            ShapeKind.DIAMOND -> {
                path.moveTo(p.width / 2f, 0f)
                path.lineTo(p.width, p.height / 2f)
                path.lineTo(p.width / 2f, p.height)
                path.lineTo(0f, p.height / 2f)
                path.close()
            }
            ShapeKind.POLYLINE -> {
                val verts = if (p.points.size >= 2) {
                    p.points
                } else {
                    listOf(
                        Pair(p.width * 0.25f, 0f), Pair(p.width * 0.75f, 0f), Pair(p.width, p.height * 0.5f),
                        Pair(p.width * 0.75f, p.height), Pair(p.width * 0.25f, p.height), Pair(0f, p.height * 0.5f),
                    )
                }
                path.moveTo(verts[0].first, verts[0].second)
                for (i in 1 until verts.size) path.lineTo(verts[i].first, verts[i].second)
                if (p.points.size < 2 || p.fillColorArgb != null) path.close()
            }
            ShapeKind.LINE -> {
                path.moveTo(0f, 0f)
                path.lineTo(p.width, p.height)
            }
            ShapeKind.ARROW -> {
                // L'asta termina alla base della punta senza sbordare all'indietro
                // quando la freccia è molto corta.
                val len = hypot(p.width, p.height)
                val angle = atan2(p.height, p.width)
                val baseDist = effectiveArrowHeadLen(p) * cos(0.42f)
                if (len > baseDist + 0.5f) {
                    path.moveTo(0f, 0f)
                    path.lineTo(p.width - cos(angle) * baseDist, p.height - sin(angle) * baseDist)
                }
            }
        }
        return path
    }

    private fun arrowHeadPath(p: ObjectPayload.ShapePayload): android.graphics.Path {
        val angle = atan2(p.height, p.width)
        val size = effectiveArrowHeadLen(p)
        val half = 0.42f
        val a1 = angle + Math.PI.toFloat() - half
        val a2 = angle - Math.PI.toFloat() + half
        val path = android.graphics.Path()
        path.moveTo(p.width, p.height)
        path.lineTo(p.width + size * cos(a1), p.height + size * sin(a1))
        path.lineTo(p.width + size * cos(a2), p.height + size * sin(a2))
        path.close()
        return path
    }

    private fun drawArrowHead(
        canvas: Canvas,
        fromX: Float,
        fromY: Float,
        toX: Float,
        toY: Float,
        strokeWidth: Float,
        colorArgb: Int,
    ) {
        // Punta affilata e simmetrica rispetto all'asse esatto del segmento
        // (θ = atan2(dy, dx)); bracci a ~24° dall'asse posteriore, proporzionati
        // allo spessore del tratto.
        val angle = atan2(toY - fromY, toX - fromX)
        val size = max(10f, strokeWidth * 4.5f)
        val half = 0.42f
        val a1 = angle + Math.PI.toFloat() - half
        val a2 = angle - Math.PI.toFloat() + half
        val headPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = colorArgb
        }
        val path = android.graphics.Path()
        path.moveTo(toX, toY)
        path.lineTo(toX + size * cos(a1), toY + size * sin(a1))
        path.lineTo(toX + size * cos(a2), toY + size * sin(a2))
        path.close()
        canvas.drawPath(path, headPaint)
    }

    private fun drawTable(canvas: Canvas, payload: ObjectPayload.TablePayload, darkPaper: Boolean = false) {
        val w = payload.cols * payload.cellWidth
        val h = payload.rows * payload.cellHeight
        // Header row 0 tint discreto
        if (payload.rows >= 1) {
            val headerFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = if (darkPaper) 0x24FFFFFF else 0x141B5FAA
            }
            canvas.drawRect(0f, 0f, w, payload.cellHeight, headerFill)
        }
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
            color = if (darkPaper) 0xFF9E9EA8.toInt() else 0xFF666666.toInt()
        }
        canvas.drawRect(0f, 0f, w, h, linePaint)
        for (c in 1 until payload.cols) {
            canvas.drawLine(c * payload.cellWidth, 0f, c * payload.cellWidth, h, linePaint)
        }
        for (r in 1 until payload.rows) {
            canvas.drawLine(0f, r * payload.cellHeight, w, r * payload.cellHeight, linePaint)
        }
        val cellPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (darkPaper) 0xFFF5F5F7.toInt() else 0xFF222222.toInt()
            textSize = (payload.cellHeight * 0.40f).coerceIn(12f, 24f)
        }
        val inset = payload.cellWidth * 0.07f
        for (r in 0 until payload.rows) {
            cellPaint.isFakeBoldText = (r == 0)
            for (c in 0 until payload.cols) {
                val index = r * payload.cols + c
                val cell = payload.cells.getOrElse(index) { "" }
                if (cell.isEmpty()) continue
                val cellLeft = c * payload.cellWidth
                val cellTop = r * payload.cellHeight
                val baseline = cellTop + payload.cellHeight * 0.64f
                val cellSave = canvas.save()
                canvas.clipRect(
                    cellLeft + inset * 0.5f,
                    cellTop,
                    cellLeft + payload.cellWidth - inset * 0.5f,
                    cellTop + payload.cellHeight,
                )
                canvas.drawText(cell, cellLeft + inset, baseline, cellPaint)
                canvas.restoreToCount(cellSave)
            }
        }
    }

    private fun drawFrame(canvas: Canvas, payload: ObjectPayload.FramePayload) {
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = (payload.colorArgb and 0x00FFFFFF) or 0x12000000
        }
        canvas.drawRoundRect(0f, 0f, payload.width, payload.height, 14f, 14f, fillPaint)
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.2f
            color = payload.colorArgb
        }
        canvas.drawRoundRect(0f, 0f, payload.width, payload.height, 14f, 14f, borderPaint)
        if (payload.title.isNotEmpty()) {
            val headerH = 34f.coerceAtMost(payload.height * 0.35f)
            val headerFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = (payload.colorArgb and 0x00FFFFFF) or 0x26000000
            }
            canvas.drawRoundRect(0f, 0f, payload.width, headerH, 14f, 14f, headerFill)
            val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = payload.colorArgb
                textSize = 18f
                isFakeBoldText = true
            }
            val save = canvas.save()
            canvas.clipRect(10f, 0f, (payload.width - 10f).coerceAtLeast(12f), headerH)
            canvas.drawText(payload.title, 12f, headerH * 0.68f, titlePaint)
            canvas.restoreToCount(save)
        }
    }

    private fun drawConnector(
        canvas: Canvas,
        payload: ObjectPayload.ConnectorPayload,
        byId: Map<String, SceneObject>,
        preview: Map<String, AffineTransform>,
    ) {
        val resolved = if (preview.isEmpty()) byId else byId.mapValues { (id, obj) ->
            preview[id]?.let { obj.copy(transform = it) } ?: obj
        }
        val anchors = ObjectGeometry.connectorAnchors(payload, resolved) ?: return
        val (from, to) = anchors
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = payload.strokeWidth
            strokeCap = Paint.Cap.ROUND
            color = payload.colorArgb
            if (payload.dashed) {
                val d = (payload.strokeWidth * 3.2f).coerceAtLeast(8f)
                pathEffect = android.graphics.DashPathEffect(floatArrayOf(d, d * 0.7f), 0f)
            }
        }
        canvas.drawLine(from.first, from.second, to.first, to.second, linePaint)
        if (payload.showArrowHead) {
            drawArrowHead(canvas, from.first, from.second, to.first, to.second, payload.strokeWidth, payload.colorArgb)
            if (payload.bidirectional) {
                drawArrowHead(canvas, to.first, to.second, from.first, from.second, payload.strokeWidth, payload.colorArgb)
            }
        }
    }
}

internal fun AffineTransform.toAndroidMatrix(): Matrix = Matrix().apply {
    setValues(floatArrayOf(a, c, tx, b, d, ty, 0f, 0f, 1f))
}