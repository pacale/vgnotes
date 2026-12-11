package com.notebelle.engine.document

import com.notebelle.core.model.AffineTransform
import com.notebelle.core.model.BrushSpec
import com.notebelle.core.model.BrushType
import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.InkToolType
import com.notebelle.core.model.Layer
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.PageSetup
import com.notebelle.core.model.SceneObject
import com.notebelle.core.model.ShapeKind
import com.notebelle.core.model.StrokeData
import com.notebelle.core.model.StrokePattern
import com.notebelle.core.model.StrokePoint
import com.notebelle.core.model.Template
import com.notebelle.core.model.TextAlignment
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class JournalEntryDto(
    val seq: Long,
    val ts: Long,
    val op: String,
    val objects: List<SceneObjectDto>? = null,
    val ref: Long? = null,
    val before: List<SceneObjectDto>? = null,
    val after: List<SceneObjectDto>? = null,
    val oldType: String? = null,
    val newType: String? = null,
    val oldSetup: PageSetupDto? = null,
    val newSetup: PageSetupDto? = null,
    val oldTemplate: String? = null,
    val newTemplate: String? = null,
    val oldPageCount: Int? = null,
    val newPageCount: Int? = null,
    val oldPaperColor: String? = null,
    val newPaperColor: String? = null,
    val oldPageLayoutMode: String? = null,
    val newPageLayoutMode: String? = null,
    val oldGridColumns: Int? = null,
    val newGridColumns: Int? = null,
    val changes: List<TransformChangeDto>? = null,
    val layersBefore: List<LayerDto>? = null,
    val layersAfter: List<LayerDto>? = null,
)

@Serializable
internal data class LayerDto(
    val id: String,
    val name: String,
    val sortOrder: Int,
    val visible: Boolean,
    val locked: Boolean,
)

@Serializable
internal data class TransformChangeDto(
    val objectId: String,
    val before: List<Float>,
    val after: List<Float>,
)

@Serializable
internal data class PageSetupDto(
    val width: Float,
    val height: Float,
    val gap: Float,
)

@Serializable
internal data class SceneObjectDto(
    val id: String,
    val transform: List<Float>,
    val z: Int,
    val locked: Boolean,
    val hidden: Boolean,
    val groupId: String? = null,
    val layerId: String? = null,
    val stroke: StrokeDto? = null,
    val text: TextDto? = null,
    val image: ImageDto? = null,
    val pdfPage: PdfPageDto? = null,
    val shape: ShapeDto? = null,
    val table: TableDto? = null,
    val frame: FrameDto? = null,
    val connector: ConnectorDto? = null,
    val tape: TapeDto? = null,
    val formula: FormulaDto? = null,
)

@Serializable
internal data class StrokeDto(
    val brushType: String,
    val colorArgb: Int,
    val size: Float,
    val toolType: String,
    val unitLengthCm: Float,
    val points: List<PointDto>,
    val audioRecordingId: String? = null,
    val audioOffsetMs: Long = 0L,
    val opacity: Float? = null,
    val pattern: String? = null,
)

@Serializable
internal data class TextDto(
    val text: String,
    val fontSize: Float,
    val colorArgb: Int,
    val width: Float,
    val height: Float,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val alignment: String = "LEFT",
)

@Serializable
internal data class ImageDto(
    val assetId: String,
    val width: Float,
    val height: Float,
)

@Serializable
internal data class PdfPageDto(
    val assetId: String,
    val pageIndex: Int,
    val width: Float,
    val height: Float,
)

@Serializable
internal data class ShapeDto(
    val kind: String,
    val width: Float,
    val height: Float,
    val strokeColorArgb: Int,
    val strokeWidth: Float,
    val fillColorArgb: Int? = null,
    val brushType: String = "PEN",
    val opacity: Float = 1f,
    val dashed: Boolean = false,
    val polyPoints: List<Float> = emptyList(),
)

@Serializable
internal data class TableDto(
    val rows: Int,
    val cols: Int,
    val cellWidth: Float,
    val cellHeight: Float,
    val cells: List<String> = emptyList(),
)

@Serializable
internal data class FrameDto(
    val title: String,
    val width: Float,
    val height: Float,
    val colorArgb: Int,
)

