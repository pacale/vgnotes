package com.notebelle.engine.document

import com.notebelle.core.model.AffineTransform
import com.notebelle.core.model.BrushSpec
import com.notebelle.core.model.BrushType
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.Scene
import com.notebelle.core.model.SceneObject
import com.notebelle.core.model.StrokeData
import com.notebelle.core.model.StrokePattern
import com.notebelle.core.model.StrokePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class Fase2DocumentTest {

    @Test
    fun stabilizerZeroStrengthReturnsUnchangedPoints() {
        val pts = listOf(
            StrokePoint(0f, 0f, 0L, 0.5f),
            StrokePoint(10f, 5f, 10L, 0.6f),
            StrokePoint(20f, -5f, 20L, 0.7f),
            StrokePoint(30f, 0f, 30L, 0.8f),
        )
        assertEquals(pts, StrokeStabilizer.smooth(pts, 0f))
    }

    @Test
    fun stabilizerReducesJitterAndPreservesEndpointsAndMetadata() {
        val jittery = (0..12).map { i ->
            val y = if (i % 2 == 0) 10f else -10f
            StrokePoint(i * 10f, if (i == 0 || i == 12) 0f else y, i * 8L, 0.5f + i * 0.02f)
        }
        val smoothed = StrokeStabilizer.smooth(jittery, 0.75f)
        assertEquals(jittery.size, smoothed.size)
        assertEquals(jittery.first(), smoothed.first())
        assertEquals(jittery.last(), smoothed.last())

        val rawJitter = jittery.subList(1, jittery.lastIndex).sumOf { abs(it.y).toDouble() }
        val smoothJitter = smoothed.subList(1, smoothed.lastIndex).sumOf { abs(it.y).toDouble() }
        assertTrue("Expected stabilizer to reduce jitter: raw=$rawJitter smooth=$smoothJitter", smoothJitter < rawJitter * 0.6)
        for (i in jittery.indices) {
            assertEquals(jittery[i].tMs, smoothed[i].tMs)
            assertEquals(jittery[i].pressure, smoothed[i].pressure, 1e-5f)
        }
    }

    @Test
    fun sceneAndJournalCodecPreserveAllStrokePatterns() {
        val strokes = StrokePattern.entries.mapIndexed { idx, pattern ->
            SceneObject(
                id = "s-$idx",
                payload = ObjectPayload.StrokePayload(
                    StrokeData(
                        id = "s-$idx",
                        brush = BrushSpec(
                            type = BrushType.PEN,
                            colorArgb = 0xFF1B5FAA.toInt(),
                            size = 5f,
                            opacity = 0.9f,
                            pattern = pattern,
                        ),
                        points = listOf(
                            StrokePoint(0f, idx * 20f, 0L, 0.5f),
                            StrokePoint(100f, idx * 20f + 10f, 50L, 0.8f),
                        ),
                    ),
                ),
                transform = AffineTransform.IDENTITY,
                z = idx,
            )
        }
        val scene = Scene(documentId = "doc-patterns", objects = strokes)
        val decodedScene = SceneCodec.decode(SceneCodec.encode(scene))
        StrokePattern.entries.forEachIndexed { idx, expected ->
            val actual = (decodedScene.objects[idx].payload as ObjectPayload.StrokePayload).stroke.brush.pattern
            assertEquals(expected, actual)
        }

        val entry = JournalEntry(seq = 1L, ts = 1234L, op = JournalOp.Add(strokes))
        val decodedEntry = JournalCodec.decode(JournalCodec.encode(entry))
        assertNotNull(decodedEntry)
        val added = (decodedEntry!!.op as JournalOp.Add).objects
        StrokePattern.entries.forEachIndexed { idx, expected ->
            val actual = (added[idx].payload as ObjectPayload.StrokePayload).stroke.brush.pattern
            assertEquals(expected, actual)
        }
    }
}
