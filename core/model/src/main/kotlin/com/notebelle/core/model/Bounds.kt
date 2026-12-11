package com.notebelle.core.model

data class Bounds(
    val minX: Float,
    val minY: Float,
    val maxX: Float,
    val maxY: Float,
) {
    init {
        require(minX <= maxX && minY <= maxY) { "Invalid bounds: $this" }
    }

    fun intersects(other: Bounds): Boolean =
        minX <= other.maxX && other.minX <= maxX && minY <= other.maxY && other.minY <= maxY

    fun contains(x: Float, y: Float): Boolean = x in minX..maxX && y in minY..maxY

    fun expand(margin: Float): Bounds =
        Bounds(minX - margin, minY - margin, maxX + margin, maxY + margin)

    companion object {
        fun ofPoints(points: List<StrokePoint>, margin: Float = 0f): Bounds {
            require(points.isNotEmpty()) { "Cannot compute bounds of empty point list" }
            var minX = Float.MAX_VALUE
            var minY = Float.MAX_VALUE
            var maxX = -Float.MAX_VALUE
            var maxY = -Float.MAX_VALUE
            for (p in points) {
                if (p.x < minX) minX = p.x
                if (p.y < minY) minY = p.y
                if (p.x > maxX) maxX = p.x
                if (p.y > maxY) maxY = p.y
            }
            return Bounds(minX - margin, minY - margin, maxX + margin, maxY + margin)
        }
    }
}
