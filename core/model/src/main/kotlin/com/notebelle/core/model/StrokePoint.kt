package com.notebelle.core.model

data class StrokePoint(
    val x: Float,
    val y: Float,
    val tMs: Long,
    val pressure: Float = NO_PRESSURE,
    val tiltRadians: Float = NO_TILT,
    val orientationRadians: Float = NO_ORIENTATION,
) {
    companion object {
        const val NO_PRESSURE = -1f
        const val NO_TILT = -1f
        const val NO_ORIENTATION = -1f
    }
}
