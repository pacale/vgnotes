package com.notebelle.imports.starnote

import com.notebelle.core.model.AffineTransform
import com.notebelle.core.model.BrushSpec
import com.notebelle.core.model.BrushType
import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.InkToolType
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.PageLayoutMode
import com.notebelle.core.model.PageSetup
import com.notebelle.core.model.PaperColor
import com.notebelle.core.model.Scene
import com.notebelle.core.model.SceneObject
import com.notebelle.core.model.ShapeKind
import com.notebelle.core.model.StrokeData
import com.notebelle.core.model.StrokePoint
import com.notebelle.core.model.Template
import com.notebelle.core.model.l10nText
import com.notebelle.engine.document.AssetStore
import com.notebelle.engine.document.PageLayout
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.UUID
import java.util.zip.ZipInputStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/**
 * Parser offline puro Kotlin per file StarNote `.note` (archivio ZIP):
 * - Supporta il formato binario nativo StarNote:
 *   - `note/pb/note_info` (titolo e layout pagine `Page[r-c]`)
 *   - `virtual/page/pb/` (coordinate world dei tile/pagine `Page[r-c]`)
 *   - `point/...#points` (header 76 B + record binari 16 B + tabella indice 44 B in coda)
 *   - `shape/Page[...].zip` (ZIP annidato con Protobuf tratti: colore, spessore, matrice 3x3, brush)
 * - Preserva byte-per-byte (SHA-256 invariato) tutti i PDF allegati.
 * - Estrae le immagini allegate (saltando la miniatura copertina `<docUuid>.png`).
 * - Mantiene piena retrocompatibilità con file `#points` testuali e JSON.
 */
object StarNoteParser {

    data class ParsedStarNote(
        val title: String,
        val scene: Scene,
        val report: ImportReport,
        val warnings: List<String>,
    )

    data class PdfPageInfo(val pageCount: Int, val pageSizes: List<Pair<Float, Float>>)

    private data class RawStarPoint(val tsMs: Long, val x: Float, val y: Float, val pressure: Float)

    private data class BinaryShapeMeta(
        val shapeId: String,
        val pageId: String,
        val colorArgb: Int,
        val strokeWidth: Float,
        val alphaFactor: Float,
        val shapeType: Int,
        val pointsFileUuid: String?,
        val matrix: FloatArray?,
    )

    private val json = Json { ignoreUnknownKeys = true }

    fun analyze(input: InputStream, fallbackTitle: String = l10nText(it = "Nota StarNote", en = "StarNote note")): ImportReport {
        val entries = readZipEntries(input)
        val pdfCount = entries.keys.count { it.endsWith(".pdf", ignoreCase = true) }
        val imgCount = entries.keys.count { isContentImageEntry(it) }
        val shapeZips = entries.keys.count { it.contains("/shape/", ignoreCase = true) && it.endsWith(".zip", ignoreCase = true) }
        val pointFiles = entries.keys.count { it.endsWith("#points", ignoreCase = true) || it.contains("points", ignoreCase = true) }
        val notes = mutableListOf<String>()
        if (pdfCount > 0) notes += l10nText(it = "$pdfCount PDF originali rilevati (verranno preservati intatti)", en = "$pdfCount original PDFs detected (will be preserved intact)")
        if (imgCount > 0) notes += l10nText(it = "$imgCount immagini rilevate", en = "$imgCount images detected")
        if (shapeZips > 0) notes += l10nText(it = "$shapeZips livelli tratti StarNote rilevati", en = "$shapeZips StarNote stroke layers detected")
        if (pointFiles > 0) notes += l10nText(it = "$pointFiles file punti rilevati", en = "$pointFiles point files detected")
        if (entries.isEmpty()) notes += l10nText(it = "Archivio vuoto o non ZIP valido", en = "Empty archive or invalid ZIP")
        return ImportReport(
            format = "StarNote (.note)",
            objectCount = pdfCount + imgCount + shapeZips + pointFiles,
            fidelityNotes = notes,
        )
    }

