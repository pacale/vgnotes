package com.notebelle.engine.document

import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

// Asset originali (immagini) per documento: documents/<id>/assets/<assetId>.
// Il purge del documento rimuove l'intera cartella, asset inclusi.
class AssetStore(private val rootDir: File) {

    fun save(documentId: String, bytes: ByteArray, extension: String): String {
        val assetId = UUID.randomUUID().toString() + "." + sanitizeExtension(extension)
        val dir = assetsDir(documentId).apply { mkdirs() }
        val target = File(dir, assetId)
        val tmp = File(dir, "$assetId.tmp")
        tmp.writeBytes(bytes)
        try {
            Files.move(
                tmp.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        return assetId
    }

    fun file(documentId: String, assetId: String): File {
        require(assetId.isNotEmpty() && !assetId.contains('/') && !assetId.contains('\\') && !assetId.contains("..")) {
            "Invalid asset id: $assetId"
        }
        return File(assetsDir(documentId), assetId)
    }

    fun read(documentId: String, assetId: String): ByteArray? =
        file(documentId, assetId).takeIf { it.exists() }?.readBytes()

    fun delete(documentId: String, assetId: String): Boolean =
        file(documentId, assetId).delete()

    fun deleteAll(documentId: String) {
        assetsDir(documentId).deleteRecursively()
    }

    private fun assetsDir(documentId: String): File = File(rootDir, "documents/$documentId/assets")

    private fun sanitizeExtension(extension: String): String {
        val cleaned = extension.lowercase().filter { it in 'a'..'z' || it in '0'..'9' }
        return cleaned.ifEmpty { "bin" }
    }
}