package com.notebelle.export

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.notebelle.core.model.AffineTransform
import com.notebelle.core.model.Bounds
import com.notebelle.core.model.BrushType
import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.PageSetup
import com.notebelle.core.model.PaperColor
import com.notebelle.core.model.Scene
import com.notebelle.core.model.SceneObject
import com.notebelle.core.model.ShapeKind
import com.notebelle.core.model.StrokePattern
import com.notebelle.core.model.Template
import com.notebelle.core.model.TextAlignment
import com.notebelle.engine.document.AssetStore
import com.notebelle.engine.document.ObjectGeometry
import com.notebelle.engine.document.PageLayout
import com.notebelle.engine.pdf.PdfManager
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Calcolo pagine di esportazione + rasterizzatore offscreen thread-safe per
 * export Flattened PDF, PNG e anteprime di stampa. Non modifica mai gli asset
 * originali e ricicla sempre le bitmap temporanee.
 */
object ScenePageRasterizer {

    private const val DEFAULT_A4_W = 595f
    private const val DEFAULT_A4_H = 842f
    private const val MIN_INFINITE_DIM = 240f
    private const val INFINITE_MARGIN = 40f
    private const val MAX_RASTER_DIM_PX = 2480

    fun computeExportPages(scene: Scene, selectedPageIndices: Set<Int>? = null): List<ExportPageSpec> {
        val visible = visibleObjects(scene)

        // Canvas infinito: SEMPRE 1 pagina continua ritagliata attorno a TUTTO il contenuto reale
        // (+ margine pulito), senza forzare il formato A4 né spezzare in pagine.
        if (scene.canvasType == CanvasType.INFINITE) {
            if (visible.isEmpty()) {
                return listOf(ExportPageSpec(Bounds(0f, 0f, DEFAULT_A4_W, DEFAULT_A4_H)))
            }
            val byId = visible.associateBy { it.id }
            var minX = Float.POSITIVE_INFINITY
            var minY = Float.POSITIVE_INFINITY
            var maxX = Float.NEGATIVE_INFINITY
            var maxY = Float.NEGATIVE_INFINITY
            for (obj in visible) {
                val b = ObjectGeometry.boundsOf(obj, byId)
                minX = min(minX, b.minX)
                minY = min(minY, b.minY)
                maxX = max(maxX, b.maxX)
                maxY = max(maxY, b.maxY)
            }
            val contentW = (maxX - minX).coerceAtLeast(1f)
            val contentH = (maxY - minY).coerceAtLeast(1f)
            val w = max(MIN_INFINITE_DIM, contentW + INFINITE_MARGIN * 2f)
            val h = max(MIN_INFINITE_DIM, contentH + INFINITE_MARGIN * 2f)
            val padX = (w - contentW) / 2f
            val padY = (h - contentH) / 2f
            return listOf(
                ExportPageSpec(
                    Bounds(
                        minX = minX - padX,
                        minY = minY - padY,
                        maxX = maxX + padX,
                        maxY = maxY + padY,
                    ),
                ),
            )
        }

        val pdfPages = visible
            .filter { it.payload is ObjectPayload.PdfPagePayload }
            .sortedWith(compareBy<SceneObject> { it.transform.ty }.thenBy { it.transform.tx })

        val setup = scene.pageSetup ?: PageSetup()
        val cols = if (scene.gridColumns > 0) scene.gridColumns else 2
        val byId = visible.associateBy { it.id }
        var maxPageIdx = (scene.pageCount - 1).coerceAtLeast(0)
        for (obj in visible) {
            val b = ObjectGeometry.boundsOf(obj, byId)
            val idx = PageLayout.pageIndexAt(scene.pageLayoutMode, setup, b.maxX, b.maxY, cols)
            if (idx > maxPageIdx) maxPageIdx = idx
        }
        val allPages = (0..maxPageIdx).map { idx ->
            val rect = PageLayout.pageRect(scene.pageLayoutMode, setup, idx, cols)
            val matchingPdf = pdfPages.firstOrNull { obj ->
                val b = ObjectGeometry.boundsOf(obj, byId)
                val cx = (b.minX + b.maxX) / 2f
                val cy = (b.minY + b.maxY) / 2f
                cx >= rect.minX && cx <= rect.maxX && cy >= rect.minY && cy <= rect.maxY
            }
            if (matchingPdf != null) {
                val p = matchingPdf.payload as ObjectPayload.PdfPagePayload
                ExportPageSpec(
                    bounds = Bounds(
                        minX = matchingPdf.transform.tx,
                        minY = matchingPdf.transform.ty,
                        maxX = matchingPdf.transform.tx + p.width,
                        maxY = matchingPdf.transform.ty + p.height,
                    ),
                    sourcePdfAssetId = p.assetId,
                    sourcePdfPageIndex = p.pageIndex,
                )
            } else {
                ExportPageSpec(bounds = rect)
            }
        }

        val filter = selectedPageIndices?.takeIf { it.isNotEmpty() } ?: return allPages
        val filtered = allPages.filterIndexed { idx, _ -> idx in filter }
        return filtered.ifEmpty { allPages }
    }

