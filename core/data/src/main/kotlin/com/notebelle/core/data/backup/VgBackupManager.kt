package com.notebelle.core.data.backup

import android.content.Context
import androidx.room.withTransaction
import com.notebelle.core.data.AppPreferences
import com.notebelle.core.data.OrganizationRepository
import com.notebelle.core.data.db.BookmarkDao
import com.notebelle.core.data.db.BookmarkEntity
import com.notebelle.core.data.db.BookmarkPinEntity
import com.notebelle.core.data.db.DocumentEntity
import com.notebelle.core.data.db.FavoriteDao
import com.notebelle.core.data.db.FavoriteEntity
import com.notebelle.core.data.db.LinkDao
import com.notebelle.core.data.db.LinkEntity
import com.notebelle.core.data.db.NoteBelleDatabase
import com.notebelle.core.data.db.NotebookEntity
import com.notebelle.core.data.db.OrganizationDao
import com.notebelle.core.data.db.SectionEntity
import com.notebelle.core.data.db.TagAssignmentEntity
import com.notebelle.core.data.db.TagDao
import com.notebelle.core.data.db.TagEntity
import com.notebelle.core.data.db.VersionDao
import com.notebelle.core.data.db.VersionEntity
import com.notebelle.core.model.BackupBookmarkDto
import com.notebelle.core.model.BackupBookmarkPinDto
import com.notebelle.core.model.BackupDatabaseDump
import com.notebelle.core.model.BackupDocumentDto
import com.notebelle.core.model.BackupFavoriteDto
import com.notebelle.core.model.BackupInspectResult
import com.notebelle.core.model.BackupLinkDto
import com.notebelle.core.model.BackupManifest
import com.notebelle.core.model.BackupNotebookDto
import com.notebelle.core.model.BackupPreferencesDump
import com.notebelle.core.model.BackupProgress
import com.notebelle.core.model.BackupRestoreMode
import com.notebelle.core.model.BackupRestoreSummary
import com.notebelle.core.model.BackupSectionDto
import com.notebelle.core.model.BackupTagAssignmentDto
import com.notebelle.core.model.BackupTagDto
import com.notebelle.core.model.BackupVersionDto
import com.notebelle.core.model.DocumentAudioManifest
import com.notebelle.core.model.l10nText
import com.notebelle.engine.document.DocumentStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Motore completo di backup e ripristino `.vgbackup`.
 *
 * Contenuto dell'archivio:
 * - `manifest.json` (sempre prima entry per anteprima istantanea anche cifrata)
 * - `database.json` (tutte le 10 tabelle Room con path normalizzati e portabili)
 * - `preferences.json` (preferenze utente portabili)
 * - `files/store/documents/...` (scene, journal, asset, versioni, e opzionalmente `audio/`)
 * - `files/covers/...` (anteprime e foto copertina)
 * - `files/vg_libraries/...` (librerie SVG/Excalidraw importate)
 *
 * Esclude SEMPRE `files/asr_models/` (modelli vocali riscaricabili) e `cache/`.
 */
