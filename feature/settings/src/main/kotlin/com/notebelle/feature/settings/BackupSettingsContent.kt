package com.notebelle.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.notebelle.core.designsystem.locale.l10n
import com.notebelle.core.designsystem.theme.VgTheme
import com.notebelle.core.model.AutoBackupInterval
import com.notebelle.core.model.BackupManifest
import com.notebelle.core.model.BackupRestoreMode
import com.notebelle.core.model.RemoteBackupFile
import com.notebelle.core.model.l10nText
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class BackupUiState(
    val lastBackupAtMs: Long = 0L,
    val autoBackupFolderLabel: String = "",
    val autoBackupInterval: AutoBackupInterval = AutoBackupInterval.OFF,
    val autoBackupIncludeAudio: Boolean = false,
    val lastAutoBackupAtMs: Long = 0L,
    val lastAutoBackupError: String = "",
    val isBusy: Boolean = false,
    val progressLabel: String = "",
    val progressFraction: Float = 0f,
    val pendingRestoreFileName: String? = null,
    val pendingRestorePasswordRequired: Boolean = false,
    val pendingRestorePasswordError: String? = null,
    val pendingRestoreManifest: BackupManifest? = null,
    val pendingRestoreEncrypted: Boolean = false,
    val statusBannerMessage: String? = null,
    val statusBannerIsError: Boolean = false,
)

data class WebDavUiState(
    val url: String = "",
    val username: String = "",
    val hasServerPassword: Boolean = false,
    val hasBackupPassword: Boolean = false,
    val autoInterval: AutoBackupInterval = AutoBackupInterval.OFF,
    val includeAudio: Boolean = false,
    val lastSyncAtMs: Long = 0L,
    val lastSyncError: String = "",
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val statusIsError: Boolean = false,
    val remoteFiles: List<RemoteBackupFile>? = null,
)

