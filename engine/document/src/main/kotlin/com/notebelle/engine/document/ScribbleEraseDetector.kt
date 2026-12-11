package com.notebelle.engine.document

import com.notebelle.core.model.Bounds
import com.notebelle.core.model.StrokePoint
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Rilevatore geometrico per il gesto "Scribble-to-erase" (scarabocchio rapido
 * avanti-indietro sullo STESSO punto sopra i tratti da cancellare).
 *
 * Criteri rigorosi anti-falso-positivo per la scrittura in corsivo (es. "minimo", "comune",
 * "lezione", "thread" scritti di getto non devono MAI attivare la cancellazione):
 * 1. Almeno 12 punti e dimensioni ragionevoli (16..550 unità mondo).
 * 2. Alta densità di ripassaggio: pathLength >= 3.6 * diagonale della bounding box.
 * 3. Almeno 4 inversioni di direzione STRETTE (> 130°, cos θ < -0.64) tra segmenti filtrati.
 * 4. Simmetria avanti/indietro lungo l'asse principale della bounding box: uno scarabocchio
 *    torna ripetutamente indietro coprendo la stessa zona (min(pos, neg) / max(pos, neg) >= 0.48),
 *    mentre una parola in corsivo avanza progressivamente lungo l'asse di scrittura (pos >> neg).
 * 5. Stazionarietà del baricentro: il centro della prima metà del tratto e quello della seconda
 *    metà restano vicini (< 0.34 * diagonale) perché si sta cancellando sul posto.
 */
object ScribbleEraseDetector {

    fun isScribble(points: List<StrokePoint>): Boolean {
        if (points.size < 12) return false
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var totalLen = 0f

        for (i in points.indices) {
            val p = points[i]
            if (p.x < minX) minX = p.x
            if (p.y < minY) minY = p.y
            if (p.x > maxX) maxX = p.x
            if (p.y > maxY) maxY = p.y
            if (i > 0) {
                totalLen += hypot(p.x - points[i - 1].x, p.y - points[i - 1].y)
            }
        }
        val w = maxX - minX
        val h = maxY - minY
        val diag = hypot(w, h)
        if (diag < 16f || diag > 550f) return false
        if (totalLen < max(85f, diag * 3.6f)) return false

        // 1) Stazionarietà: nel corsivo la prima metà della parola sta a sinistra e la seconda a destra
        // (~0.5 * diag di distanza); nello scarabocchio sul posto i due baricentri quasi coincidono.
        val half = points.size / 2
        var sumX1 = 0f
        var sumY1 = 0f
        for (i in 0 until half) {
            sumX1 += points[i].x
            sumY1 += points[i].y
        }
        var sumX2 = 0f
        var sumY2 = 0f
        for (i in half until points.size) {
            sumX2 += points[i].x
            sumY2 += points[i].y
        }
        val c1x = sumX1 / half
        val c1y = sumY1 / half
        val c2x = sumX2 / (points.size - half)
        val c2y = sumY2 / (points.size - half)
        val centroidShift = hypot(c2x - c1x, c2y - c1y)
        if (centroidShift > diag * 0.34f) return false

        // 2) Simmetria avanti/indietro lungo l'asse dominante (X se più largo, Y se più alto):
        // nel corsivo l'asse X ha avanzamento netto a destra (posTravel >> negTravel).
        val horizontalMajor = w >= h
        var posTravel = 0f
        var negTravel = 0f
        for (i in 1 until points.size) {
            val d = if (horizontalMajor) points[i].x - points[i - 1].x else points[i].y - points[i - 1].y
            if (d > 0f) posTravel += d else negTravel += -d
        }
        val maxTravel = max(posTravel, negTravel)
        val minTravel = min(posTravel, negTravel)
        if (maxTravel < 1e-3f || (minTravel / maxTravel) < 0.48f) return false

        // 3) Sottocampiona segmenti di almeno minStep per eliminare micro-jitter e piccoli occhielli corsivi.
        val minStep = (diag * 0.14f).coerceIn(6f, 24f)
        val filtered = ArrayList<StrokePoint>(points.size)
        filtered.add(points.first())
        for (i in 1 until points.size) {
            val prev = filtered.last()
            val cur = points[i]
            if (hypot(cur.x - prev.x, cur.y - prev.y) >= minStep) {
                filtered.add(cur)
            }
        }
        if (filtered.size < 6) return false

        var sharpReversals = 0
        var prevDx = filtered[1].x - filtered[0].x
        var prevDy = filtered[1].y - filtered[0].y
        var prevLen = hypot(prevDx, prevDy)
        for (i in 2 until filtered.size) {
            val dx = filtered[i].x - filtered[i - 1].x
            val dy = filtered[i].y - filtered[i - 1].y
            val len = hypot(dx, dy)
            if (prevLen > 1e-3f && len > 1e-3f) {
                val cosTheta = (prevDx * dx + prevDy * dy) / (prevLen * len)
                // Inversione netta (> ~130°) tipica del movimento avanti-indietro dello scarabocchio
                if (cosTheta < -0.64f) {
                    sharpReversals++
                }
            }
            prevDx = dx
            prevDy = dy
            prevLen = len
        }
        return sharpReversals >= 4 && abs(w) + abs(h) >= 20f
    }

    fun boundsOf(points: List<StrokePoint>): Bounds {
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        for (p in points) {
            minX = min(minX, p.x)
            minY = min(minY, p.y)
            maxX = max(maxX, p.x)
            maxY = max(maxY, p.y)
        }
        return Bounds(minX, minY, maxX, maxY)
    }
}
