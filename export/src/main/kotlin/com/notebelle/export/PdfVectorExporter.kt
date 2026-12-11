package com.notebelle.export

import android.content.Context
import android.graphics.BitmapFactory
import com.notebelle.core.model.AffineTransform
import com.notebelle.core.model.Bounds
import com.notebelle.core.model.BrushType
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.Scene
import com.notebelle.core.model.SceneObject
import com.notebelle.core.model.ShapeKind
import com.notebelle.core.model.StrokePattern
import com.notebelle.core.model.Template
import com.notebelle.engine.document.AssetStore
import com.notebelle.engine.document.ObjectGeometry
import com.notebelle.engine.pdf.PdfManager
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Esportatore PDF vettoriale (Original) e appiattito (Flattened) basato su PdfBox.
 *
 * - Modalità [PdfExportMode.ORIGINAL_VECTOR]: conserva intatte le pagine PDF originali
 *   (aprendo gli asset in sola lettura, senza mai alterarli su disco) e sovrappone
 *   tratti, forme, testi e immagini come veri operatori PDF vettoriali.
 * - Modalità [PdfExportMode.FLATTENED]: rasterizza ogni pagina a DPI elevati e incorpora
 *   il risultato in un PDF pulito ad alta compatibilità.
 */
object PdfVectorExporter {

