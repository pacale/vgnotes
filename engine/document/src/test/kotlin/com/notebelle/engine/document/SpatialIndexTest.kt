package com.notebelle.engine.document

import com.notebelle.core.model.Bounds
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Test

class SpatialIndexTest {

    @Test
    fun queryMatchesBruteForce() {
        val random = Random(42)
        val objects = (0 until 500).map { i ->
            Fixtures.obj("o$i", random.nextFloat() * 1000f, random.nextFloat() * 1000f)
        }
        val index = SpatialIndex.build(objects)
        repeat(20) {
            val x = random.nextFloat() * 1000f
            val y = random.nextFloat() * 1000f
            val window = Bounds(x, y, x + 100f, y + 100f)
            val expected = objects.filter { it.bounds().intersects(window) }.map { it.id }.toSet()
            val actual = index.query(window).map { it.id }.toSet()
            assertEquals(expected, actual)
        }
    }

    @Test
    fun emptyIndexReturnsEmpty() {
        assertEquals(emptyList<Any>(), SpatialIndex.build(emptyList()).query(Bounds(0f, 0f, 10f, 10f)))
    }

    @Test
    fun singleObjectIsFound() {
        val obj = Fixtures.obj("only", 5f, 5f)
        val index = SpatialIndex.build(listOf(obj))
        assertEquals(listOf("only"), index.query(Bounds(0f, 0f, 20f, 20f)).map { it.id })
        assertEquals(emptyList<Any>(), index.query(Bounds(100f, 100f, 200f, 200f)))
    }
}
