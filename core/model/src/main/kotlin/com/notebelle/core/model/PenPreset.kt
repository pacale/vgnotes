package com.notebelle.core.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

// Preset del Pen Box (Pre-M4 WP3): strumento di disegno richiamabile con 1 tap.
// Memorizza tipo pennello + colore + spessore (world units) + opacità. Lo spessore
// è in world units (spessore reale, coerente con "spessore mai scalato"): scala
// naturalmente con lo zoom come tutti i tratti.
@Serializable
data class PenPreset(
    val id: String,
    val name: String,
    val brushType: BrushType,
    val colorArgb: Int,
    val size: Float,
    val opacity: Float,
    // Fase 3 (WP3c): linea dritta automatica per l'evidenziatore, memorizzata per
    // preset. Opzionale con default → i JSON esistenti restano leggibili.
    val straightLine: Boolean = false,
    // Stile tratto (Pieno / Stilografica / Tratteggiato / Puntinato) salvato nel preset.
    val strokePattern: StrokePattern = StrokePattern.SOLID,
)

object PenPresetCodec {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val listSerializer = ListSerializer(PenPreset.serializer())

    fun encode(presets: List<PenPreset>): String = json.encodeToString(listSerializer, presets)

    // Decode tollerante: JSON vuoto/non valido → lista vuota (il VM usa i default).
    fun decode(raw: String): List<PenPreset> {
        if (raw.isBlank()) return emptyList()
        return runCatching { json.decodeFromString(listSerializer, raw) }.getOrDefault(emptyList())
    }

    // Preset di default sensati (penna/matita/evidenziatori), usati finché
    // l'utente non personalizza il Pen Box.
    fun defaults(): List<PenPreset> = listOf(
        PenPreset("default-pen-black", l10nText(it = "Penna nera", en = "Black pen"), BrushType.PEN, 0xFF1A1A1A.toInt(), 4f, 1f),
        PenPreset("default-pen-blue", l10nText(it = "Penna blu", en = "Blue pen"), BrushType.PEN, 0xFF1B5FAA.toInt(), 4f, 1f),
        PenPreset("default-pen-red", l10nText(it = "Penna rossa", en = "Red pen"), BrushType.PEN, 0xFFC62828.toInt(), 4f, 1f),
        PenPreset("default-pencil", l10nText(it = "Matita", en = "Pencil"), BrushType.PENCIL, 0xFF434343.toInt(), 4f, 1f),
        PenPreset("default-hl-yellow", l10nText(it = "Evid. giallo", en = "Yellow hl."), BrushType.HIGHLIGHTER, 0xFFE8A33D.toInt(), 20f, 0.4f),
        PenPreset("default-hl-pink", l10nText(it = "Evid. rosa", en = "Pink hl."), BrushType.HIGHLIGHTER, 0xFFE91E63.toInt(), 20f, 0.4f),
    )
}