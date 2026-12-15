package com.notebelle.core.data.backup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.notebelle.core.data.AppPreferences
import com.notebelle.core.model.BackupManifest
import com.notebelle.core.model.BackupProgress
import com.notebelle.core.model.l10nText
import dagger.hilt.android.qualifiers.ApplicationContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

sealed interface AutoBackupOutcome {
    data class Success(val fileName: String, val manifest: BackupManifest) : AutoBackupOutcome
    data object SkippedNotConfigured : AutoBackupOutcome
    data class Failed(val message: String) : AutoBackupOutcome
}

/**
 * Esegue il backup automatico locale `.vgbackup` dentro la cartella SAF scelta dall'utente
 * (via `DocumentsContract`, senza dipendenze aggiuntive) e ruota i file mantenendo gli ultimi 3.
 */
@Singleton
class AutoBackupRunner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val backupManager: VgBackupManager,
    private val prefs: AppPreferences,
) {
    suspend fun runBackup(
        forceEvenIfOff: Boolean = false,
        onProgress: (BackupProgress) -> Unit = {},
    ): AutoBackupOutcome = withContext(Dispatchers.IO) {
        val folderUriStr = prefs.autoBackupFolderUri.first()
        val intervalDays = prefs.autoBackupIntervalDays.first()
        val includeAudio = prefs.autoBackupIncludeAudio.first()
        if (folderUriStr.isBlank() || (!forceEvenIfOff && intervalDays <= 0)) {
            return@withContext AutoBackupOutcome.SkippedNotConfigured
        }

        val treeUri = runCatching { Uri.parse(folderUriStr) }.getOrNull()
            ?: return@withContext fail(l10nText(it = "URI cartella non valido.", en = "Invalid folder URI."))

        val resolver = context.contentResolver
        val hasPerm = resolver.persistedUriPermissions.any {
            it.uri == treeUri && it.isReadPermission && it.isWritePermission
        }
        if (!hasPerm) {
            return@withContext fail(
                l10nText(
                    it = "Permesso sulla cartella revocato dal sistema: riseleziona la cartella.",
                    en = "Folder permission was revoked by the system: please select the folder again.",
                ),
            )
        }

        val treeDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return@withContext fail(
                l10nText(
                    it = "Impossibile leggere la cartella selezionata.",
                    en = "Unable to read the selected folder.",
                ),
            )
        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)

        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        val fileName = "${AUTO_BACKUP_PREFIX}${stamp}${AUTO_BACKUP_SUFFIX}"

        var createdUri: Uri? = null
        try {
            createdUri = DocumentsContract.createDocument(
                resolver,
                parentDocUri,
                "application/octet-stream",
                fileName,
            ) ?: return@withContext fail(
                l10nText(
                    it = "Impossibile creare il file nella cartella selezionata.",
                    en = "Unable to create the file in the selected folder.",
                ),
            )

            val appVersion = runCatching {
                context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0.3.0"
            }.getOrDefault("0.3.0")

            val outStream = runCatching { resolver.openOutputStream(createdUri, "w") }.getOrNull()
                ?: runCatching { resolver.openOutputStream(createdUri, "wt") }.getOrNull()
                ?: return@withContext fail(
                    l10nText(
                        it = "Impossibile scrivere nel file di backup.",
                        en = "Unable to write to the backup file.",
                    ),
                )

            val manifest = backupManager.createBackup(
                outputStream = outStream,
                appVersion = appVersion,
                includeAudio = includeAudio,
                password = null,
                onProgress = onProgress,
            )

            // Rotazione: conserva gli ultimi MAX_AUTO_BACKUPS file automatici nella cartella
            rotateOldAutoBackups(treeUri, treeDocId)

            prefs.recordAutoBackupSuccess(manifest.createdAtMs)
            AutoBackupOutcome.Success(fileName, manifest)
        } catch (e: Exception) {
            if (createdUri != null) {
                runCatching { DocumentsContract.deleteDocument(resolver, createdUri) }
            }
            fail(
                e.message ?: l10nText(
                    it = "Errore durante il backup automatico.",
                    en = "Error during automatic backup.",
                ),
            )
        }
    }

    private suspend fun fail(message: String): AutoBackupOutcome.Failed {
        prefs.setLastAutoBackupError(message)
        return AutoBackupOutcome.Failed(message)
    }

    private fun rotateOldAutoBackups(treeUri: Uri, treeDocId: String) {
        val resolver = context.contentResolver
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        data class Entry(val docId: String, val name: String, val modified: Long)
        val found = mutableListOf<Entry>()
        runCatching {
            resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                while (cursor.moveToNext()) {
                    val docId = if (idIdx >= 0) cursor.getString(idIdx) else null
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx) else null
                    val mod = if (modIdx >= 0) cursor.getLong(modIdx) else 0L
                    if (!docId.isNullOrBlank() &&
                        !name.isNullOrBlank() &&
                        name.startsWith(AUTO_BACKUP_PREFIX) &&
                        (name.endsWith(AUTO_BACKUP_SUFFIX) || name.endsWith("${AUTO_BACKUP_SUFFIX}.bin"))
                    ) {
                        found += Entry(docId, name, mod)
                    }
                }
            }
        }
        if (found.size <= MAX_AUTO_BACKUPS) return
        val sortedNewestFirst = found.sortedWith(
            compareByDescending<Entry> { it.modified }.thenByDescending { it.name },
        )
        sortedNewestFirst.drop(MAX_AUTO_BACKUPS).forEach { old ->
            val oldUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, old.docId)
            runCatching { DocumentsContract.deleteDocument(resolver, oldUri) }
        }
    }

    companion object {
        const val AUTO_BACKUP_PREFIX = "VGnotes_auto_"
        const val AUTO_BACKUP_SUFFIX = ".vgbackup"
        const val MAX_AUTO_BACKUPS = 3
    }
}