@Composable
internal fun BackupSettingsSection(
    state: BackupUiState,
    audioStorageBytes: Long,
    audioTrackCount: Int,
    onStartCreateBackup: (includeAudio: Boolean, password: String?) -> Unit,
    onStartShareCloudBackup: (includeAudio: Boolean, password: String?) -> Unit = { _, _ -> },
    onPickRestoreBackup: () -> Unit,
    onSubmitRestorePassword: (String) -> Unit,
    onConfirmRestoreBackup: (BackupRestoreMode) -> Unit,
    onDismissRestoreFlow: () -> Unit,
    onPickAutoBackupFolder: () -> Unit,
    onClearAutoBackupFolder: () -> Unit,
    onAutoBackupIntervalChange: (AutoBackupInterval) -> Unit,
    onAutoBackupIncludeAudioChange: (Boolean) -> Unit,
    onRunAutoBackupNow: () -> Unit,
    onDismissBackupBanner: () -> Unit,
    webDavState: WebDavUiState = WebDavUiState(),
    onSaveAndTestWebDav: (url: String, username: String, serverPassword: String?, backupPassword: String?) -> Unit = { _, _, _, _ -> },
    onClearWebDav: () -> Unit = {},
    onWebDavAutoIntervalChange: (AutoBackupInterval) -> Unit = {},
    onWebDavIncludeAudioChange: (Boolean) -> Unit = {},
    onUploadWebDavNow: () -> Unit = {},
    onListWebDavBackups: () -> Unit = {},
    onDismissWebDavList: () -> Unit = {},
    onDownloadAndRestoreWebDav: (RemoteBackupFile) -> Unit = {},
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var showShareCloudDialog by remember { mutableStateOf(false) }

    val now = remember(state.lastBackupAtMs) { System.currentTimeMillis() }
    val reminderStale = state.lastBackupAtMs == 0L || (now - state.lastBackupAtMs) > 14L * 24L * 60L * 60L * 1000L

    // Card 1: Backup completo manuale (.vgbackup)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, VgTheme.colors.border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(
                text = l10n(it = "Backup completo (.vgbackup)", en = "Full backup (.vgbackup)"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = l10n(
                    it = "Salva in un unico archivio tutti i quaderni, sezioni, note, tag, preferiti, versioni, link, segnalibri, copertine, librerie e preferenze. I modelli vocali offline non vengono inclusi (si riscaricano gratis).",
                    en = "Save all notebooks, sections, notes, tags, favorites, versions, links, bookmarks, covers, libraries, and preferences in a single archive. Offline voice models are excluded (they can be re-downloaded for free).",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))

            // Badge stato ultimo backup / promemoria
            val badgeBg = if (reminderStale) {
                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            }
            val badgeFg = if (reminderStale) {
                MaterialTheme.colorScheme.onErrorContainer
            } else {
                MaterialTheme.colorScheme.onPrimaryContainer
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = badgeBg,
                modifier = Modifier.fillMaxWidth().testTag("settings-backup-status-chip"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = if (reminderStale) Icons.Default.Warning else Icons.Default.Check,
                        contentDescription = null,
                        tint = badgeFg,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = when {
                            state.lastBackupAtMs <= 0L ->
                                l10n(
                                    it = "Nessun backup effettuato: crea una copia per proteggere le tue note.",
                                    en = "No backup yet: create a copy to protect your notes.",
                                )
                            reminderStale ->
                                l10n(
                                    it = "Ultimo backup: ${formatBackupDate(state.lastBackupAtMs)} (oltre 14 giorni fa)",
                                    en = "Last backup: ${formatBackupDate(state.lastBackupAtMs)} (over 14 days ago)",
                                )
                            else ->
                                l10n(
                                    it = "Ultimo backup: ${formatBackupDate(state.lastBackupAtMs)}",
                                    en = "Last backup: ${formatBackupDate(state.lastBackupAtMs)}",
                                )
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = badgeFg,
                    )
                }
            }

            if (state.isBusy) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = state.progressLabel.ifBlank {
                        l10n(it = "Elaborazione backup…", en = "Processing backup…")
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { state.progressFraction.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (!state.statusBannerMessage.isNullOrBlank()) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (state.statusBannerIsError) {
                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = state.statusBannerMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.statusBannerIsError) {
                                MaterialTheme.colorScheme.onErrorContainer
                            } else {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            },
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = onDismissBackupBanner, modifier = Modifier.size(30.dp)) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = l10n(it = "Chiudi", en = "Close"),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = { showCreateDialog = true },
                    enabled = !state.isBusy,
                    modifier = Modifier.weight(1f).testTag("settings-create-backup"),
                ) {
                    Text(l10n(it = "Crea backup…", en = "Create backup…"))
                }
                OutlinedButton(
                    onClick = onPickRestoreBackup,
                    enabled = !state.isBusy,
                    modifier = Modifier.weight(1f).testTag("settings-restore-backup"),
                ) {
                    Text(l10n(it = "Ripristina…", en = "Restore…"))
                }
            }
            Spacer(Modifier.height(10.dp))
            FilledTonalButton(
                onClick = { showShareCloudDialog = true },
                enabled = !state.isBusy,
                modifier = Modifier.fillMaxWidth().testTag("settings-share-cloud-backup"),
            ) {
                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(l10n(it = "Condividi / Salva su Google Drive o Cloud…", en = "Share / Save to Google Drive or Cloud…"))
            }
        }
    }

    // Card 2: Backup automatico locale su cartella SAF
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, VgTheme.colors.border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(
                text = l10n(it = "Backup automatico locale", en = "Local automatic backup"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = l10n(
                    it = "Salva periodicamente un file .vgbackup nella cartella scelta (es. Download, Documenti o scheda SD) conservando automaticamente gli ultimi 3 backup.",
                    en = "Periodically saves a .vgbackup file to your chosen folder (e.g. Downloads, Documents, or SD card), automatically keeping the last 3 backups.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))

            val hasFolder = state.autoBackupFolderLabel.isNotBlank()
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = VgTheme.colors.tonal,
                border = BorderStroke(1.dp, VgTheme.colors.border),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (hasFolder) {
                                l10n(it = "Cartella di destinazione", en = "Destination folder")
                            } else {
                                l10n(it = "Nessuna cartella selezionata", en = "No folder selected")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = if (hasFolder) {
                                state.autoBackupFolderLabel
                            } else {
                                l10n(
                                    it = "Seleziona una cartella per attivare il backup automatico",
                                    en = "Select a folder to enable automatic backup",
                                )
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (hasFolder) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    FilledTonalButton(
                        onClick = onPickAutoBackupFolder,
                        enabled = !state.isBusy,
                        modifier = Modifier.testTag("settings-autobackup-pick-folder"),
                    ) {
                        Text(
                            if (hasFolder) l10n(it = "Cambia", en = "Change")
                            else l10n(it = "Scegli", en = "Choose"),
                        )
                    }
                    if (hasFolder) {
                        var confirmClearAuto by remember { mutableStateOf(false) }
                        TextButton(
                            onClick = { confirmClearAuto = true },
                            enabled = !state.isBusy,
                        ) {
                            Text(l10n(it = "Rimuovi", en = "Remove"), color = MaterialTheme.colorScheme.error)
                        }
                        if (confirmClearAuto) {
                            AlertDialog(
                                onDismissRequest = { confirmClearAuto = false },
                                title = {
                                    Text(
                                        l10n(
                                            it = "Disattiva cartella backup automatico?",
                                            en = "Disable automatic backup folder?",
                                        ),
                                    )
                                },
                                text = {
                                    Text(
                                        l10n(
                                            it = "VGnotes non salverà più backup automatici in questa cartella. I file già creati resteranno intatti.",
                                            en = "VGnotes will no longer save automatic backups to this folder. Existing files will remain untouched.",
                                        ),
                                    )
                                },
                                confirmButton = {
                                    TextButton(
                                        onClick = {
                                            confirmClearAuto = false
                                            onClearAutoBackupFolder()
                                        },
                                    ) {
                                        Text(l10n(it = "Rimuovi", en = "Remove"), color = MaterialTheme.colorScheme.error)
                                    }
                                },
                                dismissButton = {
                                    TextButton(onClick = { confirmClearAuto = false }) {
                                        Text(l10n(it = "Annulla", en = "Cancel"))
                                    }
                                },
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Text(
                text = l10n(it = "Frequenza", en = "Frequency"),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AutoBackupInterval.entries.forEach { interval ->
                    val selected = state.autoBackupInterval == interval
                    val enabled = !state.isBusy && (interval == AutoBackupInterval.OFF || hasFolder)
                    Surface(
                        onClick = { if (enabled) onAutoBackupIntervalChange(interval) },
                        enabled = enabled,
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else VgTheme.colors.tonal,
                        border = BorderStroke(
                            if (selected) 1.5.dp else 1.dp,
                            if (selected) MaterialTheme.colorScheme.primary else VgTheme.colors.border,
                        ),
                        modifier = Modifier.weight(1f).testTag("settings-autobackup-interval-${interval.name}"),
                    ) {
                        Text(
                            text = interval.label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else if (enabled) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                            },
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = VgTheme.colors.border)
            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = l10n(it = "Includi registrazioni audio", en = "Include audio recordings"),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = if (audioTrackCount > 0) {
                            l10n(
                                it = "Attualmente $audioTrackCount tracce (${formatBackupBytes(audioStorageBytes)}). Disattivato riduce molto lo spazio.",
                                en = "Currently $audioTrackCount tracks (${formatBackupBytes(audioStorageBytes)}). Turning off saves significant space.",
                            )
                        } else {
                            l10n(
                                it = "Nessuna registrazione audio presente al momento.",
                                en = "No audio recordings currently saved.",
                            )
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = state.autoBackupIncludeAudio,
                    onCheckedChange = onAutoBackupIncludeAudioChange,
                    enabled = hasFolder && !state.isBusy,
                )
            }

            if (state.lastAutoBackupError.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = l10n(
                        it = "Ultimo tentativo fallito: ${state.lastAutoBackupError}",
                        en = "Last attempt failed: ${state.lastAutoBackupError}",
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            } else if (state.lastAutoBackupAtMs > 0L) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = l10n(
                        it = "Ultimo backup automatico: ${formatBackupDate(state.lastAutoBackupAtMs)}",
                        en = "Last automatic backup: ${formatBackupDate(state.lastAutoBackupAtMs)}",
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (hasFolder) {
                Spacer(Modifier.height(12.dp))
                FilledTonalButton(
                    onClick = onRunAutoBackupNow,
                    enabled = !state.isBusy,
                    modifier = Modifier.fillMaxWidth().testTag("settings-autobackup-run-now"),
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(l10n(it = "Esegui backup nella cartella ora", en = "Back up to folder now"))
                }
            }
        }
    }

    // Card 3: Backup Cloud nativo WebDAV (Nextcloud, Synology, Infomaniak, Koofr, ecc.)
    WebDavCloudBackupCard(
        state = webDavState,
        globalBusy = state.isBusy || webDavState.isBusy,
        audioStorageBytes = audioStorageBytes,
        audioTrackCount = audioTrackCount,
        onSaveAndTest = onSaveAndTestWebDav,
        onClear = onClearWebDav,
        onIntervalChange = onWebDavAutoIntervalChange,
        onIncludeAudioChange = onWebDavIncludeAudioChange,
        onUploadNow = onUploadWebDavNow,
        onListBackups = onListWebDavBackups,
    )

    // Dialog 1: Opzioni creazione backup manuale
    if (showCreateDialog) {
        CreateBackupOptionsDialog(
            audioStorageBytes = audioStorageBytes,
            audioTrackCount = audioTrackCount,
            onDismiss = { showCreateDialog = false },
            onConfirm = { includeAudio, password ->
                showCreateDialog = false
                onStartCreateBackup(includeAudio, password)
            },
        )
    }

    // Dialog 1b: Opzioni creazione backup per condivisione rapida su Google Drive / OneDrive / app cloud
    if (showShareCloudDialog) {
        CreateBackupOptionsDialog(
            audioStorageBytes = audioStorageBytes,
            audioTrackCount = audioTrackCount,
            dialogTitle = l10n(
                it = "Condividi backup su Google Drive / Cloud",
                en = "Share backup to Google Drive / Cloud",
            ),
            confirmLabel = l10n(it = "Crea e condividi", en = "Create and share"),
            onDismiss = { showShareCloudDialog = false },
            onConfirm = { includeAudio, password ->
                showShareCloudDialog = false
                onStartShareCloudBackup(includeAudio, password)
            },
        )
    }

    // Dialog 1c: Elenco backup remoti WebDAV da scaricare e ripristinare
    webDavState.remoteFiles?.let { files ->
        WebDavRemoteListDialog(
            files = files,
            onDismiss = onDismissWebDavList,
            onSelect = onDownloadAndRestoreWebDav,
        )
    }

    // Dialog 2: Password richiesta per archivio .vgbackup cifrato
    if (state.pendingRestorePasswordRequired) {
        RestorePasswordDialog(
            fileName = state.pendingRestoreFileName.orEmpty(),
            errorMessage = state.pendingRestorePasswordError,
            onDismiss = onDismissRestoreFlow,
            onSubmit = onSubmitRestorePassword,
        )
    }

    // Dialog 3: Anteprima contenuto + scelta Unisci / Sostituisci tutto
    state.pendingRestoreManifest?.let { manifest ->
        RestorePreviewDialog(
            fileName = state.pendingRestoreFileName.orEmpty(),
            manifest = manifest,
            encrypted = state.pendingRestoreEncrypted,
            onDismiss = onDismissRestoreFlow,
            onConfirm = onConfirmRestoreBackup,
        )
    }
}

@Composable
private fun CreateBackupOptionsDialog(
    audioStorageBytes: Long,
    audioTrackCount: Int,
    dialogTitle: String = l10n(it = "Crea backup completo (.vgbackup)", en = "Create full backup (.vgbackup)"),
    confirmLabel: String = l10n(it = "Scegli dove salvare", en = "Choose save location"),
    onDismiss: () -> Unit,
    onConfirm: (includeAudio: Boolean, password: String?) -> Unit,
) {
    var includeAudio by remember { mutableStateOf(false) }
    var encryptWithPassword by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        title = { Text(dialogTitle) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = l10n(it = "Includi registrazioni audio", en = "Include audio recordings"),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = if (audioTrackCount > 0) {
                                l10n(
                                    it = "$audioTrackCount tracce (${formatBackupBytes(audioStorageBytes)})",
                                    en = "$audioTrackCount tracks (${formatBackupBytes(audioStorageBytes)})",
                                )
                            } else {
                                l10n(it = "Nessuna registrazione salvata", en = "No recordings saved")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = includeAudio,
                        onCheckedChange = { includeAudio = it },
                        enabled = audioTrackCount > 0,
                    )
                }

                HorizontalDivider(color = VgTheme.colors.border)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = l10n(
                                it = "Proteggi con password (AES-256)",
                                en = "Protect with password (AES-256)",
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = l10n(
                                it = "Cifra l'archivio end-to-end: utile per salvare su cloud o chiavetta USB.",
                                en = "Encrypts the archive end-to-end: useful when saving to cloud or USB drive.",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = encryptWithPassword,
                        onCheckedChange = {
                            encryptWithPassword = it
                            errorMsg = null
                        },
                    )
                }

                if (encryptWithPassword) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = {
                            password = it
                            errorMsg = null
                        },
                        label = { Text("Password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = confirmPassword,
                        onValueChange = {
                            confirmPassword = it
                            errorMsg = null
                        },
                        label = { Text(l10n(it = "Conferma password", en = "Confirm password")) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = l10n(
                            it = "Attenzione: se dimentichi la password il backup cifrato non può essere recuperato.",
                            en = "Warning: if you forget the password, the encrypted backup cannot be recovered.",
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (!errorMsg.isNullOrBlank()) {
                    Text(
                        text = errorMsg!!,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (encryptWithPassword) {
                        when {
                            password.length < 6 -> {
                                errorMsg = l10nText(
                                    it = "Inserisci almeno 6 caratteri per la password (consigliati 8+).",
                                    en = "Enter at least 6 characters for the password (8+ recommended).",
                                )
                                return@Button
                            }
                            password != confirmPassword -> {
                                errorMsg = l10nText(
                                    it = "Le password non coincidono.",
                                    en = "Passwords do not match.",
                                )
                                return@Button
                            }
                        }
                    }
                    onConfirm(includeAudio, if (encryptWithPassword) password else null)
                },
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(l10n(it = "Annulla", en = "Cancel")) }
        },
    )
}

@Composable
private fun WebDavCloudBackupCard(
    state: WebDavUiState,
    globalBusy: Boolean,
    audioStorageBytes: Long,
    audioTrackCount: Int,
    onSaveAndTest: (url: String, username: String, serverPassword: String?, backupPassword: String?) -> Unit,
    onClear: () -> Unit,
    onIntervalChange: (AutoBackupInterval) -> Unit,
    onIncludeAudioChange: (Boolean) -> Unit,
    onUploadNow: () -> Unit,
    onListBackups: () -> Unit,
) {
    var urlDraft by remember(state.url) { mutableStateOf(state.url) }
    var userDraft by remember(state.username) { mutableStateOf(state.username) }
    var serverPwDraft by remember(state.url, state.hasServerPassword) { mutableStateOf("") }
    var backupPwDraft by remember(state.url, state.hasBackupPassword) { mutableStateOf("") }
    var clearBackupPwPending by remember(state.url, state.hasBackupPassword) { mutableStateOf(false) }
    var confirmClearWebDav by remember { mutableStateOf(false) }
    val isConfigured = state.url.isNotBlank()

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, VgTheme.colors.border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = l10n(it = "Backup Cloud (WebDAV)", en = "Cloud Backup (WebDAV)"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = l10n(
                    it = "Carica e ripristina automaticamente i backup .vgbackup sul tuo server WebDAV (Nextcloud, Synology NAS, Infomaniak kDrive, Koofr, ownCloud). Conserva gli ultimi 3 backup remoti solo su Wi-Fi.",
                    en = "Automatically upload and restore .vgbackup archives to your WebDAV server (Nextcloud, Synology NAS, Infomaniak kDrive, Koofr, ownCloud). Keeps the last 3 remote backups over Wi-Fi only.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            OutlinedTextField(
                value = urlDraft,
                onValueChange = { urlDraft = it },
                label = { Text(l10n(it = "URL cartella WebDAV (https://…)", en = "WebDAV folder URL (https://…)")) },
                placeholder = {
                    Text(
                        l10n(
                            it = "https://cloud.esempio.it/remote.php/dav/files/utente/VGnotes",
                            en = "https://cloud.example.com/remote.php/dav/files/user/VGnotes",
                        ),
                    )
                },
                singleLine = true,
                enabled = !globalBusy,
                modifier = Modifier.fillMaxWidth(),
            )
            if (urlDraft.trim().lowercase(Locale.US).startsWith("http://")) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = VgTheme.colors.warningBg,
                    border = BorderStroke(1.dp, VgTheme.colors.warningFg.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = l10n(
                            it = "Connessione HTTP non cifrata: consentita solo su rete locale (LAN/localhost). Per server su Internet usa https://.",
                            en = "Unencrypted HTTP connection: allowed only on local network (LAN/localhost). For servers on the Internet, use https://.",
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = VgTheme.colors.warningFg,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = userDraft,
                    onValueChange = { userDraft = it },
                    label = { Text(l10n(it = "Utente", en = "Username")) },
                    singleLine = true,
                    enabled = !globalBusy,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = serverPwDraft,
                    onValueChange = { serverPwDraft = it },
                    label = {
                        Text(
                            if (state.hasServerPassword) {
                                l10n(it = "Password (salvata)", en = "Password (saved)")
                            } else {
                                l10n(it = "Password / App-password", en = "Password / App password")
                            },
                        )
                    },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    enabled = !globalBusy,
                    modifier = Modifier.weight(1f),
                )
            }
            OutlinedTextField(
                value = backupPwDraft,
                onValueChange = {
                    backupPwDraft = it
                    if (it.isNotEmpty()) clearBackupPwPending = false
                },
                label = {
                    Text(
                        when {
                            clearBackupPwPending -> l10n(
                                it = "Cifratura backup verrà rimossa al salvataggio",
                                en = "Backup encryption will be removed on save",
                            )
                            state.hasBackupPassword -> l10n(
                                it = "Password cifratura .vgbackup AES-256 (attiva, lascia vuoto per mantenere)",
                                en = ".vgbackup AES-256 encryption password (active, leave blank to keep)",
                            )
                            else -> l10n(
                                it = "Password cifratura .vgbackup AES-256 (opzionale)",
                                en = ".vgbackup AES-256 encryption password (optional)",
                            )
                        },
                    )
                },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                enabled = !globalBusy,
                modifier = Modifier.fillMaxWidth(),
            )
            if (state.hasBackupPassword && backupPwDraft.isEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        onClick = { clearBackupPwPending = !clearBackupPwPending },
                        enabled = !globalBusy,
                    ) {
                        Text(
                            text = if (clearBackupPwPending) {
                                l10n(it = "Mantieni password cifratura", en = "Keep encryption password")
                            } else {
                                l10n(it = "Rimuovi password cifratura", en = "Remove encryption password")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (clearBackupPwPending) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }

            if (!state.statusMessage.isNullOrBlank()) {
                Text(
                    text = state.statusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (state.statusIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium,
                )
            } else if (state.lastSyncError.isNotBlank()) {
                Text(
                    text = l10n(
                        it = "Ultimo sync fallito: ${state.lastSyncError}",
                        en = "Last sync failed: ${state.lastSyncError}",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            } else if (state.lastSyncAtMs > 0L) {
                Text(
                    text = l10n(
                        it = "Ultimo backup cloud: ${formatBackupDate(state.lastSyncAtMs)}",
                        en = "Last cloud backup: ${formatBackupDate(state.lastSyncAtMs)}",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalButton(
                    onClick = {
                        val backupPwArg = when {
                            backupPwDraft.isNotEmpty() -> backupPwDraft
                            clearBackupPwPending -> ""
                            else -> null
                        }
                        onSaveAndTest(
                            urlDraft.trim(),
                            userDraft.trim(),
                            serverPwDraft.ifEmpty { null },
                            backupPwArg,
                        )
                    },
                    enabled = !globalBusy && urlDraft.isNotBlank(),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(l10n(it = "Salva & verifica", en = "Save & test"))
                }
                if (isConfigured) {
                    TextButton(
                        onClick = { confirmClearWebDav = true },
                        enabled = !globalBusy,
                    ) {
                        Text(l10n(it = "Rimuovi", en = "Remove"), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            if (confirmClearWebDav) {
                AlertDialog(
                    onDismissRequest = { confirmClearWebDav = false },
                    title = { Text(l10n(it = "Rimuovi configurazione WebDAV?", en = "Remove WebDAV configuration?")) },
                    text = {
                        Text(
                            l10n(
                                it = "L'URL del server e le credenziali cifrate verranno rimosse dal dispositivo. I backup già caricati sul server non saranno toccati.",
                                en = "The server URL and encrypted credentials will be removed from this device. Backups already uploaded to the server will not be affected.",
                            ),
                        )
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                confirmClearWebDav = false
                                urlDraft = ""
                                userDraft = ""
                                serverPwDraft = ""
                                backupPwDraft = ""
                                clearBackupPwPending = false
                                onClear()
                            },
                        ) {
                            Text(l10n(it = "Rimuovi", en = "Remove"), color = MaterialTheme.colorScheme.error)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { confirmClearWebDav = false }) {
                            Text(l10n(it = "Annulla", en = "Cancel"))
                        }
                    },
                )
            }

            if (isConfigured) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onUploadNow,
                        enabled = !globalBusy,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(l10n(it = "Carica backup ora", en = "Upload backup now"))
                    }
                    OutlinedButton(
                        onClick = onListBackups,
                        enabled = !globalBusy,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(l10n(it = "Ripristina dal cloud…", en = "Restore from cloud…"))
                    }
                }

                HorizontalDivider(color = VgTheme.colors.border)

                Text(
                    text = l10n(it = "Backup automatico su Wi-Fi", en = "Automatic backup over Wi-Fi"),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AutoBackupInterval.entries.forEach { interval ->
                        val selected = state.autoInterval == interval
                        Surface(
                            onClick = { if (!globalBusy) onIntervalChange(interval) },
                            enabled = !globalBusy,
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else VgTheme.colors.tonal,
                            border = BorderStroke(
                                if (selected) 1.5.dp else 1.dp,
                                if (selected) MaterialTheme.colorScheme.primary else VgTheme.colors.border,
                            ),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = interval.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = l10n(it = "Includi audio nel backup cloud", en = "Include audio in cloud backup"),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = if (audioTrackCount > 0) {
                                l10n(
                                    it = "$audioTrackCount tracce (${formatBackupBytes(audioStorageBytes)})",
                                    en = "$audioTrackCount tracks (${formatBackupBytes(audioStorageBytes)})",
                                )
                            } else {
                                l10n(it = "Nessuna traccia audio presente", en = "No audio tracks saved")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = state.includeAudio,
                        onCheckedChange = onIncludeAudioChange,
                        enabled = !globalBusy,
                    )
                }
            }
        }
    }
}

@Composable
private fun WebDavRemoteListDialog(
    files: List<RemoteBackupFile>,
    onDismiss: () -> Unit,
    onSelect: (RemoteBackupFile) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        title = { Text(l10n(it = "Backup trovati sul server WebDAV", en = "Backups found on WebDAV server")) },
        text = {
            if (files.isEmpty()) {
                Text(
                    l10n(
                        it = "Nessun file .vgbackup trovato nella cartella WebDAV configurata.",
                        en = "No .vgbackup files found in the configured WebDAV folder.",
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    files.forEach { file ->
                        Surface(
                            onClick = { onSelect(file) },
                            shape = RoundedCornerShape(12.dp),
                            color = VgTheme.colors.tonal,
                            border = BorderStroke(1.dp, VgTheme.colors.border),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = file.fileName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val datePart = if (file.lastModifiedMs > 0L) {
                                    formatBackupDate(file.lastModifiedMs)
                                } else {
                                    l10n(it = "Data n/d", en = "Date N/A")
                                }
                                Text(
                                    text = "$datePart · ${formatBackupBytes(file.sizeBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(l10n(it = "Chiudi", en = "Close")) }
        },
    )
}

@Composable
private fun RestorePasswordDialog(
    fileName: String,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit,
) {
    var password by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        icon = { Icon(Icons.Default.Lock, contentDescription = null) },
        title = { Text(l10n(it = "Backup protetto da password", en = "Password-protected backup")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (fileName.isNotBlank()) {
                    Text(
                        text = fileName,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = l10n(
                        it = "Inserisci la password usata durante la creazione di questo backup per visualizzarne il contenuto.",
                        en = "Enter the password used when creating this backup to view its contents.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    isError = !errorMessage.isNullOrBlank(),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { if (password.isNotEmpty()) onSubmit(password) },
                enabled = password.isNotEmpty(),
            ) {
                Text(l10n(it = "Sblocca", en = "Unlock"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(l10n(it = "Annulla", en = "Cancel")) }
        },
    )
}

@Composable
private fun RestorePreviewDialog(
    fileName: String,
    manifest: BackupManifest,
    encrypted: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (BackupRestoreMode) -> Unit,
) {
    var selectedMode by remember { mutableStateOf(BackupRestoreMode.MERGE) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        title = { Text(l10n(it = "Anteprima backup", en = "Backup preview")) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = VgTheme.colors.tonal,
                    border = BorderStroke(1.dp, VgTheme.colors.border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (fileName.isNotBlank()) {
                            Text(
                                text = fileName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = l10n(
                                it = "Creato il ${formatBackupDate(manifest.createdAtMs)} · VGnotes ${manifest.appVersion.ifBlank { "—" }}",
                                en = "Created on ${formatBackupDate(manifest.createdAtMs)} · VGnotes ${manifest.appVersion.ifBlank { "—" }}",
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = if (encrypted) {
                                l10n(
                                    it = "Protezione: cifrato AES-256-GCM",
                                    en = "Protection: AES-256-GCM encrypted",
                                )
                            } else {
                                l10n(
                                    it = "Protezione: archivio standard non cifrato",
                                    en = "Protection: standard unencrypted archive",
                                )
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        HorizontalDivider(
                            color = VgTheme.colors.border,
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                        Text(
                            l10n(
                                it = "• Quaderni: ${manifest.notebookCount} (sezioni: ${manifest.sectionCount})",
                                en = "• Notebooks: ${manifest.notebookCount} (sections: ${manifest.sectionCount})",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            l10n(
                                it = "• Note: ${manifest.documentCount}",
                                en = "• Notes: ${manifest.documentCount}",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            text = if (manifest.includeAudio) {
                                l10n(
                                    it = "• Registrazioni audio: ${manifest.audioTrackCount} (${formatBackupBytes(manifest.audioBytes)})",
                                    en = "• Audio recordings: ${manifest.audioTrackCount} (${formatBackupBytes(manifest.audioBytes)})",
                                )
                            } else {
                                l10n(
                                    it = "• Registrazioni audio: non incluse",
                                    en = "• Audio recordings: not included",
                                )
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (manifest.libraryFileCount > 0 || manifest.coverFileCount > 0) {
                            Text(
                                text = l10n(
                                    it = "• Librerie: ${manifest.libraryFileCount} file · Copertine: ${manifest.coverFileCount}",
                                    en = "• Libraries: ${manifest.libraryFileCount} files · Covers: ${manifest.coverFileCount}",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Text(
                            text = l10n(
                                it = "• Dimensione dati: ~${formatBackupBytes(manifest.totalUncompressedBytes)}",
                                en = "• Data size: ~${formatBackupBytes(manifest.totalUncompressedBytes)}",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }

                Text(
                    text = l10n(it = "Come vuoi ripristinare?", en = "How would you like to restore?"),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )

                RestoreModeOptionCard(
                    title = l10n(it = "Unisci alle note attuali", en = "Merge with current notes"),
                    subtitle = l10n(
                        it = "Conserva le tue note attuali e aggiunge o aggiorna quelle presenti nel backup.",
                        en = "Keeps your current notes and adds or updates those included in the backup.",
                    ),
                    selected = selectedMode == BackupRestoreMode.MERGE,
                    onClick = { selectedMode = BackupRestoreMode.MERGE },
                )
                RestoreModeOptionCard(
                    title = l10n(it = "Sostituisci tutto", en = "Replace everything"),
                    subtitle = l10n(
                        it = "Sostituisce integralmente quaderni, note, copertine, librerie e preferenze con il backup. I modelli vocali scaricati restano intatti.",
                        en = "Completely replaces notebooks, notes, covers, libraries, and preferences with the backup. Downloaded voice models remain untouched.",
                    ),
                    selected = selectedMode == BackupRestoreMode.REPLACE,
                    isDestructive = true,
                    onClick = { selectedMode = BackupRestoreMode.REPLACE },
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(selectedMode) },
                colors = if (selectedMode == BackupRestoreMode.REPLACE) {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    )
                } else {
                    ButtonDefaults.buttonColors()
                },
            ) {
                Text(
                    if (selectedMode == BackupRestoreMode.REPLACE) {
                        l10n(it = "Sostituisci e ripristina", en = "Replace and restore")
                    } else {
                        l10n(it = "Unisci e ripristina", en = "Merge and restore")
                    },
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(l10n(it = "Annulla", en = "Cancel")) }
        },
    )
}

@Composable
private fun RestoreModeOptionCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    isDestructive: Boolean = false,
    onClick: () -> Unit,
) {
    val activeBorder = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    val activeBg = if (isDestructive) {
        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f)
    } else {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) activeBg else VgTheme.colors.tonal,
        border = BorderStroke(
            if (selected) 1.5.dp else 1.dp,
            if (selected) activeBorder else VgTheme.colors.border,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.Top,
        ) {
            RadioButton(selected = selected, onClick = null)
            Spacer(Modifier.width(8.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (isDestructive && selected) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun formatBackupDate(epochMs: Long): String {
    if (epochMs <= 0L) return "—"
    return SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.ITALY).format(Date(epochMs))
}

private fun formatBackupBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.ITALY, "%.0f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.ITALY, "%.1f MB", mb)
    return String.format(Locale.ITALY, "%.2f GB", mb / 1024.0)
}
