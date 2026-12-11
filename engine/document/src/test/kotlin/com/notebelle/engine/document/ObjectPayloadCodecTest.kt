package com.notebelle.engine.document

import com.notebelle.core.model.AffineTransform
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.Scene
import com.notebelle.core.model.SceneObject
import com.notebelle.core.model.ShapeKind
import com.notebelle.core.model.TextAlignment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ObjectPayloadCodecTest {

    private val objects = listOf(
        SceneObject(
            "text",
            ObjectPayload.TextPayload("Appunti di anatomia\nIl cuore ha 4 camere.", 18f, 0xFF222222.toInt(), 240f, 64f),
            transform = AffineTransform.translation(10f, 20f),
            z = 3,
        ),
        SceneObject("image", ObjectPayload.ImagePayload("asset-42", 640f, 480f), z = 1),
        SceneObject(
            "shape",
            ObjectPayload.ShapePayload(ShapeKind.ELLIPSE, 120f, 80f, 0xFFAA0000.toInt(), 3f, 0x33AA0000),
            locked = true,
        ),
        SceneObject(
            "line",
            ObjectPayload.ShapePayload(ShapeKind.ARROW, -60f, 40f, 0xFF000000.toInt(), 2f),
        ),
        SceneObject(
            "table",
            ObjectPayload.TablePayload(2, 3, 100f, 40f, listOf("a", "b", "c", "d", "e", "f")),
            groupId = "group-1",
        ),
        SceneObject("frame", ObjectPayload.FramePayload("Sezione A", 800f, 600f, 0xFF666666.toInt())),
        SceneObject("connector", ObjectPayload.ConnectorPayload("frame", "table", 0xFF00AA00.toInt(), 2.5f)),
        SceneObject(
            "tape",
            ObjectPayload.TapePayload(width = 180f, height = 34f, colorArgb = 0xFFF2C94C.toInt(), revealed = true),
            transform = AffineTransform.translation(40f, 120f),
        ),
        SceneObject(
            "formula",
            ObjectPayload.FormulaPayload(
                latex = "\\int_{0}^{\\infty} e^{-x^2}\\,dx = \\frac{\\sqrt{\\pi}}{2}",
                fontSize = 28f,
                colorArgb = 0xFF1B5FAA.toInt(),
                width = 240f,
                height = 68f,
            ),
            transform = AffineTransform.translation(60f, 200f),
        ),
        // M4a: pagina PDF con sequenza bloccata (locked + groupId condiviso).
        SceneObject(
            "pdfpage",
            ObjectPayload.PdfPagePayload("asset-pdf", 2, 595f, 842f),
            transform = AffineTransform.translation(0f, 866f),
            locked = true,
            groupId = "pdf-seq",
        ),
    )

    @Test
    fun pdfPagePayloadRoundTripsWithSequenceLock() {
        val obj = objects.first { it.id == "pdfpage" }
        val fromScene = SceneCodec.decode(SceneCodec.encode(Scene("doc", objects = listOf(obj)))).objects.single()
        assertEquals(obj, fromScene)
        val p = fromScene.payload as ObjectPayload.PdfPagePayload
        assertEquals("asset-pdf", p.assetId)
        assertEquals(2, p.pageIndex)
        assertEquals(595f, p.width, 0.0001f)
        assertEquals(842f, p.height, 0.0001f)
        assertEquals(true, fromScene.locked)
        assertEquals("pdf-seq", fromScene.groupId)
        val entry = JournalEntry(9L, 900L, JournalOp.Add(listOf(obj)))
        assertEquals(entry, JournalCodec.decode(JournalCodec.encode(entry)))
    }

    @Test
    fun sceneCodecRoundTripsAllPayloads() {
        val scene = Scene(documentId = "doc", objects = objects, lastSeq = 7L, updatedAtMs = 123L)
        val decoded = SceneCodec.decode(SceneCodec.encode(scene))
        assertEquals(objects, decoded.objects)
        assertEquals(7L, decoded.lastSeq)
    }

    @Test
    fun journalCodecRoundTripsAllPayloads() {
        val entry = JournalEntry(1L, 100L, JournalOp.Add(objects))
        val decoded = JournalCodec.decode(JournalCodec.encode(entry))
        assertEquals(entry, decoded)
    }

    @Test
    fun nullFillSurvivesRoundTrip() {
        val shape = SceneObject(
            "s",
            ObjectPayload.ShapePayload(ShapeKind.RECT, 10f, 10f, 0xFF000000.toInt(), 1f, null),
        )
        val decoded = SceneCodec.decode(SceneCodec.encode(Scene("doc", objects = listOf(shape))))
        assertNull((decoded.objects[0].payload as ObjectPayload.ShapePayload).fillColorArgb)
    }

    @Test
    fun highlighterShapeKeepsBrushAndOpacityAcrossCodecs() {
        // Una forma riconosciuta con l'evidenziatore deve restare traslucida:
        // pennello e opacità sopravvivono a scene.pb e al journal.
        val shape = SceneObject(
            "hl",
            ObjectPayload.ShapePayload(
                ShapeKind.LINE, 200f, 0f, 0xFFE8A33D.toInt(), 20f, null,
                brushType = com.notebelle.core.model.BrushType.HIGHLIGHTER, opacity = 0.4f,
            ),
        )
        val scene = Scene("doc", objects = listOf(shape))
        val fromScene = SceneCodec.decode(SceneCodec.encode(scene)).objects[0].payload as ObjectPayload.ShapePayload
        assertEquals(com.notebelle.core.model.BrushType.HIGHLIGHTER, fromScene.brushType)
        assertEquals(0.4f, fromScene.opacity, 0.0001f)
        val entry = JournalEntry(1L, 10L, JournalOp.Add(listOf(shape)))
        val decoded = JournalCodec.decode(JournalCodec.encode(entry))
        assertEquals(entry, decoded)
    }

    @Test
    fun strokeOnlySceneStillDecodes() {
        val scene = Scene("doc", objects = listOf(Fixtures.obj("a")))
        val decoded = SceneCodec.decode(SceneCodec.encode(scene))
        assertEquals(scene.objects, decoded.objects)
    }

    @Test
    fun transformOpRoundTrips() {
        val changes = listOf(
            ObjectTransformChange("a", AffineTransform.IDENTITY, AffineTransform.translation(5f, 6f)),
            ObjectTransformChange("b", AffineTransform.scale(2f, 2f), AffineTransform.rotation(0.5f)),
        )
        val entry = JournalEntry(2L, 200L, JournalOp.Transform(changes))
        assertEquals(entry, JournalCodec.decode(JournalCodec.encode(entry)))
    }

    @Test
    fun modifyOpRoundTrips() {
        val before = listOf(Fixtures.obj("a"))
        val after = listOf(Fixtures.obj("a").copy(locked = true, hidden = true, z = 9))
        val entry = JournalEntry(3L, 300L, JournalOp.Modify(before, after))
        assertEquals(entry, JournalCodec.decode(JournalCodec.encode(entry)))
    }

    @Test
    fun formattedTextRoundTripsAndLegacyJournalDefaults() {
        val formatted = SceneObject(
            "t-fmt",
            ObjectPayload.TextPayload(
                text = "Titolo centrato\nseconda riga",
                fontSize = 28f,
                colorArgb = 0xFF1B5FAA.toInt(),
                width = 320f,
                height = 84f,
                bold = true,
                italic = true,
                underline = true,
                alignment = TextAlignment.CENTER,
            ),
        )
        val decodedScene = SceneCodec.decode(SceneCodec.encode(Scene("doc", objects = listOf(formatted))))
        assertEquals(formatted, decodedScene.objects.single())

        val entry = JournalEntry(4L, 400L, JournalOp.Add(listOf(formatted)))
        assertEquals(entry, JournalCodec.decode(JournalCodec.encode(entry)))

        val legacyJson = """{"seq":5,"ts":500,"op":"add","objects":[{"id":"t-old","transform":[1.0,0.0,0.0,1.0,0.0,0.0],"z":0,"locked":false,"hidden":false,"text":{"text":"legacy","fontSize":18.0,"colorArgb":-16777216,"width":100.0,"height":30.0}}]}"""
        val legacyDecoded = ((JournalCodec.decode(legacyJson)!!.op) as JournalOp.Add).objects.single().payload as ObjectPayload.TextPayload
        assertEquals(false, legacyDecoded.bold)
        assertEquals(false, legacyDecoded.italic)
        assertEquals(false, legacyDecoded.underline)
        assertEquals(TextAlignment.LEFT, legacyDecoded.alignment)
    }

    @Test
    fun styledConnectorRoundTripsAndLegacyDefaults() {
        val dashedBi = SceneObject(
            "conn-bi",
            ObjectPayload.ConnectorPayload(
                fromId = "a",
                toId = "b",
                colorArgb = 0xFF1E88E5.toInt(),
                strokeWidth = 5f,
                dashed = true,
                bidirectional = true,
                showArrowHead = true,
            ),
        )
        val plainLine = SceneObject(
            "conn-line",
            ObjectPayload.ConnectorPayload(
                fromId = "a",
                toId = "b",
                colorArgb = 0xFF333333.toInt(),
                strokeWidth = 3f,
                dashed = false,
                bidirectional = false,
                showArrowHead = false,
            ),
        )
        val decodedScene = SceneCodec.decode(SceneCodec.encode(Scene("doc", objects = listOf(dashedBi, plainLine))))
        assertEquals(listOf(dashedBi, plainLine), decodedScene.objects)

        val entry = JournalEntry(6L, 600L, JournalOp.Add(listOf(dashedBi, plainLine)))
        assertEquals(entry, JournalCodec.decode(JournalCodec.encode(entry)))

        val legacyJson = """{"seq":7,"ts":700,"op":"add","objects":[{"id":"c-old","transform":[1.0,0.0,0.0,1.0,0.0,0.0],"z":0,"locked":false,"hidden":false,"connector":{"fromId":"a","toId":"b","colorArgb":-16777216,"strokeWidth":2.5}}]}"""
        val legacyConn = ((JournalCodec.decode(legacyJson)!!.op) as JournalOp.Add).objects.single().payload as ObjectPayload.ConnectorPayload
        assertEquals(false, legacyConn.dashed)
        assertEquals(false, legacyConn.bidirectional)
        assertEquals(true, legacyConn.showArrowHead)
    }
}