    fun parseToScene(
        input: InputStream,
        targetDocumentId: String,
        assets: AssetStore,
        fallbackTitle: String = l10nText(it = "Nota StarNote", en = "StarNote note"),
        pdfInspector: (ByteArray) -> PdfPageInfo? = { null },
    ): ParsedStarNote {
        val entries = readZipEntries(input)
        val warnings = mutableListOf<String>()
        val fidelity = mutableListOf<String>()
        val objects = mutableListOf<SceneObject>()
        val setup = PageSetup()
        val pageMode = PageLayoutMode.VERTICAL
        var z = 1
        var title = fallbackTitle.trim().ifBlank { l10nText(it = "Nota StarNote", en = "StarNote note") }
        var pageCursor = 0

        if (entries.isEmpty()) {
            warnings += l10nText(it = "Il file .note non è un archivio ZIP valido o è vuoto.", en = "The .note file is empty or not a valid ZIP archive.")
            return ParsedStarNote(
                title = title,
                scene = Scene(targetDocumentId, CanvasType.PAGED, pageSetup = setup, pageCount = 1),
                report = ImportReport("StarNote (.note)", 0, warnings),
                warnings = warnings,
            )
        }

        // 1. Estrai titolo da `note/pb/note_info` (formato StarNote reale) o JSON manifest
        entries.entries.firstOrNull { (name, _) ->
            name.endsWith("/note/pb/note_info", ignoreCase = true) || name.equals("note_info", ignoreCase = true)
        }?.let { (_, bytes) ->
            extractTitleFromNoteInfoPb(bytes)?.takeIf { it.isNotBlank() }?.let { title = it }
        }
        entries.entries.firstOrNull { (name, _) ->
            name.endsWith(".json", ignoreCase = true) &&
                (name.contains("meta", ignoreCase = true) || name.contains("manifest", ignoreCase = true) || name.contains("note", ignoreCase = true))
        }?.let { (_, bytes) ->
            runCatching {
                val obj = json.parseToJsonElement(bytes.toString(Charsets.UTF_8)).jsonObject
                (obj["title"] ?: obj["name"] ?: obj["noteName"])?.let {
                    val t = (it as? JsonPrimitive)?.contentOrNull?.trim()
                    if (!t.isNullOrBlank()) title = t
                }
            }
        }

        // 2. Preserva i PDF originali byte-per-byte e mappali pagina-per-pagina sulle pagine PAGED
        val pdfEntries = entries.entries
            .filter { (name, bytes) -> name.endsWith(".pdf", ignoreCase = true) && isPdfMagic(bytes) }
            .sortedBy { it.key }
        var totalPdfPages = 0
        for ((_, pdfBytes) in pdfEntries) {
            val assetId = assets.save(targetDocumentId, pdfBytes, "pdf")
            val info = pdfInspector(pdfBytes)
            val count = (info?.pageCount ?: 1).coerceAtLeast(1)
            val group = UUID.randomUUID().toString()
            for (i in 0 until count) {
                val (pw, ph) = info?.pageSizes?.getOrNull(i) ?: (setup.width to setup.height)
                val rect = PageLayout.pageRect(pageMode, setup, pageCursor, 1)
                val tw = (rect.maxX - rect.minX).coerceAtLeast(1f)
                val th = (rect.maxY - rect.minY).coerceAtLeast(1f)
                val scale = minOf(tw / pw.coerceAtLeast(1f), th / ph.coerceAtLeast(1f))
                val fitW = pw * scale
                val fitH = ph * scale
                val tx = rect.minX + (tw - fitW) / 2f
                val ty = rect.minY + (th - fitH) / 2f
                objects += SceneObject(
                    id = UUID.randomUUID().toString(),
                    payload = ObjectPayload.PdfPagePayload(assetId, i, fitW, fitH),
                    transform = AffineTransform.translation(tx, ty),
                    z = z++,
                    locked = true,
                    groupId = group,
                )
                pageCursor++
                totalPdfPages++
            }
        }
        if (totalPdfPages > 0) fidelity += l10nText(it = "$totalPdfPages pagine PDF importate con asset originale intatto", en = "$totalPdfPages PDF pages imported with original asset intact")

        // 3. Estrai immagini allegate (salta la miniatura copertina <docUuid>/<docUuid>.png)
        val imgEntries = entries.entries.filter { isContentImageEntry(it.key) }.sortedBy { it.key }
        var imgIdx = 0
        for ((name, bytes) in imgEntries) {
            val ext = name.substringAfterLast('.', "png").lowercase()
            val assetId = assets.save(targetDocumentId, bytes, ext)
            val targetPage = if (pageCursor > 0) (imgIdx % pageCursor) else 0
            val rect = PageLayout.pageRect(pageMode, setup, targetPage, 1)
            objects += SceneObject(
                id = UUID.randomUUID().toString(),
                payload = ObjectPayload.ImagePayload(assetId, width = 260f, height = 180f),
                transform = AffineTransform.translation(rect.minX + 36f, rect.minY + 36f + (imgIdx % 3) * 200f),
                z = z++,
            )
            imgIdx++
        }
        if (imgIdx > 0) fidelity += l10nText(it = "$imgIdx immagini importate", en = "$imgIdx images imported")

        // 4A. Formato BINARIO nativo StarNote (point/...#points + shape/*.zip + virtual/page/pb/*)
        val pageOrigins = extractVirtualPageOrigins(entries)
        val binaryStrokesByKey = LinkedHashMap<String, List<RawStarPoint>>()
        val binaryStrokesById = LinkedHashMap<String, List<RawStarPoint>>()
        for ((name, bytes) in entries.entries) {
            if (name.endsWith("#points", ignoreCase = true) && isBinaryPointsFile(bytes)) {
                val decoded = decodeBinaryPointsFile(bytes)
                for ((key, pts) in decoded.byFileAndStrokeId) {
                    binaryStrokesByKey[key] = pts
                }
                for ((sid, pts) in decoded.byStrokeId) {
                    binaryStrokesById.putIfAbsent(sid, pts)
                }
            }
        }

        val binaryShapes = mutableListOf<BinaryShapeMeta>()
        for ((name, bytes) in entries.entries.sortedBy { it.key }) {
            if (name.contains("/shape/", ignoreCase = true) && name.endsWith(".zip", ignoreCase = true)) {
                val pageIdFromName = name.substringAfterLast('/').substringBefore('#')
                binaryShapes += decodeNestedShapeZip(bytes, pageIdFromName)
            }
        }

        var binaryStrokeCount = 0
        var isStarNoteInfinite = false
        if (binaryStrokesById.isNotEmpty()) {
            // Determina la scala: StarNote usa tipicamente tile 2100x2100 -> mappato a ~595 world units.
            val coordScale = setup.width / 2100f
            val multiTile = pageOrigins.keys.any { k ->
                k.startsWith("Page[") && k != "Page[0-0]"
            }
            isStarNoteInfinite = totalPdfPages == 0 && multiTile

            val rawStrokes = mutableListOf<Triple<BinaryShapeMeta, List<RawStarPoint>, Pair<Float, Float>>>()
            val consumedIds = HashSet<String>()

            for (meta in binaryShapes) {
                // shapeType == 2000 è un riferimento proxy cross-tile allo stesso tratto già definito altrove.
                if (meta.shapeType == 2000) continue
                val key = meta.pointsFileUuid?.let { "$it:${meta.shapeId}" }
                val pts = (key?.let { binaryStrokesByKey[it] } ?: binaryStrokesById[meta.shapeId]) ?: continue
                if (pts.size < 2) continue
                if (!consumedIds.add(meta.shapeId)) continue
                val tileOrigin = pageOrigins[meta.pageId] ?: (0f to 0f)
                rawStrokes += Triple(meta, pts, tileOrigin)
            }

            // Eventuali tratti presenti nei file #points non referenziati da shape/*.zip (fallback sicuro).
            if (rawStrokes.isEmpty()) {
                for ((sid, pts) in binaryStrokesById) {
                    if (pts.size < 2) continue
                    val fallbackMeta = BinaryShapeMeta(
                        shapeId = sid,
                        pageId = "Page[0-0]",
                        colorArgb = 0xFF1A1A1A.toInt(),
                        strokeWidth = 10f,
                        alphaFactor = 1f,
                        shapeType = 5,
                        pointsFileUuid = null,
                        matrix = null,
                    )
                    rawStrokes += Triple(fallbackMeta, pts, 0f to 0f)
                }
            }

            // Trasforma tutti i punti in coordinate mondo VGnotes e normalizza l'origine se non c'è PDF.
            data class PendingStroke(val meta: BinaryShapeMeta, val points: List<StrokePoint>)
            val transformed = ArrayList<PendingStroke>(rawStrokes.size)
            var minX = Float.POSITIVE_INFINITY
            var minY = Float.POSITIVE_INFINITY

            for ((meta, rawPts, tileOrigin) in rawStrokes) {
                val m = meta.matrix
                val mapped = rawPts.map { p ->
                    val lx = if (m != null && m.size >= 6) (m[0] * p.x + m[1] * p.y + m[2]) else p.x
                    val ly = if (m != null && m.size >= 6) (m[3] * p.x + m[4] * p.y + m[5]) else p.y
                    val wx = (lx + tileOrigin.first) * coordScale
                    val wy = (ly + tileOrigin.second) * coordScale
                    if (wx < minX) minX = wx
                    if (wy < minY) minY = wy
                    StrokePoint(wx, wy, p.tsMs, p.pressure)
                }
                transformed += PendingStroke(meta, mapped)
            }

            val shiftX = if (totalPdfPages == 0 && minX.isFinite() && (minX < 24f || minX > 400f)) (48f - minX) else 0f
            val shiftY = if (totalPdfPages == 0 && minY.isFinite() && (minY < 24f || minY > 400f)) (48f - minY) else 0f

            for (ps in transformed) {
                val id = UUID.randomUUID().toString()
                val brushType = if (ps.meta.alphaFactor < 0.85f) BrushType.HIGHLIGHTER else BrushType.PEN
                val width = (ps.meta.strokeWidth * coordScale).coerceIn(1.5f, 36f)
                val opacity = ps.meta.alphaFactor.coerceIn(0.15f, 1f)
                val finalPts = if (shiftX != 0f || shiftY != 0f) {
                    ps.points.map { it.copy(x = it.x + shiftX, y = it.y + shiftY) }
                } else {
                    ps.points
                }
                objects += SceneObject(
                    id = id,
                    payload = ObjectPayload.StrokePayload(
                        StrokeData(
                            id = id,
                            brush = BrushSpec(brushType, ps.meta.colorArgb, width, opacity),
                            points = finalPts,
                            toolType = InkToolType.STYLUS,
                        ),
                    ),
                    transform = AffineTransform.IDENTITY,
                    z = z++,
                )
                binaryStrokeCount++
            }
        }

        // 4B. Decodifica tratti #points testuali e file JSON (tratti / forme / testi)
        var textStrokeCount = 0
        var shapeAndTextCount = 0
        for ((name, bytes) in entries.entries.sortedBy { it.key }) {
            val lower = name.lowercase()
            when {
                lower.endsWith(".json") -> {
                    val parsed = parseJsonObjects(bytes.toString(Charsets.UTF_8), setup, pageMode, z)
                    objects += parsed
                    z += parsed.size
                    textStrokeCount += parsed.count { it.payload is ObjectPayload.StrokePayload }
                    shapeAndTextCount += parsed.count { it.payload is ObjectPayload.ShapePayload || it.payload is ObjectPayload.TextPayload }
                }
                (lower.contains("points") || lower.endsWith(".pts") || lower.endsWith(".txt")) && !isBinaryPointsFile(bytes) -> {
                    val parsed = parseHashPointsText(bytes.toString(Charsets.UTF_8), z)
                    objects += parsed
                    z += parsed.size
                    textStrokeCount += parsed.size
                }
            }
        }

        val totalStrokes = binaryStrokeCount + textStrokeCount
        if (totalStrokes > 0) fidelity += l10nText(it = "$totalStrokes tratti StarNote convertiti", en = "$totalStrokes StarNote strokes converted")
        if (shapeAndTextCount > 0) fidelity += l10nText(it = "$shapeAndTextCount forme/testi convertiti", en = "$shapeAndTextCount shapes/texts converted")

        val canvasType = if (isStarNoteInfinite) CanvasType.INFINITE else CanvasType.PAGED
        val finalPageCount = if (canvasType == CanvasType.INFINITE) {
            1
        } else {
            maxOf(
                1,
                pageCursor,
                PageLayout.pageCountForContent(objects, pageMode, setup, 1),
            )
        }
        val scene = Scene(
            documentId = targetDocumentId,
            canvasType = canvasType,
            pageSetup = if (canvasType == CanvasType.PAGED) setup else null,
            pageCount = finalPageCount,
            pageLayoutMode = pageMode,
            objects = objects,
            template = Template.BLANK,
            paperColor = PaperColor.WHITE,
        )
        val report = ImportReport(
            format = "StarNote (.note)",
            objectCount = objects.size,
            fidelityNotes = fidelity.ifEmpty { listOf(l10nText(it = "Struttura base importata ($finalPageCount pagine)", en = "Basic structure imported ($finalPageCount pages)")) },
        )
        return ParsedStarNote(title = title, scene = scene, report = report, warnings = warnings)
    }