@Serializable
internal data class ConnectorDto(
    val fromId: String,
    val toId: String,
    val colorArgb: Int,
    val strokeWidth: Float,
    val dashed: Boolean = false,
    val bidirectional: Boolean = false,
    val showArrowHead: Boolean = true,
)

@Serializable
internal data class TapeDto(
    val width: Float,
    val height: Float,
    val colorArgb: Int,
    val revealed: Boolean = false,
)

@Serializable
internal data class FormulaDto(
    val latex: String,
    val fontSize: Float,
    val colorArgb: Int,
    val width: Float,
    val height: Float,
)

@Serializable
internal data class PointDto(
    val x: Float,
    val y: Float,
    val t: Long,
    val p: Float = StrokePoint.NO_PRESSURE,
    val tilt: Float = StrokePoint.NO_TILT,
    val orient: Float = StrokePoint.NO_ORIENTATION,
)

internal object JournalCodec {
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(entry: JournalEntry): String {
        val dto = when (val op = entry.op) {
            is JournalOp.Add -> JournalEntryDto(entry.seq, entry.ts, "add", objects = op.objects.map { it.toDto() })
            is JournalOp.Delete -> JournalEntryDto(entry.seq, entry.ts, "delete", objects = op.objects.map { it.toDto() })
            is JournalOp.Replace -> JournalEntryDto(
                entry.seq, entry.ts, "replace",
                before = op.before.map { it.toDto() },
                after = op.after.map { it.toDto() },
                oldType = op.oldType.name,
                newType = op.newType.name,
                oldSetup = op.oldSetup?.toDto(),
                newSetup = op.newSetup?.toDto(),
                oldTemplate = op.oldTemplate.name,
                newTemplate = op.newTemplate.name,
                oldPageCount = op.oldPageCount,
                newPageCount = op.newPageCount,
                oldPaperColor = op.oldPaperColor.name,
                newPaperColor = op.newPaperColor.name,
                oldPageLayoutMode = op.oldPageLayoutMode.name,
                newPageLayoutMode = op.newPageLayoutMode.name,
                oldGridColumns = op.oldGridColumns,
                newGridColumns = op.newGridColumns,
                layersBefore = op.oldLayers?.map { it.toDto() },
                layersAfter = op.newLayers?.map { it.toDto() },
            )
            is JournalOp.Settings -> JournalEntryDto(
                entry.seq, entry.ts, "settings",
                oldTemplate = op.oldTemplate.name,
                newTemplate = op.newTemplate.name,
                oldPageCount = op.oldPageCount,
                newPageCount = op.newPageCount,
                oldPaperColor = op.oldPaperColor.name,
                newPaperColor = op.newPaperColor.name,
                oldPageLayoutMode = op.oldPageLayoutMode.name,
                newPageLayoutMode = op.newPageLayoutMode.name,
                oldGridColumns = op.oldGridColumns,
                newGridColumns = op.newGridColumns,
                changes = op.changes.takeIf { it.isNotEmpty() }?.map {
                    TransformChangeDto(it.objectId, it.before.toList(), it.after.toList())
                },
            )
            is JournalOp.Transform -> JournalEntryDto(
                entry.seq, entry.ts, "transform",
                changes = op.changes.map {
                    TransformChangeDto(it.objectId, it.before.toList(), it.after.toList())
                },
            )
            is JournalOp.Modify -> JournalEntryDto(
                entry.seq, entry.ts, "modify",
                before = op.before.map { it.toDto() },
                after = op.after.map { it.toDto() },
            )
            is JournalOp.Layers -> JournalEntryDto(
                entry.seq, entry.ts, "layers",
                before = op.objectsBefore.takeIf { it.isNotEmpty() }?.map { it.toDto() },
                after = op.objectsAfter.takeIf { it.isNotEmpty() }?.map { it.toDto() },
                layersBefore = op.before.map { it.toDto() },
                layersAfter = op.after.map { it.toDto() },
            )
            is JournalOp.Swap -> JournalEntryDto(
                entry.seq, entry.ts, "swap",
                before = op.removed.map { it.toDto() },
                after = op.added.map { it.toDto() },
            )
            is JournalOp.Undo -> JournalEntryDto(entry.seq, entry.ts, "undo", ref = op.ref)
            is JournalOp.Redo -> JournalEntryDto(entry.seq, entry.ts, "redo", ref = op.ref)
        }
        return json.encodeToString(JournalEntryDto.serializer(), dto)
    }

