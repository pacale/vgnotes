package com.notebelle.export

import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.Scene
import com.notebelle.engine.document.AssetStore
import com.notebelle.engine.document.SceneCodec
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Formato portabile `.nbdoc` (archivio ZIP):
 *  - `manifest.json`: metadati leggibili (versione formato, titolo, tipo tela, conteggio oggetti)
 *  - `scene.pb`: snapshot protobuf completo della scena (tratti, pattern, oggetti, livelli)
 *  - `assets/<assetId>`: tutti gli asset originali referenziati (PDF, immagini)
 */
object NbDocExporter {

    const val MIME_TYPE = "application/octet-stream"
    private const val ENTRY_MANIFEST = "manifest.json"
    private const val ENTRY_SCENE = "scene.pb"
    private const val ASSETS_PREFIX = "assets/"
    private const val AUDIO_PREFIX = "audio/"

    data class ImportedNbDoc(
        val title: String,
        val scene: Scene,
        val importedAssetIds: List<String>,
        val importedAudioFiles: Int = 0,
    )

    fun exportNbDoc(
        scene: Scene,
        title: String,
        assets: AssetStore,
        output: OutputStream,
        audioDir: java.io.File? = null,
    ): ExportResult {
        // Streaming diretto su OutputStream (zero ByteArrayOutputStream in heap → niente OOM su note con PDF/audio grandi)
        var written = 0L
        val countingOut = object : OutputStream() {
            override fun write(b: Int) { output.write(b); written++ }
            override fun write(b: ByteArray, off: Int, len: Int) { output.write(b, off, len); written += len }
            override fun flush() { output.flush() }
        }
        val zos = ZipOutputStream(java.io.BufferedOutputStream(countingOut, 64 * 1024))
        try {
            val safeTitle = title.replace("\\", "\\\\").replace("\"", "\\\"")
            val manifest = """
                {
                  "format": "vgnotes-vgdoc",
                  "version": 1,
                  "documentId": "${scene.documentId}",
                  "title": "$safeTitle",
                  "canvasType": "${scene.canvasType.name}",
                  "objectCount": ${scene.objects.size},
                  "exportedAtMs": ${System.currentTimeMillis()}
                }
            """.trimIndent().toByteArray(Charsets.UTF_8)

            zos.putNextEntry(ZipEntry(ENTRY_MANIFEST))
            zos.write(manifest)
            zos.closeEntry()

            val sceneBytes = SceneCodec.encode(scene)
            zos.putNextEntry(ZipEntry(ENTRY_SCENE))
            zos.write(sceneBytes)
            zos.closeEntry()

            val assetIds = collectReferencedAssets(scene)
            for (assetId in assetIds) {
                val file = runCatching { assets.file(scene.documentId, assetId) }.getOrNull()
                if (file != null && file.isFile) {
                    zos.putNextEntry(ZipEntry("$ASSETS_PREFIX$assetId"))
                    file.inputStream().buffered(64 * 1024).use { it.copyTo(zos, bufferSize = 64 * 1024) }
                    zos.closeEntry()
                }
            }

            // Fase 5B: include automaticamente le tracce audio (.m4a) e tracks.json in streaming.
            if (audioDir != null && audioDir.isDirectory) {
                audioDir.listFiles()?.forEach { f ->
                    if (f.isFile && (f.name == "tracks.json" || f.name.endsWith(".m4a", ignoreCase = true) || f.name.endsWith(".aac", ignoreCase = true))) {
                        zos.putNextEntry(ZipEntry("$AUDIO_PREFIX${f.name}"))
                        f.inputStream().buffered(64 * 1024).use { it.copyTo(zos, bufferSize = 64 * 1024) }
                        zos.closeEntry()
                    }
                }
            }
            zos.finish()
            zos.flush()
        } finally {
            runCatching { output.flush() }
        }
        return ExportResult(
            bytesWritten = written,
            pageCount = 1,
            mimeType = MIME_TYPE,
        )
    }

    fun importNbDoc(
        input: InputStream,
        targetDocumentId: String,
        assets: AssetStore,
        targetAudioDir: java.io.File? = null,
    ): ImportedNbDoc {
        var sceneBytes: ByteArray? = null
        var title = com.notebelle.core.model.l10nText("Nota importata", "Imported note")
        val assetBytesMap = LinkedHashMap<String, ByteArray>()
        val audioBytesMap = LinkedHashMap<String, ByteArray>()

        ZipInputStream(input).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val name = entry.name
                when {
                    name == ENTRY_SCENE -> sceneBytes = zis.readBytes()
                    name == ENTRY_MANIFEST -> {
                        val json = zis.readBytes().toString(Charsets.UTF_8)
                        Regex("\"title\"\\s*:\\s*\"([^\"]+)\"").find(json)?.groupValues?.getOrNull(1)?.let {
                            title = it.replace("\\\"", "\"").replace("\\\\", "\\")
                        }
                    }
                    name.startsWith(ASSETS_PREFIX) && !entry.isDirectory -> {
                        val assetId = name.removePrefix(ASSETS_PREFIX)
                        if (assetId.isNotEmpty() && !assetId.contains('/') && !assetId.contains("..")) {
                            assetBytesMap[assetId] = zis.readBytes()
                        }
                    }
                    name.startsWith(AUDIO_PREFIX) && !entry.isDirectory -> {
                        val fileName = name.removePrefix(AUDIO_PREFIX)
                        if (fileName.isNotEmpty() && !fileName.contains('/') && !fileName.contains("..")) {
                            audioBytesMap[fileName] = zis.readBytes()
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val rawScene = requireNotNull(sceneBytes) { "Archivio .nbdoc privo di scene.pb" }
        val decoded = SceneCodec.decode(rawScene)

        // Salva gli asset nel documento destinazione rimappando gli ID in sicurezza.
        val remapped = HashMap<String, String>()
        val importedIds = ArrayList<String>()
        for ((oldId, bytes) in assetBytesMap) {
            val ext = oldId.substringAfterLast('.', "bin")
            val newId = assets.save(targetDocumentId, bytes, ext)
            remapped[oldId] = newId
            importedIds.add(newId)
        }

        var importedAudioCount = 0
        if (targetAudioDir != null && audioBytesMap.isNotEmpty()) {
            targetAudioDir.mkdirs()
            for ((fileName, bytes) in audioBytesMap) {
                java.io.File(targetAudioDir, fileName).writeBytes(bytes)
                if (fileName.endsWith(".m4a", ignoreCase = true) || fileName.endsWith(".aac", ignoreCase = true)) {
                    importedAudioCount++
                }
            }
        }

        val updatedObjects = decoded.objects.map { obj ->
            when (val p = obj.payload) {
                is ObjectPayload.ImagePayload -> remapped[p.assetId]?.let {
                    obj.copy(payload = p.copy(assetId = it))
                } ?: obj
                is ObjectPayload.PdfPagePayload -> remapped[p.assetId]?.let {
                    obj.copy(payload = p.copy(assetId = it))
                } ?: obj
                else -> obj
            }
        }

        return ImportedNbDoc(
            title = title,
            scene = decoded.copy(documentId = targetDocumentId, objects = updatedObjects),
            importedAssetIds = importedIds,
            importedAudioFiles = importedAudioCount,
        )
    }

    private fun collectReferencedAssets(scene: Scene): Set<String> {
        val out = LinkedHashSet<String>()
        for (obj in scene.objects) {
            when (val p = obj.payload) {
                is ObjectPayload.ImagePayload -> out.add(p.assetId)
                is ObjectPayload.PdfPagePayload -> out.add(p.assetId)
                else -> Unit
            }
        }
        return out
    }
}
