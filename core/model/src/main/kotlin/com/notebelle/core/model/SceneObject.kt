package com.notebelle.core.model

import kotlin.math.max
import kotlin.math.min

data class SceneObject(
    val id: String,
    val payload: ObjectPayload,
    val transform: AffineTransform = AffineTransform.IDENTITY,
    val z: Int = 0,
    val locked: Boolean = false,
    val hidden: Boolean = false,
    val groupId: String? = null,
    val layerId: String? = null,
) {
    // Bounds locali (senza transform). Per i connettori è un placeholder:
    // i bounds reali si risolvono con ObjectGeometry nel contesto della scena.
    fun bounds(): Bounds = when (val p = payload) {
        is ObjectPayload.StrokePayload -> p.stroke.bounds()
        is ObjectPayload.TextPayload -> Bounds(0f, 0f, p.width, p.height)
        is ObjectPayload.ImagePayload -> Bounds(0f, 0f, p.width, p.height)
        is ObjectPayload.PdfPagePayload -> Bounds(0f, 0f, p.width, p.height)
        is ObjectPayload.ShapePayload -> Bounds(
            min(0f, p.width),
            min(0f, p.height),
            max(0f, p.width),
            max(0f, p.height),
        )
        is ObjectPayload.TablePayload -> Bounds(0f, 0f, p.cols * p.cellWidth, p.rows * p.cellHeight)
        is ObjectPayload.FramePayload -> Bounds(0f, 0f, p.width, p.height)
        is ObjectPayload.ConnectorPayload -> Bounds(0f, 0f, 0f, 0f)
        is ObjectPayload.TapePayload -> Bounds(0f, 0f, p.width, p.height)
        is ObjectPayload.FormulaPayload -> Bounds(0f, 0f, p.width, p.height)
    }

    fun transformedBounds(): Bounds = transform.applyToBounds(bounds())
}