    // ---- Decoder binario nativo StarNote (.note) ------------------------------

    private data class DecodedPointsFile(
        val byFileAndStrokeId: Map<String, List<RawStarPoint>>,
        val byStrokeId: Map<String, List<RawStarPoint>>,
    )

    private fun isBinaryPointsFile(bytes: ByteArray): Boolean =
        bytes.size >= 84 &&
            bytes[0] == 0.toByte() && bytes[1] == 0.toByte() &&
            bytes[2] == 0.toByte() && bytes[3] == 1.toByte()

    private fun decodeBinaryPointsFile(bytes: ByteArray): DecodedPointsFile {
        val byFileAndId = LinkedHashMap<String, List<RawStarPoint>>()
        val byId = LinkedHashMap<String, List<RawStarPoint>>()
        if (!isBinaryPointsFile(bytes)) return DecodedPointsFile(byFileAndId, byId)
        val pointsFileUuid = String(bytes, 40, 36, Charsets.US_ASCII).trim()
        val indexOffset = readIntBE(bytes, bytes.size - 4)
        val indexLen = bytes.size - 4 - indexOffset
        if (indexOffset < 76 || indexLen <= 0 || indexLen % 44 != 0) {
            return DecodedPointsFile(byFileAndId, byId)
        }
        val entryCount = indexLen / 44
        for (i in 0 until entryCount) {
            val base = indexOffset + i * 44
            val strokeId = String(bytes, base, 36, Charsets.US_ASCII).trim()
            val sliceOff = readIntBE(bytes, base + 36)
            val sliceLen = readIntBE(bytes, base + 40)
            if (strokeId.isEmpty() || sliceOff < 76 || sliceLen < 20 || sliceOff + sliceLen > indexOffset) continue
            val recCount = (sliceLen - 4) / 16
            if (recCount < 2) continue
            val pts = ArrayList<RawStarPoint>(recCount)
            for (k in 0 until recCount) {
                val p = sliceOff + k * 16
                val ts = readIntBE(bytes, p).toLong() and 0xFFFFFFFFL
                val x = Float.fromBits(readIntBE(bytes, p + 4))
                val y = Float.fromBits(readIntBE(bytes, p + 8))
                val rawPressure = readUShortBE(bytes, p + 14)
                val pressure = (rawPressure / 32767f).coerceIn(0.08f, 1f)
                if (x.isFinite() && y.isFinite()) {
                    pts += RawStarPoint(ts, x, y, pressure)
                }
            }
            if (pts.size >= 2) {
                byFileAndId["$pointsFileUuid:$strokeId"] = pts
                byId[strokeId] = pts
            }
        }
        return DecodedPointsFile(byFileAndId, byId)
    }

