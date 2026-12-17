package com.notebelle.feature.editor

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Asse magnetico attivo per la linea retta dell'evidenziatore.
 */
internal enum class StraightSnapAxis {
    NONE,
    HORIZONTAL,
    VERTICAL,
}

internal data class StraightSnapResult(
    val endX: Float,
    val endY: Float,
    val axis: StraightSnapAxis,
)

/**
 * Aggancio magnetico ortogonale (0°/180° orizzontale, 90°/270° verticale)
 * con isteresi per l'evidenziatore in linea retta automatica:
 * - Entro [ENTER_DEG]° da orizzontale o verticale la linea si blocca perfettamente dritta.
 * - Rimane bloccata finché non si supera [EXIT_DEG]°, trasmettendo la classica
 *   sensazione di "scatto morbido" senza impedire di inclinare liberamente la linea.
 */
internal object StraightLineSnapper {
    const val ENTER_DEG = 5.0
    const val EXIT_DEG = 8.5
    const val DEFAULT_MIN_DISTANCE_PX = 18f

    fun snap(
        startX: Float,
        startY: Float,
        rawEndX: Float,
        rawEndY: Float,
        currentAxis: StraightSnapAxis,
        minDistancePx: Float = DEFAULT_MIN_DISTANCE_PX,
    ): StraightSnapResult {
        val dx = rawEndX - startX
        val dy = rawEndY - startY
        val dist = hypot(dx.toDouble(), dy.toDouble())
        if (dist < minDistancePx) {
            return StraightSnapResult(rawEndX, rawEndY, StraightSnapAxis.NONE)
        }

        val angleFromHorizDeg = Math.toDegrees(atan2(abs(dy).toDouble(), abs(dx).toDouble()))
        val angleFromVertDeg = 90.0 - angleFromHorizDeg

        val nextAxis = when (currentAxis) {
            StraightSnapAxis.HORIZONTAL -> when {
                angleFromHorizDeg <= EXIT_DEG -> StraightSnapAxis.HORIZONTAL
                angleFromVertDeg <= ENTER_DEG -> StraightSnapAxis.VERTICAL
                else -> StraightSnapAxis.NONE
            }
            StraightSnapAxis.VERTICAL -> when {
                angleFromVertDeg <= EXIT_DEG -> StraightSnapAxis.VERTICAL
                angleFromHorizDeg <= ENTER_DEG -> StraightSnapAxis.HORIZONTAL
                else -> StraightSnapAxis.NONE
            }
            StraightSnapAxis.NONE -> when {
                angleFromHorizDeg <= ENTER_DEG -> StraightSnapAxis.HORIZONTAL
                angleFromVertDeg <= ENTER_DEG -> StraightSnapAxis.VERTICAL
                else -> StraightSnapAxis.NONE
            }
        }

        return when (nextAxis) {
            StraightSnapAxis.HORIZONTAL -> StraightSnapResult(rawEndX, startY, StraightSnapAxis.HORIZONTAL)
            StraightSnapAxis.VERTICAL -> StraightSnapResult(startX, rawEndY, StraightSnapAxis.VERTICAL)
            StraightSnapAxis.NONE -> StraightSnapResult(rawEndX, rawEndY, StraightSnapAxis.NONE)
        }
    }
}
