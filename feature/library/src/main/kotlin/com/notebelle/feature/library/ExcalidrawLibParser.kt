package com.notebelle.feature.library

import com.notebelle.core.model.AffineTransform
import com.notebelle.core.model.BrushSpec
import com.notebelle.core.model.BrushType
import com.notebelle.core.model.InkToolType
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.SceneObject
import com.notebelle.core.model.ShapeKind
import com.notebelle.core.model.StrokeData
import com.notebelle.core.model.StrokePoint
import com.notebelle.core.model.l10nText
import java.util.UUID
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/**
 * Parser offline puro Kotlin per file `.excalidrawlib` (v2 `libraryItems` e v1 `library`).
 * Converte rectangle, ellipse, diamond, line, arrow, freedraw e text in [SceneObject] VGnotes.
 */
object ExcalidrawLibParser {

    data class ParsedLibraryEntry(
        val name: String,
        val objects: List<SceneObject>,
    )

    private val json = Json { ignoreUnknownKeys = true }

    fun parse(rawJson: String): List<ParsedLibraryEntry> {
        val root = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return emptyList()
        val entries = ArrayList<ParsedLibraryEntry>()

        // Formato v2: { "type": "excalidrawlib", "version": 2, "libraryItems": [ { "id", "name", "elements": [...] } ] }
        val v2Items = root["libraryItems"]?.let { runCatching { it.jsonArray }.getOrNull() }
        if (v2Items != null) {
            v2Items.forEachIndexed { idx, elem ->
                val obj = runCatching { elem.jsonObject }.getOrNull() ?: return@forEachIndexed
                val name = obj.str("name")?.takeIf { it.isNotBlank() } ?: l10nText(it = "Elemento ${idx + 1}", en = "Item ${idx + 1}")
                val elements = obj["elements"]?.let { runCatching { it.jsonArray }.getOrNull() } ?: return@forEachIndexed
                val sceneObjects = convertElements(elements)
                if (sceneObjects.isNotEmpty()) entries += ParsedLibraryEntry(name, sceneObjects)
            }
            return entries
        }

        // Fallback formato v1: { "library": [ [ elements... ], ... ] }
        val v1Items = root["library"]?.let { runCatching { it.jsonArray }.getOrNull() }
        if (v1Items != null) {
            v1Items.forEachIndexed { idx, elem ->
                val arr = runCatching { elem.jsonArray }.getOrNull() ?: return@forEachIndexed
                val sceneObjects = convertElements(arr)
                if (sceneObjects.isNotEmpty()) entries += ParsedLibraryEntry("Excalidraw ${idx + 1}", sceneObjects)
            }
        }
        return entries
    }

