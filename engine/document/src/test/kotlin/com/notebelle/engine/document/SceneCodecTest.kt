package com.notebelle.engine.document

import com.notebelle.core.model.AffineTransform
import com.notebelle.core.model.BrushSpec
import com.notebelle.core.model.BrushType
import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.InkToolType
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.Scene
import com.notebelle.core.model.SceneObject
import com.notebelle.core.model.StrokeData
import com.notebelle.core.model.StrokePoint
import com.notebelle.engine.document.proto.BrushParamsProto
import com.notebelle.engine.document.proto.BrushTypeProto
import com.notebelle.engine.document.proto.SceneObjectProto
import com.notebelle.engine.document.proto.SceneProto
import com.notebelle.engine.document.proto.StrokePointProto
import com.notebelle.engine.document.proto.StrokeProto
import org.junit.Assert.assertEquals
import org.junit.Test

class SceneCodecTest {

    @Test
    fun fullSceneRoundTrip() {
        val stroke = Fixtures.stroke("s1", 5f, 6f).copy(
            audioRecordingId = "rec-1",
            audioOffsetMs = 1234L,
        )
        val scene = Scene(
            documentId = "doc-1",
            canvasType = CanvasType.PAGED,
            objects = listOf(
                SceneObject(
                    id = "s1",
                    payload = ObjectPayload.StrokePayload(stroke),
                    transform = AffineTransform(2f, 0f, 0f, 2f, 10f, 20f),
                    z = 3,
                    locked = true,
                    hidden = false,
                    groupId = "g1",
                ),
                Fixtures.obj("s2", 100f, 200f),
            ),
            lastSeq = 42,
            updatedAtMs = 1_700_000_000_000L,
        )
        val decoded = SceneCodec.decode(SceneCodec.encode(scene))
        assertEquals(scene, decoded)
    }

    @Test
    fun emptySceneRoundTrip() {
        val scene = Scene(documentId = "empty")
        assertEquals(scene, SceneCodec.decode(SceneCodec.encode(scene)))
    }

    @Test
    fun legacyBoardAndMixedDecodeToInfinite() {
        val protos = listOf(
            com.notebelle.engine.document.proto.CanvasTypeProto.BOARD,
            com.notebelle.engine.document.proto.CanvasTypeProto.MIXED,
        )
        for (legacy in protos) {
            val bytes = com.notebelle.engine.document.proto.SceneProto.newBuilder()
                .setFormatVersion(SceneCodec.FORMAT_VERSION)
                .setDocumentId("legacy")
                .setCanvasType(legacy)
                .build()
                .toByteArray()
            assertEquals(CanvasType.INFINITE, SceneCodec.decode(bytes).canvasType)
        }
    }

    @Test
    fun sentinelValuesSurviveRoundTrip() {
        val stroke = Fixtures.stroke("s").copy(
            points = listOf(com.notebelle.core.model.StrokePoint(1f, 2f, 0L)),
        )
        val scene = Scene(
            documentId = "d",
            objects = listOf(SceneObject("s", ObjectPayload.StrokePayload(stroke))),
        )
        val decoded = SceneCodec.decode(SceneCodec.encode(scene))
        val point = (decoded.objects[0].payload as ObjectPayload.StrokePayload).stroke.points[0]
        assertEquals(-1f, point.pressure, 0f)
        assertEquals(-1f, point.tiltRadians, 0f)
        assertEquals(-1f, point.orientationRadians, 0f)
    }

    @Test
    fun strokeOpacityRoundTrips() {
        val pts = listOf(StrokePoint(0f, 0f, 0L, 0.5f))
        val hlDefault = StrokeData("h1", BrushSpec(BrushType.HIGHLIGHTER, 0xFFE8A33D.toInt(), 20f, 0.4f), pts, InkToolType.STYLUS)
        val hlCustom = StrokeData("h2", BrushSpec(BrushType.HIGHLIGHTER, 0xFFE91E63.toInt(), 24f, 0.7f), pts, InkToolType.STYLUS)
        val penSemi = StrokeData("p1", BrushSpec(BrushType.PEN, 0xFF1B5FAA.toInt(), 4f, 0.5f), pts, InkToolType.STYLUS)
        val scene = Scene(
            documentId = "opacities",
            objects = listOf(
                SceneObject("h1", ObjectPayload.StrokePayload(hlDefault)),
                SceneObject("h2", ObjectPayload.StrokePayload(hlCustom)),
                SceneObject("p1", ObjectPayload.StrokePayload(penSemi)),
            ),
        )
        val decoded = SceneCodec.decode(SceneCodec.encode(scene))
        assertEquals(scene, decoded)
    }

    @Test
    fun legacyStrokeWithoutOpacityRecoversDefaults() {
        fun rawStrokeObj(id: String, type: BrushTypeProto, argb: Int): SceneObjectProto =
            SceneObjectProto.newBuilder()
                .setId(id)
                .setStroke(
                    StrokeProto.newBuilder()
                        .setBrush(
                            BrushParamsProto.newBuilder()
                                .setType(type)
                                .setColorArgb(argb)
                                .setSize(20f),
                        )
                        .addPoints(StrokePointProto.newBuilder().setX(1f).setY(2f).setTMs(0L)),
                )
                .build()

        val bytes = SceneProto.newBuilder()
            .setFormatVersion(SceneCodec.FORMAT_VERSION)
            .setDocumentId("legacy-opacity")
            .addObjects(rawStrokeObj("hl-opaque", BrushTypeProto.HIGHLIGHTER, 0xFFE8A33D.toInt()))
            .addObjects(rawStrokeObj("hl-alpha", BrushTypeProto.HIGHLIGHTER, 0x66E8A33D.toInt()))
            .addObjects(rawStrokeObj("pen-opaque", BrushTypeProto.PEN, 0xFF000000.toInt()))
            .build()
            .toByteArray()

        val decoded = SceneCodec.decode(bytes)
        val hOpaque = (decoded.objects[0].payload as ObjectPayload.StrokePayload).stroke.brush.opacity
        val hAlpha = (decoded.objects[1].payload as ObjectPayload.StrokePayload).stroke.brush.opacity
        val pOpaque = (decoded.objects[2].payload as ObjectPayload.StrokePayload).stroke.brush.opacity
        assertEquals(0.4f, hOpaque, 0.0001f)
        assertEquals(0x66 / 255f, hAlpha, 0.0001f)
        assertEquals(1.0f, pOpaque, 0.0001f)
    }
}
