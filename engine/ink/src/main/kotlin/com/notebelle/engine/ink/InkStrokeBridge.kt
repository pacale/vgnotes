package com.notebelle.engine.ink

import androidx.ink.brush.InputToolType
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.Stroke
import androidx.ink.strokes.StrokeInput
import com.notebelle.core.model.BrushSpec
import com.notebelle.core.model.InkToolType
import com.notebelle.core.model.StrokeData
import com.notebelle.core.model.StrokePoint
import kotlin.math.PI

object InkStrokeBridge {

    fun toInkStroke(data: StrokeData): Stroke {
        val batch = MutableStrokeInputBatch()
        val scratch = StrokeInput()
        val tool = data.toolType.toInkTool()
        val first = data.points.first()
        val hasPressure = first.pressure != StrokePoint.NO_PRESSURE
        val hasTilt = first.tiltRadians != StrokePoint.NO_TILT
        val hasOrientation = first.orientationRadians != StrokePoint.NO_ORIENTATION
        var lastT = -1L
        for (point in data.points) {
            val t = maxOf(point.tMs, lastT)
            scratch.update(
                x = point.x,
                y = point.y,
                elapsedTimeMillis = t,
                toolType = tool,
                strokeUnitLengthCm = data.strokeUnitLengthCm,
                pressure = if (hasPressure) point.pressure.coerceIn(0f, 1f) else StrokeInput.NO_PRESSURE,
                tiltRadians = if (hasTilt) {
                    point.tiltRadians.coerceIn(0f, (PI / 2).toFloat())
                } else {
                    StrokeInput.NO_TILT
                },
                orientationRadians = if (hasOrientation) {
                    point.orientationRadians.coerceIn(0f, (2 * PI).toFloat() - 1e-4f)
                } else {
                    StrokeInput.NO_ORIENTATION
                },
            )
            try {
                batch.add(scratch)
            } catch (_: IllegalArgumentException) {
                // Input duplicati o non monotoni possono arrivare da dispositivi reali:
                // il punto viene scartato, il tratto resta valido.
            }
            lastT = t
        }
        check(batch.size > 0) { "Stroke ${data.id} produced no valid inputs" }
        return Stroke(InkBrushes.toInk(data.brush), batch)
    }

    fun toStrokeData(stroke: Stroke, id: String): StrokeData {
        val inputs = stroke.inputs
        val points = ArrayList<StrokePoint>(inputs.size)
        val scratch = StrokeInput()
        for (i in 0 until inputs.size) {
            inputs.populate(i, scratch)
            points.add(
                StrokePoint(
                    x = scratch.x,
                    y = scratch.y,
                    tMs = scratch.elapsedTimeMillis,
                    pressure = scratch.pressure,
                    tiltRadians = scratch.tiltRadians,
                    orientationRadians = scratch.orientationRadians,
                ),
            )
        }
        return StrokeData(
            id = id,
            brush = BrushSpec(
                type = InkBrushes.typeOf(stroke.brush.family),
                colorArgb = stroke.brush.colorIntArgb,
                size = stroke.brush.size,
                // Preserva l'opacità dall'alpha del colore, altrimenti al
                // round-trip tornerebbe al default 1f (evidenziatore opaco).
                opacity = (stroke.brush.colorIntArgb ushr 24) / 255f,
            ),
            points = points,
            toolType = inputs.getToolType().toDomainTool(),
            strokeUnitLengthCm = inputs.getStrokeUnitLengthCm(),
        )
    }
}

private fun InkToolType.toInkTool(): InputToolType = when (this) {
    InkToolType.UNKNOWN -> InputToolType.UNKNOWN
    InkToolType.MOUSE -> InputToolType.MOUSE
    InkToolType.TOUCH -> InputToolType.TOUCH
    InkToolType.STYLUS -> InputToolType.STYLUS
}

private fun InputToolType.toDomainTool(): InkToolType = when (this) {
    InputToolType.MOUSE -> InkToolType.MOUSE
    InputToolType.TOUCH -> InkToolType.TOUCH
    InputToolType.STYLUS -> InkToolType.STYLUS
    else -> InkToolType.UNKNOWN
}