    fun visibleObjects(scene: Scene): List<SceneObject> {
        val hiddenLayers = scene.layers.filterNot { it.visible }.mapTo(HashSet()) { it.id }
        return scene.objects
            .filter { !it.hidden && (it.layerId == null || it.layerId !in hiddenLayers) }
            .sortedBy { it.z }
    }

    fun paperBackgroundColor(paper: PaperColor): Int = when (paper) {
        PaperColor.WHITE -> 0xFFFFFFFF.toInt()
        PaperColor.BEIGE -> 0xFFF6F0E2.toInt()
        PaperColor.DARK -> 0xFF1E1E22.toInt()
    }

    fun templateLineColor(paper: PaperColor): Int = when (paper) {
        PaperColor.DARK -> 0xFF3A3A44.toInt()
        PaperColor.BEIGE -> 0xFFD9CDB8.toInt()
        PaperColor.WHITE -> 0xFFDCE2EB.toInt()
    }

    fun rasterizePage(
        scene: Scene,
        page: ExportPageSpec,
        assets: AssetStore,
        pdfManager: PdfManager,
        dpi: Int = 150,
        includeBackground: Boolean = true,
    ): Bitmap {
        val worldW = (page.bounds.maxX - page.bounds.minX).coerceAtLeast(1f)
        val worldH = (page.bounds.maxY - page.bounds.minY).coerceAtLeast(1f)
        val baseScale = dpi / 72f
        val clampScale = minOf(
            baseScale,
            MAX_RASTER_DIM_PX / worldW,
            MAX_RASTER_DIM_PX / worldH,
        ).coerceAtLeast(0.5f)
        val pxW = max(1, (worldW * clampScale).roundToInt())
        val pxH = max(1, (worldH * clampScale).roundToInt())

        val bitmap = Bitmap.createBitmap(pxW, pxH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(if (includeBackground) paperBackgroundColor(scene.paperColor) else 0xFFFFFFFF.toInt())

        canvas.save()
        canvas.scale(clampScale, clampScale)
        canvas.translate(-page.bounds.minX, -page.bounds.minY)

        // Sfondo template (solo se richiesto e non è pagina PDF pura)
        if (includeBackground && page.sourcePdfAssetId == null && scene.template != Template.BLANK) {
            drawTemplate(canvas, page.bounds, scene.template, scene.paperColor)
        }

        val visible = visibleObjects(scene)
        val byId = visible.associateBy { it.id }
        val darkPaper = includeBackground && scene.paperColor == PaperColor.DARK

        for (obj in visible) {
            val b = ObjectGeometry.boundsOf(obj, byId)
            if (!b.intersects(page.bounds)) continue
            drawObject(canvas, scene.documentId, obj, byId, assets, pdfManager, clampScale, darkPaper)
        }

        canvas.restore()
        return bitmap
    }

    /**
     * Ritaglia una regione arbitraria (rettangolo o poligono lazo) della scena — inclusi PDF,
     * tratti, forme, testo e immagini — in una bitmap PNG nitida pronta per Sticker / Libreria.
     */
    fun rasterizeRegion(
        scene: Scene,
        bounds: Bounds,
        assets: AssetStore,
        pdfManager: PdfManager,
        maxSidePx: Int = 1024,
        includePaperBackground: Boolean = false,
        clipPolygonWorld: List<Pair<Float, Float>>? = null,
    ): Bitmap? {
        val worldW = (bounds.maxX - bounds.minX).coerceAtLeast(1f)
        val worldH = (bounds.maxY - bounds.minY).coerceAtLeast(1f)
        if (worldW < 2f || worldH < 2f) return null
        val scale = minOf(
            2.5f,
            maxSidePx / worldW,
            maxSidePx / worldH,
        ).coerceAtLeast(0.5f)
        val pxW = max(1, (worldW * scale).roundToInt())
        val pxH = max(1, (worldH * scale).roundToInt())

        val bitmap = Bitmap.createBitmap(pxW, pxH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.save()
        canvas.scale(scale, scale)
        canvas.translate(-bounds.minX, -bounds.minY)

        if (!clipPolygonWorld.isNullOrEmpty() && clipPolygonWorld.size >= 3) {
            val clipPath = Path().apply {
                moveTo(clipPolygonWorld[0].first, clipPolygonWorld[0].second)
                for (i in 1 until clipPolygonWorld.size) {
                    lineTo(clipPolygonWorld[i].first, clipPolygonWorld[i].second)
                }
                close()
            }
            canvas.clipPath(clipPath)
        }

        if (includePaperBackground) {
            val bg = Paint().apply {
                color = paperBackgroundColor(scene.paperColor)
                style = Paint.Style.FILL
            }
            canvas.drawRect(bounds.minX, bounds.minY, bounds.maxX, bounds.maxY, bg)
        }

        val visible = visibleObjects(scene)
        val byId = visible.associateBy { it.id }
        val darkPaper = scene.paperColor == PaperColor.DARK
        for (obj in visible) {
            // Non include i nastri Study Tape nello sticker ritagliato
            if (obj.payload is ObjectPayload.TapePayload) continue
            val b = ObjectGeometry.boundsOf(obj, byId)
            if (!b.intersects(bounds)) continue
            drawObject(canvas, scene.documentId, obj, byId, assets, pdfManager, scale, darkPaper)
        }
        canvas.restore()
        return bitmap
    }

    /**
     * Genera una miniatura veloce (~480x320) della prima parte reale della nota per
     * la copertina di default in Home. Ritorna null se la scena è vuota.
     */
    fun generateCoverThumbnail(
        scene: Scene,
        assets: AssetStore,
        pdfManager: PdfManager,
        targetWidthPx: Int = 480,
        targetHeightPx: Int = 300,
    ): Bitmap? {
        val visible = visibleObjects(scene)
        if (visible.isEmpty()) return null
        val firstPage = computeExportPages(scene).firstOrNull() ?: return null
        val worldW = (firstPage.bounds.maxX - firstPage.bounds.minX).coerceAtLeast(1f)
        val worldH = (firstPage.bounds.maxY - firstPage.bounds.minY).coerceAtLeast(1f)
        val aspect = targetHeightPx.toFloat() / targetWidthPx.toFloat()
        // Ritaglia la porzione superiore del foglio reale (come una copertina/anteprima in Home)
        val cropH = min(worldH, worldW * aspect * 1.15f)
        val cropSpec = firstPage.copy(
            bounds = Bounds(
                minX = firstPage.bounds.minX,
                minY = firstPage.bounds.minY,
                maxX = firstPage.bounds.maxX,
                maxY = firstPage.bounds.minY + cropH,
            ),
        )
        val scale = (targetWidthPx / worldW).coerceIn(0.15f, 2f)
        val pxW = max(1, (worldW * scale).roundToInt()).coerceAtMost(targetWidthPx)
        val pxH = max(1, (cropH * scale).roundToInt()).coerceAtMost(targetHeightPx * 2)

        val bitmap = Bitmap.createBitmap(pxW, pxH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(paperBackgroundColor(scene.paperColor))
        canvas.save()
        canvas.scale(scale, scale)
        canvas.translate(-cropSpec.bounds.minX, -cropSpec.bounds.minY)
        if (cropSpec.sourcePdfAssetId == null && scene.template != Template.BLANK) {
            drawTemplate(canvas, cropSpec.bounds, scene.template, scene.paperColor)
        }
        val byId = visible.associateBy { it.id }
        val darkPaper = scene.paperColor == PaperColor.DARK
        for (obj in visible) {
            val b = ObjectGeometry.boundsOf(obj, byId)
            if (!b.intersects(cropSpec.bounds)) continue
            drawObject(canvas, scene.documentId, obj, byId, assets, pdfManager, scale, darkPaper)
        }
        canvas.restore()
        return bitmap
    }

    private fun drawTemplate(canvas: Canvas, rect: Bounds, template: Template, paper: PaperColor) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = templateLineColor(paper)
            strokeWidth = 0.8f
            style = Paint.Style.STROKE
        }
        val step = when (template) {
            Template.WIDE_SHEET -> 36f
            Template.RULED -> 26f
            Template.GRID -> 24f
            Template.DOTS -> 24f
            Template.ISOMETRIC -> 32f
            Template.STAFF -> 10f
            else -> return
        }
        when (template) {
            Template.RULED, Template.WIDE_SHEET -> {
                var y = rect.minY + step
                while (y < rect.maxY) {
                    canvas.drawLine(rect.minX, y, rect.maxX, y, paint)
                    y += step
                }
            }
            Template.GRID -> {
                var x = rect.minX + step
                while (x < rect.maxX) {
                    canvas.drawLine(x, rect.minY, x, rect.maxY, paint)
                    x += step
                }
                var y = rect.minY + step
                while (y < rect.maxY) {
                    canvas.drawLine(rect.minX, y, rect.maxX, y, paint)
                    y += step
                }
            }
            Template.DOTS -> {
                paint.style = Paint.Style.FILL
                var y = rect.minY + step
                while (y < rect.maxY) {
                    var x = rect.minX + step
                    while (x < rect.maxX) {
                        canvas.drawCircle(x, y, 1.2f, paint)
                        x += step
                    }
                    y += step
                }
            }
            Template.ISOMETRIC -> {
                val dx = step
                val dy = (step * 0.57735027f)
                var x = rect.minX
                while (x <= rect.maxX) {
                    canvas.drawLine(x, rect.minY, x, rect.maxY, paint)
                    x += dx
                }
                val h = rect.maxY - rect.minY
                val span = rect.maxX - rect.minX
                var y0 = rect.minY - span * 0.57735027f
                while (y0 <= rect.maxY + span * 0.57735027f) {
                    canvas.drawLine(rect.minX, y0, rect.maxX, y0 + span * 0.57735027f, paint)
                    canvas.drawLine(rect.minX, y0 + h * 0.5f, rect.maxX, y0 + h * 0.5f - span * 0.57735027f, paint)
                    y0 += dy * 2f
                }
            }
            Template.STAFF -> {
                val groupStride = step * 9f
                var base = rect.minY + step * 3f
                while (base + step * 4f < rect.maxY) {
                    for (line in 0 until 5) {
                        val y = base + line * step
                        canvas.drawLine(rect.minX + 18f, y, rect.maxX - 18f, y, paint)
                    }
                    base += groupStride
                }
            }
            else -> Unit
        }
    }

    private fun drawObject(
        canvas: Canvas,
        docId: String,
        obj: SceneObject,
        byId: Map<String, SceneObject>,
        assets: AssetStore,
        pdfManager: PdfManager,
        scale: Float,
        darkPaper: Boolean,
    ) {
        when (val p = obj.payload) {
            is ObjectPayload.PdfPagePayload -> {
                val file = runCatching { assets.file(docId, p.assetId) }.getOrNull() ?: return
                val handle = pdfManager.handle(p.assetId, file) ?: return
                val targetW = max(1, (p.width * scale).roundToInt()).coerceAtMost(MAX_RASTER_DIM_PX)
                val rendered = runCatching { handle.renderPage(p.pageIndex, targetW) }.getOrNull() ?: return
                try {
                    canvas.save()
                    canvas.concat(obj.transform.toMatrix())
                    canvas.drawBitmap(rendered, null, RectF(0f, 0f, p.width, p.height), Paint(Paint.FILTER_BITMAP_FLAG))
                    canvas.restore()
                } finally {
                    if (!rendered.isRecycled) rendered.recycle()
                }
            }
            is ObjectPayload.ImagePayload -> {
                val file = runCatching { assets.file(docId, p.assetId) }.getOrNull() ?: return
                val bmp = runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull() ?: return
                try {
                    canvas.save()
                    canvas.concat(obj.transform.toMatrix())
                    canvas.drawBitmap(bmp, null, RectF(0f, 0f, p.width, p.height), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                    canvas.restore()
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
            }
            is ObjectPayload.StrokePayload -> {
                canvas.save()
                canvas.concat(obj.transform.toMatrix())
                drawStroke(canvas, p)
                canvas.restore()
            }
            is ObjectPayload.ShapePayload -> {
                canvas.save()
                canvas.concat(obj.transform.toMatrix())
                drawShape(canvas, p)
                canvas.restore()
            }
            is ObjectPayload.TextPayload -> {
                canvas.save()
                canvas.concat(obj.transform.toMatrix())
                drawText(canvas, p)
                canvas.restore()
            }
            is ObjectPayload.TablePayload -> {
                canvas.save()
                canvas.concat(obj.transform.toMatrix())
                drawTable(canvas, p, darkPaper)
                canvas.restore()
            }
            is ObjectPayload.FramePayload -> {
                canvas.save()
                canvas.concat(obj.transform.toMatrix())
                drawFrame(canvas, p)
                canvas.restore()
            }
            is ObjectPayload.ConnectorPayload -> {
                val anchors = ObjectGeometry.connectorAnchors(p, byId) ?: return
                val (fromPt, toPt) = anchors
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = p.colorArgb
                    strokeWidth = p.strokeWidth
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND
                    if (p.dashed) {
                        val d = (p.strokeWidth * 3.2f).coerceAtLeast(8f)
                        pathEffect = android.graphics.DashPathEffect(floatArrayOf(d, d * 0.7f), 0f)
                    }
                }
                canvas.drawLine(fromPt.first, fromPt.second, toPt.first, toPt.second, paint)
                if (p.showArrowHead) {
                    val headPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = p.colorArgb
                        strokeWidth = p.strokeWidth
                        style = Paint.Style.STROKE
                        strokeCap = Paint.Cap.ROUND
                    }
                    fun drawHead(x0: Float, y0: Float, x1: Float, y1: Float) {
                        val angle = kotlin.math.atan2((y1 - y0).toDouble(), (x1 - x0).toDouble())
                        val headLen = (p.strokeWidth * 4f).coerceIn(10f, 26f)
                        val spread = Math.toRadians(28.0)
                        val ax1 = x1 - (headLen * kotlin.math.cos(angle - spread)).toFloat()
                        val ay1 = y1 - (headLen * kotlin.math.sin(angle - spread)).toFloat()
                        val ax2 = x1 - (headLen * kotlin.math.cos(angle + spread)).toFloat()
                        val ay2 = y1 - (headLen * kotlin.math.sin(angle + spread)).toFloat()
                        canvas.drawLine(x1, y1, ax1, ay1, headPaint)
                        canvas.drawLine(x1, y1, ax2, ay2, headPaint)
                    }
                    drawHead(fromPt.first, fromPt.second, toPt.first, toPt.second)
                    if (p.bidirectional) {
                        drawHead(toPt.first, toPt.second, fromPt.first, fromPt.second)
                    }
                }
            }
            is ObjectPayload.TapePayload -> {
                canvas.save()
                canvas.concat(obj.transform.toMatrix())
                drawTape(canvas, p)
                canvas.restore()
            }
            is ObjectPayload.FormulaPayload -> {
                canvas.save()
                canvas.concat(obj.transform.toMatrix())
                LatexFormulaRenderer.drawIntoLocalBox(
                    context = null,
                    canvas = canvas,
                    latex = p.latex,
                    fontSize = p.fontSize,
                    colorArgb = p.colorArgb,
                    width = p.width,
                    height = p.height,
                )
                canvas.restore()
            }
        }
    }

    private fun drawStroke(canvas: Canvas, payload: ObjectPayload.StrokePayload) {
        val stroke = payload.stroke
        val pts = stroke.points
        if (pts.isEmpty()) return
        val effectiveOpacity = if (stroke.brush.type == BrushType.HIGHLIGHTER) {
            stroke.brush.opacity.coerceAtMost(0.45f)
        } else {
            stroke.brush.opacity
        }
        val alpha = (effectiveOpacity * 255f).toInt().coerceIn(0, 255)
        val argb = (stroke.brush.colorArgb and 0x00FFFFFF) or (alpha shl 24)
        val baseW = stroke.brush.size.coerceAtLeast(1f)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = argb
            style = Paint.Style.STROKE
            strokeWidth = baseW
            strokeCap = if (stroke.brush.type == BrushType.HIGHLIGHTER) Paint.Cap.SQUARE else Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        if (pts.size == 1) {
            paint.style = Paint.Style.FILL
            canvas.drawCircle(pts[0].x, pts[0].y, baseW * 0.5f, paint)
            return
        }

        when (stroke.brush.pattern) {
            StrokePattern.DASHED -> {
                paint.pathEffect = DashPathEffect(floatArrayOf(baseW * 3.0f, baseW * 2.0f), 0f)
                canvas.drawPath(buildSmoothPath(pts), paint)
            }
            StrokePattern.DOTTED -> {
                paint.pathEffect = DashPathEffect(floatArrayOf(0.4f, baseW * 2.1f), 0f)
                canvas.drawPath(buildSmoothPath(pts), paint)
            }
            StrokePattern.FOUNTAIN -> {
                val nibAngle = (PI / 4.0).toFloat()
                for (i in 1 until pts.size) {
                    val a = pts[i - 1]
                    val b = pts[i]
                    val segAngle = atan2((b.y - a.y).toDouble(), (b.x - a.x).toDouble()).toFloat()
                    val angleFactor = 0.30f + 1.05f * abs(sin((segAngle - nibAngle).toDouble())).toFloat()
                    val pFactor = if (b.pressure >= 0f) (0.55f + 0.75f * b.pressure.coerceIn(0f, 1f)) else 1.0f
                    paint.strokeWidth = (baseW * angleFactor * pFactor).coerceIn(baseW * 0.25f, baseW * 2.1f)
                    canvas.drawLine(a.x, a.y, b.x, b.y, paint)
                }
            }
            StrokePattern.SOLID -> {
                canvas.drawPath(buildSmoothPath(pts), paint)
            }
        }
    }

    private fun buildSmoothPath(pts: List<com.notebelle.core.model.StrokePoint>): Path = Path().apply {
        moveTo(pts[0].x, pts[0].y)
        for (i in 1 until pts.size - 1) {
            val midX = (pts[i].x + pts[i + 1].x) * 0.5f
            val midY = (pts[i].y + pts[i + 1].y) * 0.5f
            quadTo(pts[i].x, pts[i].y, midX, midY)
        }
        lineTo(pts.last().x, pts.last().y)
    }

    private fun drawShape(canvas: Canvas, p: ObjectPayload.ShapePayload) {
        val fillPaint = p.fillColorArgb?.let { c ->
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = c
                style = Paint.Style.FILL
            }
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = p.strokeColorArgb
            strokeWidth = p.strokeWidth.coerceAtLeast(1f)
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            if (p.dashed) {
                val w = p.strokeWidth.coerceAtLeast(1.5f)
                pathEffect = DashPathEffect(floatArrayOf(w * 3.2f, w * 2.2f), 0f)
            }
        }
        when (p.kind) {
            ShapeKind.RECT -> {
                val r = RectF(0f, 0f, p.width, p.height)
                fillPaint?.let { canvas.drawRect(r, it) }
                canvas.drawRect(r, strokePaint)
            }
            ShapeKind.ELLIPSE -> {
                val r = RectF(0f, 0f, p.width, p.height)
                fillPaint?.let { canvas.drawOval(r, it) }
                canvas.drawOval(r, strokePaint)
            }
            ShapeKind.LINE -> {
                canvas.drawLine(0f, 0f, p.width, p.height, strokePaint)
            }
            ShapeKind.ARROW -> {
                canvas.drawLine(0f, 0f, p.width, p.height, strokePaint)
                val angle = atan2(p.height.toDouble(), p.width.toDouble())
                val head = max(10f, p.strokeWidth * 3.5f)
                val x1 = p.width - (head * cos(angle - PI / 6.0)).toFloat()
                val y1 = p.height - (head * sin(angle - PI / 6.0)).toFloat()
                val x2 = p.width - (head * cos(angle + PI / 6.0)).toFloat()
                val y2 = p.height - (head * sin(angle + PI / 6.0)).toFloat()
                canvas.drawLine(p.width, p.height, x1, y1, strokePaint)
                canvas.drawLine(p.width, p.height, x2, y2, strokePaint)
            }
            ShapeKind.TRIANGLE -> {
                val path = Path().apply {
                    moveTo(p.width / 2f, 0f)
                    lineTo(p.width, p.height)
                    lineTo(0f, p.height)
                    close()
                }
                fillPaint?.let { canvas.drawPath(path, it) }
                canvas.drawPath(path, strokePaint)
            }
            ShapeKind.DIAMOND -> {
                val path = Path().apply {
                    moveTo(p.width / 2f, 0f)
                    lineTo(p.width, p.height / 2f)
                    lineTo(p.width / 2f, p.height)
                    lineTo(0f, p.height / 2f)
                    close()
                }
                fillPaint?.let { canvas.drawPath(path, it) }
                canvas.drawPath(path, strokePaint)
            }
            ShapeKind.POLYLINE -> {
                val verts = if (p.points.size >= 2) p.points else listOf(
                    Pair(p.width * 0.25f, 0f), Pair(p.width * 0.75f, 0f), Pair(p.width, p.height * 0.5f),
                    Pair(p.width * 0.75f, p.height), Pair(p.width * 0.25f, p.height), Pair(0f, p.height * 0.5f),
                )
                val path = Path().apply {
                    moveTo(verts[0].first, verts[0].second)
                    for (i in 1 until verts.size) lineTo(verts[i].first, verts[i].second)
                    if (p.points.size < 2 || fillPaint != null) close()
                }
                fillPaint?.let { canvas.drawPath(path, it) }
                canvas.drawPath(path, strokePaint)
            }
        }
    }

