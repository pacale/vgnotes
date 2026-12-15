package com.notebelle.engine.document

import com.notebelle.core.model.AudioMarker
import com.notebelle.core.model.AudioTrackMeta
import com.notebelle.core.model.AudioTranscript
import com.notebelle.core.model.DocumentAudioManifest
import com.notebelle.core.model.l10nText
import java.io.File
import java.util.UUID
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Gestione persistente locale delle registrazioni audio AAC/m4a e dei segnalibri
 * temporali associati a ciascun documento (`documents/<docId>/audio/`).
 */
class DocumentAudioStore(private val rootDir: File) {

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    fun audioDir(documentId: String): File = File(rootDir, "documents/$documentId/audio")

    fun trackFile(documentId: String, fileName: String): File = File(audioDir(documentId), fileName)

    private fun manifestFile(documentId: String): File = File(audioDir(documentId), MANIFEST_NAME)

    @Synchronized
    fun listTracks(documentId: String): List<AudioTrackMeta> {
        val mf = manifestFile(documentId)
        if (!mf.exists()) return emptyList()
        val parsed = runCatching {
            json.decodeFromString<DocumentAudioManifest>(mf.readText(Charsets.UTF_8))
        }.getOrNull() ?: return emptyList()
        return parsed.tracks
            .filter { trackFile(documentId, it.fileName).exists() }
            .sortedByDescending { it.createdAtMs }
    }

    @Synchronized
    fun upsertTrack(track: AudioTrackMeta): List<AudioTrackMeta> {
        val dir = audioDir(track.documentId).apply { mkdirs() }
        val existing = readManifestRaw(track.documentId).tracks
        val next = existing.filterNot { it.id == track.id } + track
        writeManifest(dir, DocumentAudioManifest(tracks = next))
        return listTracks(track.documentId)
    }

    @Synchronized
    fun renameTrack(documentId: String, trackId: String, newTitle: String): List<AudioTrackMeta> {
        val clean = newTitle.trim().ifBlank { return listTracks(documentId) }
        val dir = audioDir(documentId).apply { mkdirs() }
        val updated = readManifestRaw(documentId).tracks.map { t ->
            if (t.id == trackId) t.copy(title = clean) else t
        }
        writeManifest(dir, DocumentAudioManifest(tracks = updated))
        return listTracks(documentId)
    }

    @Synchronized
    fun deleteTrack(documentId: String, trackId: String): List<AudioTrackMeta> {
        val dir = audioDir(documentId)
        val current = readManifestRaw(documentId).tracks
        val target = current.firstOrNull { it.id == trackId }
        if (target != null) {
            trackFile(documentId, target.fileName).delete()
            transcriptFile(documentId, target.id).delete()
        }
        val remaining = current.filterNot { it.id == trackId }
        if (dir.exists()) {
            writeManifest(dir, DocumentAudioManifest(tracks = remaining))
        }
        return listTracks(documentId)
    }

    @Synchronized
    fun addMarker(
        documentId: String,
        trackId: String,
        positionMs: Long,
        label: String,
    ): List<AudioTrackMeta> {
        val dir = audioDir(documentId).apply { mkdirs() }
        val marker = AudioMarker(
            id = UUID.randomUUID().toString(),
            positionMs = positionMs.coerceAtLeast(0L),
            label = label.trim().ifBlank { l10nText(it = "Segnalibro", en = "Bookmark") },
            createdAtMs = System.currentTimeMillis(),
        )
        val updated = readManifestRaw(documentId).tracks.map { t ->
            if (t.id == trackId) {
                t.copy(markers = (t.markers + marker).sortedBy { it.positionMs })
            } else {
                t
            }
        }
        writeManifest(dir, DocumentAudioManifest(tracks = updated))
        return listTracks(documentId)
    }

    @Synchronized
    fun renameMarker(
        documentId: String,
        trackId: String,
        markerId: String,
        newLabel: String,
    ): List<AudioTrackMeta> {
        val clean = newLabel.trim().ifBlank { return listTracks(documentId) }
        val dir = audioDir(documentId).apply { mkdirs() }
        val updated = readManifestRaw(documentId).tracks.map { t ->
            if (t.id == trackId) {
                t.copy(markers = t.markers.map { m -> if (m.id == markerId) m.copy(label = clean) else m })
            } else {
                t
            }
        }
        writeManifest(dir, DocumentAudioManifest(tracks = updated))
        return listTracks(documentId)
    }