    fun decode(line: String): JournalEntry? = try {
        val dto = json.decodeFromString(JournalEntryDto.serializer(), line)
        val op = when (dto.op) {
            "add" -> JournalOp.Add(dto.objects.orEmpty().map { it.toDomain() })
            "delete" -> JournalOp.Delete(dto.objects.orEmpty().map { it.toDomain() })
            "replace" -> JournalOp.Replace(
                oldType = CanvasType.fromName(dto.oldType ?: return null),
                newType = CanvasType.fromName(dto.newType ?: return null),
                oldSetup = dto.oldSetup?.toDomain(),
                newSetup = dto.newSetup?.toDomain(),
                before = dto.before.orEmpty().map { it.toDomain() },
                after = dto.after.orEmpty().map { it.toDomain() },
                oldTemplate = dto.oldTemplate?.let { Template.valueOf(it) } ?: Template.BLANK,
                newTemplate = dto.newTemplate?.let { Template.valueOf(it) } ?: Template.BLANK,
                oldPageCount = dto.oldPageCount ?: 0,
                newPageCount = dto.newPageCount ?: 0,
                oldPaperColor = dto.oldPaperColor?.let { com.notebelle.core.model.PaperColor.valueOf(it) } ?: com.notebelle.core.model.PaperColor.WHITE,
                newPaperColor = dto.newPaperColor?.let { com.notebelle.core.model.PaperColor.valueOf(it) } ?: com.notebelle.core.model.PaperColor.WHITE,
                // Legacy: GRID_PAGES → layout Griglia.
                oldPageLayoutMode = if (dto.oldType == "GRID_PAGES") com.notebelle.core.model.PageLayoutMode.GRID
                    else dto.oldPageLayoutMode?.let { com.notebelle.core.model.PageLayoutMode.valueOf(it) } ?: com.notebelle.core.model.PageLayoutMode.VERTICAL,
                newPageLayoutMode = if (dto.newType == "GRID_PAGES") com.notebelle.core.model.PageLayoutMode.GRID
                    else dto.newPageLayoutMode?.let { com.notebelle.core.model.PageLayoutMode.valueOf(it) } ?: com.notebelle.core.model.PageLayoutMode.VERTICAL,
                oldGridColumns = dto.oldGridColumns ?: 0,
                newGridColumns = dto.newGridColumns ?: 0,
                oldLayers = dto.layersBefore?.map { it.toDomain() },
                newLayers = dto.layersAfter?.map { it.toDomain() },
            )
            "settings" -> JournalOp.Settings(
                oldTemplate = dto.oldTemplate?.let { runCatching { Template.valueOf(it) }.getOrNull() } ?: Template.BLANK,
                newTemplate = dto.newTemplate?.let { runCatching { Template.valueOf(it) }.getOrNull() } ?: Template.BLANK,
                oldPageCount = dto.oldPageCount ?: 0,
                newPageCount = dto.newPageCount ?: 0,
                oldPaperColor = dto.oldPaperColor?.let { runCatching { com.notebelle.core.model.PaperColor.valueOf(it) }.getOrNull() } ?: com.notebelle.core.model.PaperColor.WHITE,
                newPaperColor = dto.newPaperColor?.let { runCatching { com.notebelle.core.model.PaperColor.valueOf(it) }.getOrNull() } ?: com.notebelle.core.model.PaperColor.WHITE,
                oldPageLayoutMode = dto.oldPageLayoutMode?.let { runCatching { com.notebelle.core.model.PageLayoutMode.valueOf(it) }.getOrNull() } ?: com.notebelle.core.model.PageLayoutMode.VERTICAL,
                newPageLayoutMode = dto.newPageLayoutMode?.let { runCatching { com.notebelle.core.model.PageLayoutMode.valueOf(it) }.getOrNull() } ?: com.notebelle.core.model.PageLayoutMode.VERTICAL,
                oldGridColumns = dto.oldGridColumns ?: 0,
                newGridColumns = dto.newGridColumns ?: 0,
                changes = dto.changes.orEmpty().map {
                    ObjectTransformChange(
                        objectId = it.objectId,
                        before = it.before.toTransform(),
                        after = it.after.toTransform(),
                    )
                },
            )
            "transform" -> JournalOp.Transform(
                dto.changes.orEmpty().map {
                    ObjectTransformChange(
                        objectId = it.objectId,
                        before = it.before.toTransform(),
                        after = it.after.toTransform(),
                    )
                },
            )
            "modify" -> JournalOp.Modify(
                before = dto.before.orEmpty().map { it.toDomain() },
                after = dto.after.orEmpty().map { it.toDomain() },
            )
            "layers" -> JournalOp.Layers(
                before = dto.layersBefore.orEmpty().map { it.toDomain() },
                after = dto.layersAfter.orEmpty().map { it.toDomain() },
                objectsBefore = dto.before.orEmpty().map { it.toDomain() },
                objectsAfter = dto.after.orEmpty().map { it.toDomain() },
            )
            "swap" -> JournalOp.Swap(
                removed = dto.before.orEmpty().map { it.toDomain() },
                added = dto.after.orEmpty().map { it.toDomain() },
            )
            "undo" -> JournalOp.Undo(dto.ref ?: return null)
            "redo" -> JournalOp.Redo(dto.ref ?: return null)
            else -> return null
        }
        JournalEntry(dto.seq, dto.ts, op)
    } catch (_: Exception) {
        null
    }
}

