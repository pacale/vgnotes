package com.notebelle.engine.document

import com.notebelle.core.model.AffineTransform
import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.Layer
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.PageLayoutMode
import com.notebelle.core.model.PageSetup
import com.notebelle.core.model.PaperColor
import com.notebelle.core.model.SceneObject
import com.notebelle.core.model.Template
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DocumentStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun ids(session: DocumentSession): List<String> =
        session.scene.value.objects.map { it.id }

    @Test
    fun persistsAcrossReopen() {
        val store = DocumentStore(tmp.root)
        val first = store.open("doc")
        first.add(listOf(Fixtures.obj("a"), Fixtures.obj("b")))
        first.close()

        val second = store.open("doc")
        assertEquals(listOf("a", "b"), ids(second))
        second.close()
    }

    @Test
    fun crashReplayWithoutCompaction() {
        val store = DocumentStore(tmp.root)
        val first = store.open("doc")
        first.add(listOf(Fixtures.obj("a")))
        first.add(listOf(Fixtures.obj("b")))
        first.undo()
        // niente close(): simula un crash prima della compattazione

        val second = store.open("doc")
        assertEquals(listOf("a"), ids(second))
        assertTrue(second.canRedo)
        second.redo()
        assertEquals(listOf("a", "b"), ids(second))
        second.close()
    }

    @Test
    fun truncatedJournalTailIsTolerated() {
        val store = DocumentStore(tmp.root)
        val first = store.open("doc")
        first.add(listOf(Fixtures.obj("a")))
        first.add(listOf(Fixtures.obj("b")))
        first.flush()
        File(tmp.root, "documents/doc/journal.ndjson")
            .appendText("{\"seq\":99,\"ts\":0,\"op\":\"ad")

        val second = store.open("doc")
        assertEquals(listOf("a", "b"), ids(second))
        second.close()
    }

    @Test
    fun undoHistorySurvivesReopenAndCompaction() {
        val store = DocumentStore(tmp.root)
        val first = store.open("doc")
        first.add(listOf(Fixtures.obj("a")))
        first.add(listOf(Fixtures.obj("b")))
        first.compact()
        first.close()

        val second = store.open("doc")
        assertTrue(second.canUndo)
        second.undo()
        assertEquals(listOf("a"), ids(second))
        second.undo()
        assertEquals(emptyList<String>(), ids(second))
        assertTrue(second.canRedo)
        second.redo()
        assertEquals(listOf("a"), ids(second))
        second.close()
    }

    @Test
    fun deleteThenUndoRestoresObjects() {
        val store = DocumentStore(tmp.root)
        val session = store.open("doc")
        val a = Fixtures.obj("a")
        session.add(listOf(a, Fixtures.obj("b")))
        session.delete(listOf(a))
        assertEquals(listOf("b"), ids(session))
        session.undo()
        // L'ordine di lista non è garantito dopo un undo: il rendering usa z.
        assertEquals(setOf("a", "b"), ids(session).toSet())
        session.close()
    }

    @Test
    fun newOperationClearsRedoStack() {
        val store = DocumentStore(tmp.root)
        val session = store.open("doc")
        session.add(listOf(Fixtures.obj("a")))
        session.undo()
        assertTrue(session.canRedo)
        session.add(listOf(Fixtures.obj("c")))
        assertFalse(session.canRedo)
        session.close()
    }

    @Test
    fun sequenceNumbersAreMonotonicAcrossReopen() {
        val store = DocumentStore(tmp.root)
        val first = store.open("doc")
        first.add(listOf(Fixtures.obj("a")))
        first.close()
        val second = store.open("doc")
        second.add(listOf(Fixtures.obj("b")))
        assertEquals(2L, second.scene.value.lastSeq)
        second.close()
    }

    @Test
    fun settingsUseLightweightJournalEntryAndAreUndoable() {
        val store = DocumentStore(tmp.root)
        val session = store.open("doc-settings", canvasType = CanvasType.PAGED)
        session.add(listOf(Fixtures.obj("s1", 10f, 10f)))
        session.setPaperColor(PaperColor.DARK)
        session.setPageLayoutMode(PageLayoutMode.GRID)
        session.setGridColumns(3)
        session.setTemplate(Template.RULED)
        session.addPage(columns = 3)
        session.flush()

        val lines = File(tmp.root, "documents/doc-settings/journal.ndjson").readLines()
        val settingsLines = lines.filter { it.contains("\"op\":\"settings\"") }
        assertEquals(5, settingsLines.size)
        settingsLines.forEach { line ->
            assertFalse("settings non deve serializzare objects", line.contains("\"objects\""))
            assertFalse("settings non deve serializzare before", line.contains("\"before\""))
            assertFalse("settings non deve serializzare after", line.contains("\"after\""))
        }
        assertEquals(3, session.scene.value.pageCount)
        assertEquals(Template.RULED, session.scene.value.template)
        assertEquals(3, session.scene.value.gridColumns)
        assertEquals(PageLayoutMode.GRID, session.scene.value.pageLayoutMode)
        assertEquals(PaperColor.DARK, session.scene.value.paperColor)

        session.undo()
        assertEquals(0, session.scene.value.pageCount)
        session.undo()
        assertEquals(Template.BLANK, session.scene.value.template)
        session.redo()
        assertEquals(Template.RULED, session.scene.value.template)
        session.close()

        val reopened = store.open("doc-settings")
        assertEquals(Template.RULED, reopened.scene.value.template)
        assertEquals(3, reopened.scene.value.gridColumns)
        assertEquals(PageLayoutMode.GRID, reopened.scene.value.pageLayoutMode)
        assertEquals(PaperColor.DARK, reopened.scene.value.paperColor)
        assertEquals(listOf("s1"), ids(reopened))
        reopened.close()
    }

    @Test
    fun journalPrunesOldHistoryOnCompactionPreservingRecentUndoAndRedo() {
        val store = DocumentStore(tmp.root)
        val session = store.open("doc-prune")
        for (i in 1..130) {
            session.add(listOf(Fixtures.obj("o$i")))
        }
        repeat(3) { session.undo() }
        assertEquals(127, session.scene.value.objects.size)
        session.close()

        val journalLines = File(tmp.root, "documents/doc-prune/journal.ndjson").readLines()
        assertTrue("righe journal attese <= 106, trovate ${journalLines.size}", journalLines.size <= 106)

        val reopened = store.open("doc-prune")
        assertEquals(127, reopened.scene.value.objects.size)
        assertTrue(reopened.redo())
        assertEquals("o128", reopened.scene.value.objects.last().id)
        assertTrue(reopened.redo())
        assertEquals("o129", reopened.scene.value.objects.last().id)
        assertTrue(reopened.redo())
        assertEquals("o130", reopened.scene.value.objects.last().id)
        assertFalse(reopened.redo())

        var undoCount = 0
        while (reopened.undo()) undoCount++
        assertEquals(103, undoCount)
        assertEquals(27, reopened.scene.value.objects.size)
        reopened.close()
    }

    @Test
    fun stubHeaderParsingIgnoresUserTextContainingJsonKeywords() {
        val store = DocumentStore(tmp.root)
        val first = store.open("doc-stub")
        val trickyText = SceneObject(
            id = "t1",
            payload = ObjectPayload.TextPayload(
                text = "{\"op\":\"undo\",\"ref\":999,\"seq\":1}",
                fontSize = 18f,
                colorArgb = 0xFF000000.toInt(),
                width = 200f,
                height = 40f,
            ),
            transform = AffineTransform.IDENTITY,
        )
        first.add(listOf(trickyText))
        first.add(listOf(Fixtures.obj("after-text")))
        first.compact()
        first.close()

        val second = store.open("doc-stub")
        assertEquals(2, second.scene.value.objects.size)
        assertTrue(second.undo())
        assertEquals(listOf("t1"), ids(second))
        assertTrue(second.undo())
        assertEquals(emptyList<String>(), ids(second))
        second.close()
    }

    @Test
    fun replaceSceneRestoresAndUndoesLayers() {
        val store = DocumentStore(tmp.root)
        val session = store.open("doc-layers")
        val layer1 = Layer("l1", "Livello 1", 0, visible = true, locked = false)
        val layer2 = Layer("l2", "Livello 2", 1, visible = false, locked = true)
        session.layers(emptyList(), listOf(layer1))
        session.replaceScene(
            newType = CanvasType.INFINITE,
            newSetup = null,
            newObjects = listOf(Fixtures.obj("x")),
            newLayers = listOf(layer1, layer2),
        )
        assertEquals(2, session.scene.value.layers.size)
        assertTrue(session.undo())
        assertEquals(listOf(layer1), session.scene.value.layers)
        assertTrue(session.redo())
        assertEquals(listOf(layer1, layer2), session.scene.value.layers)
        session.close()
    }

    @Test
    fun readSceneDoesNotCreateSceneFileOrCompact() {
        val store = DocumentStore(tmp.root)
        val session = store.open("doc-read")
        session.add(listOf(Fixtures.obj("a")))
        session.flush()

        val sceneFile = File(tmp.root, "documents/doc-read/scene.pb")
        assertFalse("scene.pb non dovrebbe esistere prima della compattazione", sceneFile.exists())

        val read = store.readScene("doc-read")
        assertEquals(listOf("a"), read.objects.map { it.id })
        assertFalse("readScene non deve compattare creando scene.pb", sceneFile.exists())

        val missing = store.readScene("nonexistent-doc")
        assertTrue(missing.objects.isEmpty())
        assertFalse(File(tmp.root, "documents/nonexistent-doc").exists())
        session.close()
    }

    @Test
    fun corruptedSceneFileDoesNotCrashOpen() {
        val dir = File(tmp.root, "documents/doc-corrupt").apply { mkdirs() }
        File(dir, "scene.pb").writeBytes(byteArrayOf(0x01, 0x7F, -1, 0x55, 0x12))
        val store = DocumentStore(tmp.root)
        val session = store.open("doc-corrupt")
        assertTrue(session.scene.value.objects.isEmpty())
        session.close()
    }

    @Test
    fun addPageWithExplicitMinCurrentPagesIncrementsByOneAndUndoes() {
        val store = DocumentStore(tmp.root)
        val session = store.open("doc-add-page", canvasType = CanvasType.PAGED)
        session.replaceScene(
            newType = CanvasType.PAGED,
            newSetup = PageSetup(),
            newObjects = listOf(Fixtures.obj("p0", 100f, 100f)),
            newPageCount = 1,
        )
        assertEquals(1, session.scene.value.pageCount)

        session.addPage(columns = 1, minCurrentPages = 1)
        assertEquals(2, session.scene.value.pageCount)

        assertTrue(session.undo())
        assertEquals(1, session.scene.value.pageCount)
        session.close()
    }
}
