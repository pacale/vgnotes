package com.notebelle.engine.document

import com.notebelle.core.model.AffineTransform
import com.notebelle.core.model.Bounds
import com.notebelle.core.model.BrushSpec
import com.notebelle.core.model.BrushType
import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.InkToolType
import com.notebelle.core.model.Layer
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.PageSetup
import com.notebelle.core.model.Scene
import com.notebelle.core.model.SceneObject
import com.notebelle.core.model.ShapeKind
import com.notebelle.core.model.StrokeData
import com.notebelle.core.model.StrokePattern
import com.notebelle.core.model.StrokePoint
import com.notebelle.core.model.Template
import com.notebelle.core.model.TextAlignment
import com.notebelle.engine.document.proto.BoundsProto
import com.notebelle.engine.document.proto.BrushParamsProto
import com.notebelle.engine.document.proto.BrushTypeProto
import com.notebelle.engine.document.proto.CanvasTypeProto
import com.notebelle.engine.document.proto.ConnectorPayloadProto
import com.notebelle.engine.document.proto.FramePayloadProto
import com.notebelle.engine.document.proto.ImagePayloadProto
import com.notebelle.engine.document.proto.PdfPagePayloadProto
import com.notebelle.engine.document.proto.LayerProto
import com.notebelle.engine.document.proto.PageSetupProto
import com.notebelle.engine.document.proto.SceneObjectProto
import com.notebelle.engine.document.proto.SceneProto
import com.notebelle.engine.document.proto.ShapeKindProto
import com.notebelle.engine.document.proto.ShapePayloadProto
import com.notebelle.engine.document.proto.StrokePatternProto
import com.notebelle.engine.document.proto.StrokePointProto
import com.notebelle.engine.document.proto.StrokeProto
import com.notebelle.engine.document.proto.TablePayloadProto
import com.notebelle.engine.document.proto.TapePayloadProto
import com.notebelle.engine.document.proto.FormulaPayloadProto
import com.notebelle.engine.document.proto.TemplateProto
import com.notebelle.engine.document.proto.TextAlignmentProto
import com.notebelle.engine.document.proto.TextPayloadProto
import com.notebelle.engine.document.proto.ToolTypeProto
import com.notebelle.engine.document.proto.AffineTransformProto

object SceneCodec {
    const val FORMAT_VERSION = 1

    fun encode(scene: Scene): ByteArray = scene.toProto().toByteArray()

    fun decode(bytes: ByteArray): Scene = SceneProto.parseFrom(bytes).toDomain()
}

private fun Scene.toProto(): SceneProto {
    val builder = SceneProto.newBuilder()
        .setFormatVersion(SceneCodec.FORMAT_VERSION)
        .setDocumentId(documentId)
        .setCanvasType(canvasType.toProto())
        .setLastSeq(lastSeq)
        .setUpdatedAtMs(updatedAtMs)
        .setTemplate(template.toProto())
        .setPageCount(pageCount)
        .setPaperColor(paperColor.toProto())
        .setPageLayoutMode(pageLayoutMode.toProto())
        .setGridColumns(gridColumns)
    pageSetup?.let { builder.setPageSetup(it.toProto()) }
    objects.forEach { builder.addObjects(it.toProto()) }
    layers.forEach { builder.addLayers(it.toProto()) }
    return builder.build()
}

private fun SceneProto.toDomain(): Scene {
    require(formatVersion <= SceneCodec.FORMAT_VERSION) {
        "Unsupported scene format version: $formatVersion"
    }
    return Scene(
        documentId = documentId,
        canvasType = canvasType.toDomain(),
        pageSetup = if (hasPageSetup()) pageSetup.toDomain() else null,
        pageCount = pageCount,
        // Legacy GRID_PAGES → PAGED con layout Griglia.
        pageLayoutMode = if (canvasType == CanvasTypeProto.GRID_PAGES) {
            com.notebelle.core.model.PageLayoutMode.GRID
        } else {
            pageLayoutMode.toDomain()
        },
        gridColumns = gridColumns,
        objects = objectsList.map { it.toDomain() },
        lastSeq = lastSeq,
        updatedAtMs = updatedAtMs,
        template = template.toDomain(),
        paperColor = paperColor.toDomain(),
        layers = layersList.map { it.toDomain() },
    )
}

