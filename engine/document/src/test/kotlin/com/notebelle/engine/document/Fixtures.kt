package com.notebelle.engine.document

import com.notebelle.core.model.BrushSpec
import com.notebelle.core.model.BrushType
import com.notebelle.core.model.InkToolType
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.SceneObject
import com.notebelle.core.model.StrokeData
import com.notebelle.core.model.StrokePoint

internal object Fixtures {

    fun stroke(
        id: String,
        x: Float = 0f,
        y: Float = 0f,
        pointCount: Int = 5,
    ): StrokeData = StrokeData(
        id = id,
        brush = BrushSpec(BrushType.PEN, 0xFF1B5FAA.toInt(), 3f),
        points = (0 until pointCount).map { i ->
            StrokePoint(
                x = x + i * 2f,
                y = y + i,
                tMs = i.toLong() * 8L,
                pressure = 0.5f,
                tiltRadians = 0.2f,
                orientationRadians = 1f,
            )
        },
        toolType = InkToolType.STYLUS,
        strokeUnitLengthCm = 0.01f,
    )

    fun obj(id: String, x: Float = 0f, y: Float = 0f, pointCount: Int = 5): SceneObject =
        SceneObject(id = id, payload = ObjectPayload.StrokePayload(stroke(id, x, y, pointCount)))
}