@Singleton
class VgBackupManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: NoteBelleDatabase,
    private val orgDao: OrganizationDao,
    private val tagDao: TagDao,
    private val favoriteDao: FavoriteDao,
    private val versionDao: VersionDao,
    private val linkDao: LinkDao,
    private val bookmarkDao: BookmarkDao,
    private val orgRepo: OrganizationRepository,
    private val prefs: AppPreferences,
    private val documentStore: DocumentStore,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    private data class StagedFileEntry(
        val zipPath: String,
        val sourceFile: File,
        val isAudio: Boolean,
        val isLibrary: Boolean,
        val isCover: Boolean,
    )

    suspend fun createBackup(
        outputStream: OutputStream,
        appVersion: String,
        includeAudio: Boolean,
        password: String? = null,
        onProgress: (BackupProgress) -> Unit = {},
    ): BackupManifest = withContext(Dispatchers.IO) {
        onProgress(BackupProgress(l10nText(it = "Preparazione dati…", en = "Preparing data…"), 0.04f))
        documentStore.flushAll()

        val notebooks = orgDao.allNotebooksRaw()
        val sections = orgDao.allSectionsRaw()
        val documents = orgDao.allDocumentsRaw()
        val tags = tagDao.allTagsRaw()
        val tagAssignments = tagDao.allTagAssignmentsRaw()
        val favorites = favoriteDao.allFavoritesRaw()
        val versions = versionDao.allVersionsRaw()
        val links = linkDao.allLinksRaw()
        val bookmarks = bookmarkDao.allBookmarksRaw()
        val bookmarkPins = bookmarkDao.allBookmarkPinsRaw()

        val filesRoot = context.filesDir
        val filesRootPrefix = filesRoot.canonicalPath.trimEnd(File.separatorChar) + File.separator

        val dbDump = BackupDatabaseDump(
            notebooks = notebooks.map { it.toDto() },
            sections = sections.map { it.toDto() },
            documents = documents.map { it.toDto() },
            tags = tags.map { it.toDto() },
            tagAssignments = tagAssignments.map { it.toDto() },
            favorites = favorites.map { it.toDto() },
            versions = versions.map { it.toDto(filesRootPrefix) },
            links = links.map { it.toDto() },
            bookmarks = bookmarks.map { it.toDto() },
            bookmarkPins = bookmarkPins.map { it.toDto() },
        )
        val prefsDump = BackupPreferencesDump(entries = prefs.exportPortableEntries())

        onProgress(BackupProgress(l10nText(it = "Scansione file locali…", en = "Scanning local files…"), 0.12f))
        val fileEntries = collectLocalFiles(filesRoot, includeAudio)
        val audioFiles = fileEntries.filter { it.isAudio && isAudioMediaFile(it.sourceFile.name) }
        val audioBytes = fileEntries.filter { it.isAudio }.sumOf { it.sourceFile.length() }
        val libraryFilesCount = fileEntries.count { it.isLibrary }
        val coverFilesCount = fileEntries.count { it.isCover }

        val dbBytes = json.encodeToString(dbDump).toByteArray(Charsets.UTF_8)
        val prefsBytes = json.encodeToString(prefsDump).toByteArray(Charsets.UTF_8)
        val totalUncompressedBytes = dbBytes.size.toLong() + prefsBytes.size.toLong() +
            fileEntries.sumOf { it.sourceFile.length() }

        val activeNotebooks = notebooks.count { it.deletedAt == null }
        val activeSections = sections.count { it.deletedAt == null }
        val activeDocuments = documents.count { it.deletedAt == null }

        val manifest = BackupManifest(
            schemaVersion = BackupManifest.CURRENT_SCHEMA_VERSION,
            appVersion = appVersion,
            createdAtMs = System.currentTimeMillis(),
            includeAudio = includeAudio,
            notebookCount = activeNotebooks,
            sectionCount = activeSections,
            documentCount = activeDocuments,
            audioTrackCount = audioFiles.size,
            audioBytes = audioBytes,
            libraryFileCount = libraryFilesCount,
            coverFileCount = coverFilesCount,
            totalFiles = fileEntries.size,
            totalUncompressedBytes = totalUncompressedBytes,
        )
        val manifestBytes = json.encodeToString(manifest).toByteArray(Charsets.UTF_8)

        val cleanPassword = password?.takeIf { it.isNotEmpty() }
        val targetOut: OutputStream = if (cleanPassword != null) {
            onProgress(BackupProgress(l10nText(it = "Derivazione chiave AES-256…", en = "Deriving AES-256 key…"), 0.16f))
            VgBackupCrypto.openEncryptOutputStream(BufferedOutputStream(outputStream, 64 * 1024), cleanPassword)
        } else {
            BufferedOutputStream(outputStream, 64 * 1024)
        }

        val totalSteps = (fileEntries.size + 3).coerceAtLeast(1)
        var doneSteps = 0

        targetOut.use { wrappedOut ->
            ZipOutputStream(wrappedOut).use { zos ->
                zos.setLevel(Deflater.DEFAULT_COMPRESSION)

                // 1. manifest.json SEMPRE come prima entry per anteprima immediata
                writeBytesEntry(zos, ENTRY_MANIFEST, manifestBytes)
                doneSteps++
                onProgress(BackupProgress(l10nText(it = "Scrittura indice…", en = "Writing index…"), 0.18f))

                // 2. database.json
                writeBytesEntry(zos, ENTRY_DATABASE, dbBytes)
                doneSteps++

                // 3. preferences.json
                writeBytesEntry(zos, ENTRY_PREFERENCES, prefsBytes)
                doneSteps++
                onProgress(
                    BackupProgress(
                        l10nText(it = "Salvataggio database e preferenze…", en = "Saving database and preferences…"),
                        0.22f,
                    ),
                )

                // 4. Tutti i file (streaming a chunk da 64 KB)
                val ioBuf = ByteArray(64 * 1024)
                fileEntries.forEachIndexed { idx, entry ->
                    if (!entry.sourceFile.isFile) return@forEachIndexed
                    val zipEntry = ZipEntry(entry.zipPath)
                    zipEntry.time = entry.sourceFile.lastModified()
                    zos.putNextEntry(zipEntry)
                    FileInputStream(entry.sourceFile).use { fis ->
                        while (true) {
                            val read = fis.read(ioBuf)
                            if (read <= 0) break
                            zos.write(ioBuf, 0, read)
                        }
                    }
                    zos.closeEntry()
                    doneSteps++
                    if (idx % 6 == 0 || idx == fileEntries.lastIndex) {
                        val frac = 0.22f + 0.76f * (doneSteps.toFloat() / totalSteps.toFloat())
                        onProgress(
                            BackupProgress(
                                phase = l10nText(
                                    it = "Archiviazione file (${idx + 1}/${fileEntries.size})…",
                                    en = "Archiving files (${idx + 1}/${fileEntries.size})…",
                                ),
                                fraction = frac.coerceIn(0.22f, 0.98f),
                            ),
                        )
                    }
                }
            }
        }

        onProgress(BackupProgress(l10nText(it = "Backup completato", en = "Backup completed"), 1f))
        manifest
    }

    /**
     * Ispeziona un file `.vgbackup` leggendo solo `manifest.json` (prima entry dello ZIP).
     * Se il file è cifrato e `password` è null/vuota, restituisce [BackupInspectResult.PasswordRequired].
     * Se `password` è errata, fallisce immediatamente al primo blocco GCM restituendo [BackupInspectResult.WrongPassword].
     */
    suspend fun inspectBackup(
        openInputStream: () -> InputStream?,
        password: String? = null,
    ): BackupInspectResult = withContext(Dispatchers.IO) {
        val raw = openInputStream() ?: return@withContext BackupInspectResult.InvalidFile(
            l10nText(it = "Impossibile aprire il file selezionato.", en = "Unable to open the selected file."),
        )
        raw.use { stream ->
            val buffered = BufferedInputStream(stream, 64 * 1024)
            val encrypted = VgBackupCrypto.isEncrypted(buffered)
            if (encrypted && password.isNullOrEmpty()) {
                return@withContext BackupInspectResult.PasswordRequired
            }
            if (!encrypted && !VgBackupCrypto.isZipStream(buffered)) {
                return@withContext BackupInspectResult.InvalidFile(
                    l10nText(
                        it = "Il file selezionato non è un backup VGnotes (.vgbackup) valido.",
                        en = "The selected file is not a valid VGnotes backup (.vgbackup).",
                    ),
                )
            }
            val zipSource: InputStream = if (encrypted) {
                try {
                    VgBackupCrypto.openDecryptInputStream(buffered, password!!)
                } catch (_: WrongBackupPasswordException) {
                    return@withContext BackupInspectResult.WrongPassword
                } catch (e: CorruptedBackupException) {
                    return@withContext BackupInspectResult.InvalidFile(
                        e.message ?: l10nText(it = "Archivio cifrato danneggiato.", en = "Corrupted encrypted archive."),
                    )
                }
            } else {
                buffered
            }
            try {
                ZipInputStream(zipSource).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        if (entry.name == ENTRY_MANIFEST) {
                            val bytes = readEntryBounded(zis, MAX_JSON_ENTRY_BYTES)
                            val manifest = json.decodeFromString<BackupManifest>(bytes.toString(Charsets.UTF_8))
                            if (manifest.schemaVersion > BackupManifest.CURRENT_SCHEMA_VERSION) {
                                return@withContext BackupInspectResult.InvalidFile(
                                    l10nText(
                                        it = "Backup creato con una versione più recente di VGnotes (schema v${manifest.schemaVersion}).",
                                        en = "Backup created with a newer version of VGnotes (schema v${manifest.schemaVersion}).",
                                    ),
                                )
                            }
                            return@withContext BackupInspectResult.Ready(manifest, encrypted)
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                    BackupInspectResult.InvalidFile(
                        l10nText(
                            it = "manifest.json mancante nell'archivio .vgbackup.",
                            en = "manifest.json missing from the .vgbackup archive.",
                        ),
                    )
                }
            } catch (_: WrongBackupPasswordException) {
                BackupInspectResult.WrongPassword
            } catch (e: Exception) {
                BackupInspectResult.InvalidFile(
                    e.message ?: l10nText(
                        it = "Archivio .vgbackup danneggiato o illeggibile.",
                        en = "Corrupted or unreadable .vgbackup archive.",
                    ),
                )
            }
        }
    }

    /**
     * Ripristina un archivio `.vgbackup` in modo sicuro:
     * 1. Estrae e verifica integralmente lo ZIP (e la sentinella EOF AES-GCM se cifrato) in una directory di staging.
     * 2. Solo a verifica completa superata applica `MERGE` o `REPLACE` su Room, filesystem e preferenze.
     * 3. Ricostruisce l'indice di ricerca FTS5 e non tocca mai `files/asr_models/`.
     */
    suspend fun restoreBackup(
        openInputStream: () -> InputStream?,
        password: String? = null,
        mode: BackupRestoreMode,
        onProgress: (BackupProgress) -> Unit = {},
    ): BackupRestoreSummary = withContext(Dispatchers.IO) {
        onProgress(BackupProgress(l10nText(it = "Verifica e apertura archivio…", en = "Verifying and opening archive…"), 0.05f))
        val stagingDir = File(context.cacheDir, "vgbackup_stage_${UUID.randomUUID()}").apply { mkdirs() }
        val stagingCanonical = stagingDir.canonicalPath.trimEnd(File.separatorChar) + File.separator
        val stagedFilesRoot = File(stagingDir, "files")

        var manifest: BackupManifest? = null
        var dbDump: BackupDatabaseDump? = null
        var prefsDump: BackupPreferencesDump? = null
        var extractedFileCount = 0

        try {
            val raw = openInputStream()
                ?: throw CorruptedBackupException(
                    l10nText(it = "Impossibile aprire il file di backup.", en = "Unable to open the backup file."),
                )
            raw.use { stream ->
                val buffered = BufferedInputStream(stream, 64 * 1024)
                val encrypted = VgBackupCrypto.isEncrypted(buffered)
                var decryptStream: VgBackupCrypto.VgBackupDecryptInputStream? = null
                val zipSource: InputStream = if (encrypted) {
                    if (password.isNullOrEmpty()) {
                        throw WrongBackupPasswordException(l10nText(it = "Password richiesta.", en = "Password required."))
                    }
                    onProgress(
                        BackupProgress(
                            l10nText(it = "Decifratura archivio AES-256…", en = "Decrypting AES-256 archive…"),
                            0.10f,
                        ),
                    )
                    VgBackupCrypto.openDecryptInputStream(buffered, password).also { decryptStream = it }
                } else {
                    if (!VgBackupCrypto.isZipStream(buffered)) {
                        throw CorruptedBackupException(
                            l10nText(
                                it = "Il file non è un archivio .vgbackup valido.",
                                en = "The file is not a valid .vgbackup archive.",
                            ),
                        )
                    }
                    buffered
                }

                val ioBuf = ByteArray(64 * 1024)
                var totalExtractedBytes = 0L
                val zis = ZipInputStream(zipSource)
                var entry = zis.nextEntry
                while (entry != null) {
                    val name = entry.name.replace('\\', '/').trimStart('/')
                    if (!entry.isDirectory && isSafeZipPath(name)) {
                        when {
                            name == ENTRY_MANIFEST -> {
                                val bytes = readEntryBounded(zis, MAX_JSON_ENTRY_BYTES)
                                manifest = json.decodeFromString<BackupManifest>(bytes.toString(Charsets.UTF_8))
                            }
                            name == ENTRY_DATABASE -> {
                                val bytes = readEntryBounded(zis, MAX_DATABASE_JSON_BYTES)
                                dbDump = json.decodeFromString<BackupDatabaseDump>(bytes.toString(Charsets.UTF_8))
                            }
                            name == ENTRY_PREFERENCES -> {
                                val bytes = readEntryBounded(zis, MAX_JSON_ENTRY_BYTES)
                                prefsDump = json.decodeFromString<BackupPreferencesDump>(bytes.toString(Charsets.UTF_8))
                            }
                            isAllowedRestoreFilePath(name) -> {
                                if (extractedFileCount >= MAX_RESTORE_FILE_COUNT) {
                                    throw CorruptedBackupException(
                                        l10nText(
                                            it = "Il backup supera il numero massimo di file consentiti ($MAX_RESTORE_FILE_COUNT).",
                                            en = "The backup exceeds the maximum allowed number of files ($MAX_RESTORE_FILE_COUNT).",
                                        ),
                                    )
                                }
                                val outFile = File(stagingDir, name)
                                if (!outFile.canonicalPath.startsWith(stagingCanonical)) {
                                    throw CorruptedBackupException(
                                        l10nText(
                                            it = "Percorso non consentito nel backup: $name",
                                            en = "Disallowed path in backup: $name",
                                        ),
                                    )
                                }
                                outFile.parentFile?.mkdirs()
                                FileOutputStream(outFile).use { fos ->
                                    while (true) {
                                        val read = zis.read(ioBuf)
                                        if (read <= 0) break
                                        totalExtractedBytes += read
                                        if (totalExtractedBytes > MAX_TOTAL_RESTORE_BYTES) {
                                            throw CorruptedBackupException(
                                                l10nText(
                                                    it = "Archivio backup troppo grande: supera il limite di sicurezza (2 GB).",
                                                    en = "Backup archive is too large: exceeds the safety limit (2 GB).",
                                                ),
                                            )
                                        }
                                        fos.write(ioBuf, 0, read)
                                    }
                                }
                                extractedFileCount++
                                val totalExpected = (manifest?.totalFiles ?: 1).coerceAtLeast(1)
                                if (extractedFileCount % 6 == 0) {
                                    val frac = 0.12f + 0.48f * (extractedFileCount.toFloat() / totalExpected.toFloat())
                                    onProgress(
                                        BackupProgress(
                                            phase = l10nText(
                                                it = "Estrazione file ($extractedFileCount/$totalExpected)…",
                                                en = "Extracting files ($extractedFileCount/$totalExpected)…",
                                            ),
                                            fraction = frac.coerceIn(0.12f, 0.60f),
                                        ),
                                    )
                                }
                            }
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
                // Verifica integrità finale completa prima di modificare qualsiasi dato utente!
                decryptStream?.verifyTrailingEof()
            }

            val parsedManifest = manifest ?: throw CorruptedBackupException(
                l10nText(it = "manifest.json mancante nel backup.", en = "manifest.json missing in backup."),
            )
            if (parsedManifest.schemaVersion > BackupManifest.CURRENT_SCHEMA_VERSION) {
                throw CorruptedBackupException(
                    l10nText(
                        it = "Schema backup v${parsedManifest.schemaVersion} non supportato.",
                        en = "Backup schema v${parsedManifest.schemaVersion} is not supported.",
                    ),
                )
            }
            val parsedDb = dbDump ?: throw CorruptedBackupException(
                l10nText(it = "database.json mancante nel backup.", en = "database.json missing in backup."),
            )

            onProgress(BackupProgress(l10nText(it = "Chiusura sessioni attive…", en = "Closing active sessions…"), 0.64f))
            documentStore.closeAllSessions()

            val filesRoot = context.filesDir
            val updatedDocIdsForMerge = mutableSetOf<String>()

            onProgress(BackupProgress(l10nText(it = "Ripristino database…", en = "Restoring database…"), 0.70f))
            val dbStats = if (mode == BackupRestoreMode.REPLACE) {
                applyDatabaseReplace(parsedDb, filesRoot)
            } else {
                applyDatabaseMerge(parsedDb, filesRoot, updatedDocIdsForMerge)
            }

            onProgress(BackupProgress(l10nText(it = "Ripristino file e copertine…", en = "Restoring files and covers…"), 0.80f))
            val fileStats = if (mode == BackupRestoreMode.REPLACE) {
                applyFilesReplace(stagedFilesRoot, filesRoot)
            } else {
                applyFilesMerge(stagedFilesRoot, filesRoot, updatedDocIdsForMerge)
            }

            var prefsRestored = false
            if (prefsDump != null && prefsDump!!.entries.isNotEmpty()) {
                onProgress(BackupProgress(l10nText(it = "Ripristino preferenze…", en = "Restoring preferences…"), 0.90f))
                prefs.importPortableEntries(
                    entries = prefsDump!!.entries,
                    replaceExisting = mode == BackupRestoreMode.REPLACE,
                )
                prefsRestored = true
            }

            onProgress(BackupProgress(l10nText(it = "Aggiornamento indice di ricerca…", en = "Updating search index…"), 0.95f))
            orgRepo.reindexAll()

            onProgress(BackupProgress(l10nText(it = "Ripristino completato", en = "Restore completed"), 1f))
            BackupRestoreSummary(
                mode = mode,
                notebooksRestored = dbStats.notebooks,
                sectionsRestored = dbStats.sections,
                documentsRestored = dbStats.documents,
                filesRestored = fileStats.first,
                audioFilesRestored = fileStats.second,
                preferencesRestored = prefsRestored,
            )
        } finally {
            runCatching { stagingDir.deleteRecursively() }
        }
    }

    private data class DbRestoreStats(
        val notebooks: Int,
        val sections: Int,
        val documents: Int,
    )

    private suspend fun applyDatabaseReplace(
        dump: BackupDatabaseDump,
        filesRoot: File,
    ): DbRestoreStats = db.withTransaction {
        val versionEntities = dump.versions.map { it.toEntity(filesRoot) }
        bookmarkDao.clearAllBookmarkPins()
        bookmarkDao.clearAllBookmarks()
        linkDao.clearAll()
        versionDao.clearAll()
        favoriteDao.clearAll()
        tagDao.clearAllTagAssignments()
        tagDao.clearAllTags()
        orgDao.clearAllDocuments()
        orgDao.clearAllSections()
        orgDao.clearAllNotebooks()

        if (dump.notebooks.isNotEmpty()) orgDao.upsertNotebooks(dump.notebooks.map { it.toEntity() })
        if (dump.sections.isNotEmpty()) orgDao.upsertSections(dump.sections.map { it.toEntity() })
        if (dump.documents.isNotEmpty()) orgDao.upsertDocuments(dump.documents.map { it.toEntity() })
        if (dump.tags.isNotEmpty()) tagDao.upsertTags(dump.tags.map { it.toEntity() })
        if (dump.tagAssignments.isNotEmpty()) tagDao.insertAssignments(dump.tagAssignments.map { it.toEntity() })
        if (dump.favorites.isNotEmpty()) favoriteDao.insertAll(dump.favorites.map { it.toEntity() })
        if (versionEntities.isNotEmpty()) versionDao.upsertAll(versionEntities)
        if (dump.links.isNotEmpty()) linkDao.upsertAll(dump.links.map { it.toEntity() })
        if (dump.bookmarks.isNotEmpty()) bookmarkDao.upsertBookmarks(dump.bookmarks.map { it.toEntity() })
        if (dump.bookmarkPins.isNotEmpty()) bookmarkDao.upsertPins(dump.bookmarkPins.map { it.toEntity() })

        DbRestoreStats(
            notebooks = dump.notebooks.count { it.deletedAt == null },
            sections = dump.sections.count { it.deletedAt == null },
            documents = dump.documents.count { it.deletedAt == null },
        )
    }

    private suspend fun applyDatabaseMerge(
        dump: BackupDatabaseDump,
        filesRoot: File,
        updatedDocIdsOut: MutableSet<String>,
    ): DbRestoreStats = db.withTransaction {
        val versionEntities = dump.versions.map { it.toEntity(filesRoot) }
        val localNotebooks = orgDao.allNotebooksRaw().associateBy { it.id }
        val localSections = orgDao.allSectionsRaw().associateBy { it.id }
        val localDocs = orgDao.allDocumentsRaw().associateBy { it.id }

        val notebooksToUpsert = dump.notebooks.mapNotNull { dto ->
            val local = localNotebooks[dto.id]
            if (local == null || dto.updatedAt > local.updatedAt) dto.toEntity() else null
        }
        val sectionsToUpsert = dump.sections.mapNotNull { dto ->
            val local = localSections[dto.id]
            if (local == null || dto.updatedAt > local.updatedAt) dto.toEntity() else null
        }
        val docsToUpsert = dump.documents.mapNotNull { dto ->
            val local = localDocs[dto.id]
            if (local == null || dto.updatedAt > local.updatedAt) {
                updatedDocIdsOut += dto.id
                dto.toEntity()
            } else {
                null
            }
        }

        if (notebooksToUpsert.isNotEmpty()) orgDao.upsertNotebooks(notebooksToUpsert)
        if (sectionsToUpsert.isNotEmpty()) orgDao.upsertSections(sectionsToUpsert)
        if (docsToUpsert.isNotEmpty()) orgDao.upsertDocuments(docsToUpsert)
        if (dump.tags.isNotEmpty()) tagDao.upsertTags(dump.tags.map { it.toEntity() })
        if (dump.tagAssignments.isNotEmpty()) tagDao.insertAssignments(dump.tagAssignments.map { it.toEntity() })
        if (dump.favorites.isNotEmpty()) favoriteDao.insertAll(dump.favorites.map { it.toEntity() })
        if (versionEntities.isNotEmpty()) versionDao.upsertAll(versionEntities)
        if (dump.links.isNotEmpty()) linkDao.upsertAll(dump.links.map { it.toEntity() })
        if (dump.bookmarks.isNotEmpty()) bookmarkDao.upsertBookmarks(dump.bookmarks.map { it.toEntity() })
        if (dump.bookmarkPins.isNotEmpty()) bookmarkDao.upsertPins(dump.bookmarkPins.map { it.toEntity() })

        DbRestoreStats(
            notebooks = notebooksToUpsert.count { it.deletedAt == null },
            sections = sectionsToUpsert.count { it.deletedAt == null },
            documents = docsToUpsert.count { it.deletedAt == null },
        )
    }

    private fun applyFilesReplace(stagedFilesRoot: File, filesRoot: File): Pair<Int, Int> {
        // Sostituisce SOLO store/documents, covers e vg_libraries — MAI asr_models!
        // Sposta prima le cartelle esistenti in backup temporaneo per garantire rollback atomico
        // in caso di errore o spazio esaurito a metà ripristino.
        val dirsToReplace = listOf("store/documents", "covers", "vg_libraries")
        val rollbackSuffix = ".vg_restore_bak_${System.currentTimeMillis()}"
        val movedOriginals = mutableListOf<Pair<File, File>>() // (original, backup)
        try {
            dirsToReplace.forEach { rel ->
                val orig = File(filesRoot, rel)
                if (orig.exists()) {
                    val bak = File(orig.parentFile, orig.name + rollbackSuffix)
                    if (bak.exists()) bak.deleteRecursively()
                    if (!orig.renameTo(bak)) {
                        orig.copyRecursively(bak, overwrite = true)
                        orig.deleteRecursively()
                    }
                    movedOriginals += orig to bak
                }
            }
            var totalRestored = 0
            var audioRestored = 0
            dirsToReplace.forEach { rel ->
                val srcDir = File(stagedFilesRoot, rel)
                if (!srcDir.isDirectory) return@forEach
                val dstDir = File(filesRoot, rel)
                srcDir.walkTopDown().filter { it.isFile }.forEach { srcFile ->
                    val relChild = srcFile.relativeTo(srcDir).path
                    val dstFile = File(dstDir, relChild)
                    moveOrCopyFile(srcFile, dstFile, overwrite = true)
                    totalRestored++
                    if (rel == "store/documents" && isAudioRelativePath(relChild) && isAudioMediaFile(srcFile.name)) {
                        audioRestored++
                    }
                }
            }
            movedOriginals.forEach { (_, bak) -> runCatching { bak.deleteRecursively() } }
            return totalRestored to audioRestored
        } catch (err: Throwable) {
            // Rollback: elimina gli stati parziali e ripristina le cartelle originali intatte
            dirsToReplace.forEach { rel -> runCatching { File(filesRoot, rel).deleteRecursively() } }
            movedOriginals.forEach { (orig, bak) ->
                runCatching {
                    orig.parentFile?.mkdirs()
                    if (!bak.renameTo(orig)) {
                        bak.copyRecursively(orig, overwrite = true)
                        bak.deleteRecursively()
                    }
                }
            }
            throw err
        }
    }

    private fun applyFilesMerge(
        stagedFilesRoot: File,
        filesRoot: File,
        updatedDocIds: Set<String>,
    ): Pair<Int, Int> {
        var totalRestored = 0
        var audioRestored = 0

        // 1. store/documents/<docId>/...
        val stagedDocsDir = File(stagedFilesRoot, "store/documents")
        val targetDocsDir = File(filesRoot, "store/documents")
        if (stagedDocsDir.isDirectory) {
            stagedDocsDir.listFiles()?.filter { it.isDirectory }?.forEach { stagedDoc ->
                val docId = stagedDoc.name
                val targetDoc = File(targetDocsDir, docId)
                val overwriteNonAudio = !targetDoc.exists() || docId in updatedDocIds

                stagedDoc.walkTopDown().filter { it.isFile }.forEach { srcFile ->
                    val relChild = srcFile.relativeTo(stagedDoc).path.replace('\\', '/')
                    val dstFile = File(targetDoc, relChild)
                    if (relChild == "audio/tracks.json" || relChild == "audio/manifest.json") {
                        mergeAudioManifest(srcFile, dstFile)
                        totalRestored++
                    } else if (relChild.startsWith("audio/")) {
                        if (!dstFile.exists()) {
                            moveOrCopyFile(srcFile, dstFile, overwrite = false)
                            totalRestored++
                            if (isAudioMediaFile(srcFile.name)) audioRestored++
                        }
                    } else if (overwriteNonAudio || !dstFile.exists()) {
                        moveOrCopyFile(srcFile, dstFile, overwrite = overwriteNonAudio)
                        totalRestored++
                    }
                }
            }
        }

        // 2. covers/ e vg_libraries/
        listOf("covers", "vg_libraries").forEach { rel ->
            val srcDir = File(stagedFilesRoot, rel)
            if (!srcDir.isDirectory) return@forEach
            val dstDir = File(filesRoot, rel)
            srcDir.walkTopDown().filter { it.isFile }.forEach { srcFile ->
                val relChild = srcFile.relativeTo(srcDir).path
                val dstFile = File(dstDir, relChild)
                val overwrite = rel == "covers" && updatedDocIds.any { srcFile.name.startsWith(it) }
                if (overwrite || !dstFile.exists()) {
                    moveOrCopyFile(srcFile, dstFile, overwrite = overwrite)
                    totalRestored++
                }
            }
        }

        return totalRestored to audioRestored
    }

    private fun mergeAudioManifest(stagedManifest: File, localManifest: File) {
        if (!localManifest.exists()) {
            moveOrCopyFile(stagedManifest, localManifest, overwrite = true)
            return
        }
        val localParsed = runCatching {
            json.decodeFromString<DocumentAudioManifest>(localManifest.readText(Charsets.UTF_8))
        }.getOrNull()
        val stagedParsed = runCatching {
            json.decodeFromString<DocumentAudioManifest>(stagedManifest.readText(Charsets.UTF_8))
        }.getOrNull()
        if (localParsed == null || stagedParsed == null) {
            if (localParsed == null) moveOrCopyFile(stagedManifest, localManifest, overwrite = true)
            return
        }
        val mergedById = LinkedHashMap<String, com.notebelle.core.model.AudioTrackMeta>()
        stagedParsed.tracks.forEach { mergedById[it.id] = it }
        localParsed.tracks.forEach { mergedById[it.id] = it }
        localManifest.parentFile?.mkdirs()
        localManifest.writeText(
            json.encodeToString(DocumentAudioManifest(tracks = mergedById.values.toList())),
            Charsets.UTF_8,
        )
    }

    private fun moveOrCopyFile(src: File, dst: File, overwrite: Boolean) {
        dst.parentFile?.mkdirs()
        if (dst.exists()) {
            if (!overwrite) return
            dst.delete()
        }
        if (!src.renameTo(dst)) {
            src.copyTo(dst, overwrite = true)
            src.delete()
        }
    }

    private fun collectLocalFiles(filesRoot: File, includeAudio: Boolean): List<StagedFileEntry> {
        val result = mutableListOf<StagedFileEntry>()

        // 1. files/store/documents/...
        val docsDir = File(filesRoot, "store/documents")
        if (docsDir.isDirectory) {
            docsDir.walkTopDown().filter { it.isFile }.forEach { f ->
                if (f.name.endsWith(".tmp")) return@forEach
                val rel = f.relativeTo(docsDir).path.replace('\\', '/')
                val isAudio = isAudioRelativePath(rel)
                if (isAudio && !includeAudio) return@forEach
                result += StagedFileEntry(
                    zipPath = "files/store/documents/$rel",
                    sourceFile = f,
                    isAudio = isAudio,
                    isLibrary = false,
                    isCover = false,
                )
            }
        }

        // 2. files/covers/...
        val coversDir = File(filesRoot, "covers")
        if (coversDir.isDirectory) {
            coversDir.walkTopDown().filter { it.isFile }.forEach { f ->
                if (f.name.endsWith(".tmp")) return@forEach
                val rel = f.relativeTo(coversDir).path.replace('\\', '/')
                result += StagedFileEntry(
                    zipPath = "files/covers/$rel",
                    sourceFile = f,
                    isAudio = false,
                    isLibrary = false,
                    isCover = true,
                )
            }
        }

        // 3. files/vg_libraries/...
        val libsDir = File(filesRoot, "vg_libraries")
        if (libsDir.isDirectory) {
            libsDir.walkTopDown().filter { it.isFile }.forEach { f ->
                if (f.name.endsWith(".tmp")) return@forEach
                val rel = f.relativeTo(libsDir).path.replace('\\', '/')
                result += StagedFileEntry(
                    zipPath = "files/vg_libraries/$rel",
                    sourceFile = f,
                    isAudio = false,
                    isLibrary = true,
                    isCover = false,
                )
            }
        }

        return result.sortedBy { it.zipPath }
    }

    private fun writeBytesEntry(zos: ZipOutputStream, name: String, bytes: ByteArray) {
        val entry = ZipEntry(name)
        entry.time = System.currentTimeMillis()
        zos.putNextEntry(entry)
        zos.write(bytes)
        zos.closeEntry()
    }

    private fun readEntryBounded(zis: ZipInputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val n = zis.read(buf)
            if (n <= 0) break
            total += n
            if (total > maxBytes) {
                throw CorruptedBackupException(
                    l10nText(it = "Entry JSON troppo grande nel backup.", en = "JSON entry too large in backup."),
                )
            }
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun isSafeZipPath(path: String): Boolean {
        if (path.isBlank()) return false
        val parts = path.split('/')
        return parts.none { it == ".." || it.contains('\u0000') }
    }

    private fun isAllowedRestoreFilePath(path: String): Boolean =
        path.startsWith("files/store/documents/") ||
            path.startsWith("files/covers/") ||
            path.startsWith("files/vg_libraries/")

    private fun isAudioRelativePath(relInsideDocs: String): Boolean {
        val parts = relInsideDocs.replace('\\', '/').split('/')
        return parts.size >= 2 && parts[1] == "audio"
    }

    private fun isAudioMediaFile(name: String): Boolean =
        name.endsWith(".m4a", ignoreCase = true) ||
            name.endsWith(".aac", ignoreCase = true) ||
            name.endsWith(".mp3", ignoreCase = true) ||
            name.endsWith(".wav", ignoreCase = true) ||
            name.endsWith(".ogg", ignoreCase = true)

    // Entity <-> DTO mapping (con normalizzazione portabile di snapshotPath)
    private fun NotebookEntity.toDto() = BackupNotebookDto(
        id, title, color, icon, sortOrder, createdAt, updatedAt, deletedAt, isLocked,
    )

    private fun BackupNotebookDto.toEntity() = NotebookEntity(
        id, title, color, icon, sortOrder, createdAt, updatedAt, deletedAt, isLocked,
    )

    private fun SectionEntity.toDto() = BackupSectionDto(
        id, notebookId, title, color, sortOrder, createdAt, updatedAt, deletedAt,
    )

    private fun BackupSectionDto.toEntity() = SectionEntity(
        id, notebookId, title, color, sortOrder, createdAt, updatedAt, deletedAt,
    )

    private fun DocumentEntity.toDto() = BackupDocumentDto(
        id, sectionId, title, canvasType, pageWidth, pageHeight, pageGap,
        sortOrder, createdAt, updatedAt, deletedAt, template, paperColor,
        pageLayoutMode, gridColumns, coverStyle, isLocked,
    )

    private fun BackupDocumentDto.toEntity() = DocumentEntity(
        id, sectionId, title, canvasType, pageWidth, pageHeight, pageGap,
        sortOrder, createdAt, updatedAt, deletedAt, template, paperColor,
        pageLayoutMode, gridColumns, coverStyle, isLocked,
    )

    private fun TagEntity.toDto() = BackupTagDto(id, name, color)
    private fun BackupTagDto.toEntity() = TagEntity(id, name, color)

    private fun TagAssignmentEntity.toDto() = BackupTagAssignmentDto(tagId, targetType, targetId)
    private fun BackupTagAssignmentDto.toEntity() = TagAssignmentEntity(tagId, targetType, targetId)

    private fun FavoriteEntity.toDto() = BackupFavoriteDto(targetType, targetId, sortOrder)
    private fun BackupFavoriteDto.toEntity() = FavoriteEntity(targetType, targetId, sortOrder)

    private fun VersionEntity.toDto(filesRootPrefix: String): BackupVersionDto {
        val portablePath = when {
            snapshotPath.startsWith(filesRootPrefix) ->
                FILES_TOKEN + snapshotPath.removePrefix(filesRootPrefix).replace('\\', '/')
            snapshotPath.contains("/files/store/") ->
                FILES_TOKEN + "store/" + snapshotPath.substringAfter("/files/store/")
            else -> snapshotPath
        }
        return BackupVersionDto(id, documentId, portablePath, label, isManual, sizeBytes, seq, objectCount, createdAt)
    }

    private fun BackupVersionDto.toEntity(filesRoot: File): VersionEntity {
        val rootCanonical = filesRoot.canonicalPath + File.separator
        val candidate = if (snapshotPath.startsWith(FILES_TOKEN)) {
            File(filesRoot, snapshotPath.removePrefix(FILES_TOKEN))
        } else {
            File(snapshotPath)
        }
        val resolvedPath = runCatching { candidate.canonicalPath }.getOrDefault("")
        if (!resolvedPath.startsWith(rootCanonical)) {
            throw CorruptedBackupException(
                l10nText(
                    it = "Percorso snapshot non consentito nel backup: $snapshotPath",
                    en = "Disallowed snapshot path in backup: $snapshotPath",
                ),
            )
        }
        return VersionEntity(id, documentId, resolvedPath, label, isManual, sizeBytes, seq, objectCount, createdAt)
    }

    private fun LinkEntity.toDto() = BackupLinkDto(
        id, sourceDocId, sourceObjectId, targetDocId, targetObjectId, targetX, targetY, label, createdAt,
    )

    private fun BackupLinkDto.toEntity() = LinkEntity(
        id, sourceDocId, sourceObjectId, targetDocId, targetObjectId, targetX, targetY, label, createdAt,
    )

    private fun BookmarkEntity.toDto() = BackupBookmarkDto(
        id, documentId, title, colorArgb, worldX, worldY, zoom, pageIndex, createdAt,
    )

    private fun BackupBookmarkDto.toEntity() = BookmarkEntity(
        id, documentId, title, colorArgb, worldX, worldY, zoom, pageIndex, createdAt,
    )

    private fun BookmarkPinEntity.toDto() = BackupBookmarkPinDto(
        id, sourceDocId, targetBookmarkId, targetDocId, title, colorArgb,
        worldX, worldY, targetWorldX, targetWorldY, targetZoom, createdAt,
    )

    private fun BackupBookmarkPinDto.toEntity() = BookmarkPinEntity(
        id, sourceDocId, targetBookmarkId, targetDocId, title, colorArgb,
        worldX, worldY, targetWorldX, targetWorldY, targetZoom, createdAt,
    )

    companion object {
        const val ENTRY_MANIFEST = "manifest.json"
        const val ENTRY_DATABASE = "database.json"
        const val ENTRY_PREFERENCES = "preferences.json"
        private const val FILES_TOKEN = "@files/"
        private const val MAX_JSON_ENTRY_BYTES = 8 * 1024 * 1024
        private const val MAX_DATABASE_JSON_BYTES = 64 * 1024 * 1024
        private const val MAX_TOTAL_RESTORE_BYTES = 2L * 1024L * 1024L * 1024L
        private const val MAX_RESTORE_FILE_COUNT = 25_000
    }
}