private fun Layer.toProto(): LayerProto =
    LayerProto.newBuilder()
        .setId(id)
        .setName(name)
        .setSortOrder(sortOrder)
        .setVisible(visible)
        .setLocked(locked)
        .build()

private fun LayerProto.toDomain(): Layer = Layer(id, name, sortOrder, visible, locked)

private fun PageSetup.toProto(): PageSetupProto =
    PageSetupProto.newBuilder().setWidth(width).setHeight(height).setGap(gap).build()

private fun PageSetupProto.toDomain(): PageSetup = PageSetup(width, height, gap)

private fun SceneObject.toProto(): SceneObjectProto {
    val builder = SceneObjectProto.newBuilder()
        .setId(id)
        .setTransform(transform.toProto())
        .setZ(z)
        .setLocked(locked)
        .setHidden(hidden)
    groupId?.let { builder.setGroupId(it) }
    layerId?.let { builder.setLayerId(it) }
    when (val p = payload) {
        is ObjectPayload.StrokePayload -> builder.setStroke(p.stroke.toProto())
        is ObjectPayload.TextPayload -> builder.setText(p.toProto())
        is ObjectPayload.ImagePayload -> builder.setImage(p.toProto())
        is ObjectPayload.PdfPagePayload -> builder.setPdfPage(p.toProto())
        is ObjectPayload.ShapePayload -> builder.setShape(p.toProto())
        is ObjectPayload.TablePayload -> builder.setTable(p.toProto())
        is ObjectPayload.FramePayload -> builder.setFrame(p.toProto())
        is ObjectPayload.ConnectorPayload -> builder.setConnector(p.toProto())
        is ObjectPayload.TapePayload -> builder.setTape(p.toProto())
        is ObjectPayload.FormulaPayload -> builder.setFormula(p.toProto())
    }
    builder.setBounds(bounds().toProto())
    return builder.build()
}

private fun SceneObjectProto.toDomain(): SceneObject {
    val payload = when (payloadCase) {
        SceneObjectProto.PayloadCase.STROKE -> ObjectPayload.StrokePayload(stroke.toDomain(id))
        SceneObjectProto.PayloadCase.TEXT -> ObjectPayload.TextPayload(
            text = text.text,
            fontSize = text.fontSize,
            colorArgb = text.colorArgb,
            width = text.width,
            height = text.height,
            bold = text.bold,
            italic = text.italic,
            underline = text.underline,
            alignment = text.alignment.toDomain(),
        )
        SceneObjectProto.PayloadCase.IMAGE -> ObjectPayload.ImagePayload(
            image.assetId, image.width, image.height,
        )
        SceneObjectProto.PayloadCase.PDF_PAGE -> ObjectPayload.PdfPagePayload(
            pdfPage.assetId, pdfPage.pageIndex, pdfPage.width, pdfPage.height,
        )
        SceneObjectProto.PayloadCase.SHAPE -> {
            val rawPts = shape.polyPointsList
            val poly = if (rawPts.size >= 4) {
                val out = ArrayList<Pair<Float, Float>>(rawPts.size / 2)
                var i = 0
                while (i + 1 < rawPts.size) {
                    out.add(rawPts[i] to rawPts[i + 1])
                    i += 2
                }
                out
            } else {
                emptyList()
            }
            ObjectPayload.ShapePayload(
                kind = shape.kind.toDomain(),
                width = shape.width,
                height = shape.height,
                strokeColorArgb = shape.strokeColorArgb,
                strokeWidth = shape.strokeWidth,
                fillColorArgb = if (shape.hasFill) shape.fillColorArgb else null,
                brushType = shape.brushType.toDomain(),
                opacity = if (shape.hasOpacity) shape.opacity else 1f,
                dashed = shape.dashed,
                points = poly,
            )
        }
        SceneObjectProto.PayloadCase.TABLE -> ObjectPayload.TablePayload(
            table.rows, table.cols, table.cellWidth, table.cellHeight, table.cellsList,
        )
        SceneObjectProto.PayloadCase.FRAME -> ObjectPayload.FramePayload(
            frame.title, frame.width, frame.height, frame.colorArgb,
        )
        SceneObjectProto.PayloadCase.CONNECTOR -> ObjectPayload.ConnectorPayload(
            fromId = connector.fromId,
            toId = connector.toId,
            colorArgb = connector.colorArgb,
            strokeWidth = connector.strokeWidth,
            dashed = connector.dashed,
            bidirectional = connector.bidirectional,
            showArrowHead = !connector.hideArrowHead,
        )
        SceneObjectProto.PayloadCase.TAPE -> ObjectPayload.TapePayload(
            tape.width, tape.height, tape.colorArgb, tape.revealed,
        )
        SceneObjectProto.PayloadCase.FORMULA -> ObjectPayload.FormulaPayload(
            formula.latex, formula.fontSize, formula.colorArgb, formula.width, formula.height,
        )
        else -> throw IllegalArgumentException("Unknown scene object payload: $payloadCase")
    }
    return SceneObject(
        id = id,
        payload = payload,
        transform = transform.toDomain(),
        z = z,
        locked = locked,
        hidden = hidden,
        groupId = groupId.ifEmpty { null },
        layerId = layerId.ifEmpty { null },
    )
}

