package com.notebelle.engine.document

import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.PageSetup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ReplaceOpTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun replaceIsUndoableAndRedoable() {
        val store = DocumentStore(tmp.root)
        val session = store.open("doc")
        session.add(listOf(Fixtures.obj("a", 0f, 100f)))
        val converted = CanvasConverter.convert(session.scene.value, CanvasType.PAGED)
        session.replaceScene(converted.canvasType, converted.pageSetup, converted.objects)

        assertEquals(CanvasType.PAGED, session.scene.value.canvasType)
        session.undo()
        assertEquals(CanvasType.INFINITE, session.scene.value.canvasType)
        assertEquals(1, session.scene.value.objects.size)
        session.redo()
        assertEquals(CanvasType.PAGED, session.scene.value.canvasType)
        session.close()
    }

    @Test
    fun replaceSurvivesReopenWithoutCompaction() {
        val store = DocumentStore(tmp.root)
        val first = store.open("doc")
        first.add(listOf(Fixtures.obj("a", 0f, 2000f)))
        val converted = CanvasConverter.convert(first.scene.value, CanvasType.PAGED, PageSetup())
        first.replaceScene(converted.canvasType, converted.pageSetup, converted.objects)
        // niente close: simula crash con replace nel journal

        val second = store.open("doc")
        assertEquals(CanvasType.PAGED, second.scene.value.canvasType)
        assertEquals(PageSetup(), second.scene.value.pageSetup)
        assertEquals(40f, second.scene.value.objects[0].transform.ty, 0f)
        assertTrue(second.canUndo)
        second.undo()
        assertEquals(CanvasType.INFINITE, second.scene.value.canvasType)
        second.close()
    }

    @Test
    fun replaceCodecRoundTrip() {
        val store = DocumentStore(tmp.root)
        val session = store.open("doc")
        session.add(listOf(Fixtures.obj("a")))
        val converted = CanvasConverter.convert(session.scene.value, CanvasType.PAGED)
        session.replaceScene(converted.canvasType, converted.pageSetup, converted.objects)
        session.close()

        val reopened = store.open("doc")
        assertEquals(CanvasType.PAGED, reopened.scene.value.canvasType)
        assertEquals(PageSetup(), reopened.scene.value.pageSetup)
        reopened.close()
    }
}