    private fun decodeNestedShapeZip(zipBytes: ByteArray, pageId: String): List<BinaryShapeMeta> {
        val innerEntries = readZipEntries(ByteArrayInputStream(zipBytes))
        val out = ArrayList<BinaryShapeMeta>()
        for ((_, pbBytes) in innerEntries) {
            var pos = 0
            while (pos < pbBytes.size) {
                val (tag, next1) = readVarint(pbBytes, pos)
                pos = next1
                val wireType = (tag and 7L).toInt()
                when (wireType) {
                    2 -> {
                        val (lenL, next2) = readVarint(pbBytes, pos)
                        pos = next2
                        val len = lenL.toInt()
                        if (len <= 0 || pos + len > pbBytes.size) break
                        parseSingleShapeMessage(pbBytes, pos, pos + len, pageId)?.let { out += it }
                        pos += len
                    }
                    0 -> pos = readVarint(pbBytes, pos).second
                    1 -> pos += 8
                    5 -> pos += 4
                    else -> break
                }
            }
        }
        return out
    }

    private fun parseSingleShapeMessage(buf: ByteArray, start: Int, end: Int, pageId: String): BinaryShapeMeta? {
        var pos = start
        var shapeId: String? = null
        var colorArgb = 0xFF1A1A1A.toInt()
        var strokeWidth = 10f
        var alphaFactor = 1f
        var shapeType = 5
        var pointsFileUuid: String? = null
        var matrix: FloatArray? = null

        while (pos < end) {
            val (tag, n1) = readVarint(buf, pos)
            pos = n1
            val fieldNum = (tag ushr 3).toInt()
            val wireType = (tag and 7L).toInt()
            when (wireType) {
                0 -> {
                    val (v, n2) = readVarint(buf, pos)
                    pos = n2
                    when (fieldNum) {
                        4 -> colorArgb = (v and 0xFFFFFFFFL).toInt()
                        12 -> shapeType = v.toInt()
                    }
                }
                1 -> pos += 8
                5 -> {
                    if (pos + 4 > end) break
                    val bits = readIntLE(buf, pos)
                    pos += 4
                    if (fieldNum == 5) {
                        val w = Float.fromBits(bits)
                        if (w.isFinite() && w > 0f) strokeWidth = w
                    }
                }
                2 -> {
                    val (lenL, n2) = readVarint(buf, pos)
                    pos = n2
                    val len = lenL.toInt()
                    if (len < 0 || pos + len > end) break
                    when (fieldNum) {
                        1 -> shapeId = String(buf, pos, len, Charsets.UTF_8).trim()
                        16 -> pointsFileUuid = String(buf, pos, len, Charsets.UTF_8).trim()
                        8 -> {
                            val raw = String(buf, pos, len, Charsets.UTF_8)
                            runCatching {
                                val arr = json.parseToJsonElement(raw).jsonObject["values"]?.jsonArray
                                if (arr != null && arr.size >= 6) {
                                    matrix = FloatArray(6) { i -> (arr[i] as? JsonPrimitive)?.floatOrNull ?: if (i == 0 || i == 4) 1f else 0f }
                                }
                            }
                        }
                        11 -> {
                            val raw = String(buf, pos, len, Charsets.UTF_8)
                            runCatching {
                                val obj = json.parseToJsonElement(raw).jsonObject
                                (obj["alphaFactor"] as? JsonPrimitive)?.floatOrNull?.let { alphaFactor = it }
                            }
                        }
                    }
                    pos += len
                }
                else -> break
            }
        }
        val id = shapeId?.takeIf { it.isNotBlank() } ?: return null
        return BinaryShapeMeta(
            shapeId = id,
            pageId = pageId,
            colorArgb = colorArgb,
            strokeWidth = strokeWidth,
            alphaFactor = alphaFactor,
            shapeType = shapeType,
            pointsFileUuid = pointsFileUuid,
            matrix = matrix,
        )
    }