    private fun drawText(canvas: Canvas, p: ObjectPayload.TextPayload) {
        val style = when {
            p.bold && p.italic -> Typeface.BOLD_ITALIC
            p.bold -> Typeface.BOLD
            p.italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = p.colorArgb
            textSize = p.fontSize
            typeface = Typeface.create(Typeface.SANS_SERIF, style)
            isUnderlineText = p.underline
        }
        val align = when (p.alignment) {
            TextAlignment.LEFT -> Layout.Alignment.ALIGN_NORMAL
            TextAlignment.CENTER -> Layout.Alignment.ALIGN_CENTER
            TextAlignment.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
        }
        val widthPx = max(1, ceil(p.width).toInt())
        val layout = StaticLayout.Builder.obtain(p.text, 0, p.text.length, paint, widthPx)
            .setAlignment(align)
            .setLineSpacing(0f, 1.25f)
            .setIncludePad(false)
            .build()
        layout.draw(canvas)
    }

    private fun drawTable(canvas: Canvas, p: ObjectPayload.TablePayload, darkPaper: Boolean) {
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (darkPaper) 0xFF6B7280.toInt() else 0xFF94A3B8.toInt()
            strokeWidth = 1.2f
            style = Paint.Style.STROKE
        }
        val totalW = p.cols * p.cellWidth
        val totalH = p.rows * p.cellHeight
        canvas.drawRect(0f, 0f, totalW, totalH, stroke)
        for (c in 1 until p.cols) {
            val x = c * p.cellWidth
            canvas.drawLine(x, 0f, x, totalH, stroke)
        }
        for (r in 1 until p.rows) {
            val y = r * p.cellHeight
            canvas.drawLine(0f, y, totalW, y, stroke)
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (darkPaper) 0xFFE5E7EB.toInt() else 0xFF1E293B.toInt()
            textSize = 14f
        }
        for (r in 0 until p.rows) {
            for (c in 0 until p.cols) {
                val cell = p.cells.getOrNull(r * p.cols + c).orEmpty()
                if (cell.isNotBlank()) {
                    canvas.drawText(cell, c * p.cellWidth + 6f, r * p.cellHeight + 20f, textPaint)
                }
            }
        }
    }

    private fun drawFrame(canvas: Canvas, p: ObjectPayload.FramePayload) {
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = p.colorArgb
            strokeWidth = 1.5f
            style = Paint.Style.STROKE
        }
        canvas.drawRoundRect(RectF(0f, 0f, p.width, p.height), 8f, 8f, stroke)
        if (p.title.isNotBlank()) {
            val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = p.colorArgb
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
            }
            canvas.drawText(p.title, 8f, -6f, tp)
        }
    }

    private fun drawTape(canvas: Canvas, p: ObjectPayload.TapePayload) {
        val rect = RectF(0f, 0f, p.width, p.height)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = p.colorArgb
            alpha = if (p.revealed) 46 else 245
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(rect, 4f, 4f, fill)
        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = p.colorArgb
            alpha = if (p.revealed) 180 else 255
            strokeWidth = 1.5f
            style = Paint.Style.STROKE
        }
        canvas.drawRoundRect(rect, 4f, 4f, border)
    }

    private fun AffineTransform.toMatrix(): Matrix = Matrix().apply {
        setValues(floatArrayOf(a, c, tx, b, d, ty, 0f, 0f, 1f))
    }
}