    private fun convertElements(elements: JsonArray): List<SceneObject> {
        val result = ArrayList<SceneObject>(elements.size)
        elements.forEachIndexed { idx, el ->
            val obj = runCatching { el.jsonObject }.getOrNull() ?: return@forEachIndexed
            if (obj["isDeleted"]?.let { (it as? JsonPrimitive)?.contentOrNull } == "true") return@forEachIndexed
            val type = obj.str("type") ?: return@forEachIndexed
            val x = obj.flt("x") ?: 0f
            val y = obj.flt("y") ?: 0f
            val w = obj.flt("width") ?: 40f
            val h = obj.flt("height") ?: 40f
            val strokeColor = parseHexColor(obj.str("strokeColor"), defaultColor = 0xFF1E1E1E.toInt())
            val bgRaw = obj.str("backgroundColor")
            val fillColor = if (bgRaw.isNullOrBlank() || bgRaw.equals("transparent", ignoreCase = true)) {
                null
            } else {
                parseHexColor(bgRaw, defaultColor = 0x331B5FAA)
            }
            val strokeWidth = (obj.flt("strokeWidth") ?: 2f).coerceIn(1f, 24f)
            val opacity = ((obj.flt("opacity") ?: 100f) / 100f).coerceIn(0.05f, 1f)
            val dashed = obj.str("strokeStyle").let { it == "dashed" || it == "dotted" }

            val converted: SceneObject? = when (type) {
                "rectangle" -> SceneObject(
                    id = UUID.randomUUID().toString(),
                    payload = ObjectPayload.ShapePayload(
                        kind = ShapeKind.RECT, width = w.coerceAtLeast(1f), height = h.coerceAtLeast(1f),
                        strokeColorArgb = strokeColor, strokeWidth = strokeWidth,
                        fillColorArgb = fillColor, opacity = opacity, dashed = dashed,
                    ),
                    transform = AffineTransform.translation(x, y),
                    z = idx + 1,
                )
                "ellipse" -> SceneObject(
                    id = UUID.randomUUID().toString(),
                    payload = ObjectPayload.ShapePayload(
                        kind = ShapeKind.ELLIPSE, width = w.coerceAtLeast(1f), height = h.coerceAtLeast(1f),
                        strokeColorArgb = strokeColor, strokeWidth = strokeWidth,
                        fillColorArgb = fillColor, opacity = opacity, dashed = dashed,
                    ),
                    transform = AffineTransform.translation(x, y),
                    z = idx + 1,
                )
                "diamond" -> SceneObject(
                    id = UUID.randomUUID().toString(),
                    payload = ObjectPayload.ShapePayload(
                        kind = ShapeKind.DIAMOND, width = w.coerceAtLeast(1f), height = h.coerceAtLeast(1f),
                        strokeColorArgb = strokeColor, strokeWidth = strokeWidth,
                        fillColorArgb = fillColor, opacity = opacity, dashed = dashed,
                    ),
                    transform = AffineTransform.translation(x, y),
                    z = idx + 1,
                )
                "line", "arrow" -> {
                    val pts = parsePoints(obj["points"])
                    if (pts.size >= 2) {
                        val isArrow = type == "arrow"
                        if (pts.size == 2) {
                            val (x0, y0) = pts[0]
                            val (x1, y1) = pts[1]
                            SceneObject(
                                id = UUID.randomUUID().toString(),
                                payload = ObjectPayload.ShapePayload(
                                    kind = if (isArrow) ShapeKind.ARROW else ShapeKind.LINE,
                                    width = x1 - x0,
                                    height = y1 - y0,
                                    strokeColorArgb = strokeColor,
                                    strokeWidth = strokeWidth,
                                    opacity = opacity,
                                    dashed = dashed,
                                ),
                                transform = AffineTransform.translation(x + x0, y + y0),
                                z = idx + 1,
                            )
                        } else {
                            var maxPx = 1f
                            var maxPy = 1f
                            pts.forEach { (px, py) ->
                                if (px > maxPx) maxPx = px
                                if (py > maxPy) maxPy = py
                            }
                            SceneObject(
                                id = UUID.randomUUID().toString(),
                                payload = ObjectPayload.ShapePayload(
                                    kind = ShapeKind.POLYLINE,
                                    width = maxOf(w, maxPx),
                                    height = maxOf(h, maxPy),
                                    strokeColorArgb = strokeColor,
                                    strokeWidth = strokeWidth,
                                    fillColorArgb = fillColor,
                                    opacity = opacity,
                                    dashed = dashed,
                                    points = pts,
                                ),
                                transform = AffineTransform.translation(x, y),
                                z = idx + 1,
                            )
                        }
                    } else null
                }
                "freedraw" -> {
                    val pts = parsePoints(obj["points"])
                    if (pts.size >= 2) {
                        val strokeId = UUID.randomUUID().toString()
                        val strokePoints = pts.mapIndexed { i, (px, py) ->
                            StrokePoint(px, py, i * 8L, 0.5f)
                        }
                        SceneObject(
                            id = strokeId,
                            payload = ObjectPayload.StrokePayload(
                                StrokeData(
                                    id = strokeId,
                                    brush = BrushSpec(BrushType.PEN, strokeColor, strokeWidth, opacity),
                                    points = strokePoints,
                                    toolType = InkToolType.STYLUS,
                                ),
                            ),
                            transform = AffineTransform.translation(x, y),
                            z = idx + 1,
                        )
                    } else null
                }
                "text" -> {
                    val text = obj.str("text").orEmpty()
                    if (text.isNotBlank()) {
                        val fontSize = (obj.flt("fontSize") ?: 18f).coerceIn(8f, 72f)
                        SceneObject(
                            id = UUID.randomUUID().toString(),
                            payload = ObjectPayload.TextPayload(
                                text = text,
                                fontSize = fontSize,
                                colorArgb = strokeColor,
                                width = w.coerceAtLeast(36f),
                                height = h.coerceAtLeast(fontSize * 1.4f),
                            ),
                            transform = AffineTransform.translation(x, y),
                            z = idx + 1,
                        )
                    } else null
                }
                else -> null
            }
            if (converted != null) result += converted
        }
        return result
    }

    private fun parsePoints(element: JsonElement?): List<Pair<Float, Float>> {
        val arr = runCatching { element?.jsonArray }.getOrNull() ?: return emptyList()
        return arr.mapNotNull { item ->
            val pair = runCatching { item.jsonArray }.getOrNull() ?: return@mapNotNull null
            if (pair.size < 2) return@mapNotNull null
            val px = (pair[0] as? JsonPrimitive)?.floatOrNull ?: return@mapNotNull null
            val py = (pair[1] as? JsonPrimitive)?.floatOrNull ?: return@mapNotNull null
            px to py
        }
    }

    private fun parseHexColor(raw: String?, defaultColor: Int): Int {
        val clean = raw?.trim()?.removePrefix("#") ?: return defaultColor
        return when (clean.length) {
            3 -> {
                val r = "${clean[0]}${clean[0]}".toIntOrNull(16) ?: return defaultColor
                val g = "${clean[1]}${clean[1]}".toIntOrNull(16) ?: return defaultColor
                val b = "${clean[2]}${clean[2]}".toIntOrNull(16) ?: return defaultColor
                (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
            6 -> {
                val rgb = clean.toIntOrNull(16) ?: return defaultColor
                (0xFF shl 24) or rgb
            }
            8 -> {
                // CSS #RRGGBBAA -> Android 0xAARRGGBB
                val r = clean.substring(0, 2).toIntOrNull(16) ?: return defaultColor
                val g = clean.substring(2, 4).toIntOrNull(16) ?: return defaultColor
                val b = clean.substring(4, 6).toIntOrNull(16) ?: return defaultColor
                val a = clean.substring(6, 8).toIntOrNull(16) ?: return defaultColor
                (a shl 24) or (r shl 16) or (g shl 8) or b
            }
            else -> defaultColor
        }
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.flt(key: String): Float? = (this[key] as? JsonPrimitive)?.floatOrNull
}