    private fun extractTitleFromNoteInfoPb(bytes: ByteArray): String? {
        var pos = 0
        while (pos < bytes.size) {
            val (tag, n1) = readVarint(bytes, pos)
            pos = n1
            val fieldNum = (tag ushr 3).toInt()
            val wireType = (tag and 7L).toInt()
            if (wireType == 2) {
                val (lenL, n2) = readVarint(bytes, pos)
                pos = n2
                val len = lenL.toInt()
                if (len <= 0 || pos + len > bytes.size) break
                if (fieldNum == 1) {
                    // Messaggio interno note_info: campo 6 = titolo nota
                    var i = pos
                    val end = pos + len
                    while (i < end) {
                        val (t2, m1) = readVarint(bytes, i)
                        i = m1
                        val fn2 = (t2 ushr 3).toInt()
                        val wt2 = (t2 and 7L).toInt()
                        when (wt2) {
                            0 -> i = readVarint(bytes, i).second
                            1 -> i += 8
                            5 -> i += 4
                            2 -> {
                                val (l2, m2) = readVarint(bytes, i)
                                i = m2
                                val ilen = l2.toInt()
                                if (ilen < 0 || i + ilen > end) break
                                if (fn2 == 6) {
                                    val candidate = String(bytes, i, ilen, Charsets.UTF_8).trim()
                                    if (candidate.isNotBlank() && !candidate.startsWith("{")) return candidate
                                }
                                i += ilen
                            }
                            else -> break
                        }
                    }
                }
                pos += len
            } else if (wireType == 0) {
                pos = readVarint(bytes, pos).second
            } else if (wireType == 1) {
                pos += 8
            } else if (wireType == 5) {
                pos += 4
            } else {
                break
            }
        }
        return null
    }

