package com.notebelle.engine.document

import com.notebelle.core.model.StrokePoint

/**
 * Handwriting Stabilizer (Fase 2):
 * Riduce il tremolio ad alta frequenza della mano/penna tramite filtro bidirezionale
 * (zero phase lag) preservando esattamente il punto iniziale, finale e i timestamp/pressione.
 *
 * @param strength intensità in [0f, 1f] (0 = disattivato, 1 = massima fluidità).
 */
object StrokeStabilizer {

    fun smooth(points: List<StrokePoint>, strength: Float): List<StrokePoint> {
        val s = strength.coerceIn(0f, 1f)
        if (s <= 0.01f || points.size < 3) return points

        // Numero di passaggi di media mobile pesata (1..4) + peso centrale (alpha).
        // Filtro simmetrico (prev + cur + next) = zero ritardo di fase (non accorcia il tratto).
        val passes = when {
            s < 0.35f -> 1
            s < 0.70f -> 2
            s < 0.90f -> 3
            else -> 4
        }
        val blend = (0.18f + 0.52f * s).coerceIn(0f, 0.75f)
        val n = points.size
        val xs = FloatArray(n) { points[it].x }
        val ys = FloatArray(n) { points[it].y }
        val nextX = FloatArray(n)
        val nextY = FloatArray(n)

        repeat(passes) {
            nextX[0] = xs[0]
            nextY[0] = ys[0]
            nextX[n - 1] = xs[n - 1]
            nextY[n - 1] = ys[n - 1]
            for (i in 1 until n - 1) {
                val avgX = (xs[i - 1] + 2f * xs[i] + xs[i + 1]) * 0.25f
                val avgY = (ys[i - 1] + 2f * ys[i] + ys[i + 1]) * 0.25f
                nextX[i] = xs[i] + (avgX - xs[i]) * blend
                nextY[i] = ys[i] + (avgY - ys[i]) * blend
            }
            System.arraycopy(nextX, 0, xs, 0, n)
            System.arraycopy(nextY, 0, ys, 0, n)
        }

        return List(n) { i ->
            val p = points[i]
            if (i == 0 || i == n - 1) p else p.copy(x = xs[i], y = ys[i])
        }
    }
}
