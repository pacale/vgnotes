package com.notebelle.core.model

/**
 * Stato persistito dell'ultimo colore, spessore, opacità e stile per ciascun pennello
 * più la dimensione gomma (Fase 2: memoria ultimo spessore inserito).
 */
data class ToolBrushMemory(
    val colorArgb: Int,
    val size: Float,
    val opacity: Float,
    val pattern: StrokePattern = StrokePattern.SOLID,
)

data class ToolMemoryState(
    val brushes: Map<BrushType, ToolBrushMemory> = defaultBrushes(),
    val eraserSize: Float = 24f,
) {
    fun brushFor(type: BrushType): ToolBrushMemory =
        brushes[type] ?: defaultBrushes()[type] ?: ToolBrushMemory(0xFF1B5FAA.toInt(), 4f, 1f)

    companion object {
        fun defaultBrushes(): Map<BrushType, ToolBrushMemory> = mapOf(
            BrushType.PEN to ToolBrushMemory(0xFF1B5FAA.toInt(), 4f, 1f, StrokePattern.SOLID),
            BrushType.PENCIL to ToolBrushMemory(0xFF434343.toInt(), 4f, 1f, StrokePattern.SOLID),
            BrushType.HIGHLIGHTER to ToolBrushMemory(0xFFE8A33D.toInt(), 18f, 0.4f, StrokePattern.SOLID),
        )
    }
}

object ToolMemoryCodec {
    // Formato compatto deterministico senza dipendenze JSON:
    // "ERASER=24.0;PEN=-14983254,4.0,1.0,SOLID;PENCIL=...;HIGHLIGHTER=..."
    fun encode(state: ToolMemoryState): String {
        val parts = mutableListOf("ERASER=${state.eraserSize.coerceIn(8f, 80f)}")
        listOf(BrushType.PEN, BrushType.PENCIL, BrushType.HIGHLIGHTER).forEach { bt ->
            val m = state.brushFor(bt)
            parts.add("${bt.name}=${m.colorArgb},${m.size.coerceIn(1f, 40f)},${m.opacity.coerceIn(0.05f, 1f)},${m.pattern.name}")
        }
        return parts.joinToString(";")
    }

    fun decode(raw: String): ToolMemoryState {
        if (raw.isBlank()) return ToolMemoryState()
        val brushes = ToolMemoryState.defaultBrushes().toMutableMap()
        var eraserSize = 24f
        raw.split(";").forEach { entry ->
            val eq = entry.indexOf('=')
            if (eq <= 0) return@forEach
            val key = entry.substring(0, eq).trim()
            val value = entry.substring(eq + 1).trim()
            if (key == "ERASER") {
                value.toFloatOrNull()?.let { eraserSize = it.coerceIn(8f, 80f) }
            } else {
                val bt = runCatching { BrushType.valueOf(key) }.getOrNull() ?: return@forEach
                val fields = value.split(",")
                if (fields.size >= 3) {
                    val color = fields[0].toIntOrNull() ?: return@forEach
                    val size = fields[1].toFloatOrNull()?.coerceIn(1f, 40f) ?: return@forEach
                    val opacity = fields[2].toFloatOrNull()?.coerceIn(0.05f, 1f) ?: return@forEach
                    val pattern = StrokePattern.fromName(fields.getOrNull(3))
                    brushes[bt] = ToolBrushMemory(color, size, opacity, pattern)
                }
            }
        }
        return ToolMemoryState(brushes = brushes, eraserSize = eraserSize)
    }
}
