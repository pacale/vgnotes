package com.notebelle.core.model

import kotlinx.serialization.Serializable

/**
 * Formato archivio completo VGnotes (`.vgbackup`).
 *
 * Un file `.vgbackup` può essere:
 * - in chiaro: un archivio ZIP standard con `manifest.json` come prima entry;
 * - cifrato: header binario `VGBK` + PBKDF2-HMAC-SHA256 + streaming AES-256-GCM a chunk da 64 KB
 *   che avvolge lo stesso archivio ZIP.
 */
@Serializable
data class BackupManifest(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val appVersion: String = "",
    val createdAtMs: Long = 0L,
    val includeAudio: Boolean = false,
    val notebookCount: Int = 0,
    val sectionCount: Int = 0,
    val documentCount: Int = 0,
    val audioTrackCount: Int = 0,
    val audioBytes: Long = 0L,
    val libraryFileCount: Int = 0,
    val coverFileCount: Int = 0,
    val totalFiles: Int = 0,
    val totalUncompressedBytes: Long = 0L,
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

@Serializable
data class BackupNotebookDto(
    val id: String,
    val title: String,
    val color: Int,
    val icon: String? = null,
    val sortOrder: Int,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val isLocked: Boolean = false,
)

@Serializable
data class BackupSectionDto(
    val id: String,
    val notebookId: String,
    val title: String,
    val color: Int,
    val sortOrder: Int,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
)

@Serializable
data class BackupDocumentDto(
    val id: String,
    val sectionId: String,
    val title: String,
    val canvasType: String,
    val pageWidth: Float? = null,
    val pageHeight: Float? = null,
    val pageGap: Float? = null,
    val sortOrder: Int,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val template: String = "BLANK",
    val paperColor: String = "WHITE",
    val pageLayoutMode: String = "VERTICAL",
    val gridColumns: Int = 0,
    val coverStyle: String = "PREVIEW",
    val isLocked: Boolean = false,
)

@Serializable
data class BackupTagDto(
    val id: String,
    val name: String,
    val color: Int,
)

@Serializable
data class BackupTagAssignmentDto(
    val tagId: String,
    val targetType: String,
    val targetId: String,
)

@Serializable
data class BackupFavoriteDto(
    val targetType: String,
    val targetId: String,
    val sortOrder: Int,
)

@Serializable
data class BackupVersionDto(
    val id: String,
    val documentId: String,
    val snapshotPath: String,
    val label: String? = null,
    val isManual: Boolean,
    val sizeBytes: Long,
    val seq: Long,
    val objectCount: Int,
    val createdAt: Long,
)

@Serializable
data class BackupLinkDto(
    val id: String,
    val sourceDocId: String,
    val sourceObjectId: String? = null,
    val targetDocId: String,
    val targetObjectId: String? = null,
    val targetX: Float? = null,
    val targetY: Float? = null,
    val label: String? = null,
    val createdAt: Long,
)

@Serializable
data class BackupBookmarkDto(
    val id: String,
    val documentId: String,
    val title: String,
    val colorArgb: Int,
    val worldX: Float,
    val worldY: Float,
    val zoom: Float,
    val pageIndex: Int? = null,
    val createdAt: Long,
)

@Serializable
data class BackupBookmarkPinDto(
    val id: String,
    val sourceDocId: String,
    val targetBookmarkId: String,
    val targetDocId: String,
    val title: String,
    val colorArgb: Int,
    val worldX: Float,
    val worldY: Float,
    val targetWorldX: Float,
    val targetWorldY: Float,
    val targetZoom: Float,
    val createdAt: Long,
)

@Serializable
data class BackupDatabaseDump(
    val notebooks: List<BackupNotebookDto> = emptyList(),
    val sections: List<BackupSectionDto> = emptyList(),
    val documents: List<BackupDocumentDto> = emptyList(),
    val tags: List<BackupTagDto> = emptyList(),
    val tagAssignments: List<BackupTagAssignmentDto> = emptyList(),
    val favorites: List<BackupFavoriteDto> = emptyList(),
    val versions: List<BackupVersionDto> = emptyList(),
    val links: List<BackupLinkDto> = emptyList(),
    val bookmarks: List<BackupBookmarkDto> = emptyList(),
    val bookmarkPins: List<BackupBookmarkPinDto> = emptyList(),
)

@Serializable
data class BackupPrefEntry(
    val key: String,
    val type: String,
    val value: String,
)

@Serializable
data class BackupPreferencesDump(
    val entries: List<BackupPrefEntry> = emptyList(),
)

enum class BackupRestoreMode {
    /** Mantiene le note esistenti e integra quelle del backup (aggiornando se più recenti). */
    MERGE,
    /** Sostituisce integralmente quaderni, note, librerie e preferenze portabili col backup. */
    REPLACE,
}

enum class AutoBackupInterval(
    val days: Int,
    private val labelIt: String,
    private val labelEn: String,
) {
    OFF(0, "Spento", "Off"),
    DAILY(1, "Giornaliero", "Daily"),
    WEEKLY(7, "Settimanale", "Weekly");

    val label: String get() = l10nText(it = labelIt, en = labelEn)

    companion object {
        fun fromDays(days: Int): AutoBackupInterval = when {
            days <= 0 -> OFF
            days == 1 -> DAILY
            else -> WEEKLY
        }
    }
}

data class BackupProgress(
    val phase: String,
    val fraction: Float,
)

sealed interface BackupInspectResult {
    data class Ready(val manifest: BackupManifest, val encrypted: Boolean) : BackupInspectResult
    data object PasswordRequired : BackupInspectResult
    data object WrongPassword : BackupInspectResult
    data class InvalidFile(val reason: String) : BackupInspectResult
}

data class BackupRestoreSummary(
    val mode: BackupRestoreMode,
    val notebooksRestored: Int,
    val sectionsRestored: Int,
    val documentsRestored: Int,
    val filesRestored: Int,
    val audioFilesRestored: Int,
    val preferencesRestored: Boolean,
)

data class RemoteBackupFile(
    val fileName: String,
    val fullUrl: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
)