private fun ObjectPayload.TextPayload.toProto(): TextPayloadProto =
    TextPayloadProto.newBuilder()
        .setText(text)
        .setFontSize(fontSize)
        .setColorArgb(colorArgb)
        .setWidth(width)
        .setHeight(height)
        .setBold(bold)
        .setItalic(italic)
        .setUnderline(underline)
        .setAlignment(alignment.toProto())
        .build()

private fun TextAlignment.toProto(): TextAlignmentProto = when (this) {
    TextAlignment.LEFT -> TextAlignmentProto.TEXT_ALIGNMENT_LEFT
    TextAlignment.CENTER -> TextAlignmentProto.TEXT_ALIGNMENT_CENTER
    TextAlignment.RIGHT -> TextAlignmentProto.TEXT_ALIGNMENT_RIGHT
}

private fun TextAlignmentProto.toDomain(): TextAlignment = when (this) {
    TextAlignmentProto.TEXT_ALIGNMENT_CENTER -> TextAlignment.CENTER
    TextAlignmentProto.TEXT_ALIGNMENT_RIGHT -> TextAlignment.RIGHT
    else -> TextAlignment.LEFT
}

private fun ObjectPayload.ImagePayload.toProto(): ImagePayloadProto =
    ImagePayloadProto.newBuilder()
        .setAssetId(assetId)
        .setWidth(width)
        .setHeight(height)
        .build()

private fun ObjectPayload.PdfPagePayload.toProto(): PdfPagePayloadProto =
    PdfPagePayloadProto.newBuilder()
        .setAssetId(assetId)
        .setPageIndex(pageIndex)
        .setWidth(width)
        .setHeight(height)
        .build()

private fun ObjectPayload.ShapePayload.toProto(): ShapePayloadProto {
    val builder = ShapePayloadProto.newBuilder()
        .setKind(kind.toProto())
        .setWidth(width)
        .setHeight(height)
        .setStrokeColorArgb(strokeColorArgb)
        .setStrokeWidth(strokeWidth)
        .setBrushType(brushType.toProto())
        .setDashed(dashed)
    fillColorArgb?.let { builder.setHasFill(true).setFillColorArgb(it) }
    if (opacity != 1f) builder.setHasOpacity(true).setOpacity(opacity)
    for ((px, py) in points) {
        builder.addPolyPoints(px)
        builder.addPolyPoints(py)
    }
    return builder.build()
}

private fun ObjectPayload.TablePayload.toProto(): TablePayloadProto =
    TablePayloadProto.newBuilder()
        .setRows(rows)
        .setCols(cols)
        .setCellWidth(cellWidth)
        .setCellHeight(cellHeight)
        .addAllCells(cells)
        .build()

private fun ObjectPayload.FramePayload.toProto(): FramePayloadProto =
    FramePayloadProto.newBuilder()
        .setTitle(title)
        .setWidth(width)
        .setHeight(height)
        .setColorArgb(colorArgb)
        .build()

private fun ObjectPayload.TapePayload.toProto(): TapePayloadProto =
    TapePayloadProto.newBuilder()
        .setWidth(width)
        .setHeight(height)
        .setColorArgb(colorArgb)
        .setRevealed(revealed)
        .build()