private fun AffineTransform.toList(): List<Float> = listOf(a, b, c, d, tx, ty)

private fun List<Float>.toTransform(): AffineTransform =
    AffineTransform(this[0], this[1], this[2], this[3], this[4], this[5])

private fun PageSetup.toDto(): PageSetupDto = PageSetupDto(width, height, gap)

private fun PageSetupDto.toDomain(): PageSetup = PageSetup(width, height, gap)

private fun SceneObject.toDto(): SceneObjectDto {
    val builder = SceneObjectDto(
        id = id,
        transform = transform.toList(),
        z = z,
        locked = locked,
        hidden = hidden,
        groupId = groupId,
        layerId = layerId,
    )
    return when (val p = payload) {
        is ObjectPayload.StrokePayload -> builder.copy(
            stroke = StrokeDto(
                brushType = p.stroke.brush.type.name,
                colorArgb = p.stroke.brush.colorArgb,
                size = p.stroke.brush.size,
                toolType = p.stroke.toolType.name,
                unitLengthCm = p.stroke.strokeUnitLengthCm,
                points = p.stroke.points.map { PointDto(it.x, it.y, it.tMs, it.pressure, it.tiltRadians, it.orientationRadians) },
                audioRecordingId = p.stroke.audioRecordingId,
                audioOffsetMs = p.stroke.audioOffsetMs,
                opacity = p.stroke.brush.opacity,
                pattern = p.stroke.brush.pattern.name,
            ),
        )
        is ObjectPayload.TextPayload -> builder.copy(
            text = TextDto(
                text = p.text,
                fontSize = p.fontSize,
                colorArgb = p.colorArgb,
                width = p.width,
                height = p.height,
                bold = p.bold,
                italic = p.italic,
                underline = p.underline,
                alignment = p.alignment.name,
            ),
        )
        is ObjectPayload.ImagePayload -> builder.copy(
            image = ImageDto(p.assetId, p.width, p.height),
        )
        is ObjectPayload.PdfPagePayload -> builder.copy(
            pdfPage = PdfPageDto(p.assetId, p.pageIndex, p.width, p.height),
        )
        is ObjectPayload.ShapePayload -> builder.copy(
            shape = ShapeDto(
                p.kind.name, p.width, p.height, p.strokeColorArgb, p.strokeWidth, p.fillColorArgb,
                p.brushType.name, p.opacity, p.dashed,
                p.points.flatMap { listOf(it.first, it.second) },
            ),
        )
        is ObjectPayload.TablePayload -> builder.copy(
            table = TableDto(p.rows, p.cols, p.cellWidth, p.cellHeight, p.cells),
        )
        is ObjectPayload.FramePayload -> builder.copy(
            frame = FrameDto(p.title, p.width, p.height, p.colorArgb),
        )
        is ObjectPayload.ConnectorPayload -> builder.copy(
            connector = ConnectorDto(p.fromId, p.toId, p.colorArgb, p.strokeWidth, p.dashed, p.bidirectional, p.showArrowHead),
        )
        is ObjectPayload.TapePayload -> builder.copy(
            tape = TapeDto(p.width, p.height, p.colorArgb, p.revealed),
        )
        is ObjectPayload.FormulaPayload -> builder.copy(
            formula = FormulaDto(p.latex, p.fontSize, p.colorArgb, p.width, p.height),
        )
    }
}

