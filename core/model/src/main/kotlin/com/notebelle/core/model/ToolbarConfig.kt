package com.notebelle.core.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

// Azioni della barra strumenti principale dell'editor: riordinabili e
// attivabili/disattivabili dalle Impostazioni (e dal menu dell'editor).
@Serializable
enum class ToolbarAction {
    PEN,
    PENCIL,
    HIGHLIGHTER,
    ERASER,
    SELECT,
    TEXT,
    IMAGE,
    IMPORT_PDF,
    SHAPE,
    RULER,
    LASER,
    TAPE,
    PEN_BOX,
    AI_STUDIO,
    UNDO,
    REDO,
}

@Serializable
data class ToolbarItemConfig(
    val action: ToolbarAction,
    val visible: Boolean = true,
)

object ToolbarConfigCodec {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val listSerializer = ListSerializer(ToolbarItemConfig.serializer())

    fun defaults(): List<ToolbarItemConfig> =
        ToolbarAction.entries.map { ToolbarItemConfig(it, visible = true) }

    fun encode(items: List<ToolbarItemConfig>): String =
        json.encodeToString(listSerializer, normalize(items))

    fun decode(raw: String): List<ToolbarItemConfig> {
        if (raw.isBlank()) return defaults()
        val parsed = runCatching { json.decodeFromString(listSerializer, raw) }
            .getOrDefault(emptyList())
        return normalize(parsed)
    }

    // Normalizza la lista: preserva l'ordine scelto dall'utente, rimuove duplicati,
    // accoda eventuali nuovi strumenti aggiunti in versioni future e garantisce che
    // almeno uno strumento resti visibile.
    fun normalize(items: List<ToolbarItemConfig>): List<ToolbarItemConfig> {
        val seen = HashSet<ToolbarAction>()
        val result = ArrayList<ToolbarItemConfig>(ToolbarAction.entries.size)
        for (item in items) {
            if (seen.add(item.action)) {
                result.add(item)
            }
        }
        for (action in ToolbarAction.entries) {
            if (seen.add(action)) {
                result.add(ToolbarItemConfig(action, visible = true))
            }
        }
        if (result.none { it.visible } && result.isNotEmpty()) {
            result[0] = result[0].copy(visible = true)
        }
        return result
    }

    fun move(items: List<ToolbarItemConfig>, action: ToolbarAction, delta: Int): List<ToolbarItemConfig> {
        val current = normalize(items).toMutableList()
        val index = current.indexOfFirst { it.action == action }
        if (index < 0) return current
        val target = (index + delta).coerceIn(0, current.lastIndex)
        if (target == index) return current
        val moved = current.removeAt(index)
        current.add(target, moved)
        return current
    }

    fun setVisible(items: List<ToolbarItemConfig>, action: ToolbarAction, visible: Boolean): List<ToolbarItemConfig> {
        val current = normalize(items)
        if (!visible && current.count { it.visible } <= 1 && current.any { it.action == action && it.visible }) {
            // Almeno uno strumento deve rimanere visibile nella barra.
            return current
        }
        return normalize(
            current.map { if (it.action == action) it.copy(visible = visible) else it },
        )
    }
}
