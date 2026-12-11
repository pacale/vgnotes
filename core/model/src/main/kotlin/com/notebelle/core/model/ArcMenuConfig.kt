package com.notebelle.core.model

/**
 * Azioni configurabili per gli spicchi dell'Arc Menu radiale dell'editor.
 */
enum class ArcMenuAction {
    PEN,
    PENCIL,
    HIGHLIGHTER,
    ERASER,
    SELECT,
    TEXT,
    UNDO,
    REDO,
    BOOKMARKS,
    RULER,
    PEN_BOX,
    FOCUS_MODE,
}

object ArcMenuConfigCodec {
    const val MIN_ITEMS = 3
    const val MAX_ITEMS = 8

    fun defaults(): List<ArcMenuAction> = listOf(
        ArcMenuAction.PEN,
        ArcMenuAction.HIGHLIGHTER,
        ArcMenuAction.ERASER,
        ArcMenuAction.SELECT,
        ArcMenuAction.UNDO,
        ArcMenuAction.REDO,
        ArcMenuAction.BOOKMARKS,
        ArcMenuAction.PEN_BOX,
    )

    fun encode(actions: List<ArcMenuAction>): String =
        normalize(actions).joinToString(",") { it.name }

    fun decode(raw: String): List<ArcMenuAction> {
        if (raw.isBlank()) return defaults()
        val parsed = raw.split(",")
            .mapNotNull { token -> runCatching { ArcMenuAction.valueOf(token.trim()) }.getOrNull() }
            .distinct()
            .take(MAX_ITEMS)
        return if (parsed.size >= MIN_ITEMS) parsed else defaults()
    }

    fun normalize(actions: List<ArcMenuAction>): List<ArcMenuAction> {
        val unique = actions.distinct().take(MAX_ITEMS)
        return if (unique.size >= MIN_ITEMS) unique else defaults()
    }

    fun toggle(current: List<ArcMenuAction>, action: ArcMenuAction): List<ArcMenuAction> {
        val base = normalize(current).toMutableList()
        if (action in base) {
            if (base.size <= MIN_ITEMS) return base
            base.remove(action)
        } else {
            if (base.size >= MAX_ITEMS) return base
            base.add(action)
        }
        return base
    }
}