private fun ObjectPayload.FormulaPayload.toProto(): FormulaPayloadProto =
    FormulaPayloadProto.newBuilder()
        .setLatex(latex)
        .setFontSize(fontSize)
        .setColorArgb(colorArgb)
        .setWidth(width)
        .setHeight(height)
        .build()

private fun ObjectPayload.ConnectorPayload.toProto(): ConnectorPayloadProto =
    ConnectorPayloadProto.newBuilder()
        .setFromId(fromId)
        .setToId(toId)
        .setColorArgb(colorArgb)
        .setStrokeWidth(strokeWidth)
        .setDashed(dashed)
        .setBidirectional(bidirectional)
        .setHideArrowHead(!showArrowHead)
        .build()

private fun ShapeKind.toProto(): ShapeKindProto = when (this) {
    ShapeKind.RECT -> ShapeKindProto.SHAPE_RECT
    ShapeKind.ELLIPSE -> ShapeKindProto.SHAPE_ELLIPSE
    ShapeKind.LINE -> ShapeKindProto.SHAPE_LINE
    ShapeKind.ARROW -> ShapeKindProto.SHAPE_ARROW
    ShapeKind.TRIANGLE -> ShapeKindProto.SHAPE_TRIANGLE
    ShapeKind.DIAMOND -> ShapeKindProto.SHAPE_DIAMOND
    ShapeKind.POLYLINE -> ShapeKindProto.SHAPE_POLYLINE
}

private fun ShapeKindProto.toDomain(): ShapeKind = when (this) {
    ShapeKindProto.SHAPE_ELLIPSE -> ShapeKind.ELLIPSE
    ShapeKindProto.SHAPE_LINE -> ShapeKind.LINE
    ShapeKindProto.SHAPE_ARROW -> ShapeKind.ARROW
    ShapeKindProto.SHAPE_TRIANGLE -> ShapeKind.TRIANGLE
    ShapeKindProto.SHAPE_DIAMOND -> ShapeKind.DIAMOND
    ShapeKindProto.SHAPE_POLYLINE -> ShapeKind.POLYLINE
    else -> ShapeKind.RECT
}

private fun StrokeData.toProto(): StrokeProto {
    val builder = StrokeProto.newBuilder()
        .setBrush(
            BrushParamsProto.newBuilder()
                .setType(brush.type.toProto())
                .setColorArgb(brush.colorArgb)
                .setSize(brush.size)
                .setHasOpacity(true)
                .setOpacity(brush.opacity)
                .setPattern(brush.pattern.toProto()),
        )
        .setToolType(toolType.toProto())
        .setStrokeUnitLengthCm(strokeUnitLengthCm)
        .setAudioOffsetMs(audioOffsetMs)
    audioRecordingId?.let { builder.setAudioRecordingId(it) }
    points.forEach { p ->
        builder.addPoints(
            StrokePointProto.newBuilder()
                .setX(p.x)
                .setY(p.y)
                .setTMs(p.tMs)
                .setPressure(p.pressure)
                .setTiltRadians(p.tiltRadians)
                .setOrientationRadians(p.orientationRadians),
        )
    }
    return builder.build()
}

private fun StrokeProto.toDomain(id: String): StrokeData {
    val brushType = brush.type.toDomain()
    val opacity = if (brush.hasOpacity) {
        brush.opacity.coerceIn(0f, 1f)
    } else {
        legacyStrokeOpacity(brushType, brush.colorArgb)
    }
    return StrokeData(
        id = id,
        brush = BrushSpec(brushType, brush.colorArgb, brush.size, opacity, brush.pattern.toDomain()),
        points = pointsList.map {
            StrokePoint(it.x, it.y, it.tMs, it.pressure, it.tiltRadians, it.orientationRadians)
        },
        toolType = toolType.toDomain(),
        strokeUnitLengthCm = strokeUnitLengthCm,
        audioRecordingId = audioRecordingId.ifEmpty { null },
        audioOffsetMs = audioOffsetMs,
    )
}

internal fun legacyStrokeOpacity(type: BrushType, colorArgb: Int): Float {
    val alpha = (colorArgb ushr 24) and 0xFF
    return when {
        alpha in 1..254 -> alpha / 255f
        type == BrushType.HIGHLIGHTER -> 0.4f
        else -> 1f
    }
}

