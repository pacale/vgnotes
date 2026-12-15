package com.notebelle.app.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.notebelle.core.designsystem.theme.ThemeMode
import com.notebelle.core.model.AppLockTimeout
import com.notebelle.core.model.ArcMenuAction
import com.notebelle.core.model.ArcMenuConfigCodec
import com.notebelle.core.model.AudioQuality
import com.notebelle.core.model.AutoBackupInterval
import com.notebelle.core.model.BackupRestoreMode
import com.notebelle.core.model.RemoteBackupFile
import com.notebelle.core.model.ToolbarConfigCodec
import com.notebelle.core.model.ToolbarItemConfig
import com.notebelle.core.model.TranscriptLanguage
import com.notebelle.core.model.WhisperModelOption
import com.notebelle.core.model.l10nText
import com.notebelle.feature.editor.EditorRoute
import com.notebelle.feature.home.HomeRoute
import com.notebelle.feature.search.SearchRoute
import com.notebelle.feature.settings.AiStudioSettingsUiState
import com.notebelle.feature.settings.BackupUiState
import com.notebelle.feature.settings.HwrUiState
import com.notebelle.feature.settings.PrivacyUiState
import com.notebelle.feature.settings.SavedAudioRecordingItem
import com.notebelle.feature.settings.SavedAudioShareOption
import com.notebelle.feature.settings.SettingsScreen
import com.notebelle.feature.settings.WebDavUiState
import com.notebelle.feature.settings.WhisperModelsUiState

object Routes {
    const val HOME = "home"
    const val EDITOR = "editor/{documentId}?obj={obj}&x={x}&y={y}&pdfUri={pdfUri}&trackId={trackId}&audioMs={audioMs}&searchQ={searchQ}&searchSrc={searchSrc}"
    const val SETTINGS = "settings"
    const val SEARCH = "search"

    fun editor(documentId: String): String = "editor/$documentId"

    fun editorWithPdf(documentId: String, pdfUri: String): String =
        "editor/$documentId?pdfUri=${android.net.Uri.encode(pdfUri)}"

    fun editorLink(documentId: String, objectId: String?, x: Float?, y: Float?): String =
        "editor/$documentId?obj=${objectId.orEmpty()}&x=${x ?: ""}&y=${y ?: ""}"

    fun editorAudio(documentId: String, trackId: String, audioMs: Long, searchQ: String = ""): String =
        "editor/$documentId?trackId=${android.net.Uri.encode(trackId)}&audioMs=$audioMs&searchQ=${android.net.Uri.encode(searchQ)}"

    fun editorSearch(documentId: String, query: String, source: String): String =
        "editor/$documentId?searchQ=${android.net.Uri.encode(query)}&searchSrc=${android.net.Uri.encode(source)}"
}