    private fun extractVirtualPageOrigins(entries: Map<String, ByteArray>): Map<String, Pair<Float, Float>> {
        val result = LinkedHashMap<String, Pair<Float, Float>>()
        for ((name, bytes) in entries) {
            if (!name.contains("/virtual/page/pb/", ignoreCase = true) || bytes.isEmpty()) continue
            var pos = 0
            while (pos < bytes.size) {
                val (tag, n1) = readVarint(bytes, pos)
                pos = n1
                val wt = (tag and 7L).toInt()
                if (wt == 2) {
                    val (lenL, n2) = readVarint(bytes, pos)
                    pos = n2
                    val len = lenL.toInt()
                    if (len <= 0 || pos + len > bytes.size) break
                    var i = pos
                    val end = pos + len
                    var pageName: String? = null
                    var origin: Pair<Float, Float>? = null
                    while (i < end) {
                        val (t2, m1) = readVarint(bytes, i)
                        i = m1
                        val fn2 = (t2 ushr 3).toInt()
                        val wt2 = (t2 and 7L).toInt()
                        when (wt2) {
                            0 -> i = readVarint(bytes, i).second
                            1 -> i += 8
                            5 -> i += 4
                            2 -> {
                                val (l2, m2) = readVarint(bytes, i)
                                i = m2
                                val ilen = l2.toInt()
                                if (ilen < 0 || i + ilen > end) break
                                val str = String(bytes, i, ilen, Charsets.UTF_8)
                                if (fn2 == 1 && str.startsWith("Page[")) pageName = str
                                if (fn2 == 6 && str.startsWith("{")) {
                                    runCatching {
                                        val obj = json.parseToJsonElement(str).jsonObject
                                        val left = (obj["left"] as? JsonPrimitive)?.floatOrNull ?: 0f
                                        val top = (obj["top"] as? JsonPrimitive)?.floatOrNull ?: 0f
                                        origin = left to top
                                    }
                                }
                                i += ilen
                            }
                            else -> break
                        }
                    }
                    if (pageName != null && origin != null) result[pageName] = origin
                    pos += len
                } else if (wt == 0) {
                    pos = readVarint(bytes, pos).second
                } else if (wt == 1) {
                    pos += 8
                } else if (wt == 5) {
                    pos += 4
                } else {
                    break
                }
            }
        }
        return result
    }

    private fun readVarint(buf: ByteArray, start: Int): Pair<Long, Int> {
        var res = 0L
        var shift = 0
        var i = start
        while (i < buf.size && shift < 64) {
            val b = buf[i].toInt() and 0xFF
            i++
            res = res or ((b and 0x7F).toLong() shl shift)
            if ((b and 0x80) == 0) return res to i
            shift += 7
        }
        return res to i
    }

    private fun readIntBE(buf: ByteArray, offset: Int): Int =
        ((buf[offset].toInt() and 0xFF) shl 24) or
            ((buf[offset + 1].toInt() and 0xFF) shl 16) or
            ((buf[offset + 2].toInt() and 0xFF) shl 8) or
            (buf[offset + 3].toInt() and 0xFF)

    private fun readIntLE(buf: ByteArray, offset: Int): Int =
        (buf[offset].toInt() and 0xFF) or
            ((buf[offset + 1].toInt() and 0xFF) shl 8) or
            ((buf[offset + 2].toInt() and 0xFF) shl 16) or
            ((buf[offset + 3].toInt() and 0xFF) shl 24)

    private fun readUShortBE(buf: ByteArray, offset: Int): Int =
        ((buf[offset].toInt() and 0xFF) shl 8) or (buf[offset + 1].toInt() and 0xFF)

