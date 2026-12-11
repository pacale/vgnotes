package com.notebelle.recognition.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HandwritingRecognizerTest {

    private fun fakeStroke(x0: Float, y0: Float, x1: Float, y1: Float): HandwritingRecognizer.ProjectedStroke =
        HandwritingRecognizer.ProjectedStroke(
            xs = floatArrayOf(x0, x1),
            ys = floatArrayOf(y0, y1),
            ts = longArrayOf(0L, 100L),
            minX = minOf(x0, x1),
            minY = minOf(y0, y1),
            maxX = maxOf(x0, x1),
            maxY = maxOf(y0, y1),
        )

    @Test
    fun clusterIntoLinesSeparatesDenseMultiPageLinesInReadingOrder() {
        // Pagina 1 (y ~ 100 e 126 — righe fitte da quaderno), Pagina 2 (y ~ 1350), Pagina 3 (y ~ 2600)
        val p1Line1 = listOf(fakeStroke(50f, 100f, 90f, 118f), fakeStroke(95f, 100f, 140f, 118f))
        val p1Line2 = listOf(fakeStroke(50f, 128f, 90f, 146f), fakeStroke(95f, 128f, 140f, 146f))
        val p2Line1 = listOf(fakeStroke(60f, 1350f, 120f, 1370f), fakeStroke(125f, 1350f, 180f, 1370f))
        val p3Line1 = listOf(fakeStroke(70f, 2600f, 130f, 2620f))

        // Inseriti in ordine mescolato per simulare editing su più pagine
        val clustered = HandwritingRecognizer.clusterIntoLines(p3Line1 + p1Line2 + p2Line1 + p1Line1)

        assertEquals("Devono rimanere 4 righe distinte su 3 pagine", 4, clustered.size)
        assertTrue(clustered[0].all { it.minY in 95f..120f })
        assertTrue(clustered[1].all { it.minY in 125f..150f })
        assertTrue(clustered[2].all { it.minY in 1345f..1375f })
        assertTrue(clustered[3].all { it.minY in 2595f..2625f })
    }

    @Test
    fun findAllMatchingBoxesReturnsAllPagesSortedTopToBottom() {
        val boxes = listOf(
            HwrLineBox("Gestione dei Thread in Java", minX = 50f, minY = 2500f, maxX = 400f, maxY = 2530f),
            HwrLineBox("Introduzione ai thread POSIX", minX = 50f, minY = 120f, maxX = 380f, maxY = 150f),
            HwrLineBox("Altro argomento memoria", minX = 50f, minY = 600f, maxX = 350f, maxY = 630f),
            HwrLineBox("Sincronizzazione thread mutex", minX = 50f, minY = 1320f, maxX = 420f, maxY = 1350f),
        )

        val hits = HandwritingRecognizer.findAllMatchingBoxes(boxes, "thread")
        assertEquals("Deve trovare tutte e 3 le occorrenze su 3 pagine", 3, hits.size)
        assertEquals(120f, hits[0].minY, 0.01f)
        assertEquals(1320f, hits[1].minY, 0.01f)
        assertEquals(2500f, hits[2].minY, 0.01f)
    }
}