private fun AffineTransform.toProto(): AffineTransformProto =
    AffineTransformProto.newBuilder().setA(a).setB(b).setC(c).setD(d).setTx(tx).setTy(ty).build()

private fun AffineTransformProto.toDomain(): AffineTransform = AffineTransform(a, b, c, d, tx, ty)

private fun Bounds.toProto(): BoundsProto =
    BoundsProto.newBuilder().setMinX(minX).setMinY(minY).setMaxX(maxX).setMaxY(maxY).build()

private fun CanvasType.toProto(): CanvasTypeProto = when (this) {
    CanvasType.INFINITE -> CanvasTypeProto.INFINITE
    CanvasType.PAGED -> CanvasTypeProto.PAGED
}

private fun CanvasTypeProto.toDomain(): CanvasType = when (this) {
    CanvasTypeProto.INFINITE -> CanvasType.INFINITE
    CanvasTypeProto.PAGED -> CanvasType.PAGED
    // Legacy Pre-M4: GRID_PAGES → PAGED (layout Griglia impostato in toDomain);
    // BOARD/MIXED → INFINITE. Valori proto conservati per i file esistenti.
    CanvasTypeProto.GRID_PAGES -> CanvasType.PAGED
    CanvasTypeProto.BOARD -> CanvasType.INFINITE
    CanvasTypeProto.MIXED -> CanvasType.INFINITE
    CanvasTypeProto.UNRECOGNIZED -> CanvasType.INFINITE
}

private fun com.notebelle.core.model.PageLayoutMode.toProto(): com.notebelle.engine.document.proto.PageLayoutModeProto = when (this) {
    com.notebelle.core.model.PageLayoutMode.VERTICAL -> com.notebelle.engine.document.proto.PageLayoutModeProto.LAYOUT_VERTICAL
    com.notebelle.core.model.PageLayoutMode.GRID -> com.notebelle.engine.document.proto.PageLayoutModeProto.LAYOUT_GRID
}

private fun com.notebelle.engine.document.proto.PageLayoutModeProto.toDomain(): com.notebelle.core.model.PageLayoutMode = when (this) {
    com.notebelle.engine.document.proto.PageLayoutModeProto.LAYOUT_GRID -> com.notebelle.core.model.PageLayoutMode.GRID
    else -> com.notebelle.core.model.PageLayoutMode.VERTICAL
}

private fun com.notebelle.core.model.PaperColor.toProto(): com.notebelle.engine.document.proto.PaperColorProto = when (this) {
    com.notebelle.core.model.PaperColor.WHITE -> com.notebelle.engine.document.proto.PaperColorProto.PAPER_WHITE
    com.notebelle.core.model.PaperColor.BEIGE -> com.notebelle.engine.document.proto.PaperColorProto.PAPER_BEIGE
    com.notebelle.core.model.PaperColor.DARK -> com.notebelle.engine.document.proto.PaperColorProto.PAPER_DARK
}

private fun com.notebelle.engine.document.proto.PaperColorProto.toDomain(): com.notebelle.core.model.PaperColor = when (this) {
    com.notebelle.engine.document.proto.PaperColorProto.PAPER_BEIGE -> com.notebelle.core.model.PaperColor.BEIGE
    com.notebelle.engine.document.proto.PaperColorProto.PAPER_DARK -> com.notebelle.core.model.PaperColor.DARK
    else -> com.notebelle.core.model.PaperColor.WHITE
}

private fun Template.toProto(): TemplateProto = when (this) {
    Template.BLANK -> TemplateProto.TEMPLATE_BLANK
    Template.RULED -> TemplateProto.TEMPLATE_RULED
    Template.GRID -> TemplateProto.TEMPLATE_GRID
    Template.DOTS -> TemplateProto.TEMPLATE_DOTS
    Template.CORNELL -> TemplateProto.TEMPLATE_CORNELL
    Template.TIMELINE -> TemplateProto.TEMPLATE_TIMELINE
    Template.MINDMAP -> TemplateProto.TEMPLATE_MINDMAP
    Template.TABLE -> TemplateProto.TEMPLATE_TABLE
    Template.WIDE_SHEET -> TemplateProto.TEMPLATE_WIDE_SHEET
    Template.ISOMETRIC -> TemplateProto.TEMPLATE_ISOMETRIC
    Template.STAFF -> TemplateProto.TEMPLATE_STAFF
    Template.PLANNER_DAILY -> TemplateProto.TEMPLATE_PLANNER_DAILY
    Template.PLANNER_WEEKLY -> TemplateProto.TEMPLATE_PLANNER_WEEKLY
    Template.PLANNER_MONTHLY -> TemplateProto.TEMPLATE_PLANNER_MONTHLY
}

