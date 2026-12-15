package com.notebelle.feature.settings

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.notebelle.core.designsystem.icons.VgLogoMark
import com.notebelle.core.designsystem.theme.InkBlue
import com.notebelle.core.designsystem.theme.PaperDark
import com.notebelle.core.designsystem.theme.PaperLight
import com.notebelle.core.designsystem.locale.AppLanguage
import com.notebelle.core.designsystem.locale.applyAppLocale
import com.notebelle.core.designsystem.locale.l10n
import com.notebelle.core.designsystem.locale.readCurrentAppLanguage
import com.notebelle.core.designsystem.theme.ThemeMode
import com.notebelle.core.designsystem.theme.VgTheme
import com.notebelle.core.model.AppLockTimeout
import com.notebelle.core.model.ArcMenuAction
import com.notebelle.core.model.ArcMenuConfigCodec
import com.notebelle.core.model.AudioQuality
import com.notebelle.core.model.AutoBackupInterval
import com.notebelle.core.model.BackupRestoreMode
import com.notebelle.core.model.RemoteBackupFile
import com.notebelle.core.model.ToolbarAction
import com.notebelle.core.model.ToolbarConfigCodec
import com.notebelle.core.model.ToolbarItemConfig
import com.notebelle.core.model.TranscriptLanguage
import com.notebelle.core.model.WhisperModelOption
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AppUpdateUiState(
    val autoCheckEnabled: Boolean = true,
    val isChecking: Boolean = false,
    val isDownloading: Boolean = false,
    val downloadProgress: Float = 0f,
    val availableTag: String? = null,
    val availableNotes: String = "",
    val apkSizeBytes: Long? = null,
    val statusMessage: String? = null,
    val isError: Boolean = false,
)

data class SavedAudioRecordingItem(
    val documentId: String,
    val documentTitle: String,
    val trackId: String,
    val trackTitle: String,
    val filePath: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val createdAtMs: Long,
    val markerCount: Int = 0,
    val hasTranscript: Boolean = false,
)

enum class SavedAudioShareOption {
    AUDIO_ONLY,
    TRANSCRIPT_ONLY,
    AUDIO_AND_TRANSCRIPT,
}

data class WhisperModelsUiState(
    val installedSizesById: Map<String, Long> = emptyMap(),
    val downloadingModelId: String? = null,
    val downloadProgress: Float = 0f,
    val downloadLabel: String = "",
    val downloadError: String? = null,
    val orphanedBytes: Long = 0L,
    val orphanedNames: List<String> = emptyList(),
)

