package com.notebelle.core.model

data class StrokeData(
    val id: String,
    val brush: BrushSpec,
    val points: List<StrokePoint>,
    val toolType: InkToolType = InkToolType.UNKNOWN,
    val strokeUnitLengthCm: Float = 0f,
    val audioRecordingId: String? = null,
    val audioOffsetMs: Long = 0L,
) {
    init {
        require(points.isNotEmpty()) { "Stroke must have at least one point" }
    }

    private val cachedBounds: Bounds by lazy(LazyThreadSafetyMode.PUBLICATION) {
        Bounds.ofPoints(points, margin = brush.size)
    }

    fun bounds(): Bounds = cachedBounds
}