@Composable
fun NoteBelleNavHost(
    navController: NavHostController,
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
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
    onRequestBiometricAuth: (title: String, subtitle: String, onSuccess: () -> Unit) -> Unit = { _, _, ok -> ok() },
    lockedDocumentIds: Set<String> = emptySet(),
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
    updateUiState: com.notebelle.feature.settings.AppUpdateUiState = com.notebelle.feature.settings.AppUpdateUiState(),
    onAutoCheckUpdatesChange: (Boolean) -> Unit = {},
    onCheckUpdatesNow: () -> Unit = {},
    onInstallUpdateNow: () -> Unit = {},
    onCancelUpdateDownload: () -> Unit = {},
    onSplitDocumentChanged: (String?) -> Unit = {},
) {
    NavHost(navController = navController, startDestination = Routes.HOME) {
        composable(Routes.HOME) {
            HomeRoute(
                onOpenDocument = { documentId -> navController.navigate(Routes.editor(documentId)) },
                onOpenDocumentWithPdf = { documentId, pdfUri -> navController.navigate(Routes.editorWithPdf(documentId, pdfUri)) },
                onOpenSearch = { navController.navigate(Routes.SEARCH) },
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                onRequestBiometricAuth = onRequestBiometricAuth,
            )
        }
        composable(
            Routes.EDITOR,
            arguments = listOf(
                navArgument("documentId") { type = NavType.StringType },
                navArgument("obj") { type = NavType.StringType; defaultValue = "" },
                navArgument("x") { type = NavType.StringType; defaultValue = "" },
                navArgument("y") { type = NavType.StringType; defaultValue = "" },
                navArgument("pdfUri") { type = NavType.StringType; defaultValue = "" },
                navArgument("trackId") { type = NavType.StringType; defaultValue = "" },
                navArgument("audioMs") { type = NavType.StringType; defaultValue = "" },
                navArgument("searchQ") { type = NavType.StringType; defaultValue = "" },
                navArgument("searchSrc") { type = NavType.StringType; defaultValue = "" },
            ),
        ) { backStackEntry ->
            val documentId = backStackEntry.arguments?.getString("documentId").orEmpty()
            val obj = backStackEntry.arguments?.getString("obj").orEmpty().ifEmpty { null }
            val x = backStackEntry.arguments?.getString("x")?.toFloatOrNull()
            val y = backStackEntry.arguments?.getString("y")?.toFloatOrNull()
            val pdfUri = backStackEntry.arguments?.getString("pdfUri").orEmpty().ifEmpty { null }
            val trackId = backStackEntry.arguments?.getString("trackId").orEmpty().ifEmpty { null }
            val audioMs = backStackEntry.arguments?.getString("audioMs")?.toLongOrNull()
            val searchQ = backStackEntry.arguments?.getString("searchQ").orEmpty().ifEmpty { null }
            val searchSrc = backStackEntry.arguments?.getString("searchSrc").orEmpty().ifEmpty { null }
            EditorRoute(
                documentId = documentId,
                onBack = { navController.popBackStack() },
                onOpenLink = { targetDocId, targetObjectId, targetX, targetY ->
                    val route = Routes.editorLink(targetDocId, targetObjectId, targetX, targetY)
                    if (targetDocId in lockedDocumentIds) {
                        onRequestBiometricAuth(
                            l10nText(it = "Nota bloccata", en = "Locked note"),
                            l10nText(it = "Autenticati per aprire la nota collegata", en = "Authenticate to open the linked note"),
                        ) {
                            navController.navigate(route)
                        }
                    } else {
                        navController.navigate(route)
                    }
                },
                initialObjectId = obj,
                initialX = x,
                initialY = y,
                initialPdfUri = pdfUri,
                initialTrackId = trackId,
                initialAudioMs = audioMs,
                initialTranscriptQuery = searchQ,
                initialSearchSource = searchSrc,
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                onSplitDocumentChanged = onSplitDocumentChanged,
            )
        }
        composable(Routes.SEARCH) {
            SearchRoute(
                onOpenDocument = { documentId -> navController.navigate(Routes.editor(documentId)) },
                onOpenDocumentWithSearch = { docId, query, source ->
                    if (query.isNotBlank()) {
                        navController.navigate(Routes.editorSearch(docId, query, source))
                    } else {
                        navController.navigate(Routes.editor(docId))
                    }
                },
                onOpenTranscript = { docId, trackId, audioMs, query ->
                    navController.navigate(Routes.editorAudio(docId, trackId, audioMs, query))
                },
                onBack = { navController.popBackStack() },
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                themeMode = themeMode,
                onThemeModeChange = onThemeModeChange,
                onBack = { navController.popBackStack() },
                holdDelayMs = holdDelayMs,
                onHoldDelayChange = onHoldDelayChange,
                autoAddPage = autoAddPage,
                onAutoAddPageChange = onAutoAddPageChange,
                toolbarItems = toolbarItems,
                onToolbarItemsChange = onToolbarItemsChange,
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
                onOpenAudioDocument = { docId ->
                    if (docId in lockedDocumentIds) {
                        onRequestBiometricAuth(
                            l10nText(it = "Nota protetta", en = "Protected note"),
                            l10nText(it = "Autenticati per aprire la nota collegata a questa registrazione", en = "Authenticate to open the note linked to this recording"),
                        ) {
                            navController.navigate(Routes.editor(docId))
                        }
                    } else {
                        navController.navigate(Routes.editor(docId))
                    }
                },
                onDeleteSavedAudioRecording = onDeleteSavedAudioRecording,
                onShareSavedAudioRecording = onShareSavedAudioRecording,
                onShareMultipleSavedAudioRecordings = onShareMultipleSavedAudioRecordings,
                appVersion = appVersion,
                exportableNotes = exportableNotes,
                onImportNoteFile = onImportNoteFile,
                onExportNoteAsVgDoc = onExportNoteAsVgDoc,
                backupUiState = backupUiState,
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
                webDavUiState = webDavUiState,
                onSaveAndTestWebDav = onSaveAndTestWebDav,
                onClearWebDav = onClearWebDav,
                onWebDavAutoIntervalChange = onWebDavAutoIntervalChange,
                onWebDavIncludeAudioChange = onWebDavIncludeAudioChange,
                onUploadWebDavNow = onUploadWebDavNow,
                onListWebDavBackups = onListWebDavBackups,
                onDismissWebDavList = onDismissWebDavList,
                onDownloadAndRestoreWebDav = onDownloadAndRestoreWebDav,
                privacyUiState = privacyUiState,
                onToggleAppLock = onToggleAppLock,
                onAppLockTimeoutChange = onAppLockTimeoutChange,
                onFlagSecureChange = onFlagSecureChange,
                hwrUiState = hwrUiState,
                onHwrAutoIndexChange = onHwrAutoIndexChange,
                onHwrLanguageChange = onHwrLanguageChange,
                onDownloadHwrLanguage = onDownloadHwrLanguage,
                onCancelHwrDownload = onCancelHwrDownload,
                onDeleteHwrLanguage = onDeleteHwrLanguage,
                onReindexAllNotes = onReindexAllNotes,
                aiStudioUiState = aiStudioUiState,
                onSaveAndTestAiStudio = onSaveAndTestAiStudio,
                onSaveAiStudioOnly = onSaveAiStudioOnly,
                onClearAiApiKey = onClearAiApiKey,
                onResetAiConsent = onResetAiConsent,
                onFetchAiModels = onFetchAiModels,
                onAiWebServiceChange = onAiWebServiceChange,
                onAiCustomWebUrlChange = onAiCustomWebUrlChange,
                onAiResponseStyleChange = onAiResponseStyleChange,
                onClearAiWebCookies = onClearAiWebCookies,
                onOpenOnboardingGuide = onOpenOnboardingGuide,
                updateUiState = updateUiState,
                onAutoCheckUpdatesChange = onAutoCheckUpdatesChange,
                onCheckUpdatesNow = onCheckUpdatesNow,
                onInstallUpdateNow = onInstallUpdateNow,
                onCancelUpdateDownload = onCancelUpdateDownload,
            )
        }
    }
}
