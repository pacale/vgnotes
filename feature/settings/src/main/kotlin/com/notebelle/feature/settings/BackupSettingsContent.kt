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
import com.notebelle.core.designsystem.theme.VgTheme
import com.notebelle.core.model.AutoBackupInterval
import com.notebelle.core.model.BackupManifest
import com.notebelle.core.model.BackupRestoreMode
import com.notebelle.core.model.RemoteBackupFile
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
                text = "Backup completo (.vgbackup)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Salva in un unico archivio tutti i quaderni, sezioni, note, tag, preferiti, versioni, link, segnalibri, copertine, librerie e preferenze. I modelli vocali offline non vengono inclusi (si riscaricano gratis).",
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
                                "Nessun backup effettuato: crea una copia per proteggere le tue note."
                            reminderStale ->
                                "Ultimo backup: ${formatBackupDate(state.lastBackupAtMs)} (oltre 14 giorni fa)"
                            else ->
                                "Ultimo backup: ${formatBackupDate(state.lastBackupAtMs)}"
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
                    text = state.progressLabel.ifBlank { "Elaborazione backup…" },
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
                            Icon(Icons.Default.Close, contentDescription = "Chiudi", modifier = Modifier.size(16.dp))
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
                    Text("Crea backup…")
                }
                OutlinedButton(
                    onClick = onPickRestoreBackup,
                    enabled = !state.isBusy,
                    modifier = Modifier.weight(1f).testTag("settings-restore-backup"),
                ) {
                    Text("Ripristina…")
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
                Text("Condividi / Salva su Google Drive o Cloud…")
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
                text = "Backup automatico locale",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Salva periodicamente un file .vgbackup nella cartella scelta (es. Download, Documenti o scheda SD) conservando automaticamente gli ultimi 3 backup.",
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
                            text = if (hasFolder) "Cartella di destinazione" else "Nessuna cartella selezionata",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = if (hasFolder) state.autoBackupFolderLabel else "Seleziona una cartella per attivare il backup automatico",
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
                        Text(if (hasFolder) "Cambia" else "Scegli")
                    }
                    if (hasFolder) {
                        var confirmClearAuto by remember { mutableStateOf(false) }
                        TextButton(
                            onClick = { confirmClearAuto = true },
                            enabled = !state.isBusy,
                        ) {
                            Text("Rimuovi", color = MaterialTheme.colorScheme.error)
                        }
                        if (confirmClearAuto) {
                            AlertDialog(
                                onDismissRequest = { confirmClearAuto = false },
                                title = { Text("Disattiva cartella backup automatico?") },
                                text = { Text("VGnotes non salverà più backup automatici in questa cartella. I file già creati resteranno intatti.") },
                                confirmButton = {
                                    TextButton(
                                        onClick = {
                                            confirmClearAuto = false
                                            onClearAutoBackupFolder()
                                        },
                                    ) {
                                        Text("Rimuovi", color = MaterialTheme.colorScheme.error)
                                    }
                                },
                                dismissButton = {
                                    TextButton(onClick = { confirmClearAuto = false }) { Text("Annulla") }
                                },
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Text(
                text = "Frequenza",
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
                        text = "Includi registrazioni audio",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = if (audioTrackCount > 0) {
                            "Attualmente $audioTrackCount tracce (${formatBackupBytes(audioStorageBytes)}). Disattivato riduce molto lo spazio."
                        } else {
                            "Nessuna registrazione audio presente al momento."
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
                    text = "Ultimo tentativo fallito: ${state.lastAutoBackupError}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            } else if (state.lastAutoBackupAtMs > 0L) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Ultimo backup automatico: ${formatBackupDate(state.lastAutoBackupAtMs)}",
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
                    Text("Esegui backup nella cartella ora")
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
            dialogTitle = "Condividi backup su Google Drive / Cloud",
            confirmLabel = "Crea e condividi",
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
    dialogTitle: String = "Crea backup completo (.vgbackup)",
    confirmLabel: String = "Scegli dove salvare",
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
                            text = "Includi registrazioni audio",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = if (audioTrackCount > 0) {
                                "$audioTrackCount tracce (${formatBackupBytes(audioStorageBytes)})"
                            } else {
                                "Nessuna registrazione salvata"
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
                            text = "Proteggi con password (AES-256)",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "Cifra l'archivio end-to-end: utile per salvare su cloud o chiavetta USB.",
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
                        label = { Text("Conferma password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = "Attenzione: se dimentichi la password il backup cifrato non può essere recuperato.",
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
                                errorMsg = "Inserisci almeno 6 caratteri per la password (consigliati 8+)."
                                return@Button
                            }
                            password != confirmPassword -> {
                                errorMsg = "Le password non coincidono."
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
            TextButton(onClick = onDismiss) { Text("Annulla") }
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
                text = "Backup Cloud (WebDAV)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "Carica e ripristina automaticamente i backup .vgbackup sul tuo server WebDAV (Nextcloud, Synology NAS, Infomaniak kDrive, Koofr, ownCloud). Conserva gli ultimi 3 backup remoti solo su Wi-Fi.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            OutlinedTextField(
                value = urlDraft,
                onValueChange = { urlDraft = it },
                label = { Text("URL cartella WebDAV (https://…)") },
                placeholder = { Text("https://cloud.esempio.it/remote.php/dav/files/utente/VGnotes") },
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
                        text = "Connessione HTTP non cifrata: consentita solo su rete locale (LAN/localhost). Per server su Internet usa https://.",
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
                    label = { Text("Utente") },
                    singleLine = true,
                    enabled = !globalBusy,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = serverPwDraft,
                    onValueChange = { serverPwDraft = it },
                    label = { Text(if (state.hasServerPassword) "Password (salvata)" else "Password / App-password") },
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
                            clearBackupPwPending -> "Cifratura backup verrà rimossa al salvataggio"
                            state.hasBackupPassword -> "Password cifratura .vgbackup AES-256 (attiva, lascia vuoto per mantenere)"
                            else -> "Password cifratura .vgbackup AES-256 (opzionale)"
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
                            text = if (clearBackupPwPending) "Mantieni password cifratura" else "Rimuovi password cifratura",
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
                    text = "Ultimo sync fallito: ${state.lastSyncError}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            } else if (state.lastSyncAtMs > 0L) {
                Text(
                    text = "Ultimo backup cloud: ${formatBackupDate(state.lastSyncAtMs)}",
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
                    Text("Salva & verifica")
                }
                if (isConfigured) {
                    TextButton(
                        onClick = { confirmClearWebDav = true },
                        enabled = !globalBusy,
                    ) {
                        Text("Rimuovi", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            if (confirmClearWebDav) {
                AlertDialog(
                    onDismissRequest = { confirmClearWebDav = false },
                    title = { Text("Rimuovi configurazione WebDAV?") },
                    text = { Text("L'URL del server e le credenziali cifrate verranno rimosse dal dispositivo. I backup già caricati sul server non saranno toccati.") },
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
                            Text("Rimuovi", color = MaterialTheme.colorScheme.error)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { confirmClearWebDav = false }) { Text("Annulla") }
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
                        Text("Carica backup ora")
                    }
                    OutlinedButton(
                        onClick = onListBackups,
                        enabled = !globalBusy,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Ripristina dal cloud…")
                    }
                }

                HorizontalDivider(color = VgTheme.colors.border)

                Text(
                    text = "Backup automatico su Wi-Fi",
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
                            text = "Includi audio nel backup cloud",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = if (audioTrackCount > 0) {
                                "$audioTrackCount tracce (${formatBackupBytes(audioStorageBytes)})"
                            } else {
                                "Nessuna traccia audio presente"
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
        title = { Text("Backup trovati sul server WebDAV") },
        text = {
            if (files.isEmpty()) {
                Text(
                    "Nessun file .vgbackup trovato nella cartella WebDAV configurata.",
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
                                val datePart = if (file.lastModifiedMs > 0L) formatBackupDate(file.lastModifiedMs) else "Data n/d"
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
            TextButton(onClick = onDismiss) { Text("Chiudi") }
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
        title = { Text("Backup protetto da password") },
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
                    text = "Inserisci la password usata durante la creazione di questo backup per visualizzarne il contenuto.",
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
                Text("Sblocca")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annulla") }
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
        title = { Text("Anteprima backup") },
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
                            text = "Creato il ${formatBackupDate(manifest.createdAtMs)} · VGnotes ${manifest.appVersion.ifBlank { "—" }}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = if (encrypted) "Protezione: cifrato AES-256-GCM" else "Protezione: archivio standard non cifrato",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        HorizontalDivider(
                            color = VgTheme.colors.border,
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                        Text("• Quaderni: ${manifest.notebookCount} (sezioni: ${manifest.sectionCount})", style = MaterialTheme.typography.bodySmall)
                        Text("• Note: ${manifest.documentCount}", style = MaterialTheme.typography.bodySmall)
                        Text(
                            text = if (manifest.includeAudio) {
                                "• Registrazioni audio: ${manifest.audioTrackCount} (${formatBackupBytes(manifest.audioBytes)})"
                            } else {
                                "• Registrazioni audio: non incluse"
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (manifest.libraryFileCount > 0 || manifest.coverFileCount > 0) {
                            Text(
                                text = "• Librerie: ${manifest.libraryFileCount} file · Copertine: ${manifest.coverFileCount}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Text(
                            text = "• Dimensione dati: ~${formatBackupBytes(manifest.totalUncompressedBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }

                Text(
                    text = "Come vuoi ripristinare?",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )

                RestoreModeOptionCard(
                    title = "Unisci alle note attuali",
                    subtitle = "Conserva le tue note attuali e aggiunge o aggiorna quelle presenti nel backup.",
                    selected = selectedMode == BackupRestoreMode.MERGE,
                    onClick = { selectedMode = BackupRestoreMode.MERGE },
                )
                RestoreModeOptionCard(
                    title = "Sostituisci tutto",
                    subtitle = "Sostituisce integralmente quaderni, note, copertine, librerie e preferenze con il backup. I modelli vocali scaricati restano intatti.",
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
                Text(if (selectedMode == BackupRestoreMode.REPLACE) "Sostituisci e ripristina" else "Unisci e ripristina")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annulla") }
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
