package com.notebelle.engine.document

import com.notebelle.core.model.AudioQuality
import com.notebelle.core.model.AudioTrackMeta
import com.notebelle.core.model.BrushSpec
import com.notebelle.core.model.BrushType
import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.SceneObject
import com.notebelle.core.model.StrokeData
import com.notebelle.core.model.StrokePoint
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class Fase5SharedSessionAndAudioStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun openSharedReusesLiveSessionForSameNoteAndRefCountsClose() {
        val store = DocumentStore(tempFolder.newFolder("docstore"))
        val s1 = store.openShared("doc-split", CanvasType.PAGED)
        val s2 = store.openShared("doc-split", CanvasType.PAGED)

        assertSame("Le due viste della stessa nota devono condividere la stessa sessione", s1, s2)

        val stroke = StrokeData(
            id = "st-1",
            brush = BrushSpec(BrushType.PEN, 0xFF1B5FAA.toInt(), 4f, 1f),
            points = listOf(StrokePoint(10f, 10f, 0L, 0.5f), StrokePoint(50f, 40f, 16L, 0.5f)),
            audioRecordingId = "track-1",
            audioOffsetMs = 4250L,
        )
        s1.add(listOf(SceneObject(id = "st-1", payload = ObjectPayload.StrokePayload(stroke), z = 1)))

        assertEquals(1, s2.scene.value.objects.size)
        val synced = (s2.scene.value.objects.first().payload as ObjectPayload.StrokePayload).stroke
        assertEquals("track-1", synced.audioRecordingId)
        assertEquals(4250L, synced.audioOffsetMs)

        // Chiudere una vista non deve chiudere la sessione dell'altra
        store.releaseShared(s2)
        val stroke2 = stroke.copy(id = "st-2", audioOffsetMs = 9100L)
        s1.add(listOf(SceneObject(id = "st-2", payload = ObjectPayload.StrokePayload(stroke2), z = 2)))
        assertEquals(2, s1.scene.value.objects.size)

        store.releaseShared(s1)

        // Riapertura da disco preserva entrambi i tratti e i timestamp audio
        val reopened = store.open("doc-split", CanvasType.PAGED)
        assertEquals(2, reopened.scene.value.objects.size)
        reopened.close()
    }

    @Test
    fun documentAudioStoreCrudMarkersAndDelete() {
        val root = tempFolder.newFolder("audiostore")
        val audioStore = DocumentAudioStore(root)
        val docId = "doc-audio-1"
        val dir = audioStore.audioDir(docId).apply { mkdirs() }
        val file = File(dir, "t1.m4a").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }

        val meta = AudioTrackMeta(
            id = "t1",
            documentId = docId,
            title = "Lezione 1",
            fileName = "t1.m4a",
            durationMs = 62_000L,
            createdAtMs = 1000L,
            bitrateBps = AudioQuality.STANDARD_96.bitrateBps,
        )
        audioStore.upsertTrack(meta)
        assertEquals(1, audioStore.listTracks(docId).size)

        audioStore.renameTrack(docId, "t1", "Lezione 1 - Analisi")
        assertEquals("Lezione 1 - Analisi", audioStore.listTracks(docId).first().title)

        audioStore.addMarker(docId, "t1", 15_000L, "Teorema fondamentale")
        audioStore.addMarker(docId, "t1", 5_000L, "Introduzione")
        val markers = audioStore.listTracks(docId).first().markers
        assertEquals(2, markers.size)
        assertEquals("Introduzione", markers[0].label)
        assertEquals("Teorema fondamentale", markers[1].label)

        audioStore.deleteMarker(docId, "t1", markers[0].id)
        assertEquals(1, audioStore.listTracks(docId).first().markers.size)

        audioStore.deleteTrack(docId, "t1")
        assertTrue(audioStore.listTracks(docId).isEmpty())
        assertFalse("Eliminare la traccia deve rimuovere anche il file .m4a", file.exists())
    }
}