private fun TemplateProto.toDomain(): Template = when (this) {
    TemplateProto.TEMPLATE_RULED -> Template.RULED
    TemplateProto.TEMPLATE_GRID -> Template.GRID
    TemplateProto.TEMPLATE_DOTS -> Template.DOTS
    TemplateProto.TEMPLATE_CORNELL -> Template.CORNELL
    TemplateProto.TEMPLATE_TIMELINE -> Template.TIMELINE
    TemplateProto.TEMPLATE_MINDMAP -> Template.MINDMAP
    TemplateProto.TEMPLATE_TABLE -> Template.TABLE
    TemplateProto.TEMPLATE_WIDE_SHEET -> Template.WIDE_SHEET
    TemplateProto.TEMPLATE_ISOMETRIC -> Template.ISOMETRIC
    TemplateProto.TEMPLATE_STAFF -> Template.STAFF
    TemplateProto.TEMPLATE_PLANNER_DAILY -> Template.PLANNER_DAILY
    TemplateProto.TEMPLATE_PLANNER_WEEKLY -> Template.PLANNER_WEEKLY
    TemplateProto.TEMPLATE_PLANNER_MONTHLY -> Template.PLANNER_MONTHLY
    else -> Template.BLANK
}

private fun BrushType.toProto(): BrushTypeProto = when (this) {
    BrushType.PEN -> BrushTypeProto.PEN
    BrushType.PENCIL -> BrushTypeProto.PENCIL
    BrushType.HIGHLIGHTER -> BrushTypeProto.HIGHLIGHTER
    BrushType.ERASER -> BrushTypeProto.ERASER
}

private fun BrushTypeProto.toDomain(): BrushType = when (this) {
    BrushTypeProto.PEN -> BrushType.PEN
    BrushTypeProto.PENCIL -> BrushType.PENCIL
    BrushTypeProto.HIGHLIGHTER -> BrushType.HIGHLIGHTER
    BrushTypeProto.ERASER -> BrushType.ERASER
    BrushTypeProto.UNRECOGNIZED -> BrushType.PEN
}

private fun StrokePattern.toProto(): StrokePatternProto = when (this) {
    StrokePattern.SOLID -> StrokePatternProto.STROKE_SOLID
    StrokePattern.FOUNTAIN -> StrokePatternProto.STROKE_FOUNTAIN
    StrokePattern.DASHED -> StrokePatternProto.STROKE_DASHED
    StrokePattern.DOTTED -> StrokePatternProto.STROKE_DOTTED
}

private fun StrokePatternProto.toDomain(): StrokePattern = when (this) {
    StrokePatternProto.STROKE_FOUNTAIN -> StrokePattern.FOUNTAIN
    StrokePatternProto.STROKE_DASHED -> StrokePattern.DASHED
    StrokePatternProto.STROKE_DOTTED -> StrokePattern.DOTTED
    else -> StrokePattern.SOLID
}

private fun InkToolType.toProto(): ToolTypeProto = when (this) {
    InkToolType.UNKNOWN -> ToolTypeProto.TOOL_UNKNOWN
    InkToolType.MOUSE -> ToolTypeProto.TOOL_MOUSE
    InkToolType.TOUCH -> ToolTypeProto.TOOL_TOUCH
    InkToolType.STYLUS -> ToolTypeProto.TOOL_STYLUS
}

private fun ToolTypeProto.toDomain(): InkToolType = when (this) {
    ToolTypeProto.TOOL_MOUSE -> InkToolType.MOUSE
    ToolTypeProto.TOOL_TOUCH -> InkToolType.TOUCH
    ToolTypeProto.TOOL_STYLUS -> InkToolType.STYLUS
    else -> InkToolType.UNKNOWN
}