    fun exportPdf(
        context: Context,
        scene: Scene,
        assets: AssetStore,
        pdfManager: PdfManager,
        output: OutputStream,
        mode: PdfExportMode = PdfExportMode.ORIGINAL_VECTOR,
        flattenDpi: Int = 150,
        includeBackground: Boolean = true,
        selectedPageIndices: Set<Int>? = null,
    ): ExportResult {
        runCatching { PDFBoxResourceLoader.init(context.applicationContext) }
        val pages = ScenePageRasterizer.computeExportPages(scene, selectedPageIndices)
        val outDoc = PDDocument()
        val openedSourcePdfs = LinkedHashMap<String, PDDocument>()

        try {
            when (mode) {
                PdfExportMode.ORIGINAL_VECTOR -> {
                    val visible = ScenePageRasterizer.visibleObjects(scene)
                    val byId = visible.associateBy { it.id }

                    for (spec in pages) {
                        val importedPage: PDPage? = spec.sourcePdfAssetId?.let { assetId ->
                            val idx = spec.sourcePdfPageIndex ?: return@let null
                            runCatching {
                                val srcDoc = openedSourcePdfs.getOrPut(assetId) {
                                    PDDocument.load(assets.file(scene.documentId, assetId))
                                }
                                if (idx in 0 until srcDoc.numberOfPages) {
                                    outDoc.importPage(srcDoc.getPage(idx))
                                } else {
                                    null
                                }
                            }.getOrNull()
                        }
                        // Se questa pagina aveva un PDF sorgente ma non è stato possibile importarlo
                        // in modalità vettoriale (es. PDF protetto/non ammesso), fallback automatico
                        // ad alta qualità (250 DPI) per questa pagina!
                        if (spec.sourcePdfAssetId != null && importedPage == null) {
                            val specW = (spec.bounds.maxX - spec.bounds.minX).coerceAtLeast(1f)
                            val specH = (spec.bounds.maxY - spec.bounds.minY).coerceAtLeast(1f)
                            val fallbackPage = PDPage(PDRectangle(specW, specH)).also { outDoc.addPage(it) }
                            val bmp = ScenePageRasterizer.rasterizePage(
                                scene = scene,
                                page = spec,
                                assets = assets,
                                pdfManager = pdfManager,
                                dpi = 250,
                                includeBackground = includeBackground,
                            )
                            try {
                                val pdImage = JPEGFactory.createFromImage(outDoc, bmp, 0.92f)
                                PDPageContentStream(outDoc, fallbackPage).use { cs ->
                                    cs.drawImage(pdImage, 0f, 0f, fallbackPage.mediaBox.width, fallbackPage.mediaBox.height)
                                }
                            } finally {
                                if (!bmp.isRecycled) bmp.recycle()
                            }
                            continue
                        }

                        val specW = (spec.bounds.maxX - spec.bounds.minX).coerceAtLeast(1f)
                        val specH = (spec.bounds.maxY - spec.bounds.minY).coerceAtLeast(1f)
                        val pdPage = importedPage ?: PDPage(
                            PDRectangle(specW, specH),
                        ).also { outDoc.addPage(it) }

                        val crop = pdPage.cropBox ?: pdPage.mediaBox
                        val pdfW = crop.width.coerceAtLeast(1f)
                        val pdfH = crop.height.coerceAtLeast(1f)
                        val scaleX = pdfW / specW
                        val scaleY = pdfH / specH
                        val appendMode = if (importedPage != null) {
                            PDPageContentStream.AppendMode.APPEND
                        } else {
                            PDPageContentStream.AppendMode.OVERWRITE
                        }

                        PDPageContentStream(outDoc, pdPage, appendMode, true, true).use { cs ->
                            if (importedPage == null && includeBackground) {
                                drawPaperAndTemplateVector(cs, scene, spec.bounds, pdfW, pdfH, scaleX, scaleY)
                            }
                            for (obj in visible) {
                                // Se siamo in una pagina PDF dedicata, il PDF è già la base;
                                // su canvas infinito disegniamo anche eventuali pagine PDF incorporate!
                                if (obj.payload is ObjectPayload.PdfPagePayload && importedPage != null) continue
                                val b = ObjectGeometry.boundsOf(obj, byId)
                                if (!b.intersects(spec.bounds)) continue
                                drawObjectVector(
                                    outDoc = outDoc,
                                    cs = cs,
                                    docId = scene.documentId,
                                    obj = obj,
                                    byId = byId,
                                    assets = assets,
                                    pdfManager = pdfManager,
                                    pageBounds = spec.bounds,
                                    pdfH = pdfH,
                                    scaleX = scaleX,
                                    scaleY = scaleY,
                                )
                            }
                        }
                    }
                }

                PdfExportMode.FLATTENED -> {
                    for (spec in pages) {
                        val specW = (spec.bounds.maxX - spec.bounds.minX).coerceAtLeast(1f)
                        val specH = (spec.bounds.maxY - spec.bounds.minY).coerceAtLeast(1f)
                        val pdPage = PDPage(
                            PDRectangle(specW, specH),
                        )
                        outDoc.addPage(pdPage)
                        val bmp = ScenePageRasterizer.rasterizePage(
                            scene = scene,
                            page = spec,
                            assets = assets,
                            pdfManager = pdfManager,
                            dpi = flattenDpi,
                            includeBackground = includeBackground,
                        )
                        try {
                            val pdImage = JPEGFactory.createFromImage(outDoc, bmp, 0.90f)
                            PDPageContentStream(outDoc, pdPage).use { cs ->
                                cs.drawImage(pdImage, 0f, 0f, pdPage.mediaBox.width, pdPage.mediaBox.height)
                            }
                        } finally {
                            if (!bmp.isRecycled) bmp.recycle()
                        }
                    }
                }
            }

            var written = 0L
            val countingOut = object : OutputStream() {
                override fun write(b: Int) { output.write(b); written++ }
                override fun write(b: ByteArray, off: Int, len: Int) { output.write(b, off, len); written += len }
                override fun flush() { output.flush() }
            }
            outDoc.save(countingOut)
            output.flush()
            return ExportResult(
                bytesWritten = written,
                pageCount = outDoc.numberOfPages,
                mimeType = "application/pdf",
            )
        } finally {
            runCatching { outDoc.close() }
            openedSourcePdfs.values.forEach { runCatching { it.close() } }
        }
    }

