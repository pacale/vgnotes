package com.notebelle.engine.document

import com.notebelle.core.model.Bounds
import com.notebelle.core.model.SceneObject
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.sqrt

class SpatialIndex private constructor(private val root: Node?) {

    fun query(window: Bounds): List<SceneObject> {
        val result = mutableListOf<SceneObject>()
        visit(root, window, result)
        return result
    }

    private fun visit(node: Node?, window: Bounds, result: MutableList<SceneObject>) {
        if (node == null || !node.bounds.intersects(window)) return
        val children = node.children
        if (children != null) {
            for (child in children) visit(child, window, result)
        } else {
            for (entry in node.entries!!) {
                if (entry.bounds.intersects(window)) result.add(entry.obj)
            }
        }
    }

    private class Node(val bounds: Bounds, val children: List<Node>?, val entries: List<Entry>?)

    private class Entry(val obj: SceneObject, val bounds: Bounds)

    companion object {
        private const val NODE_CAPACITY = 16

        fun build(
            objects: List<SceneObject>,
            boundsOf: (SceneObject) -> Bounds = { it.transformedBounds() },
        ): SpatialIndex {
            if (objects.isEmpty()) return SpatialIndex(null)
            val entries = objects.map { Entry(it, boundsOf(it)) }
            var nodes = strSort(entries) { it.bounds }
                .chunked(NODE_CAPACITY)
                .map { chunk -> Node(union(chunk.map { it.bounds }), null, chunk) }
            while (nodes.size > 1) {
                nodes = strSort(nodes) { it.bounds }
                    .chunked(NODE_CAPACITY)
                    .map { chunk -> Node(union(chunk.map { it.bounds }), chunk, null) }
            }
            return SpatialIndex(nodes.first())
        }

        private fun <T> strSort(items: List<T>, boundsOf: (T) -> Bounds): List<T> {
            val n = items.size
            val sliceCount = max(1, ceil(sqrt(n.toDouble() / NODE_CAPACITY)).toInt())
            val sliceSize = max(1, ceil(n.toDouble() / sliceCount).toInt())
            return items.sortedBy { centerX(boundsOf(it)) }
                .chunked(sliceSize)
                .flatMap { slice -> slice.sortedBy { centerY(boundsOf(it)) } }
        }

        private fun centerX(bounds: Bounds): Float = (bounds.minX + bounds.maxX) / 2f

        private fun centerY(bounds: Bounds): Float = (bounds.minY + bounds.maxY) / 2f

        private fun union(boundsList: List<Bounds>): Bounds = Bounds(
            minX = boundsList.minOf { it.minX },
            minY = boundsList.minOf { it.minY },
            maxX = boundsList.maxOf { it.maxX },
            maxY = boundsList.maxOf { it.maxY },
        )
    }
}
