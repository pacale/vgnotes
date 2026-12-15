package com.notebelle.sync

import android.content.Context
import com.notebelle.core.data.AppPreferences
import com.notebelle.core.data.backup.VgBackupManager
import com.notebelle.core.model.BackupManifest
import com.notebelle.core.model.BackupProgress
import com.notebelle.core.model.RemoteBackupFile
import com.notebelle.core.model.l10nText
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

sealed interface WebDavUploadOutcome {
    data class Success(val fileName: String, val manifest: BackupManifest) : WebDavUploadOutcome
    data object SkippedNotConfigured : WebDavUploadOutcome
    data class Failed(val message: String) : WebDavUploadOutcome
}

@Singleton
class WebDavBackupRunner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val prefs: AppPreferences,
    private val backupManager: VgBackupManager,
) {
    private val client = WebDavClient()

    suspend fun loadSavedConfig(): WebDavConfig {
        val url = prefs.webDavUrl.first().trim()
        val user = prefs.webDavUsername.first().trim()
        val pass = WebDavCredentialStore.decrypt(prefs.webDavEncryptedPassword.first())
        return WebDavConfig(baseUrl = url, username = user, password = pass)
    }

    suspend fun loadSavedBackupPassword(): String? {
        val dec = WebDavCredentialStore.decrypt(prefs.webDavEncryptedBackupPassword.first())
        return dec.ifEmpty { null }
    }

    suspend fun testConnection(config: WebDavConfig): Result<String> =
        client.testConnection(config)

    suspend fun listRemoteBackups(config: WebDavConfig): Result<List<RemoteBackupFile>> =
        client.listBackups(config)

    suspend fun downloadRemoteBackup(
        config: WebDavConfig,
        remote: RemoteBackupFile,
        onProgress: (Float) -> Unit = {},
    ): Result<File> {
        val dir = File(context.cacheDir, "webdav_restore").apply { mkdirs() }
        // Pulisce eventuali download temporanei precedenti
        dir.listFiles()?.forEach { runCatching { it.delete() } }
        val target = File(dir, remote.fileName.replace("/", "_"))
        return client.downloadFile(config, remote, target, onProgress)
    }

    suspend fun uploadBackupNow(
        config: WebDavConfig? = null,
        includeAudio: Boolean? = null,
        backupPassword: String? = null,
        forceEvenIfOff: Boolean = true,
        onProgress: (BackupProgress) -> Unit = {},
    ): WebDavUploadOutcome = withContext(Dispatchers.IO) {
        val resolvedConfig = config ?: loadSavedConfig()
        if (!resolvedConfig.isConfigured) {
            return@withContext WebDavUploadOutcome.SkippedNotConfigured
        }
        val intervalDays = prefs.webDavAutoIntervalDays.first()
        if (!forceEvenIfOff && intervalDays <= 0) {
            return@withContext WebDavUploadOutcome.SkippedNotConfigured
        }
        val resolvedIncludeAudio = includeAudio ?: prefs.webDavIncludeAudio.first()
        val resolvedPassword = backupPassword ?: loadSavedBackupPassword()
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        val fileName = "${CLOUD_BACKUP_PREFIX}${stamp}.vgbackup"
        val tmpDir = File(context.cacheDir, "webdav_tmp").apply { mkdirs() }
        val tmpFile = File(tmpDir, fileName)

        try {
            onProgress(
                BackupProgress(
                    l10nText(it = "Creazione archivio .vgbackup…", en = "Creating .vgbackup archive…"),
                    0.05f,
                ),
            )
            val appVersion = runCatching {
                context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
            }.getOrDefault("")
            val manifest = FileOutputStream(tmpFile).use { out ->
                backupManager.createBackup(
                    outputStream = out,
                    appVersion = appVersion,
                    includeAudio = resolvedIncludeAudio,
                    password = resolvedPassword,
                    onProgress = { prog ->
                        onProgress(BackupProgress(prog.phase, 0.05f + prog.fraction * 0.50f))
                    },
                )
            }

            val uploadPhase = l10nText(it = "Upload su server WebDAV…", en = "Uploading to WebDAV server…")
            onProgress(BackupProgress(uploadPhase, 0.56f))
            val uploadRes = client.uploadFile(
                config = resolvedConfig,
                fileName = fileName,
                localFile = tmpFile,
                onProgress = { f ->
                    onProgress(BackupProgress(uploadPhase, 0.56f + f * 0.36f))
                },
            )
            uploadRes.getOrThrow()

            // Rotazione remota: conserva al massimo gli ultimi 3 backup automatici cloud
            onProgress(
                BackupProgress(
                    l10nText(it = "Pulizia vecchi backup remoti…", en = "Cleaning up old remote backups…"),
                    0.94f,
                ),
            )
            runCatching {
                val remoteFiles = client.listBackups(resolvedConfig).getOrDefault(emptyList())
                    .filter { it.fileName.startsWith(CLOUD_BACKUP_PREFIX) && it.fileName.endsWith(".vgbackup") }
                    .sortedByDescending { it.fileName }
                remoteFiles.drop(MAX_REMOTE_BACKUPS).forEach { stale ->
                    client.deleteFile(resolvedConfig, stale.fullUrl)
                }
            }

            prefs.recordWebDavSyncSuccess(System.currentTimeMillis())
            onProgress(
                BackupProgress(
                    l10nText(it = "Backup cloud completato", en = "Cloud backup completed"),
                    1f,
                ),
            )
            WebDavUploadOutcome.Success(fileName, manifest)
        } catch (t: Throwable) {
            val msg = t.message ?: l10nText(
                it = "Errore durante il backup WebDAV",
                en = "Error during WebDAV backup",
            )
            prefs.setLastWebDavSyncError(msg)
            WebDavUploadOutcome.Failed(msg)
        } finally {
            runCatching { tmpFile.delete() }
        }
    }

    companion object {
        const val CLOUD_BACKUP_PREFIX = "VGnotes_cloud_"
        const val MAX_REMOTE_BACKUPS = 3
    }
}