    @Synchronized
    fun deleteMarker(documentId: String, trackId: String, markerId: String): List<AudioTrackMeta> {
        val dir = audioDir(documentId)
        val updated = readManifestRaw(documentId).tracks.map { t ->
            if (t.id == trackId) t.copy(markers = t.markers.filterNot { it.id == markerId }) else t
        }
        if (dir.exists()) {
            writeManifest(dir, DocumentAudioManifest(tracks = updated))
        }
        return listTracks(documentId)
    }

    fun transcriptFile(documentId: String, trackId: String): File =
        File(audioDir(documentId), "$trackId.transcript.json")

    @Synchronized
    fun hasTranscript(documentId: String, trackId: String): Boolean =
        transcriptFile(documentId, trackId).let { it.isFile && it.length() > 2L }

    @Synchronized
    fun loadTranscript(documentId: String, trackId: String): AudioTranscript? {
        val tf = transcriptFile(documentId, trackId)
        if (!tf.isFile) return null
        return runCatching {
            json.decodeFromString<AudioTranscript>(tf.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    @Synchronized
    fun saveTranscript(documentId: String, transcript: AudioTranscript) {
        val dir = audioDir(documentId).apply { mkdirs() }
        val tmp = File(dir, "${transcript.trackId}.transcript.json.tmp")
        val target = transcriptFile(documentId, transcript.trackId)
        tmp.writeText(json.encodeToString(transcript), Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(tmp.readText(Charsets.UTF_8), Charsets.UTF_8)
            tmp.delete()
        }
    }

    @Synchronized
    fun updateTranscriptSegment(
        documentId: String,
        trackId: String,
        segmentId: String,
        newText: String,
    ): AudioTranscript? {
        val current = loadTranscript(documentId, trackId) ?: return null
        val clean = newText.trim()
        val updated = current.copy(
            segments = current.segments.map { seg ->
                if (seg.id == segmentId) seg.copy(text = clean) else seg
            },
        )
        saveTranscript(documentId, updated)
        return updated
    }

    /**
     * Sostituisce tutte le occorrenze di [find] con [replaceWith] nell'intera trascrizione.
     * Ritorna `(AudioTranscript aggiornato, numero sostituzioni)` oppure `null` se non trovato.
     */
    @Synchronized
    fun replaceInTranscript(
        documentId: String,
        trackId: String,
        find: String,
        replaceWith: String,
        ignoreCase: Boolean = true,
    ): Pair<AudioTranscript, Int>? {
        val needle = find
        if (needle.isEmpty()) return null
        val current = loadTranscript(documentId, trackId) ?: return null
        val regex = Regex(Regex.escape(needle), if (ignoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet())
        var count = 0
        val nextSegments = current.segments.map { seg ->
            val matches = regex.findAll(seg.text).count()
            if (matches == 0) {
                seg
            } else {
                count += matches
                val replaced = regex.replace(seg.text) { replaceWith }
                seg.copy(text = replaced.replace(Regex("\\s+"), " ").trim())
            }
        }
        if (count == 0) return current to 0
        val updated = current.copy(segments = nextSegments)
        saveTranscript(documentId, updated)
        return updated to count
    }

    /** Re-scrive il manifest dopo import `.vgdoc` aggiornando `documentId` su tutte le tracce. */
    @Synchronized
    fun rewriteManifestDocumentId(documentId: String) {
        val dir = audioDir(documentId)
        val mf = manifestFile(documentId)
        if (!mf.exists()) return
        val parsed = runCatching {
            json.decodeFromString<DocumentAudioManifest>(mf.readText(Charsets.UTF_8))
        }.getOrNull() ?: return
        val fixed = parsed.tracks.map { it.copy(documentId = documentId) }
        writeManifest(dir, DocumentAudioManifest(tracks = fixed))
    }

    private fun readManifestRaw(documentId: String): DocumentAudioManifest {
        val mf = manifestFile(documentId)
        if (!mf.exists()) return DocumentAudioManifest()
        return runCatching {
            json.decodeFromString<DocumentAudioManifest>(mf.readText(Charsets.UTF_8))
        }.getOrDefault(DocumentAudioManifest())
    }

    private fun writeManifest(dir: File, manifest: DocumentAudioManifest) {
        val tmp = File(dir, "$MANIFEST_NAME.tmp")
        val target = File(dir, MANIFEST_NAME)
        tmp.writeText(json.encodeToString(manifest), Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(tmp.readText(Charsets.UTF_8), Charsets.UTF_8)
            tmp.delete()
        }
    }

    companion object {
        const val MANIFEST_NAME = "tracks.json"
    }
}