    private fun drawPaperAndTemplateVector(
        cs: PDPageContentStream,
        scene: Scene,
        bounds: Bounds,
        pdfW: Float,
        pdfH: Float,
        scaleX: Float,
        scaleY: Float,
    ) {
        val bg = ScenePageRasterizer.paperBackgroundColor(scene.paperColor)
        cs.setNonStrokingColor(red(bg), green(bg), blue(bg))
        cs.addRect(0f, 0f, pdfW, pdfH)
        cs.fill()

        if (scene.template == Template.BLANK) return
        val step = when (scene.template) {
            Template.WIDE_SHEET -> 36f
            Template.RULED -> 26f
            Template.GRID -> 24f
            Template.DOTS -> 24f
            Template.ISOMETRIC -> 32f
            Template.STAFF -> 10f
            else -> return
        }
        val lc = ScenePageRasterizer.templateLineColor(scene.paperColor)
        cs.setStrokingColor(red(lc), green(lc), blue(lc))
        cs.setLineWidth(0.75f)
        when (scene.template) {
            Template.RULED, Template.WIDE_SHEET -> {
                var y = bounds.minY + step
                while (y < bounds.maxY) {
                    val py = pdfH - (y - bounds.minY) * scaleY
                    cs.moveTo(0f, py)
                    cs.lineTo(pdfW, py)
                    cs.stroke()
                    y += step
                }
            }
            Template.GRID -> {
                var x = bounds.minX + step
                while (x < bounds.maxX) {
                    val px = (x - bounds.minX) * scaleX
                    cs.moveTo(px, 0f)
                    cs.lineTo(px, pdfH)
                    cs.stroke()
                    x += step
                }
                var y = bounds.minY + step
                while (y < bounds.maxY) {
                    val py = pdfH - (y - bounds.minY) * scaleY
                    cs.moveTo(0f, py)
                    cs.lineTo(pdfW, py)
                    cs.stroke()
                    y += step
                }
            }
            Template.DOTS -> {
                cs.setNonStrokingColor(red(lc), green(lc), blue(lc))
                var y = bounds.minY + step
                while (y < bounds.maxY) {
                    val py = pdfH - (y - bounds.minY) * scaleY
                    var x = bounds.minX + step
                    while (x < bounds.maxX) {
                        val px = (x - bounds.minX) * scaleX
                        cs.addRect(px - 0.8f, py - 0.8f, 1.6f, 1.6f)
                        x += step
                    }
                    cs.fill()
                    y += step
                }
            }
            Template.STAFF -> {
                val groupStride = step * 9f
                var base = bounds.minY + step * 3f
                while (base + step * 4f < bounds.maxY) {
                    for (line in 0 until 5) {
                        val py = pdfH - (base + line * step - bounds.minY) * scaleY
                        cs.moveTo(14f, py); cs.lineTo(pdfW - 14f, py); cs.stroke()
                    }
                    base += groupStride
                }
            }
            Template.ISOMETRIC -> {
                var x = bounds.minX
                while (x <= bounds.maxX) {
                    val px = (x - bounds.minX) * scaleX
                    cs.moveTo(px, 0f); cs.lineTo(px, pdfH); cs.stroke()
                    x += step
                }
                val dy = step * 0.57735027f * 2f
                val span = bounds.maxX - bounds.minX
                var y0 = bounds.minY - span * 0.57735027f
                while (y0 <= bounds.maxY + span * 0.57735027f) {
                    val py0 = pdfH - (y0 - bounds.minY) * scaleY
                    val py1 = pdfH - (y0 + span * 0.57735027f - bounds.minY) * scaleY
                    cs.moveTo(0f, py0); cs.lineTo(pdfW, py1); cs.stroke()
                    val py2 = pdfH - (y0 - span * 0.57735027f - bounds.minY) * scaleY
                    cs.moveTo(0f, py0); cs.lineTo(pdfW, py2); cs.stroke()
                    y0 += dy
                }
            }
            else -> Unit
        }
    }