private fun SceneObjectDto.toDomain(): SceneObject {
    val payload = when {
        stroke != null -> {
            val brushType = BrushType.valueOf(stroke.brushType)
            val opacity = stroke.opacity?.coerceIn(0f, 1f) ?: legacyStrokeOpacity(brushType, stroke.colorArgb)
            ObjectPayload.StrokePayload(
                StrokeData(
                    id = id,
                    brush = BrushSpec(brushType, stroke.colorArgb, stroke.size, opacity, StrokePattern.fromName(stroke.pattern)),
                    points = stroke.points.map { StrokePoint(it.x, it.y, it.t, it.p, it.tilt, it.orient) },
                    toolType = InkToolType.valueOf(stroke.toolType),
                    strokeUnitLengthCm = stroke.unitLengthCm,
                    audioRecordingId = stroke.audioRecordingId,
                    audioOffsetMs = stroke.audioOffsetMs,
                ),
            )
        }
        text != null -> {
            val t = text
            ObjectPayload.TextPayload(
                text = t.text,
                fontSize = t.fontSize,
                colorArgb = t.colorArgb,
                width = t.width,
                height = t.height,
                bold = t.bold,
                italic = t.italic,
                underline = t.underline,
                alignment = runCatching { TextAlignment.valueOf(t.alignment) }.getOrDefault(TextAlignment.LEFT),
            )
        }
        image != null -> ObjectPayload.ImagePayload(image.assetId, image.width, image.height)
        pdfPage != null -> ObjectPayload.PdfPagePayload(pdfPage.assetId, pdfPage.pageIndex, pdfPage.width, pdfPage.height)
        shape != null -> {
            val s = shape
            val poly = if (s.polyPoints.size >= 4) {
                val out = ArrayList<Pair<Float, Float>>(s.polyPoints.size / 2)
                var i = 0
                while (i + 1 < s.polyPoints.size) {
                    out.add(s.polyPoints[i] to s.polyPoints[i + 1])
                    i += 2
                }
                out
            } else emptyList()
            ObjectPayload.ShapePayload(
                kind = runCatching { ShapeKind.valueOf(s.kind) }.getOrDefault(ShapeKind.RECT),
                width = s.width,
                height = s.height,
                strokeColorArgb = s.strokeColorArgb,
                strokeWidth = s.strokeWidth,
                fillColorArgb = s.fillColorArgb,
                brushType = runCatching { BrushType.valueOf(s.brushType) }.getOrDefault(BrushType.PEN),
                opacity = s.opacity,
                dashed = s.dashed,
                points = poly,
            )
        }
        table != null -> ObjectPayload.TablePayload(table.rows, table.cols, table.cellWidth, table.cellHeight, table.cells)
        frame != null -> ObjectPayload.FramePayload(frame.title, frame.width, frame.height, frame.colorArgb)
        connector != null -> ObjectPayload.ConnectorPayload(
            connector.fromId,
            connector.toId,
            connector.colorArgb,
            connector.strokeWidth,
            connector.dashed,
            connector.bidirectional,
            connector.showArrowHead,
        )
        tape != null -> ObjectPayload.TapePayload(tape.width, tape.height, tape.colorArgb, tape.revealed)
        formula != null -> ObjectPayload.FormulaPayload(formula.latex, formula.fontSize, formula.colorArgb, formula.width, formula.height)
        else -> throw IllegalArgumentException("Scene object without payload: $id")
    }
    return SceneObject(
        id = id,
        payload = payload,
        transform = transform.toTransform(),
        z = z,
        locked = locked,
        hidden = hidden,
        groupId = groupId,
        layerId = layerId,
    )
}

private fun Layer.toDto(): LayerDto = LayerDto(id, name, sortOrder, visible, locked)

private fun LayerDto.toDomain(): Layer = Layer(id, name, sortOrder, visible, locked)