package com.notebelle.core.model

data class BrushSpec(
    val type: BrushType,
    val colorArgb: Int,
    val size: Float,
    val opacity: Float = 1f,
    val pattern: StrokePattern = StrokePattern.SOLID,
) {
    init {
        require(size > 0f) { "Brush size must be positive" }
        require(opacity in 0f..1f) { "Brush opacity must be in [0,1]" }
    }
}
