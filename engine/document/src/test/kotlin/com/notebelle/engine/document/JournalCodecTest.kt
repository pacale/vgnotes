package com.notebelle.engine.document

import com.notebelle.core.model.BrushSpec
import com.notebelle.core.model.BrushType
import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.InkToolType
import com.notebelle.core.model.Layer
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.PageLayoutMode
import com.notebelle.core.model.PaperColor
import com.notebelle.core.model.SceneObject
import com.notebelle.core.model.StrokeData
import com.notebelle.core.model.StrokePoint
import com.notebelle.core.model.Template
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JournalCodecTest {

    @Test
    fun addRoundTrip() {
        val entry = JournalEntry(1, 1000, JournalOp.Add(listOf(Fixtures.obj("a", 10f, 20f))))
        val decoded = JournalCodec.decode(JournalCodec.encode(entry))
        assertEquals(entry, decoded)
    }

    @Test
    fun deleteRoundTrip() {
        val entry = JournalEntry(2, 1001, JournalOp.Delete(listOf(Fixtures.obj("a"))))
        assertEquals(entry, JournalCodec.decode(JournalCodec.encode(entry)))
    }

    @Test
    fun undoRedoRoundTrip() {
        val undo = JournalEntry(3, 1002, JournalOp.Undo(ref = 1))
        val redo = JournalEntry(4, 1003, JournalOp.Redo(ref = 1))
        assertEquals(undo, JournalCodec.decode(JournalCodec.encode(undo)))
        assertEquals(redo, JournalCodec.decode(JournalCodec.encode(redo)))
    }

    @Test
    fun flatFormatMatchesDocumentedShape() {
        val line = JournalCodec.encode(JournalEntry(7, 123, JournalOp.Undo(ref = 5)))
        assertTrue(line.contains("\"op\":\"undo\""))
        assertTrue(line.contains("\"ref\":5"))
        assertTrue(line.contains("\"seq\":7"))
    }

    @Test
    fun corruptedLineReturnsNull() {
        assertNull(JournalCodec.decode("{\"seq\":99,\"ts\":0,\"op\":\"ad"))
        assertNull(JournalCodec.decode("not json"))
        assertNull(JournalCodec.decode("{\"seq\":1,\"ts\":0,\"op\":\"unknown\"}"))
    }

    @Test
    fun strokeOpacityRoundTripsAndLegacyJsonFallsBack() {
        val hl = SceneObject(
            id = "hl",
            payload = ObjectPayload.StrokePayload(
                StrokeData(
                    id = "hl",
                    brush = BrushSpec(BrushType.HIGHLIGHTER, 0xFFE8A33D.toInt(), 20f, 0.35f),
                    points = listOf(StrokePoint(0f, 0f, 0L, 0.5f)),
                    toolType = InkToolType.STYLUS,
                ),
            ),
        )
        val entry = JournalEntry(10, 5000, JournalOp.Add(listOf(hl)))
        assertEquals(entry, JournalCodec.decode(JournalCodec.encode(entry)))

        val legacyLine =
            """{"seq":11,"ts":5001,"op":"add","objects":[{"id":"hl-legacy","transform":[1,0,0,1,0,0],"z":0,"locked":false,"hidden":false,"stroke":{"brushType":"HIGHLIGHTER","colorArgb":-1531075,"size":20.0,"toolType":"STYLUS","unitLengthCm":0.0,"points":[{"x":0.0,"y":0.0,"t":0}]}}]}"""
        val decoded = JournalCodec.decode(legacyLine)
        assertNotNull(decoded)
        val decodedObj = (decoded!!.op as JournalOp.Add).objects.single()
        val brush = (decodedObj.payload as ObjectPayload.StrokePayload).stroke.brush
        assertEquals(BrushType.HIGHLIGHTER, brush.type)
        assertEquals(0.4f, brush.opacity, 0.0001f)
    }

    @Test
    fun settingsOpRoundTrip() {
        val entry = JournalEntry(
            seq = 12,
            ts = 6000,
            op = JournalOp.Settings(
                oldTemplate = Template.BLANK,
                newTemplate = Template.RULED,
                oldPageCount = 2,
                newPageCount = 3,
                oldPaperColor = PaperColor.WHITE,
                newPaperColor = PaperColor.DARK,
                oldPageLayoutMode = PageLayoutMode.VERTICAL,
                newPageLayoutMode = PageLayoutMode.GRID,
                oldGridColumns = 0,
                newGridColumns = 3,
            ),
        )
        assertEquals(entry, JournalCodec.decode(JournalCodec.encode(entry)))
    }

    @Test
    fun replaceWithLayersRoundTrip() {
        val oldLayers = listOf(Layer("l1", "Base", 0, visible = true, locked = false))
        val newLayers = listOf(
            Layer("l1", "Base", 0, visible = false, locked = false),
            Layer("l2", "Note", 1, visible = true, locked = true),
        )
        val entry = JournalEntry(
            seq = 13,
            ts = 7000,
            op = JournalOp.Replace(
                oldType = CanvasType.INFINITE,
                newType = CanvasType.PAGED,
                oldSetup = null,
                newSetup = null,
                before = emptyList(),
                after = listOf(Fixtures.obj("a")),
                oldLayers = oldLayers,
                newLayers = newLayers,
            ),
        )
        assertEquals(entry, JournalCodec.decode(JournalCodec.encode(entry)))
    }
}