private enum class SettingsCategory(
    val titleIt: String,
    val titleEn: String,
    val subtitleIt: String,
    val subtitleEn: String,
    val icon: ImageVector,
    val tag: String,
) {
    APPEARANCE("Aspetto & Lingua", "Appearance & Language", "Tema chiaro, scuro e lingua app", "Light, dark theme, and app language", Icons.Default.Settings, "settings-cat-appearance"),
    STYLUS("Scrittura & Stilo", "Writing & Stylus", "Pressione, stabilizzatore, tasti stilo", "Pressure, stabilizer, stylus buttons", Icons.Default.Edit, "settings-cat-stylus"),
    EDITOR("Editor & Toolbar", "Editor & Toolbar", "Strumenti, forme e pagine", "Tools, shapes, and pages", Icons.Default.Build, "settings-cat-editor"),
    AUDIO("Audio", "Audio", "Qualità registrazione e trascrizione", "Recording quality and transcription", Icons.Default.PlayArrow, "settings-cat-audio"),
    PRIVACY("Privacy & Sicurezza", "Privacy & Security", "Blocco app, biometria, timeout", "App lock, biometrics, timeout", Icons.Default.Lock, "settings-cat-privacy"),
    TRANSFER("Backup & Trasferimento", "Backup & Transfer", "Backup .vgbackup, auto-backup, .vgdoc", ".vgbackup, auto-backup, .vgdoc", Icons.Default.Share, "settings-cat-transfer"),
    AI_STUDIO("AI Studio", "AI Studio", "Gemini, OpenRouter, Ollama (opt-in)", "Gemini, OpenRouter, Ollama (opt-in)", Icons.Default.Star, "settings-cat-ai"),
    ABOUT("Info app", "About", "Versione VGnotes, guida e privacy", "VGnotes version, guide, and privacy", Icons.Default.Info, "settings-cat-about"),
    ;

    @Composable
    fun localizedTitle(): String = l10n(titleIt, titleEn)

    @Composable
    fun localizedSubtitle(): String = l10n(subtitleIt, subtitleEn)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
    onBack: () -> Unit,
    holdDelayMs: Int = 500,
    onHoldDelayChange: (Int) -> Unit = {},
    autoAddPage: Boolean = false,
    onAutoAddPageChange: (Boolean) -> Unit = {},
    toolbarItems: List<ToolbarItemConfig> = ToolbarConfigCodec.defaults(),
    onToolbarItemsChange: (List<ToolbarItemConfig>) -> Unit = {},
    pressureGamma: Float = 1.0f,
    onPressureGammaChange: (Float) -> Unit = {},
    velocityFallback: Boolean = false,
    onVelocityFallbackChange: (Boolean) -> Unit = {},
    stylusPrimaryAction: String = "ERASER",
    onStylusPrimaryActionChange: (String) -> Unit = {},
    stylusSecondaryAction: String = "NONE",
    onStylusSecondaryActionChange: (String) -> Unit = {},
    stylusPrimaryKeyCode: Int = 0,
    onStylusPrimaryKeyCodeChange: (Int) -> Unit = {},
    stylusSecondaryKeyCode: Int = 0,
    onStylusSecondaryKeyCodeChange: (Int) -> Unit = {},
    stylusHasPressure: Boolean = false,
    stylusHasTilt: Boolean = false,
    stylusHasButtons: Boolean = false,
    stabilizerStrength: Float = 0f,
    onStabilizerStrengthChange: (Float) -> Unit = {},
    arcMenuActions: List<ArcMenuAction> = ArcMenuConfigCodec.defaults(),
    onArcMenuActionsChange: (List<ArcMenuAction>) -> Unit = {},
    fingerDrawingEnabled: Boolean = false,
    onFingerDrawingEnabledChange: (Boolean) -> Unit = {},
    audioQuality: AudioQuality = AudioQuality.STANDARD_96,
    onAudioQualityChange: (AudioQuality) -> Unit = {},
    audioVoiceCleanup: Boolean = true,
    onAudioVoiceCleanupChange: (Boolean) -> Unit = {},
    audioTapFilter: Boolean = true,
    onAudioTapFilterChange: (Boolean) -> Unit = {},
    audioNoiseGate: Boolean = false,
    onAudioNoiseGateChange: (Boolean) -> Unit = {},
    audioVoiceBoost: Boolean = true,
    onAudioVoiceBoostChange: (Boolean) -> Unit = {},
    audioStrokeHighlightEnabled: Boolean = true,
    onAudioStrokeHighlightEnabledChange: (Boolean) -> Unit = {},
    audioAutoTranscribe: Boolean = false,
    onAudioAutoTranscribeChange: (Boolean) -> Unit = {},
    audioTranscriptLanguage: TranscriptLanguage = TranscriptLanguage.ITALIAN,
    onAudioTranscriptLanguageChange: (TranscriptLanguage) -> Unit = {},
    audioWhisperModel: WhisperModelOption = WhisperModelOption.FASTCONFORMER_EU,
    onAudioWhisperModelChange: (WhisperModelOption) -> Unit = {},
    whisperModelsState: WhisperModelsUiState = WhisperModelsUiState(),
    onDownloadWhisperModel: (WhisperModelOption) -> Unit = {},
    onCancelWhisperDownload: () -> Unit = {},
    onDeleteWhisperModel: (WhisperModelOption) -> Unit = {},
    onDeleteOrphanedWhisperModels: () -> Unit = {},
    audioStorageBytes: Long = 0L,
    audioTrackCount: Int = 0,
    savedAudioRecordings: List<SavedAudioRecordingItem> = emptyList(),
    onOpenAudioDocument: (String) -> Unit = {},
    onDeleteSavedAudioRecording: (docId: String, trackId: String) -> Unit = { _, _ -> },
    onShareSavedAudioRecording: (SavedAudioRecordingItem, SavedAudioShareOption) -> Unit = { _, _ -> },
    onShareMultipleSavedAudioRecordings: (List<SavedAudioRecordingItem>, Boolean) -> Unit = { _, _ -> },
    appVersion: String = "0.2.1",
    exportableNotes: List<Pair<String, String>> = emptyList(),
    onImportNoteFile: () -> Unit = {},
    onExportNoteAsVgDoc: (docId: String, title: String) -> Unit = { _, _ -> },
    backupUiState: BackupUiState = BackupUiState(),
    onStartCreateBackup: (includeAudio: Boolean, password: String?) -> Unit = { _, _ -> },
    onStartShareCloudBackup: (includeAudio: Boolean, password: String?) -> Unit = { _, _ -> },
    onPickRestoreBackup: () -> Unit = {},
    onSubmitRestorePassword: (String) -> Unit = {},
    onConfirmRestoreBackup: (BackupRestoreMode) -> Unit = {},
    onDismissRestoreFlow: () -> Unit = {},
    onPickAutoBackupFolder: () -> Unit = {},
    onClearAutoBackupFolder: () -> Unit = {},
    onAutoBackupIntervalChange: (AutoBackupInterval) -> Unit = {},
    onAutoBackupIncludeAudioChange: (Boolean) -> Unit = {},
    onRunAutoBackupNow: () -> Unit = {},
    onDismissBackupBanner: () -> Unit = {},
    webDavUiState: WebDavUiState = WebDavUiState(),
    onSaveAndTestWebDav: (url: String, username: String, serverPassword: String?, backupPassword: String?) -> Unit = { _, _, _, _ -> },
    onClearWebDav: () -> Unit = {},
    onWebDavAutoIntervalChange: (AutoBackupInterval) -> Unit = {},
    onWebDavIncludeAudioChange: (Boolean) -> Unit = {},
    onUploadWebDavNow: () -> Unit = {},
    onListWebDavBackups: () -> Unit = {},
    onDismissWebDavList: () -> Unit = {},
    onDownloadAndRestoreWebDav: (RemoteBackupFile) -> Unit = {},
    privacyUiState: PrivacyUiState = PrivacyUiState(),
    onToggleAppLock: (Boolean) -> Unit = {},
    onAppLockTimeoutChange: (AppLockTimeout) -> Unit = {},
    onFlagSecureChange: (Boolean) -> Unit = {},
    hwrUiState: HwrUiState = HwrUiState(),
    onHwrAutoIndexChange: (Boolean) -> Unit = {},
    onHwrLanguageChange: (String) -> Unit = {},
    onDownloadHwrLanguage: (String) -> Unit = {},
    onCancelHwrDownload: (String) -> Unit = {},
    onDeleteHwrLanguage: (String) -> Unit = {},
    onReindexAllNotes: () -> Unit = {},
    aiStudioUiState: AiStudioSettingsUiState = AiStudioSettingsUiState(),
    onSaveAndTestAiStudio: (providerId: String, model: String, customBaseUrl: String, newApiKey: String?, supportsVision: Boolean) -> Unit = { _, _, _, _, _ -> },
    onSaveAiStudioOnly: (providerId: String, model: String, customBaseUrl: String, newApiKey: String?, supportsVision: Boolean) -> Unit = { _, _, _, _, _ -> },
    onClearAiApiKey: (providerId: String) -> Unit = {},
    onResetAiConsent: () -> Unit = {},
    onFetchAiModels: (providerId: String, customBaseUrl: String, draftApiKey: String?) -> Unit = { _, _, _ -> },
    onAiWebServiceChange: (String) -> Unit = {},
    onAiCustomWebUrlChange: (String) -> Unit = {},
    onAiResponseStyleChange: (String) -> Unit = {},
    onClearAiWebCookies: () -> Unit = {},
    onOpenOnboardingGuide: () -> Unit = {},
    updateUiState: AppUpdateUiState = AppUpdateUiState(),
    onAutoCheckUpdatesChange: (Boolean) -> Unit = {},
    onCheckUpdatesNow: () -> Unit = {},
    onInstallUpdateNow: () -> Unit = {},
    onCancelUpdateDownload: () -> Unit = {},
) {
    var selectedCategory by remember { mutableStateOf(SettingsCategory.APPEARANCE) }
    var showExportPicker by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                    title = {
                        Text(
                            text = stringResource(R.string.settings_title),
                            fontWeight = FontWeight.SemiBold,
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.settings_back),
                            )
                        }
                    },
                )
                HorizontalDivider(color = VgTheme.colors.border)
            }
        },
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize(),
        ) {
            val isWideTablet = maxWidth >= 720.dp

            val detailContent: @Composable () -> Unit = {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 780.dp)
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 22.dp, vertical = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Text(
                            text = selectedCategory.localizedTitle(),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = selectedCategory.localizedSubtitle(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(2.dp))

                        when (selectedCategory) {
                            SettingsCategory.APPEARANCE -> {
                                SettingsCard(title = stringResource(R.string.settings_theme)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        ThemeMode.entries.forEach { mode ->
                                            val selected = themeMode == mode
                                            Surface(
                                                shape = RoundedCornerShape(14.dp),
                                                color = if (selected) {
                                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                                } else {
                                                    VgTheme.colors.tonal
                                                },
                                                border = BorderStroke(
                                                    if (selected) 1.5.dp else 1.dp,
                                                    if (selected) MaterialTheme.colorScheme.primary else VgTheme.colors.border,
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .selectable(
                                                        selected = selected,
                                                        onClick = { onThemeModeChange(mode) },
                                                        role = Role.RadioButton,
                                                    ),
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(12.dp),
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                                ) {
                                                    ThemePreviewSwatch(mode)
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        RadioButton(selected = selected, onClick = null)
                                                        Spacer(Modifier.width(4.dp))
                                                        Text(
                                                            text = stringResource(themeLabel(mode)),
                                                            style = MaterialTheme.typography.labelLarge,
                                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                // Selettore Lingua (Android 13+ LocaleManager nativo)
                                val langCtx = LocalContext.current
                                val currentAppLang = com.notebelle.core.designsystem.locale.VgLocaleState.language
                                    ?: remember(langCtx) { readCurrentAppLanguage(langCtx) }
                                SettingsCard(title = l10n("Lingua dell'app", "App language")) {
                                    Text(
                                        text = l10n(
                                            "Scegli la lingua dell'interfaccia. L'impostazione si applica subito a tutta l'app.",
                                            "Choose the interface language. Changes apply immediately across the entire app.",
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        listOf(
                                            AppLanguage.SYSTEM to l10n("Sistema", "System"),
                                            AppLanguage.ITALIAN to "Italiano",
                                            AppLanguage.ENGLISH to "English",
                                        ).forEach { (lang, label) ->
                                            val selected = currentAppLang == lang
                                            Surface(
                                                onClick = {
                                                    applyAppLocale(langCtx, lang)
                                                },
                                                shape = RoundedCornerShape(12.dp),
                                                color = if (selected) MaterialTheme.colorScheme.primaryContainer else VgTheme.colors.tonal,
                                                border = BorderStroke(
                                                    if (selected) 1.5.dp else 1.dp,
                                                    if (selected) MaterialTheme.colorScheme.primary else VgTheme.colors.border,
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("settings-lang-${lang.name.lowercase()}"),
                                            ) {
                                                Box(
                                                    modifier = Modifier.padding(vertical = 11.dp),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Text(
                                                        text = label,
                                                        style = MaterialTheme.typography.labelLarge,
                                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            SettingsCategory.STYLUS -> {
                                SettingsCard(title = stringResource(R.string.settings_stylus_title)) {
                                    PenAdvancedSettingsPanel(
                                        pressureGamma = pressureGamma,
                                        onPressureGammaChange = onPressureGammaChange,
                                        velocityFallback = velocityFallback,
                                        onVelocityFallbackChange = onVelocityFallbackChange,
                                        stylusPrimaryAction = stylusPrimaryAction,
                                        onStylusPrimaryActionChange = onStylusPrimaryActionChange,
                                        stylusSecondaryAction = stylusSecondaryAction,
                                        onStylusSecondaryActionChange = onStylusSecondaryActionChange,
                                        stylusPrimaryKeyCode = stylusPrimaryKeyCode,
                                        onStylusPrimaryKeyCodeChange = onStylusPrimaryKeyCodeChange,
                                        stylusSecondaryKeyCode = stylusSecondaryKeyCode,
                                        onStylusSecondaryKeyCodeChange = onStylusSecondaryKeyCodeChange,
                                        stylusHasPressure = stylusHasPressure,
                                        stylusHasTilt = stylusHasTilt,
                                        stylusHasButtons = stylusHasButtons,
                                        stabilizerStrength = stabilizerStrength,
                                        onStabilizerStrengthChange = onStabilizerStrengthChange,
                                        arcMenuActions = arcMenuActions,
                                        onArcMenuActionsChange = onArcMenuActionsChange,
                                        fingerDrawingEnabled = fingerDrawingEnabled,
                                        onFingerDrawingEnabledChange = onFingerDrawingEnabledChange,
                                    )
                                }
                                SettingsCard(title = l10n("Ricerca & Scrittura a mano (HWR)", "Search & Handwriting (HWR)")) {
                                    HwrSettingsContent(
                                        state = hwrUiState,
                                        onAutoIndexChange = onHwrAutoIndexChange,
                                        onSelectLanguage = onHwrLanguageChange,
                                        onDownloadLanguage = onDownloadHwrLanguage,
                                        onCancelDownloadLanguage = onCancelHwrDownload,
                                        onDeleteLanguage = onDeleteHwrLanguage,
                                        onReindexAllNotes = onReindexAllNotes,
                                    )
                                }
                            }

                            SettingsCategory.EDITOR -> {
                                SettingsCard(title = stringResource(R.string.settings_hold_delay)) {
                                    var draftDelay by remember(holdDelayMs) { mutableStateOf(holdDelayMs.toFloat()) }
                                    Text(
                                        text = stringResource(R.string.settings_hold_delay_hint),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Slider(
                                            value = draftDelay,
                                            onValueChange = { draftDelay = it },
                                            onValueChangeFinished = {
                                                val snapped = (kotlin.math.round(draftDelay / 50f) * 50f).toInt().coerceIn(200, 1500)
                                                draftDelay = snapped.toFloat()
                                                onHoldDelayChange(snapped)
                                            },
                                            valueRange = 200f..1500f,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = VgTheme.colors.tonal,
                                        ) {
                                            Text(
                                                text = stringResource(R.string.settings_hold_delay_value, draftDelay / 1000f),
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                            )
                                        }
                                    }
                                }
                                SettingsCard(title = stringResource(R.string.settings_pages_title)) {
                                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(text = stringResource(R.string.settings_auto_add_page), fontWeight = FontWeight.Medium)
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = stringResource(R.string.settings_auto_add_page_hint),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Switch(checked = autoAddPage, onCheckedChange = onAutoAddPageChange)
                                    }
                                }
                                SettingsCard(title = stringResource(R.string.settings_toolbar_title)) {
                                    val normalizedToolbar = ToolbarConfigCodec.normalize(toolbarItems)
                                    val visibleCount = normalizedToolbar.count { it.visible }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = stringResource(R.string.settings_toolbar_hint),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.weight(1f),
                                        )
                                        TextButton(
                                            onClick = { onToolbarItemsChange(ToolbarConfigCodec.defaults()) },
                                            modifier = Modifier.testTag("toolbar-reset"),
                                        ) {
                                            Text(stringResource(R.string.settings_toolbar_reset))
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    normalizedToolbar.forEachIndexed { index, item ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            IconButton(
                                                onClick = { onToolbarItemsChange(ToolbarConfigCodec.move(normalizedToolbar, item.action, -1)) },
                                                enabled = index > 0,
                                                modifier = Modifier.testTag("toolbar-up-${item.action.name}"),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.KeyboardArrowUp,
                                                    contentDescription = stringResource(R.string.settings_penbox_up),
                                                )
                                            }
                                            IconButton(
                                                onClick = { onToolbarItemsChange(ToolbarConfigCodec.move(normalizedToolbar, item.action, 1)) },
                                                enabled = index < normalizedToolbar.lastIndex,
                                                modifier = Modifier.testTag("toolbar-down-${item.action.name}"),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.KeyboardArrowDown,
                                                    contentDescription = stringResource(R.string.settings_penbox_down),
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = stringResource(toolbarActionLabel(item.action)),
                                                style = MaterialTheme.typography.bodyLarge,
                                                modifier = Modifier.weight(1f),
                                            )
                                            Switch(
                                                checked = item.visible,
                                                enabled = !item.visible || visibleCount > 1,
                                                onCheckedChange = { checked ->
                                                    onToolbarItemsChange(ToolbarConfigCodec.setVisible(normalizedToolbar, item.action, checked))
                                                },
                                                modifier = Modifier.testTag("toolbar-toggle-${item.action.name}"),
                                            )
                                        }
                                    }
                                }
                            }

                            SettingsCategory.AUDIO -> {
                                AudioSettingsContent(
                                    audioQuality = audioQuality,
                                    onAudioQualityChange = onAudioQualityChange,
                                    audioVoiceCleanup = audioVoiceCleanup,
                                    onAudioVoiceCleanupChange = onAudioVoiceCleanupChange,
                                    audioTapFilter = audioTapFilter,
                                    onAudioTapFilterChange = onAudioTapFilterChange,
                                    audioNoiseGate = audioNoiseGate,
                                    onAudioNoiseGateChange = onAudioNoiseGateChange,
                                    audioVoiceBoost = audioVoiceBoost,
                                    onAudioVoiceBoostChange = onAudioVoiceBoostChange,
                                    audioStrokeHighlightEnabled = audioStrokeHighlightEnabled,
                                    onAudioStrokeHighlightEnabledChange = onAudioStrokeHighlightEnabledChange,
                                    audioAutoTranscribe = audioAutoTranscribe,
                                    onAudioAutoTranscribeChange = onAudioAutoTranscribeChange,
                                    audioTranscriptLanguage = audioTranscriptLanguage,
                                    onAudioTranscriptLanguageChange = onAudioTranscriptLanguageChange,
                                    audioWhisperModel = audioWhisperModel,
                                    onAudioWhisperModelChange = onAudioWhisperModelChange,
                                    whisperModelsState = whisperModelsState,
                                    onDownloadWhisperModel = onDownloadWhisperModel,
                                    onCancelWhisperDownload = onCancelWhisperDownload,
                                    onDeleteWhisperModel = onDeleteWhisperModel,
                                    onDeleteOrphanedWhisperModels = onDeleteOrphanedWhisperModels,
                                    audioStorageBytes = audioStorageBytes,
                                    audioTrackCount = audioTrackCount,
                                    savedAudioRecordings = savedAudioRecordings,
                                    onOpenAudioDocument = onOpenAudioDocument,
                                    onDeleteSavedAudioRecording = onDeleteSavedAudioRecording,
                                    onShareSavedAudioRecording = onShareSavedAudioRecording,
                                    onShareMultipleSavedAudioRecordings = onShareMultipleSavedAudioRecordings,
                                )
                            }

                            SettingsCategory.PRIVACY -> {
                                PrivacySettingsSection(
                                    state = privacyUiState,
                                    onToggleAppLock = onToggleAppLock,
                                    onAppLockTimeoutChange = onAppLockTimeoutChange,
                                    onFlagSecureChange = onFlagSecureChange,
                                )
                            }

                            SettingsCategory.TRANSFER -> {
                                BackupSettingsSection(
                                    state = backupUiState,
                                    audioStorageBytes = audioStorageBytes,
                                    audioTrackCount = audioTrackCount,
                                    onStartCreateBackup = onStartCreateBackup,
                                    onStartShareCloudBackup = onStartShareCloudBackup,
                                    onPickRestoreBackup = onPickRestoreBackup,
                                    onSubmitRestorePassword = onSubmitRestorePassword,
                                    onConfirmRestoreBackup = onConfirmRestoreBackup,
                                    onDismissRestoreFlow = onDismissRestoreFlow,
                                    onPickAutoBackupFolder = onPickAutoBackupFolder,
                                    onClearAutoBackupFolder = onClearAutoBackupFolder,
                                    onAutoBackupIntervalChange = onAutoBackupIntervalChange,
                                    onAutoBackupIncludeAudioChange = onAutoBackupIncludeAudioChange,
                                    onRunAutoBackupNow = onRunAutoBackupNow,
                                    onDismissBackupBanner = onDismissBackupBanner,
                                    webDavState = webDavUiState,
                                    onSaveAndTestWebDav = onSaveAndTestWebDav,
                                    onClearWebDav = onClearWebDav,
                                    onWebDavAutoIntervalChange = onWebDavAutoIntervalChange,
                                    onWebDavIncludeAudioChange = onWebDavIncludeAudioChange,
                                    onUploadWebDavNow = onUploadWebDavNow,
                                    onListWebDavBackups = onListWebDavBackups,
                                    onDismissWebDavList = onDismissWebDavList,
                                    onDownloadAndRestoreWebDav = onDownloadAndRestoreWebDav,
                                )
                                SettingsCard(title = stringResource(R.string.settings_notes_transfer_title)) {
                                    Text(
                                        text = stringResource(R.string.settings_notes_transfer_hint),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Spacer(Modifier.height(14.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        FilledTonalButton(
                                            onClick = onImportNoteFile,
                                            modifier = Modifier.weight(1f).testTag("settings-import-note"),
                                        ) {
                                            Text(stringResource(R.string.settings_import_note_button))
                                        }
                                        OutlinedButton(
                                            onClick = { showExportPicker = true },
                                            enabled = exportableNotes.isNotEmpty(),
                                            modifier = Modifier.weight(1f).testTag("settings-export-note"),
                                        ) {
                                            Text(stringResource(R.string.settings_export_note_button))
                                        }
                                    }
                                }
                            }

                            SettingsCategory.AI_STUDIO -> {
                                AiStudioSettingsContent(
                                    state = aiStudioUiState,
                                    onSaveAndTest = onSaveAndTestAiStudio,
                                    onSaveOnly = onSaveAiStudioOnly,
                                    onClearApiKey = onClearAiApiKey,
                                    onResetConsent = onResetAiConsent,
                                    onFetchModels = onFetchAiModels,
                                    onWebServiceChange = onAiWebServiceChange,
                                    onCustomWebUrlChange = onAiCustomWebUrlChange,
                                    onResponseStyleChange = onAiResponseStyleChange,
                                    onClearWebAiCookies = onClearAiWebCookies,
                                )
                            }

                            SettingsCategory.ABOUT -> {
                                SettingsCard(title = "VGnotes") {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                                    ) {
                                        VgLogoMark(size = 64.dp)
                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text(
                                                text = "VGnotes",
                                                style = MaterialTheme.typography.titleLarge,
                                                fontWeight = FontWeight.Bold,
                                            )
                                            Text(
                                                text = l10n("Versione $appVersion", "Version $appVersion"),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                                            ) {
                                                Text(
                                                    text = l10n(
                                                        "100% locale e offline · nessuna telemetria",
                                                        "100% local & offline · zero telemetry",
                                                    ),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                )
                                            }
                                        }
                                    }
                                    Spacer(Modifier.height(14.dp))
                                    HorizontalDivider(color = VgTheme.colors.border)
                                    Spacer(Modifier.height(12.dp))
                                    Text(
                                        text = l10n("Formati supportati", "Supported formats"),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = l10n(
                                            "Backup completo .vgbackup (con cifratura AES-256 opzionale) · Note .vgdoc (.nbdoc) · Librerie .vglib e .excalidrawlib · Import StarNote (.note) · PDF vettoriale e annotazioni · Registrazioni audio .m4a sincronizzate ai tratti.",
                                            "Full .vgbackup (optional AES-256 encryption) · .vgdoc notes · .vglib & .excalidrawlib libraries · StarNote (.note) import · Vector PDF & annotations · Stroke-synced .m4a audio recordings.",
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Spacer(Modifier.height(14.dp))
                                    HorizontalDivider(color = VgTheme.colors.border)
                                    Spacer(Modifier.height(12.dp))
                                    FilledTonalButton(
                                        onClick = onOpenOnboardingGuide,
                                        modifier = Modifier.testTag("settings-open-onboarding"),
                                    ) {
                                        Text(l10n("Rivedi guida iniziale interattiva", "Replay interactive intro guide"))
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        text = l10n(
                                            "Open-source con licenza GNU GPLv3 · Copyright © 2026 pacale",
                                            "Open-source under GNU GPLv3 · Copyright © 2026 pacale",
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                SettingsCard(title = l10n("Aggiornamenti", "Updates")) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(end = 12.dp),
                                        ) {
                                            Text(
                                                text = l10n(
                                                    "Controllo automatico aggiornamenti",
                                                    "Automatic update checks",
                                                ),
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                            )
                                            Text(
                                                text = l10n(
                                                    "Verifica una volta al giorno e scarica gli aggiornamenti direttamente dentro VGnotes (nessun dato inviato).",
                                                    "Checks once a day and downloads updates directly inside VGnotes (no personal data sent).",
                                                ),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Switch(
                                            checked = updateUiState.autoCheckEnabled,
                                            onCheckedChange = onAutoCheckUpdatesChange,
                                            modifier = Modifier.testTag("settings-auto-updates-toggle"),
                                        )
                                    }
                                    Spacer(Modifier.height(12.dp))
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        FilledTonalButton(
                                            onClick = onCheckUpdatesNow,
                                            enabled = !updateUiState.isChecking && !updateUiState.isDownloading,
                                            modifier = Modifier.testTag("settings-check-updates"),
                                        ) {
                                            Text(
                                                if (updateUiState.isChecking) {
                                                    l10n("Verifica in corso…", "Checking…")
                                                } else {
                                                    l10n("Cerca aggiornamenti", "Check for updates")
                                                },
                                            )
                                        }
                                    }
                                    if (updateUiState.isChecking) {
                                        Spacer(Modifier.height(10.dp))
                                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                    }
                                    val availableTag = updateUiState.availableTag
                                    if (!availableTag.isNullOrBlank()) {
                                        Spacer(Modifier.height(12.dp))
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(12.dp),
                                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                val sizeMb = updateUiState.apkSizeBytes?.let {
                                                    String.format(Locale.US, " · %.1f MB", it / (1024.0 * 1024.0))
                                                }.orEmpty()
                                                Text(
                                                    text = l10n(
                                                        "Nuova versione disponibile: $availableTag$sizeMb",
                                                        "New version available: $availableTag$sizeMb",
                                                    ),
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                )
                                                if (updateUiState.availableNotes.isNotBlank()) {
                                                    Text(
                                                        text = updateUiState.availableNotes.take(360),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                        maxLines = 6,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                                if (updateUiState.isDownloading) {
                                                    val pct = (updateUiState.downloadProgress * 100f).toInt().coerceIn(0, 100)
                                                    if (updateUiState.downloadProgress >= 0f) {
                                                        LinearProgressIndicator(
                                                            progress = { updateUiState.downloadProgress.coerceIn(0f, 1f) },
                                                            modifier = Modifier.fillMaxWidth(),
                                                        )
                                                        Text(
                                                            text = l10n("Download in corso… $pct%", "Downloading… $pct%"),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                        )
                                                    } else {
                                                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                                        Text(
                                                            text = l10n("Download in corso…", "Downloading…"),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                        )
                                                    }
                                                    OutlinedButton(onClick = onCancelUpdateDownload) {
                                                        Text(l10n("Annulla download", "Cancel download"))
                                                    }
                                                } else {
                                                    Button(onClick = onInstallUpdateNow) {
                                                        Text(l10n("Aggiorna ora", "Update now"))
                                                    }
                                                }
                                            }
                                        }
                                    } else if (!updateUiState.statusMessage.isNullOrBlank()) {
                                        Spacer(Modifier.height(10.dp))
                                        Text(
                                            text = updateUiState.statusMessage,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (updateUiState.isError) {
                                                MaterialTheme.colorScheme.error
                                            } else {
                                                MaterialTheme.colorScheme.primary
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (isWideTablet) {
                Row(modifier = Modifier.fillMaxSize()) {
                    // Colonna sinistra fissa con le 6 categorie
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .width(256.dp)
                            .fillMaxHeight(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            SettingsCategory.entries.forEach { cat ->
                                val active = selectedCategory == cat
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (active) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                                    } else {
                                        Color.Transparent
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { selectedCategory = cat }
                                        .testTag(cat.tag),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Icon(
                                            imageVector = cat.icon,
                                            contentDescription = null,
                                            tint = if (active) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = cat.localizedTitle(),
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                                color = if (active) {
                                                    MaterialTheme.colorScheme.onPrimaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.onSurface
                                                },
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = cat.localizedSubtitle(),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    VerticalDivider(color = VgTheme.colors.border)
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        detailContent()
                    }
                }
            } else {
                // Modalità verticale: barra scorrevole di categorie in alto + contenuto sotto
                Column(modifier = Modifier.fillMaxSize()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SettingsCategory.entries.forEach { cat ->
                                val active = selectedCategory == cat
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = if (active) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        VgTheme.colors.tonal
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (active) MaterialTheme.colorScheme.primary else VgTheme.colors.border,
                                    ),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(20.dp))
                                        .clickable { selectedCategory = cat }
                                        .testTag(cat.tag),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(
                                            imageVector = cat.icon,
                                            contentDescription = null,
                                            tint = if (active) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = cat.localizedTitle(),
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                            color = if (active) {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = VgTheme.colors.border)
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        detailContent()
                    }
                }
            }
        }
    }

    if (showExportPicker) {
        AlertDialog(
            onDismissRequest = { showExportPicker = false },
            shape = RoundedCornerShape(20.dp),
            title = { Text(stringResource(R.string.settings_export_pick_note_title)) },
            text = {
                if (exportableNotes.isEmpty()) {
                    Text(stringResource(R.string.settings_export_no_notes))
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        exportableNotes.forEach { (docId, title) ->
                            Surface(
                                onClick = {
                                    showExportPicker = false
                                    onExportNoteAsVgDoc(docId, title)
                                },
                                shape = RoundedCornerShape(12.dp),
                                color = VgTheme.colors.tonal,
                                border = BorderStroke(1.dp, VgTheme.colors.border),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = title.ifBlank { docId },
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showExportPicker = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun AudioSettingsContent(
    audioQuality: AudioQuality,
    onAudioQualityChange: (AudioQuality) -> Unit,
    audioVoiceCleanup: Boolean,
    onAudioVoiceCleanupChange: (Boolean) -> Unit,
    audioTapFilter: Boolean,
    onAudioTapFilterChange: (Boolean) -> Unit,
    audioNoiseGate: Boolean,
    onAudioNoiseGateChange: (Boolean) -> Unit,
    audioVoiceBoost: Boolean,
    onAudioVoiceBoostChange: (Boolean) -> Unit,
    audioStrokeHighlightEnabled: Boolean,
    onAudioStrokeHighlightEnabledChange: (Boolean) -> Unit,
    audioAutoTranscribe: Boolean,
    onAudioAutoTranscribeChange: (Boolean) -> Unit,
    audioTranscriptLanguage: TranscriptLanguage,
    onAudioTranscriptLanguageChange: (TranscriptLanguage) -> Unit,
    audioWhisperModel: WhisperModelOption,
    onAudioWhisperModelChange: (WhisperModelOption) -> Unit,
    whisperModelsState: WhisperModelsUiState,
    onDownloadWhisperModel: (WhisperModelOption) -> Unit,
    onCancelWhisperDownload: () -> Unit,
    onDeleteWhisperModel: (WhisperModelOption) -> Unit,
    onDeleteOrphanedWhisperModels: () -> Unit,
    audioStorageBytes: Long,
    audioTrackCount: Int,
    savedAudioRecordings: List<SavedAudioRecordingItem>,
    onOpenAudioDocument: (String) -> Unit,
    onDeleteSavedAudioRecording: (docId: String, trackId: String) -> Unit,
    onShareSavedAudioRecording: (SavedAudioRecordingItem, SavedAudioShareOption) -> Unit,
    onShareMultipleSavedAudioRecordings: (List<SavedAudioRecordingItem>, Boolean) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var hasMicPermission by remember(context) {
        mutableStateOf(
            context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED,
        )
    }
    DisposableEffect(lifecycleOwner, context) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                hasMicPermission = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }
    var estimateMinutes by remember { mutableStateOf(60) }
    var showSavedList by remember(savedAudioRecordings.isNotEmpty()) { mutableStateOf(savedAudioRecordings.isNotEmpty()) }
    var multiSelectMode by remember { mutableStateOf(false) }
    var selectedTrackKeys by remember { mutableStateOf(emptySet<String>()) }
    var deleteCandidate by remember { mutableStateOf<SavedAudioRecordingItem?>(null) }
    var shareCandidate by remember { mutableStateOf<SavedAudioRecordingItem?>(null) }

    // Anteprima audio rapida direttamente dalla lista registrazioni salvate
    var playingTrackId by remember { mutableStateOf<String?>(null) }
    var previewPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var previewEnhancer by remember { mutableStateOf<LoudnessEnhancer?>(null) }
    var previewEq by remember { mutableStateOf<Equalizer?>(null) }

    fun stopPreview() {
        runCatching { previewEnhancer?.release() }
        runCatching { previewEq?.release() }
        runCatching { previewPlayer?.stop() }
        runCatching { previewPlayer?.release() }
        previewEnhancer = null
        previewEq = null
        previewPlayer = null
        playingTrackId = null
    }

    fun togglePreview(item: SavedAudioRecordingItem) {
        if (playingTrackId == item.trackId) {
            stopPreview()
            return
        }
        stopPreview()
        val f = File(item.filePath)
        if (!f.exists()) return
        runCatching {
            val mp = MediaPlayer().apply {
                setDataSource(f.absolutePath)
                prepare()
                setOnCompletionListener { stopPreview() }
            }
            previewPlayer = mp
            if (audioVoiceBoost) {
                runCatching {
                    previewEnhancer = LoudnessEnhancer(mp.audioSessionId).apply {
                        setTargetGain(600)
                        enabled = true
                    }
                }
                runCatching {
                    previewEq = Equalizer(0, mp.audioSessionId).apply {
                        val minLv = bandLevelRange[0].toInt()
                        val maxLv = bandLevelRange[1].toInt()
                        for (band in 0 until numberOfBands.toInt()) {
                            val b = band.toShort()
                            val hz = getCenterFreq(b) / 1000
                            val delta = when {
                                hz < 160 -> -300
                                hz in 900..4000 -> 250
                                else -> 0
                            }
                            setBandLevel(b, delta.coerceIn(minLv, maxLv).toShort())
                        }
                        enabled = true
                    }
                }
            }
            mp.start()
            playingTrackId = item.trackId
        }.onFailure {
            stopPreview()
        }
    }

    DisposableEffect(Unit) {
        onDispose { stopPreview() }
    }

    SettingsCard(title = l10n("Qualità registrazione AAC (.m4a)", "AAC recording quality (.m4a)")) {
        Text(
            text = l10n(
                "Scegli il bilanciamento tra nitidezza della voce e spazio occupato per le lezioni registrate.",
                "Choose the balance between voice clarity and storage size for recorded lectures.",
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val options = listOf(
                Triple(
                    AudioQuality.VOICE_64,
                    l10n("Voce leggera · 64 kbps", "Light voice · 64 kbps"),
                    l10n("~28 MB / ora · ideale per lezioni lunghe", "~28 MB / hour · ideal for long lectures"),
                ),
                Triple(
                    AudioQuality.STANDARD_96,
                    l10n("Standard · 96 kbps (Consigliata)", "Standard · 96 kbps (Recommended)"),
                    l10n("~42 MB / ora · ottima chiarezza in aula", "~42 MB / hour · crisp classroom clarity"),
                ),
                Triple(
                    AudioQuality.HIGH_128,
                    l10n("Alta fedeltà · 128 kbps", "High fidelity · 128 kbps"),
                    l10n("~56 MB / ora · massima nitidezza", "~56 MB / hour · maximum clarity"),
                ),
            )
            options.forEach { (quality, title, desc) ->
                val selected = audioQuality == quality
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else VgTheme.colors.tonal,
                    border = BorderStroke(
                        if (selected) 1.5.dp else 1.dp,
                        if (selected) MaterialTheme.colorScheme.primary else VgTheme.colors.border,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectable(
                            selected = selected,
                            onClick = { onAudioQualityChange(quality) },
                            role = Role.RadioButton,
                        )
                        .testTag("audio-quality-${quality.name}"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selected, onClick = null)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            )
                            Text(
                                text = desc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = VgTheme.colors.border)
        Spacer(Modifier.height(10.dp))
        // Stima peso compatta in una sola fascia
        val presets = listOf(15 to "15m", 30 to "30m", 60 to "1h", 120 to "2h", 180 to "3h")
        val estimatedBytes = ((audioQuality.bitrateBps / 8.0) * estimateMinutes * 60.0 * 1.02).toLong()
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = l10n("Stima", "Estimate"),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                presets.forEach { (mins, label) ->
                    val active = estimateMinutes == mins
                    Surface(
                        onClick = { estimateMinutes = mins },
                        shape = RoundedCornerShape(10.dp),
                        color = if (active) MaterialTheme.colorScheme.primaryContainer else VgTheme.colors.tonal,
                        border = BorderStroke(
                            1.dp,
                            if (active) MaterialTheme.colorScheme.primary else VgTheme.colors.border,
                        ),
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
            ) {
                Text(
                    text = "~${formatBytes(estimatedBytes)}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                )
            }
        }
    }

    SettingsCard(title = l10n("Pulizia audio e chiarezza voce", "Audio cleanup and voice clarity")) {
        AudioCleanupToggleRow(
            title = l10n("Profilo voce e riduzione rumore hardware", "Voice profile and hardware noise reduction"),
            subtitle = l10n(
                "Attiva profilo microfono vocale, NoiseSuppressor e controllo automatico volume (AGC) del tablet durante la registrazione.",
                "Enables the tablet's voice mic profile, NoiseSuppressor, and automatic gain control (AGC) while recording.",
            ),
            checked = audioVoiceCleanup,
            onCheckedChange = onAudioVoiceCleanupChange,
            tag = "settings-audio-voice-cleanup",
        )
        HorizontalDivider(color = VgTheme.colors.border, modifier = Modifier.padding(vertical = 10.dp))
        AudioCleanupToggleRow(
            title = l10n("Filtro anti-ticchettio pennino", "Stylus tap-noise filter"),
            subtitle = l10n(
                "Passa-alto a 130 Hz + limitatore colpi secchi in tempo reale: attenua i tocchi della punta sul vetro e gli urti sul banco.",
                "130 Hz high-pass filter + real-time transient limiter: reduces stylus taps on glass and desk bumps.",
            ),
            checked = audioTapFilter,
            onCheckedChange = onAudioTapFilterChange,
            tag = "settings-audio-tap-filter",
        )
        HorizontalDivider(color = VgTheme.colors.border, modifier = Modifier.padding(vertical = 10.dp))
        AudioCleanupToggleRow(
            title = l10n("Attenuazione brusio nei silenzi (Noise Gate)", "Silence noise reduction (Noise Gate)"),
            subtitle = l10n(
                "Abbassa gradualmente fruscio, ventole e brusio d'aula nelle pause tra una frase e l'altra.",
                "Gently attenuates hiss, fans, and classroom background noise during pauses between sentences.",
            ),
            checked = audioNoiseGate,
            onCheckedChange = onAudioNoiseGateChange,
            tag = "settings-audio-noise-gate",
        )
        HorizontalDivider(color = VgTheme.colors.border, modifier = Modifier.padding(vertical = 10.dp))
        AudioCleanupToggleRow(
            title = l10n("Boost chiarezza voce in ascolto (+6 dB)", "Playback voice clarity boost (+6 dB)"),
            subtitle = l10n(
                "Applica LoudnessEnhancer e una leggera equalizzazione vocale in riproduzione (vale anche sulle registrazioni già salvate).",
                "Applies LoudnessEnhancer and gentle vocal EQ during playback (also works on already saved recordings).",
            ),
            checked = audioVoiceBoost,
            onCheckedChange = onAudioVoiceBoostChange,
            tag = "settings-audio-voice-boost",
        )
        HorizontalDivider(color = VgTheme.colors.border, modifier = Modifier.padding(vertical = 10.dp))
        AudioCleanupToggleRow(
            title = l10n("Evidenzia tratti coordinati all'audio", "Highlight audio-synced strokes"),
            subtitle = l10n(
                "Mostra un riquadro arancione sui tratti scritti in quel momento durante la riproduzione audio (disattivabile anche a metà schermo).",
                "Shows an orange highlight on strokes written at that moment during playback (also toggleable in split view).",
            ),
            checked = audioStrokeHighlightEnabled,
            onCheckedChange = onAudioStrokeHighlightEnabledChange,
            tag = "settings-audio-stroke-highlight",
        )
    }

    SettingsCard(title = l10n("Trascrizione vocale offline", "Offline speech transcription")) {
        Text(
            text = l10n(
                "Trascrivi le lezioni 100% offline anche a schermo spento. Scegli tu quale modello scaricare: FastConformer EU è il più veloce e leggero, Parakeet TDT Ultra offre qualità top con ottima velocità, Whisper Small gestisce 99 lingue e aule rumorose.",
                "Transcribe lectures 100% offline even with the screen off. Choose which model to download: FastConformer EU is the fastest and lightest, Parakeet TDT Ultra offers top quality at high speed, and Whisper Small handles 99 languages and noisy rooms.",
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WhisperModelOption.entries.forEach { model ->
                val installedBytes = whisperModelsState.installedSizesById[model.id] ?: 0L
                val isInstalled = installedBytes > 0L
                val isDownloading = whisperModelsState.downloadingModelId == model.id
                val isSelected = audioWhisperModel == model
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f) else VgTheme.colors.tonal,
                    border = BorderStroke(
                        if (isSelected) 1.5.dp else 1.dp,
                        if (isSelected) MaterialTheme.colorScheme.primary else VgTheme.colors.border,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onAudioWhisperModelChange(model) }
                        .testTag("settings-whisper-model-${model.id}"),
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            RadioButton(selected = isSelected, onClick = { onAudioWhisperModelChange(model) })
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = model.displayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                )
                                Text(
                                    text = if (isInstalled) {
                                        l10n(
                                            "Scaricato (${formatBytes(installedBytes)}) · ${model.subtitle}",
                                            "Downloaded (${formatBytes(installedBytes)}) · ${model.subtitle}",
                                        )
                                    } else {
                                        "~${model.approxSizeMb} MB · ${model.subtitle}"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            when {
                                isDownloading -> {
                                    TextButton(onClick = onCancelWhisperDownload) {
                                        Text(l10n("Annulla", "Cancel"), style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                                isInstalled -> {
                                    var confirmDeleteWhisper by remember { mutableStateOf(false) }
                                    IconButton(
                                        onClick = { confirmDeleteWhisper = true },
                                        modifier = Modifier.size(32.dp),
                                    ) {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = l10n("Elimina modello", "Delete model"),
                                            tint = MaterialTheme.colorScheme.error.copy(alpha = 0.85f),
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    if (confirmDeleteWhisper) {
                                        AlertDialog(
                                            onDismissRequest = { confirmDeleteWhisper = false },
                                            title = {
                                                Text(
                                                    l10n(
                                                        "Elimina modello ${model.displayName}?",
                                                        "Delete ${model.displayName} model?",
                                                    ),
                                                )
                                            },
                                            text = {
                                                Text(
                                                    l10n(
                                                        "Verranno liberati ${formatBytes(installedBytes)}. Potrai riscaricarlo in qualsiasi momento.",
                                                        "This will free ${formatBytes(installedBytes)}. You can re-download it anytime.",
                                                    ),
                                                )
                                            },
                                            confirmButton = {
                                                TextButton(
                                                    onClick = {
                                                        confirmDeleteWhisper = false
                                                        onDeleteWhisperModel(model)
                                                    },
                                                ) {
                                                    Text(l10n("Elimina", "Delete"), color = MaterialTheme.colorScheme.error)
                                                }
                                            },
                                            dismissButton = {
                                                TextButton(onClick = { confirmDeleteWhisper = false }) { Text(l10n("Annulla", "Cancel")) }
                                            },
                                        )
                                    }
                                }
                                else -> {
                                    Surface(
                                        onClick = {
                                            onAudioWhisperModelChange(model)
                                            onDownloadWhisperModel(model)
                                        },
                                        enabled = whisperModelsState.downloadingModelId == null,
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        modifier = Modifier.testTag("settings-whisper-download-${model.id}"),
                                    ) {
                                        Text(
                                            text = l10n("Scarica", "Download"),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        )
                                    }
                                }
                            }
                        }
                        if (isDownloading) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "${whisperModelsState.downloadLabel} (${(whisperModelsState.downloadProgress * 100).toInt()}%)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.height(4.dp))
                            LinearProgressIndicator(
                                progress = { whisperModelsState.downloadProgress.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
        if (whisperModelsState.orphanedBytes > 0L || whisperModelsState.orphanedNames.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth().testTag("settings-whisper-orphans"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = l10n(
                                "Vecchi modelli non più usati (${formatBytes(whisperModelsState.orphanedBytes)})",
                                "Old unused models (${formatBytes(whisperModelsState.orphanedBytes)})",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Text(
                            text = whisperModelsState.orphanedNames.joinToString(", "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f),
                        )
                    }
                    TextButton(onClick = onDeleteOrphanedWhisperModels) {
                        Text(l10n("Pulisci", "Clean up"), color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        if (!whisperModelsState.downloadError.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = l10n(
                    "Errore download: ${whisperModelsState.downloadError}",
                    "Download error: ${whisperModelsState.downloadError}",
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = VgTheme.colors.border)
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = l10n("Lingua predefinita", "Default language"),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TranscriptLanguage.entries.forEach { lang ->
                    val active = audioTranscriptLanguage == lang
                    Surface(
                        onClick = { onAudioTranscriptLanguageChange(lang) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (active) MaterialTheme.colorScheme.primaryContainer else VgTheme.colors.tonal,
                        border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else VgTheme.colors.border),
                        modifier = Modifier.testTag("settings-transcript-lang-${lang.name}"),
                    ) {
                        Text(
                            text = lang.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = VgTheme.colors.border)
        Spacer(Modifier.height(10.dp))
        AudioCleanupToggleRow(
            title = l10n("Trascrivi automaticamente a fine registrazione", "Auto-transcribe when recording ends"),
            subtitle = l10n(
                "Se disattivato (consigliato), puoi trascrivere su richiesta le singole lezioni. Funziona solo se hai scaricato un modello.",
                "When off (recommended), you can transcribe individual lectures on demand. Requires a downloaded model.",
            ),
            checked = audioAutoTranscribe,
            onCheckedChange = onAudioAutoTranscribeChange,
            tag = "settings-audio-auto-transcribe",
        )
    }

    SettingsCard(title = l10n("Spazio e permessi audio", "Audio storage and permissions")) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable(enabled = savedAudioRecordings.isNotEmpty()) { showSavedList = !showSavedList }
                .padding(vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(l10n("Registrazioni salvate", "Saved recordings"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text(
                    text = if (audioTrackCount == 1) {
                        l10n("1 traccia audio locale", "1 local audio track")
                    } else {
                        l10n("$audioTrackCount tracce audio locali", "$audioTrackCount local audio tracks")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (savedAudioRecordings.isNotEmpty()) {
                    Surface(
                        onClick = {
                            if (!showSavedList) showSavedList = true
                            multiSelectMode = !multiSelectMode
                            if (!multiSelectMode) selectedTrackKeys = emptySet()
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = if (multiSelectMode) MaterialTheme.colorScheme.primaryContainer else VgTheme.colors.tonal,
                        border = BorderStroke(1.dp, if (multiSelectMode) MaterialTheme.colorScheme.primary else VgTheme.colors.border),
                        modifier = Modifier.testTag("settings-saved-audio-multiselect"),
                    ) {
                        Text(
                            text = if (multiSelectMode) l10n("Fine", "Done") else l10n("Seleziona", "Select"),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (multiSelectMode) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        )
                    }
                }
                Surface(shape = RoundedCornerShape(10.dp), color = VgTheme.colors.tonal) {
                    Text(
                        text = formatBytes(audioStorageBytes),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
                if (savedAudioRecordings.isNotEmpty()) {
                    Icon(
                        imageVector = if (showSavedList) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = if (showSavedList) {
                            l10n("Nascondi registrazioni", "Hide recordings")
                        } else {
                            l10n("Mostra registrazioni", "Show recordings")
                        },
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (savedAudioRecordings.isEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = l10n(
                    "Nessuna registrazione presente. Avvia il microfono da una nota per registrare audio sincronizzato ai tratti.",
                    "No recordings yet. Tap the microphone inside a note to record audio synced to your strokes.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (showSavedList) {
            if (multiSelectMode) {
                val selectedItems = savedAudioRecordings.filter { "${it.documentId}:${it.trackId}" in selectedTrackKeys }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextButton(
                        onClick = {
                            selectedTrackKeys = if (selectedTrackKeys.size == savedAudioRecordings.size) {
                                emptySet()
                            } else {
                                savedAudioRecordings.mapTo(mutableSetOf()) { "${it.documentId}:${it.trackId}" }
                            }
                        },
                    ) {
                        Text(
                            if (selectedTrackKeys.size == savedAudioRecordings.size) {
                                l10n("Deseleziona tutto", "Deselect all")
                            } else {
                                l10n("Seleziona tutto", "Select all")
                            },
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Button(
                        onClick = {
                            if (selectedItems.isNotEmpty()) {
                                onShareMultipleSavedAudioRecordings(selectedItems, true)
                                multiSelectMode = false
                                selectedTrackKeys = emptySet()
                            }
                        },
                        enabled = selectedItems.isNotEmpty(),
                        modifier = Modifier.testTag("settings-saved-audio-share-selected"),
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(l10n("Condividi (${selectedItems.size})", "Share (${selectedItems.size})"))
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.testTag("settings-saved-audio-list"),
            ) {
                savedAudioRecordings.forEach { item ->
                    val key = "${item.documentId}:${item.trackId}"
                    val isChecked = key in selectedTrackKeys
                    val isPlaying = playingTrackId == item.trackId
                    val dateLabel = remember(item.createdAtMs) {
                        if (item.createdAtMs > 0L) {
                            SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date(item.createdAtMs))
                        } else ""
                    }
                    val durLabel = formatAudioDuration(item.durationMs)
                    val noteFallback = l10n("Nota", "Note")
                    val markersSuffix = l10n("seg.", "marks")
                    val transcribedSuffix = l10n("trascritto", "transcribed")
                    val metaLine = buildString {
                        append(item.documentTitle.ifBlank { noteFallback })
                        if (durLabel.isNotBlank()) append(" · $durLabel")
                        append(" · ${formatBytes(item.sizeBytes)}")
                        if (dateLabel.isNotBlank()) append(" · $dateLabel")
                        if (item.markerCount > 0) append(" · ${item.markerCount} $markersSuffix")
                        if (item.hasTranscript) append(" · $transcribedSuffix")
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = when {
                            isChecked || isPlaying -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                            else -> VgTheme.colors.tonal
                        },
                        border = BorderStroke(
                            1.dp,
                            if (isChecked || isPlaying) MaterialTheme.colorScheme.primary else VgTheme.colors.border,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (multiSelectMode) {
                                    Modifier.clickable {
                                        selectedTrackKeys = if (isChecked) selectedTrackKeys - key else selectedTrackKeys + key
                                    }
                                } else {
                                    Modifier
                                },
                            )
                            .testTag("saved-audio-item-${item.trackId}"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (multiSelectMode) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = { checked ->
                                        selectedTrackKeys = if (checked) selectedTrackKeys + key else selectedTrackKeys - key
                                    },
                                )
                            } else {
                                Surface(
                                    onClick = { togglePreview(item) },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isPlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, if (isPlaying) MaterialTheme.colorScheme.primary else VgTheme.colors.border),
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        if (isPlaying) {
                                            Box(
                                                modifier = Modifier
                                                    .size(11.dp)
                                                    .clip(RoundedCornerShape(2.dp))
                                                    .background(MaterialTheme.colorScheme.onPrimary),
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Default.PlayArrow,
                                                contentDescription = l10n("Ascolta", "Play"),
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.trackTitle.ifBlank { l10n("Registrazione audio", "Audio recording") },
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = metaLine,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (!multiSelectMode) {
                                Surface(
                                    onClick = { shareCandidate = item },
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                                    modifier = Modifier.testTag("saved-audio-share-${item.trackId}"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Share,
                                            contentDescription = l10n("Condividi", "Share"),
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Text(
                                            text = l10n("Condividi", "Share"),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                                if (item.documentId.isNotBlank()) {
                                    Surface(
                                        onClick = {
                                            stopPreview()
                                            onOpenAudioDocument(item.documentId)
                                        },
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, VgTheme.colors.border),
                                    ) {
                                        Text(
                                            text = l10n("Apri nota", "Open note"),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { deleteCandidate = item },
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = l10n("Elimina registrazione", "Delete recording"),
                                        tint = MaterialTheme.colorScheme.error.copy(alpha = 0.85f),
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = VgTheme.colors.border)
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(l10n("Permesso microfono", "Microphone permission"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text(
                    text = if (hasMicPermission) {
                        l10n(
                            "Attivo · pronto per registrare in primo piano e in background",
                            "Granted · ready to record in foreground and background",
                        )
                    } else {
                        l10n(
                            "Verrà richiesto automaticamente al primo avvio di una registrazione",
                            "Will be requested automatically the first time you start recording",
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    shareCandidate?.let { target ->
        AlertDialog(
            onDismissRequest = { shareCandidate = null },
            title = { Text(l10n("Condividi \"${target.trackTitle}\"", "Share \"${target.trackTitle}\"")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = l10n(
                            "Formati universali apribili su qualsiasi dispositivo senza VGnotes:",
                            "Universal formats playable on any device without VGnotes:",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = {
                            shareCandidate = null
                            onShareSavedAudioRecording(target, SavedAudioShareOption.AUDIO_ONLY)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(l10n("Condividi audio (.m4a)", "Share audio (.m4a)")) }
                    if (target.hasTranscript) {
                        FilledTonalButton(
                            onClick = {
                                shareCandidate = null
                                onShareSavedAudioRecording(target, SavedAudioShareOption.TRANSCRIPT_ONLY)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(l10n("Solo trascrizione (.txt)", "Transcript only (.txt)")) }
                        FilledTonalButton(
                            onClick = {
                                shareCandidate = null
                                onShareSavedAudioRecording(target, SavedAudioShareOption.AUDIO_AND_TRANSCRIPT)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(l10n("Audio (.m4a) + trascrizione (.txt)", "Audio (.m4a) + transcript (.txt)")) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { shareCandidate = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    deleteCandidate?.let { target ->
        val noteTitle = target.documentTitle.ifBlank { l10n("Nota", "Note") }
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text(l10n("Elimina registrazione", "Delete recording")) },
            text = {
                Text(
                    l10n(
                        "Vuoi eliminare \"${target.trackTitle}\" (${formatBytes(target.sizeBytes)}) dalla nota \"$noteTitle\"?",
                        "Delete \"${target.trackTitle}\" (${formatBytes(target.sizeBytes)}) from \"$noteTitle\"?",
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (playingTrackId == target.trackId) stopPreview()
                        onDeleteSavedAudioRecording(target.documentId, target.trackId)
                        deleteCandidate = null
                    },
                ) {
                    Text(l10n("Elimina", "Delete"), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun AudioCleanupToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag),
        )
    }
}

private fun formatAudioDuration(ms: Long): String {
    if (ms <= 0L) return ""
    val totalSec = (ms / 1000L).toInt()
    val hours = totalSec / 3600
    val mins = (totalSec % 3600) / 60
    val secs = totalSec % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> String.format(Locale.ITALY, "%.1f KB", bytes / 1024.0)
    bytes < 1024L * 1024L * 1024L -> String.format(Locale.ITALY, "%.1f MB", bytes / (1024.0 * 1024.0))
    else -> String.format(Locale.ITALY, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
}

@Composable
private fun ThemePreviewSwatch(mode: ThemeMode) {
    val modifier = Modifier
        .fillMaxWidth()
        .height(34.dp)
        .clip(RoundedCornerShape(8.dp))
        .border(1.dp, VgTheme.colors.border, RoundedCornerShape(8.dp))
    when (mode) {
        ThemeMode.LIGHT -> Box(modifier = modifier.background(PaperLight)) {
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 8.dp)
                    .size(width = 24.dp, height = 6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(InkBlue),
            )
        }
        ThemeMode.DARK -> Box(modifier = modifier.background(PaperDark)) {
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 8.dp)
                    .size(width = 24.dp, height = 6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color(0xFF8FB8E8)),
            )
        }
        ThemeMode.AUTO -> Box(
            modifier = modifier.background(
                Brush.horizontalGradient(listOf(PaperLight, PaperLight, PaperDark, PaperDark)),
            ),
        )
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, VgTheme.colors.border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}

private fun toolbarActionLabel(action: ToolbarAction): Int = when (action) {
    ToolbarAction.PEN -> R.string.tool_pen
    ToolbarAction.PENCIL -> R.string.tool_pencil
    ToolbarAction.HIGHLIGHTER -> R.string.tool_highlighter
    ToolbarAction.ERASER -> R.string.tool_eraser
    ToolbarAction.SELECT -> R.string.tool_select
    ToolbarAction.TEXT -> R.string.tool_text
    ToolbarAction.IMAGE -> R.string.tool_image
    ToolbarAction.IMPORT_PDF -> R.string.tool_import_pdf
    ToolbarAction.SHAPE -> R.string.tool_shape
    ToolbarAction.RULER -> R.string.tool_ruler
    ToolbarAction.LASER -> R.string.tool_laser
    ToolbarAction.TAPE -> R.string.tool_tape
    ToolbarAction.PEN_BOX -> R.string.tool_pen_box
    ToolbarAction.AI_STUDIO -> R.string.tool_ai_studio
    ToolbarAction.UNDO -> R.string.tool_undo
    ToolbarAction.REDO -> R.string.tool_redo
}

private fun themeLabel(mode: ThemeMode): Int = when (mode) {
    ThemeMode.LIGHT -> R.string.settings_theme_light
    ThemeMode.DARK -> R.string.settings_theme_dark
    ThemeMode.AUTO -> R.string.settings_theme_auto
}
