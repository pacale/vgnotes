package com.notebelle.core.data

import android.content.Context
import com.notebelle.core.data.db.VersionDao
import com.notebelle.core.data.db.VersionEntity
import com.notebelle.core.model.Scene
import com.notebelle.core.model.VersionInfo
import com.notebelle.engine.document.SceneCodec
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

@Singleton
class VersionRepository @Inject constructor(
    private val versionDao: VersionDao,
    @ApplicationContext private val context: Context,
) {

    fun versions(documentId: String): Flow<List<VersionInfo>> =
        versionDao.versions(documentId).map { list -> list.map { it.toDomain() } }

    suspend fun saveVersion(documentId: String, scene: Scene, label: String?, isManual: Boolean): VersionInfo {
        val id = UUID.randomUUID().toString()
        val (file, sizeBytes) = withContext(Dispatchers.IO) {
            val dir = File(context.filesDir, "store/documents/$documentId/versions").apply { mkdirs() }
            val target = File(dir, "$id.pb")
            val tmp = File(dir, "$id.pb.tmp")
            val bytes = SceneCodec.encode(scene)
            FileOutputStream(tmp).use { fos ->
                fos.write(bytes)
                fos.fd.sync()
            }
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
            target to bytes.size.toLong()
        }
        val entity = VersionEntity(
            id = id,
            documentId = documentId,
            snapshotPath = file.absolutePath,
            label = label,
            isManual = isManual,
            sizeBytes = sizeBytes,
            seq = scene.lastSeq,
            objectCount = scene.objects.size,
            createdAt = System.currentTimeMillis(),
        )
        versionDao.insert(entity)
        if (!isManual) pruneAutoVersions(documentId)
        return entity.toDomain()
    }

    // Snapshot automatico coalesced: solo se ci sono modifiche rispetto all'ultima
    // versione e sono passati almeno 5 minuti dall'ultimo snapshot automatico.
    suspend fun maybeAutoSnapshot(documentId: String, scene: Scene) {
        val last = versionDao.lastVersion(documentId)
        if (last != null && scene.lastSeq <= last.seq) return
        val lastAuto = versionDao.lastAutoVersion(documentId)
        val now = System.currentTimeMillis()
        if (lastAuto != null && now - lastAuto.createdAt < AUTO_COALESCE_MS) return
        saveVersion(documentId, scene, null, isManual = false)
    }

    suspend fun loadSnapshot(versionId: String): Scene? {
        val version = versionDao.version(versionId) ?: return null
        return withContext(Dispatchers.IO) {
            val file = File(version.snapshotPath)
            if (!file.exists()) return@withContext null
            runCatching { SceneCodec.decode(file.readBytes()) }.getOrNull()
        }
    }

    suspend fun deleteVersion(versionId: String) {
        val version = versionDao.version(versionId) ?: return
        withContext(Dispatchers.IO) { File(version.snapshotPath).delete() }
        versionDao.delete(versionId)
    }

    suspend fun deleteForDocument(documentId: String) {
        val versions = versionDao.versions(documentId).first()
        withContext(Dispatchers.IO) {
            versions.forEach { File(it.snapshotPath).delete() }
        }
        versionDao.deleteForDocument(documentId)
    }

    private suspend fun pruneAutoVersions(documentId: String) {
        val stale = versionDao.autoVersionsBeyond(documentId, KEEP_AUTO_VERSIONS)
        if (stale.isEmpty()) return
        withContext(Dispatchers.IO) {
            stale.forEach { File(it.snapshotPath).delete() }
        }
        stale.forEach { versionDao.delete(it.id) }
    }

    companion object {
        private const val AUTO_COALESCE_MS = 5L * 60L * 1000L
        private const val KEEP_AUTO_VERSIONS = 20
    }
}
