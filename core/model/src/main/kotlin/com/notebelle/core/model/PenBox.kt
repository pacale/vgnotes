package com.notebelle.core.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

// Astuccio nominato del Pen Box (Pre-M4 WP3b / Fase 2). Raccoglie preset di disegno
// richiamabili con 1 tap. Più astucci commutabili dalla sub-toolbar; posizione e
// orientamento del box flottante restano GLOBALI (condivisi tra astucci).
@Serializable
data class PenBox(
    val id: String,
    val name: String,
    val presets: List<PenPreset>,
)

object PenBoxCodec {
    const val MAX_BOXES = 8
    const val MAX_PRESETS = 16
    const val MAX_NAME_LEN = 16
    const val DEFAULT_BOX_ID = "box-default"
    val DEFAULT_BOX_NAME: String
        get() = l10nText(it = "Astuccio 1", en = "Pen case 1")

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val listSerializer = ListSerializer(PenBox.serializer())

    fun encode(boxes: List<PenBox>): String = json.encodeToString(listSerializer, boxes)

    // Decode tollerante: JSON vuoto/non valido → lista vuota (resolve usa i default).
    fun decode(raw: String): List<PenBox> {
        if (raw.isBlank()) return emptyList()
        return runCatching { json.decodeFromString(listSerializer, raw) }.getOrDefault(emptyList())
    }

    fun defaults(): List<PenBox> =
        listOf(PenBox(DEFAULT_BOX_ID, DEFAULT_BOX_NAME, PenPresetCodec.defaults()))

    // Migrazione retrocompatibile: se non esistono astucci persistiti, i preset
    // legacy (pen_presets_json) confluiscono nel primo astuccio "Astuccio 1" senza
    // perdita; se anche il legacy è vuoto si usano i preset di default.
    fun resolve(boxesJson: String, legacyPresetsJson: String): List<PenBox> {
        val boxes = decode(boxesJson)
        if (boxes.isNotEmpty()) return boxes
        val legacy = PenPresetCodec.decode(legacyPresetsJson).ifEmpty { PenPresetCodec.defaults() }
        return listOf(PenBox(DEFAULT_BOX_ID, DEFAULT_BOX_NAME, legacy))
    }

    fun activePresets(boxes: List<PenBox>, activeId: String): List<PenPreset> =
        (boxes.firstOrNull { it.id == activeId } ?: boxes.firstOrNull())?.presets ?: emptyList()

    fun clampName(name: String): String = name.trim().take(MAX_NAME_LEN)
}