    private fun drawObjectVector(
        outDoc: PDDocument,
        cs: PDPageContentStream,
        docId: String,
        obj: SceneObject,
        byId: Map<String, SceneObject>,
        assets: AssetStore,
        pdfManager: PdfManager,
        pageBounds: Bounds,
        pdfH: Float,
        scaleX: Float,
        scaleY: Float,
    ) {
        fun mapX(wx: Float) = (wx - pageBounds.minX) * scaleX
        fun mapY(wy: Float) = pdfH - (wy - pageBounds.minY) * scaleY
        fun mapPoint(lx: Float, ly: Float, t: AffineTransform): Pair<Float, Float> {
            val wx = t.applyX(lx, ly)
            val wy = t.applyY(lx, ly)
            return mapX(wx) to mapY(wy)
        }

        val scaleAvg = (scaleX + scaleY) * 0.5f

        when (val p = obj.payload) {
            is ObjectPayload.StrokePayload -> {
                val stroke = p.stroke
                val pts = stroke.points
                if (pts.isEmpty()) return
                val opacity = if (stroke.brush.type == BrushType.HIGHLIGHTER) {
                    stroke.brush.opacity.coerceAtMost(0.45f)
                } else {
                    stroke.brush.opacity
                }
                val baseW = (stroke.brush.size * scaleAvg).coerceAtLeast(0.75f)
                cs.saveGraphicsState()
                if (opacity < 0.99f) {
                    val gs = PDExtendedGraphicsState().apply {
                        strokingAlphaConstant = opacity
                        nonStrokingAlphaConstant = opacity
                    }
                    cs.setGraphicsStateParameters(gs)
                }
                cs.setStrokingColor(red(stroke.brush.colorArgb), green(stroke.brush.colorArgb), blue(stroke.brush.colorArgb))
                cs.setLineCapStyle(if (stroke.brush.type == BrushType.HIGHLIGHTER) 2 else 1) // 1 = round, 2 = square
                cs.setLineJoinStyle(1) // round

                when (stroke.brush.pattern) {
                    StrokePattern.DASHED -> cs.setLineDashPattern(floatArrayOf(baseW * 3f, baseW * 2f), 0f)
                    StrokePattern.DOTTED -> cs.setLineDashPattern(floatArrayOf(0.8f, baseW * 2.1f), 0f)
                    else -> Unit
                }

                if (pts.size == 1) {
                    val (px, py) = mapPoint(pts[0].x, pts[0].y, obj.transform)
                    cs.setLineWidth(baseW)
                    cs.moveTo(px, py)
                    cs.lineTo(px + 0.1f, py + 0.1f)
                    cs.stroke()
                } else if (stroke.brush.pattern == StrokePattern.FOUNTAIN) {
                    val nibAngle = (PI / 4.0).toFloat()
                    for (i in 1 until pts.size) {
                        val a = pts[i - 1]
                        val b = pts[i]
                        val (ax, ay) = mapPoint(a.x, a.y, obj.transform)
                        val (bx, by) = mapPoint(b.x, b.y, obj.transform)
                        val segAngle = atan2((b.y - a.y).toDouble(), (b.x - a.x).toDouble()).toFloat()
                        val angleFactor = 0.30f + 1.05f * abs(sin((segAngle - nibAngle).toDouble())).toFloat()
                        val pFactor = if (b.pressure >= 0f) (0.55f + 0.75f * b.pressure.coerceIn(0f, 1f)) else 1.0f
                        cs.setLineWidth((baseW * angleFactor * pFactor).coerceIn(baseW * 0.25f, baseW * 2.1f))
                        cs.moveTo(ax, ay)
                        cs.lineTo(bx, by)
                        cs.stroke()
                    }
                } else {
                    cs.setLineWidth(baseW)
                    val (sx, sy) = mapPoint(pts[0].x, pts[0].y, obj.transform)
                    cs.moveTo(sx, sy)
                    for (i in 1 until pts.size) {
                        val (px, py) = mapPoint(pts[i].x, pts[i].y, obj.transform)
                        cs.lineTo(px, py)
                    }
                    cs.stroke()
                }
                cs.restoreGraphicsState()
            }

            is ObjectPayload.ShapePayload -> {
                cs.saveGraphicsState()
                cs.setStrokingColor(red(p.strokeColorArgb), green(p.strokeColorArgb), blue(p.strokeColorArgb))
                cs.setLineWidth((p.strokeWidth * scaleAvg).coerceAtLeast(0.75f))
                cs.setLineCapStyle(1)
                cs.setLineJoinStyle(1)
                if (p.dashed) {
                    val dw = (p.strokeWidth * scaleAvg).coerceAtLeast(1.5f)
                    cs.setLineDashPattern(floatArrayOf(dw * 3.2f, dw * 2.2f), 0f)
                }
                val fill = p.fillColorArgb
                if (fill != null) {
                    cs.setNonStrokingColor(red(fill), green(fill), blue(fill))
                }
                when (p.kind) {
                    ShapeKind.RECT -> {
                        val (x0, y0) = mapPoint(0f, 0f, obj.transform)
                        val (x1, y1) = mapPoint(p.width, 0f, obj.transform)
                        val (x2, y2) = mapPoint(p.width, p.height, obj.transform)
                        val (x3, y3) = mapPoint(0f, p.height, obj.transform)
                        cs.moveTo(x0, y0); cs.lineTo(x1, y1); cs.lineTo(x2, y2); cs.lineTo(x3, y3); cs.closePath()
                        if (fill != null) cs.fillAndStroke() else cs.stroke()
                    }
                    ShapeKind.ELLIPSE -> {
                        val steps = 36
                        val rx = p.width / 2f
                        val ry = p.height / 2f
                        for (i in 0..steps) {
                            val theta = 2.0 * PI * i / steps
                            val (px, py) = mapPoint(
                                rx + (rx * cos(theta)).toFloat(),
                                ry + (ry * sin(theta)).toFloat(),
                                obj.transform,
                            )
                            if (i == 0) cs.moveTo(px, py) else cs.lineTo(px, py)
                        }
                        cs.closePath()
                        if (fill != null) cs.fillAndStroke() else cs.stroke()
                    }
                    ShapeKind.LINE -> {
                        val (x0, y0) = mapPoint(0f, 0f, obj.transform)
                        val (x1, y1) = mapPoint(p.width, p.height, obj.transform)
                        cs.moveTo(x0, y0); cs.lineTo(x1, y1); cs.stroke()
                    }
                    ShapeKind.ARROW -> {
                        val (x0, y0) = mapPoint(0f, 0f, obj.transform)
                        val (x1, y1) = mapPoint(p.width, p.height, obj.transform)
                        cs.moveTo(x0, y0); cs.lineTo(x1, y1); cs.stroke()
                        val angle = atan2(p.height.toDouble(), p.width.toDouble())
                        val head = max(10f, p.strokeWidth * 3.5f)
                        val (hx1, hy1) = mapPoint(
                            p.width - (head * cos(angle - PI / 6.0)).toFloat(),
                            p.height - (head * sin(angle - PI / 6.0)).toFloat(),
                            obj.transform,
                        )
                        val (hx2, hy2) = mapPoint(
                            p.width - (head * cos(angle + PI / 6.0)).toFloat(),
                            p.height - (head * sin(angle + PI / 6.0)).toFloat(),
                            obj.transform,
                        )
                        cs.moveTo(x1, y1); cs.lineTo(hx1, hy1); cs.stroke()
                        cs.moveTo(x1, y1); cs.lineTo(hx2, hy2); cs.stroke()
                    }
                    ShapeKind.TRIANGLE -> {
                        val (x0, y0) = mapPoint(p.width / 2f, 0f, obj.transform)
                        val (x1, y1) = mapPoint(p.width, p.height, obj.transform)
                        val (x2, y2) = mapPoint(0f, p.height, obj.transform)
                        cs.moveTo(x0, y0); cs.lineTo(x1, y1); cs.lineTo(x2, y2); cs.closePath()
                        if (fill != null) cs.fillAndStroke() else cs.stroke()
                    }
                    ShapeKind.DIAMOND -> {
                        val (x0, y0) = mapPoint(p.width / 2f, 0f, obj.transform)
                        val (x1, y1) = mapPoint(p.width, p.height / 2f, obj.transform)
                        val (x2, y2) = mapPoint(p.width / 2f, p.height, obj.transform)
                        val (x3, y3) = mapPoint(0f, p.height / 2f, obj.transform)
                        cs.moveTo(x0, y0); cs.lineTo(x1, y1); cs.lineTo(x2, y2); cs.lineTo(x3, y3); cs.closePath()
                        if (fill != null) cs.fillAndStroke() else cs.stroke()
                    }
                    ShapeKind.POLYLINE -> {
                        val verts = if (p.points.size >= 2) p.points else listOf(
                            Pair(p.width * 0.25f, 0f), Pair(p.width * 0.75f, 0f), Pair(p.width, p.height * 0.5f),
                            Pair(p.width * 0.75f, p.height), Pair(p.width * 0.25f, p.height), Pair(0f, p.height * 0.5f),
                        )
                        verts.forEachIndexed { idx, (vx, vy) ->
                            val (mx, my) = mapPoint(vx, vy, obj.transform)
                            if (idx == 0) cs.moveTo(mx, my) else cs.lineTo(mx, my)
                        }
                        if (p.points.size < 2 || fill != null) cs.closePath()
                        if (fill != null) cs.fillAndStroke() else cs.stroke()
                    }
                }
                cs.restoreGraphicsState()
            }

            is ObjectPayload.TextPayload -> {
                val font = when {
                    p.bold && p.italic -> PDType1Font.HELVETICA_BOLD_OBLIQUE
                    p.bold -> PDType1Font.HELVETICA_BOLD
                    p.italic -> PDType1Font.HELVETICA_OBLIQUE
                    else -> PDType1Font.HELVETICA
                }
                val fontSize = (p.fontSize * scaleAvg).coerceIn(6f, 144f)
                val lineHeight = fontSize * 1.25f
                val lines = p.text.split('\n')
                cs.saveGraphicsState()
                cs.setNonStrokingColor(red(p.colorArgb), green(p.colorArgb), blue(p.colorArgb))
                lines.forEachIndexed { idx, rawLine ->
                    val safe = sanitizeWinAnsi(rawLine)
                    if (safe.isNotEmpty()) {
                        val (tx, ty) = mapPoint(0f, p.fontSize + idx * (p.fontSize * 1.25f), obj.transform)
                        cs.beginText()
                        cs.setFont(font, fontSize)
                        cs.newLineAtOffset(tx, ty)
                        cs.showText(safe)
                        cs.endText()
                    }
                }
                cs.restoreGraphicsState()
            }

            is ObjectPayload.PdfPagePayload -> {
                val file = runCatching { assets.file(docId, p.assetId) }.getOrNull() ?: return
                val handle = pdfManager.handle(p.assetId, file) ?: return
                val bmp = runCatching { handle.renderPage(p.pageIndex, (p.width * 2f).toInt().coerceIn(400, 1600)) }.getOrNull() ?: return
                try {
                    val pdImage = JPEGFactory.createFromImage(outDoc, bmp, 0.90f)
                    val (x0, yTop) = mapPoint(0f, 0f, obj.transform)
                    val (x1, yBot) = mapPoint(p.width, p.height, obj.transform)
                    cs.drawImage(pdImage, minOf(x0, x1), minOf(yTop, yBot), abs(x1 - x0), abs(yTop - yBot))
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
            }

            is ObjectPayload.ImagePayload -> {
                val file = runCatching { assets.file(docId, p.assetId) }.getOrNull() ?: return
                val bmp = runCatching { decodeSampledBitmap(file.absolutePath, maxDim = 2048) }.getOrNull() ?: return
                try {
                    val pdImage = runCatching { LosslessFactory.createFromImage(outDoc, bmp) }
                        .getOrElse { JPEGFactory.createFromImage(outDoc, bmp, 0.90f) }
                    val (x0, yTop) = mapPoint(0f, 0f, obj.transform)
                    val (x1, yBot) = mapPoint(p.width, p.height, obj.transform)
                    val w = abs(x1 - x0)
                    val h = abs(yTop - yBot)
                    cs.drawImage(pdImage, minOf(x0, x1), minOf(yTop, yBot), w, h)
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
            }

            is ObjectPayload.ConnectorPayload -> {
                val from = byId[p.fromId]?.let { ObjectGeometry.boundsOf(it, byId) } ?: return
                val to = byId[p.toId]?.let { ObjectGeometry.boundsOf(it, byId) } ?: return
                cs.saveGraphicsState()
                cs.setStrokingColor(red(p.colorArgb), green(p.colorArgb), blue(p.colorArgb))
                cs.setLineWidth((p.strokeWidth * scaleAvg).coerceAtLeast(0.75f))
                cs.moveTo(mapX((from.minX + from.maxX) / 2f), mapY((from.minY + from.maxY) / 2f))
                cs.lineTo(mapX((to.minX + to.maxX) / 2f), mapY((to.minY + to.maxY) / 2f))
                cs.stroke()
                cs.restoreGraphicsState()
            }

            is ObjectPayload.FormulaPayload -> {
                val res = LatexFormulaRenderer.render(null, p.latex, p.fontSize, p.colorArgb)
                val bmp = res.bitmap ?: return
                if (bmp.isRecycled) return
                val pdImage = runCatching { LosslessFactory.createFromImage(outDoc, bmp) }.getOrNull() ?: return
                val (x0, yTop) = mapPoint(0f, 0f, obj.transform)
                val (x1, yBot) = mapPoint(p.width, p.height, obj.transform)
                val w = abs(x1 - x0)
                val h = abs(yTop - yBot)
                cs.drawImage(pdImage, minOf(x0, x1), minOf(yTop, yBot), w, h)
            }

            else -> Unit
        }
    }

    private fun sanitizeWinAnsi(input: String): String = buildString(input.length) {
        for (ch in input) {
            when {
                ch.code in 0x20..0x7E || ch.code in 0xA0..0xFF -> append(ch)
                ch == '\t' -> append("    ")
                ch == '’' || ch == '‘' -> append('\'')
                ch == '“' || ch == '”' -> append('"')
                ch == '–' || ch == '—' -> append('-')
                ch == '…' -> append("...")
                else -> append(' ')
            }
        }
    }

    private fun decodeSampledBitmap(path: String, maxDim: Int): android.graphics.Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxDim || bounds.outHeight / (sample * 2) >= maxDim) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeFile(path, opts)
    }

    private fun red(argb: Int): Int = (argb ushr 16) and 0xFF
    private fun green(argb: Int): Int = (argb ushr 8) and 0xFF
    private fun blue(argb: Int): Int = argb and 0xFF
}
