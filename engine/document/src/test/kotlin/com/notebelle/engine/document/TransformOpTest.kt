package com.notebelle.engine.document

import com.notebelle.core.model.AffineTransform
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.SceneObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TransformOpTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun transformOf(session: DocumentSession, id: String): AffineTransform =
        session.scene.value.objects.first { it.id == id }.transform

    @Test
    fun transformIsSingleUndoableEntry() {
        val store = DocumentStore(tmp.root)
        val session = store.open("doc")
        session.add(listOf(Fixtures.obj("a"), Fixtures.obj("b")))
        val beforeA = transformOf(session, "a")
        val beforeB = transformOf(session, "b")
        session.transform(
            listOf(
                ObjectTransformChange("a", beforeA, AffineTransform.translation(100f, 50f)),
                ObjectTransformChange("b", beforeB, AffineTransform.scale(2f, 2f)),
            ),
        )
        assertEquals(100f, transformOf(session, "a").tx, 0f)
        assertEquals(2f, transformOf(session, "b").a, 0f)

        session.undo()
        assertEquals(beforeA, transformOf(session, "a"))
        assertEquals(beforeB, transformOf(session, "b"))
        session.redo()
        assertEquals(100f, transformOf(session, "a").tx, 0f)
        session.close()
    }

    @Test
    fun transformSurvivesCrashReplay() {
        val store = DocumentStore(tmp.root)
        val first = store.open("doc")
        first.add(listOf(Fixtures.obj("a")))
        first.transform(
            listOf(ObjectTransformChange("a", AffineTransform.IDENTITY, AffineTransform.translation(7f, 9f))),
        )
        // niente close(): replay dal journal

        val second = store.open("doc")
        assertEquals(7f, transformOf(second, "a").tx, 0f)
        assertTrue(second.canUndo)
        second.undo()
        assertEquals(AffineTransform.IDENTITY, transformOf(second, "a"))
        second.close()
    }

    @Test
    fun transformUndoSurvivesCompactionAsStub() {
        val store = DocumentStore(tmp.root)
        val first = store.open("doc")
        first.add(listOf(Fixtures.obj("a")))
        first.transform(
            listOf(ObjectTransformChange("a", AffineTransform.IDENTITY, AffineTransform.translation(3f, 4f))),
        )
        first.compact()
        first.close()

        val second = store.open("doc")
        assertEquals(3f, transformOf(second, "a").tx, 0f)
        assertTrue(second.canUndo)
        second.undo()
        assertEquals(AffineTransform.IDENTITY, transformOf(second, "a"))
        second.close()
    }

    @Test
    fun modifyLockHideGroupIsUndoable() {
        val store = DocumentStore(tmp.root)
        val session = store.open("doc")
        val a = Fixtures.obj("a")
        session.add(listOf(a))
        val modified = a.copy(locked = true, hidden = true, groupId = "g1", z = 42)
        session.modify(listOf(a), listOf(modified))
        val current = session.scene.value.objects.first { it.id == "a" }
        assertTrue(current.locked)
        assertTrue(current.hidden)
        assertEquals("g1", current.groupId)
        assertEquals(42, current.z)

        session.undo()
        assertEquals(a, session.scene.value.objects.first { it.id == "a" })
        session.close()
    }

    @Test
    fun modifyTextPayloadIsUndoable() {
        val store = DocumentStore(tmp.root)
        val session = store.open("doc")
        val text = SceneObject("t", ObjectPayload.TextPayload("prima", 16f, 0xFF000000.toInt(), 100f, 20f))
        session.add(listOf(text))
        val edited = text.copy(payload = ObjectPayload.TextPayload("dopo", 16f, 0xFF000000.toInt(), 100f, 20f))
        session.modify(listOf(text), listOf(edited))
        assertEquals("dopo", (session.scene.value.objects[0].payload as ObjectPayload.TextPayload).text)
        session.undo()
        assertEquals("prima", (session.scene.value.objects[0].payload as ObjectPayload.TextPayload).text)
        session.close()
    }

    @Test
    fun emptyTransformAndModifyAreNoOps() {
        val store = DocumentStore(tmp.root)
        val session = store.open("doc")
        session.add(listOf(Fixtures.obj("a")))
        val seq = session.scene.value.lastSeq
        session.transform(emptyList())
        session.modify(emptyList(), emptyList())
        assertEquals(seq, session.scene.value.lastSeq)
        assertFalse(session.canRedo)
        session.close()
    }
}