    /**
     * Parser per formato `#points` testuale (fallback/retrocompatibilità).
     */
    internal fun parseHashPointsText(raw: String, startZ: Int): List<SceneObject> {
        val result = mutableListOf<SceneObject>()
        var currentPoints = mutableListOf<StrokePoint>()
        var color = 0xFF1B5FAA.toInt()
        var size = 3f
        var brush = BrushType.PEN
        var z = startZ

        fun flush() {
            if (currentPoints.size >= 2) {
                val id = UUID.randomUUID().toString()
                result += SceneObject(
                    id = id,
                    payload = ObjectPayload.StrokePayload(
                        StrokeData(
                            id = id,
                            brush = BrushSpec(brush, color, size, if (brush == BrushType.HIGHLIGHTER) 0.4f else 1f),
                            points = currentPoints.toList(),
                            toolType = InkToolType.STYLUS,
                        ),
                    ),
                    transform = AffineTransform.IDENTITY,
                    z = z++,
                )
            }
            currentPoints = mutableListOf()
        }

        raw.lineSequence().forEachIndexed { lineIdx, rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#points", ignoreCase = true)) {
                flush()
                Regex("color=([#0-9a-fA-Fx]+)", RegexOption.IGNORE_CASE).find(line)?.groupValues?.getOrNull(1)?.let {
                    parseColor(it)?.let { c -> color = c }
                }
                Regex("size=([0-9.]+)", RegexOption.IGNORE_CASE).find(line)?.groupValues?.getOrNull(1)?.toFloatOrNull()?.let {
                    size = it.coerceIn(1f, 40f)
                }
                Regex("brush=([a-zA-Z]+)", RegexOption.IGNORE_CASE).find(line)?.groupValues?.getOrNull(1)?.let { b ->
                    brush = when (b.uppercase()) {
                        "HIGHLIGHTER", "MARKER" -> BrushType.HIGHLIGHTER
                        "PENCIL" -> BrushType.PENCIL
                        else -> BrushType.PEN
                    }
                }
                return@forEachIndexed
            }
            if (line.startsWith("#")) return@forEachIndexed
            val parts = line.split(',', ' ', ';', '\t').filter { it.isNotBlank() }
            if (parts.size >= 2) {
                val x = parts[0].toFloatOrNull()
                val y = parts[1].toFloatOrNull()
                val p = parts.getOrNull(2)?.toFloatOrNull()?.coerceIn(0f, 1f) ?: 0.5f
                if (x != null && y != null && x.isFinite() && y.isFinite()) {
                    currentPoints += StrokePoint(x, y, lineIdx * 8L, p)
                }
            }
        }
        flush()
        return result
    }

    private fun parseJsonObjects(raw: String, setup: PageSetup, mode: PageLayoutMode, startZ: Int): List<SceneObject> {
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return emptyList()
        val out = mutableListOf<SceneObject>()
        var z = startZ

        fun parseStrokesArray(arr: JsonArray, pageOffsetY: Float) {
            for (el in arr) {
                val obj = runCatching { el.jsonObject }.getOrNull() ?: continue
                val ptsArr = (obj["points"] ?: obj["pts"])?.let { runCatching { it.jsonArray }.getOrNull() } ?: continue
                val pts = ptsArr.mapIndexedNotNull { idx, pEl ->
                    when (pEl) {
                        is JsonArray -> {
                            val px = (pEl.getOrNull(0) as? JsonPrimitive)?.floatOrNull ?: return@mapIndexedNotNull null
                            val py = (pEl.getOrNull(1) as? JsonPrimitive)?.floatOrNull ?: return@mapIndexedNotNull null
                            val pr = (pEl.getOrNull(2) as? JsonPrimitive)?.floatOrNull ?: 0.5f
                            StrokePoint(px, py + pageOffsetY, idx * 8L, pr.coerceIn(0f, 1f))
                        }
                        is JsonObject -> {
                            val px = (pEl["x"] as? JsonPrimitive)?.floatOrNull ?: return@mapIndexedNotNull null
                            val py = (pEl["y"] as? JsonPrimitive)?.floatOrNull ?: return@mapIndexedNotNull null
                            val pr = (pEl["p"] ?: pEl["pressure"])?.let { (it as? JsonPrimitive)?.floatOrNull } ?: 0.5f
                            StrokePoint(px, py + pageOffsetY, idx * 8L, pr.coerceIn(0f, 1f))
                        }
                        else -> null
                    }
                }
                if (pts.size < 2) continue
                val color = (obj["color"] as? JsonPrimitive)?.let { it.intOrNull ?: parseColor(it.contentOrNull) } ?: 0xFF1B5FAA.toInt()
                val size = ((obj["size"] ?: obj["strokeWidth"]) as? JsonPrimitive)?.floatOrNull?.coerceIn(1f, 40f) ?: 3f
                val brush = when ((obj["brush"] as? JsonPrimitive)?.contentOrNull?.uppercase()) {
                    "HIGHLIGHTER", "MARKER" -> BrushType.HIGHLIGHTER
                    "PENCIL" -> BrushType.PENCIL
                    else -> BrushType.PEN
                }
                val id = UUID.randomUUID().toString()
                out += SceneObject(
                    id = id,
                    payload = ObjectPayload.StrokePayload(
                        StrokeData(id, BrushSpec(brush, color, size, if (brush == BrushType.HIGHLIGHTER) 0.4f else 1f), pts, InkToolType.STYLUS),
                    ),
                    transform = AffineTransform.IDENTITY,
                    z = z++,
                )
            }
        }

        fun parseShapesArray(arr: JsonArray, pageOffsetY: Float) {
            for (el in arr) {
                val obj = runCatching { el.jsonObject }.getOrNull() ?: continue
                val kind = when ((obj["kind"] ?: obj["type"])?.let { (it as? JsonPrimitive)?.contentOrNull?.uppercase() }) {
                    "ELLIPSE", "CIRCLE", "OVAL" -> ShapeKind.ELLIPSE
                    "LINE" -> ShapeKind.LINE
                    "ARROW" -> ShapeKind.ARROW
                    "TRIANGLE" -> ShapeKind.TRIANGLE
                    "DIAMOND" -> ShapeKind.DIAMOND
                    else -> ShapeKind.RECT
                }
                val x = (obj["x"] as? JsonPrimitive)?.floatOrNull ?: 0f
                val y = (obj["y"] as? JsonPrimitive)?.floatOrNull ?: 0f
                val w = (obj["width"] ?: obj["w"])?.let { (it as? JsonPrimitive)?.floatOrNull } ?: 80f
                val h = (obj["height"] ?: obj["h"])?.let { (it as? JsonPrimitive)?.floatOrNull } ?: 60f
                val color = (obj["color"] as? JsonPrimitive)?.let { it.intOrNull ?: parseColor(it.contentOrNull) } ?: 0xFF1B5FAA.toInt()
                val sw = (obj["strokeWidth"] as? JsonPrimitive)?.floatOrNull ?: 2.5f
                out += SceneObject(
                    id = UUID.randomUUID().toString(),
                    payload = ObjectPayload.ShapePayload(kind, w, h, color, sw),
                    transform = AffineTransform.translation(x, y + pageOffsetY),
                    z = z++,
                )
            }
        }

        root["strokes"]?.let { runCatching { it.jsonArray }.getOrNull() }?.let { parseStrokesArray(it, 0f) }
        root["shapes"]?.let { runCatching { it.jsonArray }.getOrNull() }?.let { parseShapesArray(it, 0f) }
        root["pages"]?.let { runCatching { it.jsonArray }.getOrNull() }?.forEachIndexed { pageIdx, pageEl ->
            val pObj = runCatching { pageEl.jsonObject }.getOrNull() ?: return@forEachIndexed
            val rect = PageLayout.pageRect(mode, setup, pageIdx, 1)
            pObj["strokes"]?.let { runCatching { it.jsonArray }.getOrNull() }?.let { parseStrokesArray(it, rect.minY) }
            pObj["shapes"]?.let { runCatching { it.jsonArray }.getOrNull() }?.let { parseShapesArray(it, rect.minY) }
            pObj["texts"]?.let { runCatching { it.jsonArray }.getOrNull() }?.forEach { tEl ->
                val tObj = runCatching { tEl.jsonObject }.getOrNull() ?: return@forEach
                val txt = (tObj["text"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@forEach
                val tx = (tObj["x"] as? JsonPrimitive)?.floatOrNull ?: 40f
                val ty = (tObj["y"] as? JsonPrimitive)?.floatOrNull ?: 40f
                out += SceneObject(
                    id = UUID.randomUUID().toString(),
                    payload = ObjectPayload.TextPayload(txt, 18f, 0xFF222222.toInt(), 300f, 36f),
                    transform = AffineTransform.translation(tx, ty + rect.minY),
                    z = z++,
                )
            }
        }
        return out
    }

    private fun readZipEntries(input: InputStream): Map<String, ByteArray> {
        val map = LinkedHashMap<String, ByteArray>()
        runCatching {
            ZipInputStream(input).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && !entry.name.contains("..")) {
                        map[entry.name] = zis.readBytes()
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }
        return map
    }

    private fun isPdfMagic(bytes: ByteArray): Boolean =
        bytes.size >= 4 && bytes[0] == 0x25.toByte() && bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x44.toByte() && bytes[3] == 0x46.toByte()

    /** Salta la miniatura copertina `<docUuid>/<docUuid>.png` di StarNote, tenendo le immagini reali. */
    private fun isContentImageEntry(name: String): Boolean {
        val l = name.lowercase()
        val isImg = l.endsWith(".png") || l.endsWith(".jpg") || l.endsWith(".jpeg") || l.endsWith(".webp")
        if (!isImg) return false
        val parts = name.split('/').filter { it.isNotBlank() }
        if (parts.size == 2 && parts[1].substringBeforeLast('.').equals(parts[0], ignoreCase = true)) {
            return false
        }
        return true
    }

    private fun parseColor(raw: String?): Int? {
        val clean = raw?.trim()?.removePrefix("#")?.removePrefix("0x")?.removePrefix("0X") ?: return null
        return when (clean.length) {
            6 -> clean.toIntOrNull(16)?.let { (0xFF shl 24) or it }
            8 -> clean.toLongOrNull(16)?.toInt()
            else -> null
        }
    }
}
