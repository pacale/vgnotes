package com.notebelle.app

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.notebelle.app.navigation.NoteBelleNavHost
import com.notebelle.app.navigation.Routes
import com.notebelle.app.security.BiometricAuthHelper
import com.notebelle.app.security.PrivacyLockOverlay
import com.notebelle.core.data.AppPreferences
import com.notebelle.core.data.OrganizationRepository
import com.notebelle.core.data.backup.AutoBackupOutcome
import com.notebelle.core.data.backup.AutoBackupRunner
import com.notebelle.core.data.backup.AutoBackupScheduler
import com.notebelle.core.data.backup.VgBackupManager
import com.notebelle.core.designsystem.locale.l10n
import com.notebelle.core.designsystem.theme.NoteBelleTheme
import com.notebelle.core.designsystem.theme.ThemeMode
import com.notebelle.core.model.AppLockTimeout
import com.notebelle.core.model.ArcMenuConfigCodec
import com.notebelle.core.model.AutoBackupInterval
import com.notebelle.core.model.BackupInspectResult
import com.notebelle.core.model.BackupManifest
import com.notebelle.core.model.BackupRestoreMode
import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.NoteCoverStyle
import com.notebelle.core.model.PageLayoutMode
import com.notebelle.core.model.PaperColor
import com.notebelle.core.model.Template
import com.notebelle.core.model.ToolbarConfigCodec
import com.notebelle.core.model.l10nText
import dagger.hilt.android.AndroidEntryPoint
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject lateinit var prefs: AppPreferences
    @Inject lateinit var orgRepo: OrganizationRepository
    @Inject lateinit var docStore: com.notebelle.engine.document.DocumentStore
    @Inject lateinit var backupManager: VgBackupManager
    @Inject lateinit var autoBackupRunner: AutoBackupRunner
    @Inject lateinit var webDavRunner: com.notebelle.sync.WebDavBackupRunner

    private data class SettingsImportReport(
        val documentId: String?,
        val title: String,
        val format: String,
        val objectCount: Int,
        val notes: List<String>,
        val warnings: List<String>,
    )

    // Canale bufferizzato per aprire le note PDF da "Apri con VGnotes" senza mai
    // auto-cancellare un LaunchedEffect su ricomposizione.
    private val pendingNavRoutes = Channel<String>(capacity = Channel.BUFFERED)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cleanupStaleCacheFiles()
        handleIncomingPdfIntent(intent)
        // Legge il tema da SharedPreferences leggere (zero runBlocking DataStore sul Main Thread → cold start più veloce!)
        val startupPrefs = getSharedPreferences("vg_startup_cache", MODE_PRIVATE)
        val initialStoredTheme = startupPrefs.getString("theme_mode", "AUTO") ?: "AUTO"
        val initialAppLang = com.notebelle.core.designsystem.locale.syncLocaleState(this)
        enableEdgeToEdge()
        setContent {
            val activeAppLang = com.notebelle.core.designsystem.locale.VgLocaleState.language ?: initialAppLang
            val baseConfig = androidx.compose.ui.platform.LocalConfiguration.current
            val (localizedContext, localizedConfig) = androidx.compose.runtime.remember(activeAppLang, baseConfig) {
                com.notebelle.core.designsystem.locale.createLocalizedContextWrapper(this@MainActivity, activeAppLang)
            }
            val storedTheme by prefs.themeMode.collectAsStateWithLifecycle(initialValue = initialStoredTheme)
            LaunchedEffect(storedTheme) {
                if (startupPrefs.getString("theme_mode", null) != storedTheme) {
                    startupPrefs.edit().putString("theme_mode", storedTheme).apply()
                }
            }
            val themeMode = runCatching { ThemeMode.valueOf(storedTheme) }.getOrDefault(ThemeMode.AUTO)
            val toolbarPlacement by prefs.toolbarPlacement.collectAsStateWithLifecycle(initialValue = "TOP")
            val penBoxVisible by prefs.penBoxVisible.collectAsStateWithLifecycle(initialValue = false)
            val onboardingCompleted by prefs.onboardingCompleted.collectAsStateWithLifecycle(initialValue = null)
            var manualOnboardingOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
            var onboardingDemoDocId by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
            var onboardingDemoNotebookId by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
            val scope = rememberCoroutineScope()
            val holdDelayMs by prefs.holdDelayMs.collectAsStateWithLifecycle(initialValue = AppPreferences.DEFAULT_HOLD_DELAY_MS)
            // Fase 2: le Impostazioni modificano i preset dell'astuccio ATTIVO.
            val autoAddPage by prefs.autoAddPage.collectAsStateWithLifecycle(initialValue = false)
            val toolbarRaw by prefs.toolbarItemsJson.collectAsStateWithLifecycle(initialValue = "")
            val toolbarItems = androidx.compose.runtime.remember(toolbarRaw) {
                ToolbarConfigCodec.decode(toolbarRaw)
            }
            val pressureGamma by prefs.pressureGamma.collectAsStateWithLifecycle(initialValue = 1.0f)
            val velocityFallback by prefs.velocityFallback.collectAsStateWithLifecycle(initialValue = false)
            val stylusPrimaryAction by prefs.stylusPrimaryAction.collectAsStateWithLifecycle(initialValue = "ERASER")
            val stylusSecondaryAction by prefs.stylusSecondaryAction.collectAsStateWithLifecycle(initialValue = "NONE")
            val stylusPrimaryKeyCode by prefs.stylusPrimaryKeyCode.collectAsStateWithLifecycle(initialValue = 0)
            val stylusSecondaryKeyCode by prefs.stylusSecondaryKeyCode.collectAsStateWithLifecycle(initialValue = 0)
            val stylusHasPressure by prefs.stylusHasPressure.collectAsStateWithLifecycle(initialValue = false)
            val stylusHasTilt by prefs.stylusHasTilt.collectAsStateWithLifecycle(initialValue = false)
            val stylusHasButtons by prefs.stylusHasButtons.collectAsStateWithLifecycle(initialValue = false)
            val stabilizerStrength by prefs.stabilizerStrength.collectAsStateWithLifecycle(initialValue = 0f)
            val arcMenuRaw by prefs.arcMenuItemsCsv.collectAsStateWithLifecycle(initialValue = "")
            val arcMenuActions = androidx.compose.runtime.remember(arcMenuRaw) {
                ArcMenuConfigCodec.decode(arcMenuRaw)
            }
            val audioQualityRaw by prefs.audioQuality.collectAsStateWithLifecycle(initialValue = "STANDARD_96")
            val audioQuality = com.notebelle.core.model.AudioQuality.fromStored(audioQualityRaw)
            val audioVoiceCleanup by prefs.audioVoiceCleanup.collectAsStateWithLifecycle(initialValue = true)
            val audioTapFilter by prefs.audioTapFilter.collectAsStateWithLifecycle(initialValue = true)
            val audioNoiseGate by prefs.audioNoiseGate.collectAsStateWithLifecycle(initialValue = false)
            val audioVoiceBoost by prefs.audioVoiceBoost.collectAsStateWithLifecycle(initialValue = true)
            val audioStrokeHighlightEnabled by prefs.audioStrokeHighlightEnabled.collectAsStateWithLifecycle(initialValue = true)
            val audioAutoTranscribe by prefs.audioAutoTranscribe.collectAsStateWithLifecycle(initialValue = false)
            val audioTranscriptLangRaw by prefs.audioTranscriptLanguage.collectAsStateWithLifecycle(initialValue = "it")
            val audioTranscriptLanguage = com.notebelle.core.model.TranscriptLanguage.fromCode(audioTranscriptLangRaw)
            val audioWhisperModelRaw by prefs.audioWhisperModelId.collectAsStateWithLifecycle(initialValue = "base")
            val audioWhisperModel = com.notebelle.core.model.WhisperModelOption.fromId(audioWhisperModelRaw)
            val whisperDownloadState by com.notebelle.engine.audio.WhisperModelManager.state.collectAsStateWithLifecycle()
            val fingerDrawingEnabled by prefs.fingerDrawingEnabled.collectAsStateWithLifecycle(initialValue = false)
            val lastBackupAtMs by prefs.lastBackupAtMs.collectAsStateWithLifecycle(initialValue = 0L)
            val autoBackupFolderUri by prefs.autoBackupFolderUri.collectAsStateWithLifecycle(initialValue = "")
            val autoBackupFolderLabel by prefs.autoBackupFolderLabel.collectAsStateWithLifecycle(initialValue = "")
            val autoBackupIntervalDays by prefs.autoBackupIntervalDays.collectAsStateWithLifecycle(initialValue = 0)
            val autoBackupIncludeAudio by prefs.autoBackupIncludeAudio.collectAsStateWithLifecycle(initialValue = false)
            val lastAutoBackupAtMs by prefs.lastAutoBackupAtMs.collectAsStateWithLifecycle(initialValue = 0L)
            val lastAutoBackupError by prefs.lastAutoBackupError.collectAsStateWithLifecycle(initialValue = "")
            val appLockEnabled by prefs.appLockEnabled.collectAsStateWithLifecycle(initialValue = false)
            val appLockTimeoutMs by prefs.appLockTimeoutMs.collectAsStateWithLifecycle(initialValue = 0L)
            val flagSecureOnLocked by prefs.flagSecureOnLocked.collectAsStateWithLifecycle(initialValue = true)
            val aiProvider by prefs.aiProvider.collectAsStateWithLifecycle(initialValue = "GEMINI")
            val aiModel by prefs.aiModel.collectAsStateWithLifecycle(initialValue = "gemini-3.5-flash-lite")
            val aiCustomBaseUrl by prefs.aiCustomBaseUrl.collectAsStateWithLifecycle(initialValue = "")
            val aiEncApiKey by prefs.aiEncryptedApiKey.collectAsStateWithLifecycle(initialValue = "")
            val aiEncKeysByProvider by prefs.aiEncryptedApiKeysByProvider.collectAsStateWithLifecycle(initialValue = emptyMap())
            val aiModelsByProvider by prefs.aiModelsByProvider.collectAsStateWithLifecycle(initialValue = emptyMap())
            val aiSupportsVision by prefs.aiModelSupportsVision.collectAsStateWithLifecycle(initialValue = true)
            val aiConsentAccepted by prefs.aiConsentAccepted.collectAsStateWithLifecycle(initialValue = false)
            val aiWebService by prefs.aiWebService.collectAsStateWithLifecycle(initialValue = "API_CHAT")
            val aiCustomWebUrl by prefs.aiCustomWebUrl.collectAsStateWithLifecycle(initialValue = "")
            val aiResponseStyle by prefs.aiResponseStyle.collectAsStateWithLifecycle(initialValue = "BALANCED")
            var aiTesting by androidx.compose.runtime.remember { mutableStateOf(false) }
            var aiStatusMessage by androidx.compose.runtime.remember { mutableStateOf<String?>(null) }
            var aiErrorMessage by androidx.compose.runtime.remember { mutableStateOf<String?>(null) }
            var aiDiscoveredModels by androidx.compose.runtime.remember {
                mutableStateOf<List<com.notebelle.feature.settings.AiModelOptionUi>>(emptyList())
            }
            var aiDiscoveredProviderId by androidx.compose.runtime.remember { mutableStateOf("") }
            var aiLoadingModels by androidx.compose.runtime.remember { mutableStateOf(false) }
            var aiModelsError by androidx.compose.runtime.remember { mutableStateOf<String?>(null) }
            var isAppUnlocked by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
            var appLockError by androidx.compose.runtime.remember { mutableStateOf<String?>(null) }
            var lastBackgroundedAtMs by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(0L) }
            var lockedNoteNeedsReauth by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
            var lockedNoteError by androidx.compose.runtime.remember { mutableStateOf<String?>(null) }
            var savedAudioRecordings by androidx.compose.runtime.remember {
                mutableStateOf<List<com.notebelle.feature.settings.SavedAudioRecordingItem>>(emptyList())
            }
            var activeSplitDocId by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
            val appVersionName = androidx.compose.runtime.remember {
                BuildConfig.VERSION_NAME.ifBlank {
                    runCatching { packageManager.getPackageInfo(packageName, 0).versionName ?: "1.0.0-beta.2" }.getOrDefault("1.0.0-beta.2")
                }
            }
            val autoCheckUpdates by prefs.autoCheckUpdates.collectAsStateWithLifecycle(initialValue = true)
            val lastUpdateCheckMs by prefs.lastUpdateCheckMs.collectAsStateWithLifecycle(initialValue = 0L)
            val ignoredUpdateTag by prefs.ignoredUpdateTag.collectAsStateWithLifecycle(initialValue = "")
            var updateChecking by androidx.compose.runtime.remember { mutableStateOf(false) }
            var updateDownloading by androidx.compose.runtime.remember { mutableStateOf(false) }
            var updateDownloadProgress by androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
            var updateDownloadJob by androidx.compose.runtime.remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
            var pendingUpdateAfterInstallPerm by androidx.compose.runtime.remember {
                mutableStateOf<com.notebelle.core.data.update.AppReleaseInfo?>(null)
            }
            var availableUpdate by androidx.compose.runtime.remember {
                mutableStateOf<com.notebelle.core.data.update.AppReleaseInfo?>(null)
            }
            var showUpdateDialog by androidx.compose.runtime.remember { mutableStateOf(false) }
            var updateStatusMessage by androidx.compose.runtime.remember { mutableStateOf<String?>(null) }
            var updateStatusIsError by androidx.compose.runtime.remember { mutableStateOf(false) }
            var autoUpdateCheckTriggered by androidx.compose.runtime.remember { mutableStateOf(false) }

            fun launchApkInstaller(apkFile: File) {
                runCatching {
                    val uri = androidx.core.content.FileProvider.getUriForFile(
                        this@MainActivity,
                        "$packageName.fileprovider",
                        apkFile,
                    )
                    val installIntent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, "application/vnd.android.package-archive")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    startActivity(installIntent)
                }.onFailure { err ->
                    updateStatusMessage = l10nText(
                        it = "Impossibile avviare l'installer: ${err.message ?: "errore"}",
                        en = "Unable to launch installer: ${err.message ?: "error"}",
                    )
                    updateStatusIsError = true
                }
            }

            fun beginInAppUpdateDownload(rel: com.notebelle.core.data.update.AppReleaseInfo) {
                if (updateDownloading) return
                val apkUrl = rel.apkDownloadUrl
                if (apkUrl.isNullOrBlank()) {
                    updateStatusMessage = l10nText(
                        it = "Nessun APK disponibile per questa release.",
                        en = "No APK available for this release.",
                    )
                    updateStatusIsError = true
                    return
                }
                updateDownloading = true
                updateDownloadProgress = 0f
                updateStatusMessage = null
                updateStatusIsError = false
                updateDownloadJob = scope.launch {
                    val result = com.notebelle.core.data.update.GitHubUpdateChecker.downloadApk(
                        context = applicationContext,
                        apkUrl = apkUrl,
                        tagName = rel.tagName,
                        currentVersion = appVersionName,
                        onProgress = { prog ->
                            scope.launch(Dispatchers.Main.immediate) {
                                updateDownloadProgress = prog
                            }
                        },
                    )
                    updateDownloading = false
                    updateDownloadJob = null
                    result.onSuccess { apkFile ->
                        showUpdateDialog = false
                        launchApkInstaller(apkFile)
                    }.onFailure { err ->
                        updateStatusMessage = err.message ?: l10nText(
                            it = "Download aggiornamento non riuscito.",
                            en = "Update download failed.",
                        )
                        updateStatusIsError = true
                    }
                }
            }

            val unknownSourcesLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                contract = androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(),
            ) {
                val pending = pendingUpdateAfterInstallPerm
                pendingUpdateAfterInstallPerm = null
                if (pending != null && packageManager.canRequestPackageInstalls()) {
                    beginInAppUpdateDownload(pending)
                }
            }

            fun startInAppUpdate(rel: com.notebelle.core.data.update.AppReleaseInfo) {
                if (!packageManager.canRequestPackageInstalls()) {
                    pendingUpdateAfterInstallPerm = rel
                    android.widget.Toast.makeText(
                        this@MainActivity,
                        l10nText(
                            it = "Abilita \"Consenti da questa fonte\" per aggiornare VGnotes direttamente in-app",
                            en = "Enable \"Allow from this source\" to update VGnotes directly in-app",
                        ),
                        android.widget.Toast.LENGTH_LONG,
                    ).show()
                    val permIntent = Intent(
                        android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:$packageName"),
                    )
                    runCatching { unknownSourcesLauncher.launch(permIntent) }.onFailure {
                        pendingUpdateAfterInstallPerm = null
                        updateStatusMessage = l10nText(
                            it = "Impossibile aprire le impostazioni di installazione.",
                            en = "Unable to open install settings.",
                        )
                        updateStatusIsError = true
                    }
                    return
                }
                beginInAppUpdateDownload(rel)
            }

            fun cancelInAppUpdateDownload() {
                updateDownloadJob?.cancel()
                updateDownloadJob = null
                updateDownloading = false
                updateDownloadProgress = 0f
            }

            fun runUpdateCheck(manual: Boolean) {
                if (updateChecking || updateDownloading) return
                scope.launch {
                    updateChecking = true
                    if (manual) {
                        updateStatusMessage = null
                        updateStatusIsError = false
                    }
                    val res = com.notebelle.core.data.update.GitHubUpdateChecker.checkForUpdate(
                        currentVersion = appVersionName,
                        includePrereleases = true,
                    )
                    updateChecking = false
                    when (res) {
                        is com.notebelle.core.data.update.UpdateCheckResult.UpdateAvailable -> {
                            prefs.setLastUpdateCheckMs(System.currentTimeMillis())
                            availableUpdate = res.release
                            updateStatusMessage = null
                            updateStatusIsError = false
                            if (manual || res.release.tagName != ignoredUpdateTag) {
                                showUpdateDialog = true
                            }
                        }
                        is com.notebelle.core.data.update.UpdateCheckResult.UpToDate -> {
                            prefs.setLastUpdateCheckMs(System.currentTimeMillis())
                            availableUpdate = null
                            if (manual) {
                                val lang = com.notebelle.core.designsystem.locale.readCurrentAppLanguage(this@MainActivity)
                                val isIt = lang == com.notebelle.core.designsystem.locale.AppLanguage.ITALIAN ||
                                    (lang == com.notebelle.core.designsystem.locale.AppLanguage.SYSTEM && java.util.Locale.getDefault().language == "it")
                                updateStatusMessage = if (isIt) {
                                    "VGnotes è aggiornato (v$appVersionName)."
                                } else {
                                    "VGnotes is up to date (v$appVersionName)."
                                }
                                updateStatusIsError = false
                            }
                        }
                        is com.notebelle.core.data.update.UpdateCheckResult.Error -> {
                            if (manual) {
                                updateStatusMessage = res.message
                                updateStatusIsError = true
                            }
                        }
                    }
                }
            }
            val darkTheme = when (themeMode) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                ThemeMode.AUTO -> isSystemInDarkTheme()
            }
            // Sincronizza contrasto icone barre di sistema col ThemeMode scelto dall'utente
            // ed elimina lo scrim scuro opaco sulla barra gesture (BUG 3 edge-to-edge).
            DisposableEffect(darkTheme) {
                val barStyle = if (darkTheme) {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
                window.isNavigationBarContrastEnforced = false
                onDispose {}
            }
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalContext provides localizedContext,
                androidx.compose.ui.platform.LocalConfiguration provides localizedConfig,
            ) {
            NoteBelleTheme(darkTheme = darkTheme) {
                val navController = rememberNavController()
                val allDocsFlow = androidx.compose.runtime.remember(orgRepo) { orgRepo.allDocuments() }
                val allDocs by allDocsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
                val allNotebooksFlow = androidx.compose.runtime.remember(orgRepo) { orgRepo.notebooks }
                val allNotebooks by allNotebooksFlow.collectAsStateWithLifecycle(initialValue = emptyList())
                val allSectionsFlow = androidx.compose.runtime.remember(orgRepo) { orgRepo.allSections }
                val allSections by allSectionsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
                val lockedDocumentIds = androidx.compose.runtime.remember(allDocs, allNotebooks, allSections) {
                    val lockedNbIds = allNotebooks.filter { it.isLocked }.mapTo(HashSet()) { it.id }
                    val lockedSecIds = allSections.filter { it.notebookId in lockedNbIds }.mapTo(HashSet()) { it.id }
                    allDocs.filter { it.isLocked || it.sectionId in lockedSecIds }.mapTo(HashSet()) { it.id }
                }
                val exportableNotes = androidx.compose.runtime.remember(allDocs) {
                    allDocs.map { it.id to it.title }
                }
                val docTitlesById = androidx.compose.runtime.remember(allDocs) {
                    allDocs.associate { it.id to it.title }
                }
                val currentBackStackEntry by navController.currentBackStackEntryAsState()
                val isOnSettingsRoute = currentBackStackEntry?.destination?.route == com.notebelle.app.navigation.Routes.SETTINGS
                val currentEditorDocId = if (currentBackStackEntry?.destination?.route == Routes.EDITOR) {
                    currentBackStackEntry?.arguments?.getString("documentId")
                } else {
                    null
                }
                val isCurrentEditorDocLocked = (currentEditorDocId != null && currentEditorDocId in lockedDocumentIds) ||
                    (activeSplitDocId != null && activeSplitDocId in lockedDocumentIds)

                // Quando si esce dall'editor, azzera l'eventuale overlay di ri-autenticazione singola nota
                LaunchedEffect(currentEditorDocId) {
                    if (currentEditorDocId == null) {
                        lockedNoteNeedsReauth = false
                        lockedNoteError = null
                    }
                }

                // FLAG_SECURE (7A): oscura anteprima Recenti e blocca screenshot quando il blocco è attivo o una nota bloccata è aperta
                val shouldApplyFlagSecure = (appLockEnabled && !isAppUnlocked) ||
                    (lockedNoteNeedsReauth && isCurrentEditorDocLocked) ||
                    (flagSecureOnLocked && (appLockEnabled || isCurrentEditorDocLocked))
                DisposableEffect(shouldApplyFlagSecure) {
                    if (shouldApplyFlagSecure) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
                    onDispose {}
                }

                fun launchAppUnlockPrompt() {
                    appLockError = null
                    BiometricAuthHelper.authenticate(
                        activity = this@MainActivity,
                        title = l10nText(it = "Sblocca VGnotes", en = "Unlock VGnotes"),
                        subtitle = l10nText(
                            it = "Usa biometria o PIN di sistema per accedere alle tue note",
                            en = "Use biometrics or system PIN to access your notes",
                        ),
                        onSuccess = {
                            isAppUnlocked = true
                            appLockError = null
                        },
                        onError = { err ->
                            if (!err.isNullOrBlank()) appLockError = err
                        },
                    )
                }

                fun launchLockedNoteReauthPrompt() {
                    lockedNoteError = null
                    BiometricAuthHelper.authenticate(
                        activity = this@MainActivity,
                        title = l10nText(it = "Sblocca nota protetta", en = "Unlock protected note"),
                        subtitle = l10nText(
                            it = "Autenticati per continuare a visualizzare questa nota",
                            en = "Authenticate to continue viewing this note",
                        ),
                        onSuccess = {
                            lockedNoteNeedsReauth = false
                            lockedNoteError = null
                        },
                        onError = { err ->
                            if (!err.isNullOrBlank()) lockedNoteError = err
                        },
                    )
                }

                // Auto-trigger BiometricPrompt all'apertura se blocco app attivo
                LaunchedEffect(appLockEnabled, isAppUnlocked) {
                    if (appLockEnabled && !isAppUnlocked) {
                        launchAppUnlockPrompt()
                    }
                }

                // Controllo automatico silenzioso aggiornamenti (max 1 volta ogni 24h, solo dopo onboarding e sblocco)
                LaunchedEffect(onboardingCompleted, autoCheckUpdates, lastUpdateCheckMs, appLockEnabled, isAppUnlocked) {
                    if (!autoUpdateCheckTriggered &&
                        onboardingCompleted == true &&
                        autoCheckUpdates &&
                        (!appLockEnabled || isAppUnlocked)
                    ) {
                        val now = System.currentTimeMillis()
                        if (now - lastUpdateCheckMs >= com.notebelle.core.data.update.GitHubUpdateChecker.AUTO_CHECK_INTERVAL_MS) {
                            autoUpdateCheckTriggered = true
                            runUpdateCheck(manual = false)
                        }
                    }
                }

                // Auto-relock su uscita in background (timeout configurabile per app lock; immediato per singole note bloccate)
                val latestAppLockEnabled by androidx.compose.runtime.rememberUpdatedState(appLockEnabled)
                val latestAppLockTimeoutMs by androidx.compose.runtime.rememberUpdatedState(appLockTimeoutMs)
                val latestIsAppUnlocked by androidx.compose.runtime.rememberUpdatedState(isAppUnlocked)
                val latestIsEditorDocLocked by androidx.compose.runtime.rememberUpdatedState(isCurrentEditorDocLocked)
                DisposableEffect(this@MainActivity) {
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_STOP -> {
                                lastBackgroundedAtMs = SystemClock.elapsedRealtime()
                                if (latestIsEditorDocLocked) {
                                    lockedNoteNeedsReauth = true
                                }
                            }
                            Lifecycle.Event.ON_START -> {
                                if (latestAppLockEnabled && latestIsAppUnlocked && lastBackgroundedAtMs > 0L) {
                                    val elapsed = SystemClock.elapsedRealtime() - lastBackgroundedAtMs
                                    if (latestAppLockTimeoutMs <= 0L || elapsed >= latestAppLockTimeoutMs) {
                                        isAppUnlocked = false
                                    }
                                }
                            }
                            else -> Unit
                        }
                    }
                    lifecycle.addObserver(observer)
                    onDispose { lifecycle.removeObserver(observer) }
                }
                LaunchedEffect(isOnSettingsRoute, docTitlesById, lockedDocumentIds) {
                    if (isOnSettingsRoute) {
                        savedAudioRecordings = withContext(Dispatchers.IO) {
                            loadLocalSavedAudioRecordings(docTitlesById, lockedDocumentIds)
                        }
                        com.notebelle.recognition.ocr.HandwritingRecognizer.refreshInstalled()
                    }
                }
                val hwrAutoIndexEnabled by prefs.hwrAutoIndexEnabled.collectAsStateWithLifecycle(initialValue = true)
                val hwrLanguageTag by prefs.hwrLanguageTag.collectAsStateWithLifecycle(initialValue = "it-IT")
                val hwrModelsState by com.notebelle.recognition.ocr.HandwritingRecognizer.state.collectAsStateWithLifecycle()
                var hwrReindexing by androidx.compose.runtime.remember { mutableStateOf(false) }
                var hwrReindexProgress by androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
                var hwrReindexStatus by androidx.compose.runtime.remember { mutableStateOf("") }

                // Stato Backup Cloud WebDAV (Fase 7D)
                val webDavUrl by prefs.webDavUrl.collectAsStateWithLifecycle(initialValue = "")
                val webDavUsername by prefs.webDavUsername.collectAsStateWithLifecycle(initialValue = "")
                val webDavEncPw by prefs.webDavEncryptedPassword.collectAsStateWithLifecycle(initialValue = "")
                val webDavEncBackupPw by prefs.webDavEncryptedBackupPassword.collectAsStateWithLifecycle(initialValue = "")
                val webDavAutoIntervalDays by prefs.webDavAutoIntervalDays.collectAsStateWithLifecycle(initialValue = 0)
                val webDavIncludeAudio by prefs.webDavIncludeAudio.collectAsStateWithLifecycle(initialValue = false)
                val lastWebDavSyncAtMs by prefs.lastWebDavSyncAtMs.collectAsStateWithLifecycle(initialValue = 0L)
                val lastWebDavSyncError by prefs.lastWebDavSyncError.collectAsStateWithLifecycle(initialValue = "")
                var webDavBusy by androidx.compose.runtime.remember { mutableStateOf(false) }
                var webDavStatus by androidx.compose.runtime.remember { mutableStateOf<Pair<String, Boolean>?>(null) }
                var webDavRemoteFiles by androidx.compose.runtime.remember {
                    mutableStateOf<List<com.notebelle.core.model.RemoteBackupFile>?>(null)
                }
                var settingsImportReport by androidx.compose.runtime.remember { mutableStateOf<SettingsImportReport?>(null) }
                var pendingExportNote by androidx.compose.runtime.remember { mutableStateOf<Pair<String, String>?>(null) }
                // Stato flusso Backup & Ripristino (.vgbackup)
                var backupBusy by androidx.compose.runtime.remember { mutableStateOf(false) }
                var backupProgressLabel by androidx.compose.runtime.remember { mutableStateOf("") }
                var backupProgressFraction by androidx.compose.runtime.remember { mutableStateOf(0f) }
                var backupStatusBanner by androidx.compose.runtime.remember { mutableStateOf<Pair<String, Boolean>?>(null) }
                var pendingBackupCreateOptions by androidx.compose.runtime.remember { mutableStateOf<Pair<Boolean, String?>?>(null) }
                var pendingRestoreUri by androidx.compose.runtime.remember { mutableStateOf<Uri?>(null) }
                var pendingRestoreFileName by androidx.compose.runtime.remember { mutableStateOf<String?>(null) }
                var pendingRestorePassword by androidx.compose.runtime.remember { mutableStateOf<String?>(null) }
                var pendingRestorePasswordRequired by androidx.compose.runtime.remember { mutableStateOf(false) }
                var pendingRestorePasswordError by androidx.compose.runtime.remember { mutableStateOf<String?>(null) }
                var pendingRestoreManifest by androidx.compose.runtime.remember { mutableStateOf<BackupManifest?>(null) }
                var pendingRestoreEncrypted by androidx.compose.runtime.remember { mutableStateOf(false) }

                fun clearRestoreFlow() {
                    pendingRestoreUri = null
                    pendingRestoreFileName = null
                    pendingRestorePassword = null
                    pendingRestorePasswordRequired = false
                    pendingRestorePasswordError = null
                    pendingRestoreManifest = null
                    pendingRestoreEncrypted = false
                }

                fun inspectSelectedBackup(uri: Uri, password: String?) {
                    scope.launch {
                        backupBusy = true
                        backupProgressLabel = if (password.isNullOrEmpty()) {
                            l10nText(it = "Lettura backup…", en = "Reading backup…")
                        } else {
                            l10nText(it = "Verifica password…", en = "Verifying password…")
                        }
                        backupProgressFraction = 0.25f
                        val result = backupManager.inspectBackup(
                            openInputStream = { contentResolver.openInputStream(uri) },
                            password = password,
                        )
                        backupBusy = false
                        backupProgressLabel = ""
                        backupProgressFraction = 0f
                        when (result) {
                            BackupInspectResult.PasswordRequired -> {
                                pendingRestorePasswordRequired = true
                                pendingRestorePasswordError = null
                            }
                            BackupInspectResult.WrongPassword -> {
                                pendingRestorePasswordRequired = true
                                pendingRestorePasswordError = l10nText(
                                    it = "Password errata. Riprova.",
                                    en = "Wrong password. Try again.",
                                )
                            }
                            is BackupInspectResult.InvalidFile -> {
                                clearRestoreFlow()
                                backupStatusBanner = result.reason to true
                            }
                            is BackupInspectResult.Ready -> {
                                pendingRestorePassword = password
                                pendingRestorePasswordRequired = false
                                pendingRestorePasswordError = null
                                pendingRestoreManifest = result.manifest
                                pendingRestoreEncrypted = result.encrypted
                            }
                        }
                    }
                }

                val createBackupLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                    contract = androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/octet-stream"),
                ) { outUri ->
                    val opts = pendingBackupCreateOptions
                    pendingBackupCreateOptions = null
                    if (outUri != null && opts != null) {
                        scope.launch {
                            backupBusy = true
                            backupProgressLabel = l10nText(it = "Creazione backup…", en = "Creating backup…")
                            backupProgressFraction = 0.04f
                            backupStatusBanner = null
                            val outcome = runCatching {
                                val out = contentResolver.openOutputStream(outUri, "wt")
                                    ?: error(l10nText(it = "Impossibile aprire il file di destinazione.", en = "Unable to open destination file."))
                                backupManager.createBackup(
                                    outputStream = out,
                                    appVersion = appVersionName,
                                    includeAudio = opts.first,
                                    password = opts.second,
                                    onProgress = { prog ->
                                        backupProgressLabel = prog.phase
                                        backupProgressFraction = prog.fraction
                                    },
                                )
                            }
                            backupBusy = false
                            backupProgressLabel = ""
                            backupProgressFraction = 0f
                            outcome.onSuccess { manifest ->
                                prefs.setLastBackupAtMs(manifest.createdAtMs)
                                val encLabel = if (!opts.second.isNullOrEmpty()) {
                                    l10nText(it = " (cifrato AES-256)", en = " (AES-256 encrypted)")
                                } else {
                                    ""
                                }
                                backupStatusBanner = l10nText(
                                    it = "Backup salvato$encLabel: ${manifest.notebookCount} quaderni, ${manifest.documentCount} note.",
                                    en = "Backup saved$encLabel: ${manifest.notebookCount} notebooks, ${manifest.documentCount} notes.",
                                ) to false
                            }.onFailure { err ->
                                backupStatusBanner = l10nText(
                                    it = "Errore backup: ${err.message ?: "operazione fallita"}",
                                    en = "Backup error: ${err.message ?: "operation failed"}",
                                ) to true
                            }
                        }
                    }
                }

                val restoreBackupLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                    contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
                ) { uri ->
                    if (uri != null) {
                        clearRestoreFlow()
                        backupStatusBanner = null
                        pendingRestoreUri = uri
                        pendingRestoreFileName = queryDisplayName(uri)
                        inspectSelectedBackup(uri, password = null)
                    }
                }

                val autoBackupFolderLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                    contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree(),
                ) { treeUri ->
                    if (treeUri != null) {
                        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        runCatching { contentResolver.takePersistableUriPermission(treeUri, flags) }
                        val label = formatTreeFolderLabel(treeUri)
                        scope.launch {
                            prefs.setAutoBackupFolder(treeUri.toString(), label)
                            val targetDays = if (autoBackupIntervalDays <= 0) AutoBackupInterval.WEEKLY.days else autoBackupIntervalDays
                            if (autoBackupIntervalDays <= 0) prefs.setAutoBackupIntervalDays(targetDays)
                            AutoBackupScheduler.sync(this@MainActivity, targetDays, true)
                            backupStatusBanner = l10nText(
                                it = "Cartella backup automatico impostata: $label",
                                en = "Auto-backup folder set: $label",
                            ) to false
                        }
                    }
                }

                val settingsImportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                    contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
                ) { uri ->
                    if (uri != null) {
                        scope.launch {
                            settingsImportReport = importExternalNoteFromSettings(uri)
                        }
                    }
                }
                val settingsExportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                    contract = androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/octet-stream"),
                ) { outUri ->
                    val target = pendingExportNote
                    pendingExportNote = null
                    if (outUri != null && target != null) {
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) {
                                runCatching {
                                    val meta = orgRepo.document(target.first)
                                    val session = docStore.open(
                                        target.first,
                                        meta?.canvasType ?: CanvasType.PAGED,
                                        meta?.pageSetup,
                                        meta?.paperColor ?: PaperColor.WHITE,
                                        meta?.pageLayoutMode ?: PageLayoutMode.VERTICAL,
                                        meta?.gridColumns ?: 0,
                                    )
                                    try {
                                        contentResolver.openOutputStream(outUri)?.use { out ->
                                            com.notebelle.export.NbDocExporter.exportNbDoc(
                                                scene = session.scene.value,
                                                title = target.second,
                                                assets = docStore.assets,
                                                output = out,
                                                audioDir = docStore.audio.audioDir(target.first),
                                            )
                                        } != null
                                    } finally {
                                        session.close()
                                    }
                                }.getOrDefault(false)
                            }
                            android.widget.Toast.makeText(
                                this@MainActivity,
                                if (ok) {
                                    l10nText(it = "Nota esportata in .vgdoc", en = "Note exported as .vgdoc")
                                } else {
                                    l10nText(it = "Errore durante l'esportazione", en = "Export failed")
                                },
                                android.widget.Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }
                }
                LaunchedEffect(navController) {
                    launch {
                        pendingNavRoutes.receiveAsFlow().collect { route ->
                            navController.navigate(route)
                        }
                    }
                    launch {
                        navController.currentBackStackEntryFlow.collect { entry ->
                            if (entry.destination.route == Routes.SETTINGS) {
                                withContext(Dispatchers.IO) {
                                    com.notebelle.engine.audio.WhisperModelManager.refreshInstalled(this@MainActivity)
                                }
                                savedAudioRecordings = withContext(Dispatchers.IO) {
                                    loadLocalSavedAudioRecordings(docTitlesById, lockedDocumentIds)
                                }
                            }
                        }
                    }
                }
                @OptIn(ExperimentalComposeUiApi::class)
                Box(modifier = Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) {
                    NoteBelleNavHost(
                    navController = navController,
                    themeMode = themeMode,
                    onThemeModeChange = { mode -> scope.launch { prefs.setThemeMode(mode.name) } },
                    holdDelayMs = holdDelayMs,
                    onHoldDelayChange = { ms -> scope.launch { prefs.setHoldDelayMs(ms) } },
                    autoAddPage = autoAddPage,
                    onAutoAddPageChange = { v -> scope.launch { prefs.setAutoAddPage(v) } },
                    toolbarItems = toolbarItems,
                    onToolbarItemsChange = { items ->
                        scope.launch { prefs.setToolbarItemsJson(ToolbarConfigCodec.encode(items)) }
                    },
                    pressureGamma = pressureGamma,
                    onPressureGammaChange = { g -> scope.launch { prefs.setPressureGamma(g) } },
                    velocityFallback = velocityFallback,
                    onVelocityFallbackChange = { v -> scope.launch { prefs.setVelocityFallback(v) } },
                    stylusPrimaryAction = stylusPrimaryAction,
                    onStylusPrimaryActionChange = { action ->
                        scope.launch { prefs.setStylusPrimaryAction(action) }
                    },
                    stylusSecondaryAction = stylusSecondaryAction,
                    onStylusSecondaryActionChange = { action ->
                        scope.launch { prefs.setStylusSecondaryAction(action) }
                    },
                    stylusPrimaryKeyCode = stylusPrimaryKeyCode,
                    onStylusPrimaryKeyCodeChange = { code ->
                        scope.launch { prefs.setStylusPrimaryKeyCode(code) }
                    },
                    stylusSecondaryKeyCode = stylusSecondaryKeyCode,
                    onStylusSecondaryKeyCodeChange = { code ->
                        scope.launch { prefs.setStylusSecondaryKeyCode(code) }
                    },
                    stylusHasPressure = stylusHasPressure,
                    stylusHasTilt = stylusHasTilt,
                    stylusHasButtons = stylusHasButtons,
                    stabilizerStrength = stabilizerStrength,
                    onStabilizerStrengthChange = { s -> scope.launch { prefs.setStabilizerStrength(s) } },
                    arcMenuActions = arcMenuActions,
                    onArcMenuActionsChange = { list ->
                        scope.launch { prefs.setArcMenuItemsCsv(ArcMenuConfigCodec.encode(list)) }
                    },
                    fingerDrawingEnabled = fingerDrawingEnabled,
                    onFingerDrawingEnabledChange = { v -> scope.launch { prefs.setFingerDrawingEnabled(v) } },
                    audioQuality = audioQuality,
                    onAudioQualityChange = { q -> scope.launch { prefs.setAudioQuality(q.name) } },
                    audioVoiceCleanup = audioVoiceCleanup,
                    onAudioVoiceCleanupChange = { v -> scope.launch { prefs.setAudioVoiceCleanup(v) } },
                    audioTapFilter = audioTapFilter,
                    onAudioTapFilterChange = { v -> scope.launch { prefs.setAudioTapFilter(v) } },
                    audioNoiseGate = audioNoiseGate,
                    onAudioNoiseGateChange = { v -> scope.launch { prefs.setAudioNoiseGate(v) } },
                    audioVoiceBoost = audioVoiceBoost,
                    onAudioVoiceBoostChange = { v -> scope.launch { prefs.setAudioVoiceBoost(v) } },
                    audioStrokeHighlightEnabled = audioStrokeHighlightEnabled,
                    onAudioStrokeHighlightEnabledChange = { v -> scope.launch { prefs.setAudioStrokeHighlightEnabled(v) } },
                    audioAutoTranscribe = audioAutoTranscribe,
                    onAudioAutoTranscribeChange = { v -> scope.launch { prefs.setAudioAutoTranscribe(v) } },
                    audioTranscriptLanguage = audioTranscriptLanguage,
                    onAudioTranscriptLanguageChange = { l -> scope.launch { prefs.setAudioTranscriptLanguage(l.code) } },
                    audioWhisperModel = audioWhisperModel,
                    onAudioWhisperModelChange = { m -> scope.launch { prefs.setAudioWhisperModelId(m.id) } },
                    whisperModelsState = com.notebelle.feature.settings.WhisperModelsUiState(
                        installedSizesById = whisperDownloadState.installedSizesById,
                        downloadingModelId = whisperDownloadState.downloadingModelId,
                        downloadProgress = whisperDownloadState.progress,
                        downloadLabel = whisperDownloadState.currentFileLabel,
                        downloadError = whisperDownloadState.error,
                        orphanedBytes = whisperDownloadState.orphanedBytes,
                        orphanedNames = whisperDownloadState.orphanedNames,
                    ),
                    onDownloadWhisperModel = { model ->
                        com.notebelle.engine.audio.WhisperModelManager.downloadModel(this@MainActivity, model)
                    },
                    onCancelWhisperDownload = {
                        com.notebelle.engine.audio.WhisperModelManager.cancelDownload()
                    },
                    onDeleteWhisperModel = { model ->
                        scope.launch(Dispatchers.IO) {
                            com.notebelle.engine.audio.WhisperModelManager.deleteModel(this@MainActivity, model)
                        }
                    },
                    onDeleteOrphanedWhisperModels = {
                        scope.launch(Dispatchers.IO) {
                            com.notebelle.engine.audio.WhisperModelManager.deleteOrphanedModels(this@MainActivity)
                        }
                    },
                    audioStorageBytes = savedAudioRecordings.sumOf { it.sizeBytes },
                    audioTrackCount = savedAudioRecordings.size,
                    savedAudioRecordings = savedAudioRecordings,
                    onDeleteSavedAudioRecording = { docId, trackId ->
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                docStore.audio.deleteTrack(docId, trackId)
                                // Elimina anche eventuale file orfano non presente nel manifest
                                File(docStore.audio.audioDir(docId), "$trackId.m4a").takeIf { it.exists() }?.delete()
                            }
                            savedAudioRecordings = withContext(Dispatchers.IO) {
                                loadLocalSavedAudioRecordings(docTitlesById, lockedDocumentIds)
                            }
                        }
                    },
                    onShareSavedAudioRecording = { item, option ->
                        scope.launch {
                            val transcript = withContext(Dispatchers.IO) {
                                docStore.audio.loadTranscript(item.documentId, item.trackId)
                            }
                            val mode = when (option) {
                                com.notebelle.feature.settings.SavedAudioShareOption.AUDIO_ONLY ->
                                    com.notebelle.engine.audio.AudioShareMode.AUDIO_ONLY
                                com.notebelle.feature.settings.SavedAudioShareOption.TRANSCRIPT_ONLY ->
                                    com.notebelle.engine.audio.AudioShareMode.TRANSCRIPT_ONLY
                                com.notebelle.feature.settings.SavedAudioShareOption.AUDIO_AND_TRANSCRIPT ->
                                    com.notebelle.engine.audio.AudioShareMode.AUDIO_AND_TRANSCRIPT
                            }
                            val ok = com.notebelle.engine.audio.AudioShareHelper.shareSingle(
                                context = this@MainActivity,
                                entry = com.notebelle.engine.audio.AudioShareEntry(
                                    title = item.trackTitle,
                                    audioFile = File(item.filePath),
                                    transcript = transcript,
                                ),
                                mode = mode,
                            )
                            if (!ok) {
                                android.widget.Toast.makeText(
                                    this@MainActivity,
                                    l10nText(it = "Impossibile condividere la registrazione", en = "Unable to share recording"),
                                    android.widget.Toast.LENGTH_SHORT,
                                ).show()
                            }
                        }
                    },
                    onShareMultipleSavedAudioRecordings = { items, includeTranscripts ->
                        scope.launch {
                            val entries = withContext(Dispatchers.IO) {
                                items.map { item ->
                                    com.notebelle.engine.audio.AudioShareEntry(
                                        title = item.trackTitle,
                                        audioFile = File(item.filePath),
                                        transcript = if (includeTranscripts) {
                                            docStore.audio.loadTranscript(item.documentId, item.trackId)
                                        } else {
                                            null
                                        },
                                    )
                                }
                            }
                            val ok = com.notebelle.engine.audio.AudioShareHelper.shareMultiple(
                                context = this@MainActivity,
                                entries = entries,
                                includeTranscripts = includeTranscripts,
                            )
                            if (!ok) {
                                android.widget.Toast.makeText(
                                    this@MainActivity,
                                    l10nText(
                                        it = "Impossibile condividere le registrazioni selezionate",
                                        en = "Unable to share selected recordings",
                                    ),
                                    android.widget.Toast.LENGTH_SHORT,
                                ).show()
                            }
                        }
                    },
                    appVersion = appVersionName,
                    exportableNotes = exportableNotes,
                    onImportNoteFile = { settingsImportLauncher.launch(arrayOf("*/*")) },
                    onExportNoteAsVgDoc = { docId, title ->
                        val startExport = {
                            pendingExportNote = docId to title
                            val safe = title.ifBlank { "VGnotes" }.replace(Regex("[\\\\/:*?\"<>|]"), "_")
                            settingsExportLauncher.launch("$safe.vgdoc")
                        }
                        if (docId in lockedDocumentIds) {
                            BiometricAuthHelper.authenticate(
                                activity = this@MainActivity,
                                title = l10nText(it = "Esporta nota protetta", en = "Export protected note"),
                                subtitle = l10nText(
                                    it = "Autenticati per esportare \"$title\" in formato .vgdoc",
                                    en = "Authenticate to export \"$title\" as .vgdoc",
                                ),
                                onSuccess = startExport,
                                onError = { err ->
                                    if (!err.isNullOrBlank()) {
                                        android.widget.Toast.makeText(this@MainActivity, err, android.widget.Toast.LENGTH_LONG).show()
                                    }
                                },
                            )
                        } else {
                            startExport()
                        }
                    },
                    backupUiState = com.notebelle.feature.settings.BackupUiState(
                        lastBackupAtMs = lastBackupAtMs,
                        autoBackupFolderLabel = autoBackupFolderLabel,
                        autoBackupInterval = AutoBackupInterval.fromDays(autoBackupIntervalDays),
                        autoBackupIncludeAudio = autoBackupIncludeAudio,
                        lastAutoBackupAtMs = lastAutoBackupAtMs,
                        lastAutoBackupError = lastAutoBackupError,
                        isBusy = backupBusy,
                        progressLabel = backupProgressLabel,
                        progressFraction = backupProgressFraction,
                        pendingRestoreFileName = pendingRestoreFileName,
                        pendingRestorePasswordRequired = pendingRestorePasswordRequired,
                        pendingRestorePasswordError = pendingRestorePasswordError,
                        pendingRestoreManifest = pendingRestoreManifest,
                        pendingRestoreEncrypted = pendingRestoreEncrypted,
                        statusBannerMessage = backupStatusBanner?.first,
                        statusBannerIsError = backupStatusBanner?.second == true,
                    ),
                    onStartCreateBackup = { includeAudio, password ->
                        pendingBackupCreateOptions = includeAudio to password
                        val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmm", java.util.Locale.US).format(java.util.Date())
                        createBackupLauncher.launch("VGnotes_backup_$stamp.vgbackup")
                    },
                    onPickRestoreBackup = {
                        restoreBackupLauncher.launch(arrayOf("*/*"))
                    },
                    onSubmitRestorePassword = { pwd ->
                        val uri = pendingRestoreUri
                        if (uri != null) {
                            inspectSelectedBackup(uri, password = pwd)
                        }
                    },
                    onConfirmRestoreBackup = { mode ->
                        val uri = pendingRestoreUri
                        val pwd = pendingRestorePassword
                        clearRestoreFlow()
                        if (uri != null) {
                            scope.launch {
                                backupBusy = true
                                backupProgressLabel = l10nText(it = "Avvio ripristino…", en = "Starting restore…")
                                backupProgressFraction = 0.05f
                                backupStatusBanner = null
                                val outcome = runCatching {
                                    backupManager.restoreBackup(
                                        openInputStream = { contentResolver.openInputStream(uri) },
                                        password = pwd,
                                        mode = mode,
                                        onProgress = { prog ->
                                            scope.launch(Dispatchers.Main.immediate) {
                                                backupProgressLabel = prog.phase
                                                backupProgressFraction = prog.fraction
                                            }
                                        },
                                    )
                                }
                                backupBusy = false
                                backupProgressLabel = ""
                                backupProgressFraction = 0f
                                outcome.onSuccess { summary ->
                                    val (refreshedDocs, refreshedLocked) = withContext(Dispatchers.IO) {
                                        val docs = orgRepo.allDocuments().first()
                                        val nbs = orgRepo.notebooks.first()
                                        val secs = orgRepo.allSections.first()
                                        val lockedNbs = nbs.filter { it.isLocked }.mapTo(HashSet()) { it.id }
                                        val lockedSecs = secs.filter { it.notebookId in lockedNbs }.mapTo(HashSet()) { it.id }
                                        val locked = docs.filter { it.isLocked || it.sectionId in lockedSecs }.mapTo(HashSet()) { it.id }
                                        docs.associate { it.id to it.title } to locked
                                    }
                                    savedAudioRecordings = withContext(Dispatchers.IO) {
                                        loadLocalSavedAudioRecordings(refreshedDocs, refreshedLocked)
                                    }
                                    val modeLabel = if (summary.mode == BackupRestoreMode.REPLACE) {
                                        l10nText(it = "Sostituzione completata", en = "Replace complete")
                                    } else {
                                        l10nText(it = "Unione completata", en = "Merge complete")
                                    }
                                    backupStatusBanner = l10nText(
                                        it = "$modeLabel: ${summary.notebooksRestored} quaderni, ${summary.documentsRestored} note (${summary.filesRestored} file).",
                                        en = "$modeLabel: ${summary.notebooksRestored} notebooks, ${summary.documentsRestored} notes (${summary.filesRestored} files).",
                                    ) to false
                                }.onFailure { err ->
                                    backupStatusBanner = l10nText(
                                        it = "Errore ripristino: ${err.message ?: "archivio non valido"}",
                                        en = "Restore error: ${err.message ?: "invalid archive"}",
                                    ) to true
                                }
                            }
                        }
                    },
                    onDismissRestoreFlow = { clearRestoreFlow() },
                    onPickAutoBackupFolder = { autoBackupFolderLauncher.launch(null) },
                    onClearAutoBackupFolder = {
                        scope.launch {
                            val existing = autoBackupFolderUri
                            if (existing.isNotBlank()) {
                                runCatching {
                                    contentResolver.releasePersistableUriPermission(
                                        Uri.parse(existing),
                                        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                                    )
                                }
                            }
                            prefs.clearAutoBackupFolder()
                            AutoBackupScheduler.sync(this@MainActivity, 0, false)
                            backupStatusBanner = l10nText(
                                it = "Backup automatico disattivato.",
                                en = "Auto-backup disabled.",
                            ) to false
                        }
                    },
                    onAutoBackupIntervalChange = { interval ->
                        scope.launch {
                            prefs.setAutoBackupIntervalDays(interval.days)
                            AutoBackupScheduler.sync(this@MainActivity, interval.days, autoBackupFolderUri.isNotBlank())
                        }
                    },
                    onAutoBackupIncludeAudioChange = { include ->
                        scope.launch { prefs.setAutoBackupIncludeAudio(include) }
                    },
                    onRunAutoBackupNow = {
                        scope.launch {
                            backupBusy = true
                            backupProgressLabel = l10nText(it = "Backup automatico in corso…", en = "Auto-backup in progress…")
                            backupProgressFraction = 0.05f
                            backupStatusBanner = null
                            val outcome = autoBackupRunner.runBackup(
                                forceEvenIfOff = true,
                                onProgress = { prog ->
                                    backupProgressLabel = prog.phase
                                    backupProgressFraction = prog.fraction
                                },
                            )
                            backupBusy = false
                            backupProgressLabel = ""
                            backupProgressFraction = 0f
                            when (outcome) {
                                is AutoBackupOutcome.Success -> {
                                    backupStatusBanner = l10nText(
                                        it = "Backup automatico salvato (${outcome.fileName}): ${outcome.manifest.documentCount} note.",
                                        en = "Auto-backup saved (${outcome.fileName}): ${outcome.manifest.documentCount} notes.",
                                    ) to false
                                }
                                AutoBackupOutcome.SkippedNotConfigured -> {
                                    backupStatusBanner = l10nText(
                                        it = "Seleziona prima una cartella di destinazione.",
                                        en = "Select a destination folder first.",
                                    ) to true
                                }
                                is AutoBackupOutcome.Failed -> {
                                    backupStatusBanner = outcome.message to true
                                }
                            }
                        }
                    },
                    onDismissBackupBanner = { backupStatusBanner = null },
                    onStartShareCloudBackup = { includeAudio, password ->
                        scope.launch {
                            backupBusy = true
                            backupProgressLabel = l10nText(
                                it = "Preparazione backup da condividere…",
                                en = "Preparing backup to share…",
                            )
                            backupProgressFraction = 0.05f
                            backupStatusBanner = null
                            val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmm", java.util.Locale.US).format(java.util.Date())
                            val fileName = "VGnotes_backup_$stamp.vgbackup"
                            val exportsDir = File(cacheDir, "exports").apply { mkdirs() }
                            val tmpFile = File(exportsDir, fileName)
                            val outcome = runCatching {
                                java.io.FileOutputStream(tmpFile).use { out ->
                                    backupManager.createBackup(
                                        outputStream = out,
                                        appVersion = appVersionName,
                                        includeAudio = includeAudio,
                                        password = password,
                                        onProgress = { prog ->
                                            scope.launch(Dispatchers.Main.immediate) {
                                                backupProgressLabel = prog.phase
                                                backupProgressFraction = prog.fraction
                                            }
                                        },
                                    )
                                }
                            }
                            backupBusy = false
                            backupProgressLabel = ""
                            backupProgressFraction = 0f
                            outcome.onSuccess { manifest ->
                                prefs.setLastBackupAtMs(manifest.createdAtMs)
                                val shareUri = androidx.core.content.FileProvider.getUriForFile(
                                    this@MainActivity,
                                    "$packageName.fileprovider",
                                    tmpFile,
                                )
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "application/octet-stream"
                                    putExtra(Intent.EXTRA_STREAM, shareUri)
                                    putExtra(Intent.EXTRA_SUBJECT, fileName)
                                    clipData = android.content.ClipData.newRawUri(fileName, shareUri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                startActivity(
                                    Intent.createChooser(
                                        sendIntent,
                                        l10nText(
                                            it = "Salva su Google Drive, OneDrive o Cloud",
                                            en = "Save to Google Drive, OneDrive, or Cloud",
                                        ),
                                    ),
                                )
                                backupStatusBanner = l10nText(
                                    it = "Backup pronto per la condivisione ($fileName).",
                                    en = "Backup ready to share ($fileName).",
                                ) to false
                            }.onFailure { err ->
                                runCatching { tmpFile.delete() }
                                backupStatusBanner = l10nText(
                                    it = "Errore creazione backup: ${err.message ?: "fallita"}",
                                    en = "Backup creation error: ${err.message ?: "failed"}",
                                ) to true
                            }
                        }
                    },
                    webDavUiState = com.notebelle.feature.settings.WebDavUiState(
                        url = webDavUrl,
                        username = webDavUsername,
                        hasServerPassword = webDavEncPw.isNotBlank(),
                        hasBackupPassword = webDavEncBackupPw.isNotBlank(),
                        autoInterval = AutoBackupInterval.fromDays(webDavAutoIntervalDays),
                        includeAudio = webDavIncludeAudio,
                        lastSyncAtMs = lastWebDavSyncAtMs,
                        lastSyncError = lastWebDavSyncError,
                        isBusy = webDavBusy,
                        statusMessage = webDavStatus?.first,
                        statusIsError = webDavStatus?.second == true,
                        remoteFiles = webDavRemoteFiles,
                    ),
                    onSaveAndTestWebDav = { url, username, newServerPw, newBackupPw ->
                        scope.launch {
                            webDavBusy = true
                            webDavStatus = l10nText(
                                it = "Verifica connessione WebDAV…",
                                en = "Testing WebDAV connection…",
                            ) to false
                            val encServer = if (newServerPw != null) {
                                val resEnc = com.notebelle.sync.WebDavCredentialStore.encryptResult(newServerPw)
                                if (resEnc.isFailure) {
                                    webDavStatus = l10nText(
                                        it = "Errore cifratura Keystore: ${resEnc.exceptionOrNull()?.message ?: "impossibile salvare la password"}",
                                        en = "Keystore encryption error: ${resEnc.exceptionOrNull()?.message ?: "unable to save password"}",
                                    ) to true
                                    webDavBusy = false
                                    return@launch
                                }
                                resEnc.getOrThrow()
                            } else {
                                webDavEncPw
                            }
                            val encBackup = when {
                                newBackupPw == null -> webDavEncBackupPw
                                newBackupPw.isEmpty() -> ""
                                else -> {
                                    val resEnc = com.notebelle.sync.WebDavCredentialStore.encryptResult(newBackupPw)
                                    if (resEnc.isFailure) {
                                        webDavStatus = l10nText(
                                            it = "Errore cifratura password backup: ${resEnc.exceptionOrNull()?.message ?: "fallita"}",
                                            en = "Backup password encryption error: ${resEnc.exceptionOrNull()?.message ?: "failed"}",
                                        ) to true
                                        webDavBusy = false
                                        return@launch
                                    }
                                    resEnc.getOrThrow()
                                }
                            }
                            val plainServer = newServerPw ?: com.notebelle.sync.WebDavCredentialStore.decrypt(webDavEncPw)
                            val cfg = com.notebelle.sync.WebDavConfig(url, username, plainServer)
                            val res = webDavRunner.testConnection(cfg)
                            res.onSuccess { msg ->
                                prefs.setWebDavConfig(url, username, encServer, encBackup)
                                com.notebelle.sync.WebDavAutoBackupScheduler.sync(
                                    this@MainActivity,
                                    webDavAutoIntervalDays,
                                    url.isNotBlank(),
                                )
                                webDavStatus = msg to false
                            }.onFailure { err ->
                                webDavStatus = (err.message ?: l10nText(
                                    it = "Connessione WebDAV fallita",
                                    en = "WebDAV connection failed",
                                )) to true
                            }
                            webDavBusy = false
                        }
                    },
                    onClearWebDav = {
                        scope.launch {
                            prefs.clearWebDavConfig()
                            com.notebelle.sync.WebDavAutoBackupScheduler.sync(this@MainActivity, 0, false)
                            webDavStatus = l10nText(
                                it = "Configurazione WebDAV rimossa.",
                                en = "WebDAV configuration removed.",
                            ) to false
                        }
                    },
                    onWebDavAutoIntervalChange = { interval ->
                        scope.launch {
                            prefs.setWebDavAutoIntervalDays(interval.days)
                            com.notebelle.sync.WebDavAutoBackupScheduler.sync(
                                this@MainActivity,
                                interval.days,
                                webDavUrl.isNotBlank(),
                            )
                        }
                    },
                    onWebDavIncludeAudioChange = { include ->
                        scope.launch { prefs.setWebDavIncludeAudio(include) }
                    },
                    onUploadWebDavNow = {
                        scope.launch {
                            webDavBusy = true
                            backupBusy = true
                            backupProgressLabel = l10nText(it = "Avvio upload WebDAV…", en = "Starting WebDAV upload…")
                            backupProgressFraction = 0.05f
                            webDavStatus = null
                            val outcome = webDavRunner.uploadBackupNow(
                                forceEvenIfOff = true,
                                onProgress = { prog ->
                                    backupProgressLabel = prog.phase
                                    backupProgressFraction = prog.fraction
                                },
                            )
                            backupBusy = false
                            backupProgressLabel = ""
                            backupProgressFraction = 0f
                            webDavBusy = false
                            when (outcome) {
                                is com.notebelle.sync.WebDavUploadOutcome.Success -> {
                                    webDavStatus = l10nText(
                                        it = "Backup caricato (${outcome.fileName}): ${outcome.manifest.documentCount} note.",
                                        en = "Backup uploaded (${outcome.fileName}): ${outcome.manifest.documentCount} notes.",
                                    ) to false
                                }
                                com.notebelle.sync.WebDavUploadOutcome.SkippedNotConfigured -> {
                                    webDavStatus = l10nText(
                                        it = "Configura prima il server WebDAV.",
                                        en = "Configure the WebDAV server first.",
                                    ) to true
                                }
                                is com.notebelle.sync.WebDavUploadOutcome.Failed -> {
                                    webDavStatus = outcome.message to true
                                }
                            }
                        }
                    },
                    onListWebDavBackups = {
                        scope.launch {
                            webDavBusy = true
                            webDavStatus = l10nText(
                                it = "Lettura elenco backup remoti…",
                                en = "Loading remote backups…",
                            ) to false
                            val cfg = webDavRunner.loadSavedConfig()
                            val res = webDavRunner.listRemoteBackups(cfg)
                            webDavBusy = false
                            res.onSuccess { files ->
                                webDavStatus = null
                                webDavRemoteFiles = files
                            }.onFailure { err ->
                                webDavStatus = (err.message ?: l10nText(
                                    it = "Impossibile leggere i backup remoti",
                                    en = "Unable to load remote backups",
                                )) to true
                            }
                        }
                    },
                    onDismissWebDavList = { webDavRemoteFiles = null },
                    onDownloadAndRestoreWebDav = { remote ->
                        webDavRemoteFiles = null
                        scope.launch {
                            webDavBusy = true
                            backupBusy = true
                            backupProgressLabel = l10nText(
                                it = "Download ${remote.fileName}…",
                                en = "Downloading ${remote.fileName}…",
                            )
                            backupProgressFraction = 0.1f
                            val cfg = webDavRunner.loadSavedConfig()
                            val dl = webDavRunner.downloadRemoteBackup(
                                config = cfg,
                                remote = remote,
                                onProgress = { f ->
                                    backupProgressFraction = (0.1f + f * 0.85f).coerceIn(0.1f, 0.95f)
                                },
                            )
                            webDavBusy = false
                            backupBusy = false
                            backupProgressLabel = ""
                            backupProgressFraction = 0f
                            dl.onSuccess { localFile ->
                                clearRestoreFlow()
                                val fileUri = Uri.fromFile(localFile)
                                pendingRestoreUri = fileUri
                                pendingRestoreFileName = remote.fileName
                                inspectSelectedBackup(fileUri, password = null)
                            }.onFailure { err ->
                                webDavStatus = (err.message ?: l10nText(it = "Download fallito", en = "Download failed")) to true
                            }
                        }
                    },
                    privacyUiState = com.notebelle.feature.settings.PrivacyUiState(
                        appLockEnabled = appLockEnabled,
                        appLockTimeout = AppLockTimeout.fromMs(appLockTimeoutMs),
                        flagSecureOnLocked = flagSecureOnLocked,
                        deviceAuthAvailable = BiometricAuthHelper.canAuthenticate(this@MainActivity),
                        deviceAuthUnavailableReason = if (BiometricAuthHelper.canAuthenticate(this@MainActivity)) {
                            ""
                        } else {
                            BiometricAuthHelper.unavailableReason(this@MainActivity)
                        },
                    ),
                    onToggleAppLock = { wantEnabled ->
                        BiometricAuthHelper.authenticate(
                            activity = this@MainActivity,
                            title = if (wantEnabled) {
                                l10nText(it = "Attiva blocco app", en = "Enable app lock")
                            } else {
                                l10nText(it = "Disattiva blocco app", en = "Disable app lock")
                            },
                            subtitle = if (wantEnabled) {
                                l10nText(
                                    it = "Conferma la tua identità per proteggere l'avvio di VGnotes",
                                    en = "Confirm your identity to protect VGnotes at launch",
                                )
                            } else {
                                l10nText(
                                    it = "Conferma la tua identità per disattivare il blocco all'avvio",
                                    en = "Confirm your identity to disable launch lock",
                                )
                            },
                            onSuccess = {
                                if (wantEnabled) isAppUnlocked = true
                                scope.launch { prefs.setAppLockEnabled(wantEnabled) }
                            },
                            onError = { err ->
                                if (!err.isNullOrBlank()) {
                                    android.widget.Toast.makeText(
                                        this@MainActivity,
                                        err,
                                        android.widget.Toast.LENGTH_LONG,
                                    ).show()
                                }
                            },
                        )
                    },
                    onAppLockTimeoutChange = { timeout ->
                        scope.launch { prefs.setAppLockTimeoutMs(timeout.timeoutMs) }
                    },
                    onFlagSecureChange = { enabled ->
                        scope.launch { prefs.setFlagSecureOnLocked(enabled) }
                    },
                    hwrUiState = com.notebelle.feature.settings.HwrUiState(
                        autoIndexEnabled = hwrAutoIndexEnabled,
                        selectedLanguageTag = hwrLanguageTag,
                        installedLanguageTags = hwrModelsState.installedTags,
                        downloadingLanguageTag = hwrModelsState.downloadingTag,
                        downloadError = hwrModelsState.error,
                        reindexing = hwrReindexing,
                        reindexProgress = hwrReindexProgress,
                        reindexStatus = hwrReindexStatus,
                    ),
                    onHwrAutoIndexChange = { enabled ->
                        scope.launch { prefs.setHwrAutoIndexEnabled(enabled) }
                    },
                    onHwrLanguageChange = { tag ->
                        scope.launch { prefs.setHwrLanguageTag(tag) }
                    },
                    onDownloadHwrLanguage = { tag ->
                        scope.launch {
                            com.notebelle.recognition.ocr.HandwritingRecognizer.downloadLanguage(tag)
                        }
                    },
                    onCancelHwrDownload = { tag ->
                        com.notebelle.recognition.ocr.HandwritingRecognizer.cancelDownload(tag)
                    },
                    onDeleteHwrLanguage = { tag ->
                        scope.launch {
                            com.notebelle.recognition.ocr.HandwritingRecognizer.deleteLanguage(tag)
                        }
                    },
                    onReindexAllNotes = {
                        if (!hwrReindexing) {
                            scope.launch {
                                hwrReindexing = true
                                hwrReindexProgress = 0.02f
                                hwrReindexStatus = l10nText(it = "Preparazione indice…", en = "Preparing index…")
                                val result = runCatching {
                                    withContext(Dispatchers.Default) {
                                        val docs = orgRepo.allDocuments().first()
                                            .filter { !orgRepo.isDocumentEffectivelyLocked(it.id) }
                                        val total = docs.size.coerceAtLeast(1)
                                        var transcriptsIndexed = 0
                                        var hwrIndexed = 0
                                        var pdfIndexed = 0
                                        val pdfMgr = com.notebelle.engine.pdf.PdfManager(this@MainActivity)
                                        val hasHwrModel = hwrAutoIndexEnabled &&
                                            com.notebelle.recognition.ocr.HandwritingRecognizer.refreshInstalled().isNotEmpty()
                                        try {
                                            for ((idx, doc) in docs.withIndex()) {
                                                withContext(Dispatchers.Main) {
                                                    hwrReindexProgress = (idx + 1f) / total.toFloat()
                                                    hwrReindexStatus = l10nText(
                                                        it = "Indicizzazione ${idx + 1} / ${docs.size}: ${doc.title}",
                                                        en = "Indexing ${idx + 1} / ${docs.size}: ${doc.title}",
                                                    )
                                                }
                                                val scene = runCatching { docStore.readScene(doc.id) }.getOrNull()
                                                if (scene != null) {
                                                    val typed = buildString {
                                                        scene.objects.forEach { obj ->
                                                            when (val p = obj.payload) {
                                                                is com.notebelle.core.model.ObjectPayload.TextPayload -> append(p.text).append('\n')
                                                                is com.notebelle.core.model.ObjectPayload.TablePayload -> append(p.cells.joinToString(" ")).append('\n')
                                                                is com.notebelle.core.model.ObjectPayload.FramePayload -> if (p.title.isNotBlank()) append(p.title).append('\n')
                                                                is com.notebelle.core.model.ObjectPayload.FormulaPayload -> if (p.latex.isNotBlank()) append(p.latex).append('\n')
                                                                else -> Unit
                                                            }
                                                        }
                                                    }.trim()
                                                    orgRepo.indexDocumentBody(doc.id, typed)

                                                    // Estrae testo nativo da TUTTE le pagine dei PDF presenti nella nota
                                                    // e salva la cache binaria per pagina su disco (ricerca istantanea all'apertura).
                                                    val docDir = File(filesDir, "store/documents/${doc.id}")
                                                    val pdfPagesByAsset = linkedMapOf<String, MutableList<Int>>()
                                                    scene.objects.forEach { obj ->
                                                        val p = obj.payload as? com.notebelle.core.model.ObjectPayload.PdfPagePayload ?: return@forEach
                                                        pdfPagesByAsset.getOrPut(p.assetId) { mutableListOf() }.add(p.pageIndex)
                                                    }
                                                    val pdfText = buildString {
                                                        for ((assetId, pageIndices) in pdfPagesByAsset) {
                                                            val file = runCatching { docStore.assets.file(doc.id, assetId) }.getOrNull()
                                                            if (file == null || !file.exists()) continue
                                                            val cached = com.notebelle.engine.pdf.PdfPageTextDiskCache.load(docDir, assetId, file)
                                                            val pageMap = HashMap<Int, String>(cached ?: emptyMap())
                                                            var dirty = cached == null
                                                            val handle = if (cached == null || pageIndices.any { it !in pageMap }) {
                                                                runCatching { pdfMgr.handle(assetId, file) }.getOrNull()
                                                            } else null
                                                            for (pIdx in pageIndices) {
                                                                val txt = pageMap[pIdx] ?: run {
                                                                    val extracted = runCatching { handle?.text(pIdx) }.getOrNull().orEmpty()
                                                                    pageMap[pIdx] = extracted
                                                                    dirty = true
                                                                    extracted
                                                                }
                                                                if (txt.isNotBlank()) append(txt).append('\n')
                                                            }
                                                            if (dirty && pageMap.isNotEmpty()) {
                                                                com.notebelle.engine.pdf.PdfPageTextDiskCache.save(docDir, assetId, file, pageMap)
                                                            }
                                                        }
                                                    }.trim()
                                                    if (pdfText.isNotEmpty()) {
                                                        orgRepo.indexDocumentOcr(doc.id, pdfText)
                                                        pdfIndexed++
                                                    }

                                                    if (hasHwrModel) {
                                                        val res = com.notebelle.recognition.ocr.HandwritingRecognizer.recognizeSceneWithBounds(scene, hwrLanguageTag)
                                                        com.notebelle.recognition.ocr.HandwritingRecognizer.saveLineBoxes(
                                                            File(filesDir, "store/documents/${doc.id}"),
                                                            res.lines,
                                                        )
                                                        orgRepo.indexDocumentHandwriting(doc.id, res.fullText)
                                                        if (res.fullText.isNotBlank()) hwrIndexed++
                                                    }
                                                }
                                                val tracks = runCatching { docStore.audio.listTracks(doc.id) }.getOrDefault(emptyList())
                                                for (track in tracks) {
                                                    val tr = runCatching { docStore.audio.loadTranscript(doc.id, track.id) }.getOrNull()
                                                    val txt = tr?.segments?.joinToString("\n") { it.text.trim() }?.trim().orEmpty()
                                                    if (txt.isNotEmpty()) {
                                                        orgRepo.indexDocumentTranscript(doc.id, track.id, track.title, txt)
                                                        transcriptsIndexed++
                                                    }
                                                }
                                            }
                                        } finally {
                                            runCatching { pdfMgr.closeAll() }
                                        }
                                        listOf(docs.size, pdfIndexed, transcriptsIndexed, hwrIndexed)
                                    }
                                }
                                hwrReindexing = false
                                hwrReindexProgress = 1f
                                result.onSuccess { counts ->
                                    hwrReindexStatus = l10nText(
                                        it = "Completato: ${counts[0]} note, ${counts[1]} PDF, ${counts[2]} trascrizioni, ${counts[3]} con scrittura a mano.",
                                        en = "Done: ${counts[0]} notes, ${counts[1]} PDFs, ${counts[2]} transcripts, ${counts[3]} handwritten.",
                                    )
                                }.onFailure { err ->
                                    hwrReindexStatus = l10nText(
                                        it = "Errore indicizzazione: ${err.message ?: "fallita"}",
                                        en = "Indexing error: ${err.message ?: "failed"}",
                                    )
                                }
                            }
                        }
                    },
                    aiStudioUiState = com.notebelle.feature.settings.AiStudioSettingsUiState(
                        providerId = aiProvider,
                        model = aiModel,
                        customBaseUrl = aiCustomBaseUrl,
                        hasSavedApiKey = aiEncApiKey.isNotBlank(),
                        savedKeysByProvider = aiEncKeysByProvider.mapValues { it.value.isNotBlank() },
                        savedModelsByProvider = aiModelsByProvider,
                        supportsVision = aiSupportsVision,
                        consentAccepted = aiConsentAccepted,
                        testing = aiTesting,
                        statusMessage = aiStatusMessage,
                        errorMessage = aiErrorMessage,
                        discoveredModels = aiDiscoveredModels,
                        discoveredForProviderId = aiDiscoveredProviderId,
                        loadingModels = aiLoadingModels,
                        modelsError = aiModelsError,
                        webServiceId = aiWebService,
                        customWebUrl = aiCustomWebUrl,
                        responseStyleId = aiResponseStyle,
                    ),
                    onSaveAndTestAiStudio = { providerId, model, customBaseUrl, newApiKey, supportsVision ->
                        scope.launch {
                            aiTesting = true
                            aiStatusMessage = null
                            aiErrorMessage = null
                            aiModelsError = null
                            val encKey = if (newApiKey != null) {
                                val resEnc = com.notebelle.core.data.ai.AiCredentialStore.encryptResult(newApiKey)
                                if (resEnc.isFailure) {
                                    aiErrorMessage = l10nText(
                                        "Errore Android Keystore durante la cifratura della chiave: ${resEnc.exceptionOrNull()?.message ?: "riprova"}",
                                        "Android Keystore error while encrypting API key: ${resEnc.exceptionOrNull()?.message ?: "please try again"}",
                                    )
                                    aiTesting = false
                                    return@launch
                                }
                                resEnc.getOrThrow()
                            } else {
                                null
                            }
                            prefs.saveAiStudioConfig(providerId, model, customBaseUrl, encKey, supportsVision)
                            val storedEncForProvider = aiEncKeysByProvider[providerId.uppercase()].orEmpty()
                            val plainKey = newApiKey ?: com.notebelle.core.data.ai.AiCredentialStore.decrypt(storedEncForProvider)
                            var effectiveModel = model
                            var effectiveVision = supportsVision
                            val baseCfg = com.notebelle.core.data.ai.AiStudioConfig(
                                provider = com.notebelle.core.data.ai.AiProviderType.fromId(providerId),
                                model = effectiveModel,
                                apiKey = plainKey,
                                customBaseUrl = customBaseUrl,
                                supportsVision = effectiveVision,
                                consentAccepted = true,
                            )
                            // 1) Testa SUBITO il modello attivo (~0,5 s) senza bloccare sul probe di tutti i modelli!
                            var res = com.notebelle.core.data.ai.AiStudioClient.testConnection(baseCfg)
                            val errMsg = res.exceptionOrNull()?.message.orEmpty()
                            val needsAutoModelFallback = res.isFailure &&
                                (errMsg.contains("404") || errMsg.contains("429") || errMsg.contains("402") || errMsg.contains("vuota"))
                            if (needsAutoModelFallback) {
                                val modelsRes = com.notebelle.core.data.ai.AiStudioClient.fetchModels(baseCfg, forceRefresh = true)
                                modelsRes.onSuccess { liveList ->
                                    aiDiscoveredProviderId = providerId
                                    aiDiscoveredModels = liveList.map { m ->
                                        com.notebelle.feature.settings.AiModelOptionUi(
                                            id = m.id,
                                            displayName = m.displayName,
                                            supportsVision = m.supportsVision,
                                            isFree = m.isFree,
                                            contextLength = m.contextLength,
                                            priceLabel = m.priceLabel,
                                            description = m.description,
                                        )
                                    }
                                    val fallback = liveList.firstOrNull { !it.id.equals(effectiveModel, ignoreCase = true) }
                                        ?: liveList.firstOrNull()
                                    if (fallback != null) {
                                        effectiveModel = fallback.id
                                        effectiveVision = fallback.supportsVision
                                        prefs.saveAiStudioConfig(providerId, effectiveModel, customBaseUrl, null, effectiveVision)
                                        res = com.notebelle.core.data.ai.AiStudioClient.testConnection(
                                            baseCfg.copy(model = effectiveModel, supportsVision = effectiveVision),
                                        )
                                    }
                                }
                            }
                            aiTesting = false
                            res.onSuccess { reply ->
                                val modelNote = if (effectiveModel != model) " (passato a $effectiveModel)" else ""
                                aiStatusMessage = "OK [$effectiveModel]: $reply$modelNote"
                                // Popola silenziosamente la cache modelli in background senza bloccare l'UI
                                if (aiDiscoveredProviderId != providerId || aiDiscoveredModels.isEmpty()) {
                                    scope.launch {
                                        val bgRes = com.notebelle.core.data.ai.AiStudioClient.fetchModels(
                                            baseCfg.copy(model = effectiveModel),
                                            forceRefresh = false,
                                        )
                                        bgRes.onSuccess { list ->
                                            aiDiscoveredProviderId = providerId
                                            aiDiscoveredModels = list.map { m ->
                                                com.notebelle.feature.settings.AiModelOptionUi(
                                                    id = m.id,
                                                    displayName = m.displayName,
                                                    supportsVision = m.supportsVision,
                                                    isFree = m.isFree,
                                                    contextLength = m.contextLength,
                                                    priceLabel = m.priceLabel,
                                                    description = m.description,
                                                )
                                            }
                                        }
                                    }
                                }
                            }.onFailure { err ->
                                aiErrorMessage = err.message ?: "Verifica connessione fallita"
                            }
                        }
                    },
                    onSaveAiStudioOnly = { providerId, model, customBaseUrl, newApiKey, supportsVision ->
                        scope.launch {
                            aiErrorMessage = null
                            val encKey = if (newApiKey != null) {
                                val resEnc = com.notebelle.core.data.ai.AiCredentialStore.encryptResult(newApiKey)
                                if (resEnc.isFailure) {
                                    aiErrorMessage = "Errore Android Keystore: ${resEnc.exceptionOrNull()?.message ?: "impossibile salvare la chiave"}"
                                    return@launch
                                }
                                resEnc.getOrThrow()
                            } else {
                                null
                            }
                            prefs.saveAiStudioConfig(providerId, model, customBaseUrl, encKey, supportsVision)
                        }
                    },
                    onClearAiApiKey = { providerId ->
                        scope.launch {
                            prefs.clearAiApiKey(providerId)
                            com.notebelle.core.data.ai.AiStudioClient.clearModelsCache()
                            if (aiDiscoveredProviderId == providerId) {
                                aiDiscoveredModels = emptyList()
                                aiDiscoveredProviderId = ""
                            }
                            aiStatusMessage = "API Key rimossa."
                            aiErrorMessage = null
                        }
                    },
                    onResetAiConsent = {
                        scope.launch {
                            prefs.setAiConsentAccepted(false)
                            aiStatusMessage = "Consenso AI revocato."
                        }
                    },
                    onFetchAiModels = { providerId, customBaseUrl, draftKey ->
                        scope.launch {
                            val storedEncForProvider = aiEncKeysByProvider[providerId.uppercase()].orEmpty()
                            val plainKey = draftKey ?: com.notebelle.core.data.ai.AiCredentialStore.decrypt(storedEncForProvider)
                            val cfg = com.notebelle.core.data.ai.AiStudioConfig(
                                provider = com.notebelle.core.data.ai.AiProviderType.fromId(providerId),
                                model = aiModelsByProvider[providerId.uppercase()] ?: aiModel,
                                apiKey = plainKey,
                                customBaseUrl = customBaseUrl,
                                supportsVision = aiSupportsVision,
                                consentAccepted = aiConsentAccepted,
                            )
                            val cached = com.notebelle.core.data.ai.AiStudioClient.getCachedModels(cfg)
                            if (cached != null && aiDiscoveredProviderId != providerId) {
                                aiDiscoveredProviderId = providerId
                                aiDiscoveredModels = cached.map { m ->
                                    com.notebelle.feature.settings.AiModelOptionUi(
                                        id = m.id,
                                        displayName = m.displayName,
                                        supportsVision = m.supportsVision,
                                        isFree = m.isFree,
                                        contextLength = m.contextLength,
                                        priceLabel = m.priceLabel,
                                        description = m.description,
                                    )
                                }
                                return@launch
                            }
                            aiLoadingModels = true
                            aiModelsError = null
                            val res = com.notebelle.core.data.ai.AiStudioClient.fetchModels(
                                cfg,
                                forceRefresh = (aiDiscoveredProviderId == providerId && aiDiscoveredModels.isNotEmpty()),
                            )
                            aiLoadingModels = false
                            res.onSuccess { list ->
                                aiDiscoveredProviderId = providerId
                                aiDiscoveredModels = list.map { m ->
                                    com.notebelle.feature.settings.AiModelOptionUi(
                                        id = m.id,
                                        displayName = m.displayName,
                                        supportsVision = m.supportsVision,
                                        isFree = m.isFree,
                                        contextLength = m.contextLength,
                                        priceLabel = m.priceLabel,
                                        description = m.description,
                                    )
                                }
                            }.onFailure { err ->
                                aiModelsError = err.message ?: "Impossibile caricare l'elenco modelli dall'API"
                            }
                        }
                    },
                    onAiWebServiceChange = { svcId ->
                        scope.launch { prefs.setAiWebService(svcId) }
                    },
                    onAiCustomWebUrlChange = { url ->
                        scope.launch { prefs.setAiCustomWebUrl(url) }
                    },
                    onAiResponseStyleChange = { styleId ->
                        scope.launch { prefs.setAiResponseStyle(styleId) }
                    },
                    onClearAiWebCookies = {
                        runCatching {
                            android.webkit.CookieManager.getInstance().removeAllCookies(null)
                            android.webkit.CookieManager.getInstance().flush()
                            android.webkit.WebStorage.getInstance().deleteAllData()
                        }
                        aiStatusMessage = "Cookie e sessioni Web AI cancellati."
                        android.widget.Toast.makeText(
                            this@MainActivity,
                            "Sessioni Web AI disconnesse",
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    },
                    onOpenOnboardingGuide = {
                        manualOnboardingOpen = true
                    },
                    updateUiState = com.notebelle.feature.settings.AppUpdateUiState(
                        autoCheckEnabled = autoCheckUpdates,
                        isChecking = updateChecking,
                        isDownloading = updateDownloading,
                        downloadProgress = updateDownloadProgress,
                        availableTag = availableUpdate?.tagName,
                        availableNotes = availableUpdate?.releaseNotes.orEmpty(),
                        apkSizeBytes = availableUpdate?.apkSizeBytes,
                        statusMessage = updateStatusMessage,
                        isError = updateStatusIsError,
                    ),
                    onAutoCheckUpdatesChange = { enabled ->
                        scope.launch { prefs.setAutoCheckUpdates(enabled) }
                    },
                    onCheckUpdatesNow = {
                        runUpdateCheck(manual = true)
                    },
                    onInstallUpdateNow = {
                        availableUpdate?.let { startInAppUpdate(it) }
                    },
                    onCancelUpdateDownload = {
                        cancelInAppUpdateDownload()
                    },
                    onSplitDocumentChanged = { splitId ->
                        activeSplitDocId = splitId
                    },
                    onRequestBiometricAuth = { title, subtitle, onSuccess ->
                        BiometricAuthHelper.authenticate(
                            activity = this@MainActivity,
                            title = title,
                            subtitle = subtitle,
                            onSuccess = onSuccess,
                            onError = { err ->
                                if (!err.isNullOrBlank()) {
                                    android.widget.Toast.makeText(
                                        this@MainActivity,
                                        err,
                                        android.widget.Toast.LENGTH_LONG,
                                    ).show()
                                }
                            },
                        )
                    },
                    lockedDocumentIds = lockedDocumentIds,
                    )
                    if (appLockEnabled && !isAppUnlocked) {
                        PrivacyLockOverlay(
                            title = l10n("VGnotes è bloccata", "VGnotes is locked"),
                            subtitle = l10n(
                                "Autenticati con impronta, volto o PIN di sistema per accedere alle tue note.",
                                "Authenticate with fingerprint, face, or device PIN to access your notes.",
                            ),
                            unlockButtonLabel = l10n("Sblocca", "Unlock"),
                            errorMessage = appLockError,
                            onUnlockClick = { launchAppUnlockPrompt() },
                        )
                    } else if (lockedNoteNeedsReauth && isCurrentEditorDocLocked) {
                        PrivacyLockOverlay(
                            title = l10n("Nota protetta ri-bloccata", "Locked note re-locked"),
                            subtitle = l10n(
                                "La nota è stata protetta automaticamente al passaggio in background.",
                                "This note was automatically locked when the app moved to the background.",
                            ),
                            unlockButtonLabel = l10n("Sblocca nota", "Unlock note"),
                            errorMessage = lockedNoteError,
                            secondaryActionLabel = l10n("Torna alla Home", "Back to Home"),
                            onUnlockClick = { launchLockedNoteReauthPrompt() },
                            onSecondaryAction = {
                                lockedNoteNeedsReauth = false
                                lockedNoteError = null
                                navController.popBackStack()
                            },
                        )
                    } else if (manualOnboardingOpen || onboardingCompleted == false) {
                        LaunchedEffect(Unit) {
                            com.notebelle.recognition.ocr.HandwritingRecognizer.refreshInstalled()
                        }
                        com.notebelle.app.onboarding.InteractiveOnboardingOverlay(
                            state = com.notebelle.app.onboarding.OnboardingUiState(
                                themeMode = themeMode,
                                toolbarPlacement = toolbarPlacement,
                                toolbarItems = toolbarItems,
                                fingerDrawingEnabled = fingerDrawingEnabled,
                                penBoxVisible = penBoxVisible,
                                hwrAutoIndexEnabled = hwrAutoIndexEnabled,
                                hwrLanguageTag = hwrLanguageTag,
                                hwrInstalledTags = hwrModelsState.installedTags,
                                hwrDownloadingTag = hwrModelsState.downloadingTag,
                                audioQuality = audioQuality,
                                audioVoiceCleanup = audioVoiceCleanup,
                                audioTapFilter = audioTapFilter,
                                audioAutoTranscribe = audioAutoTranscribe,
                                aiWebServiceId = aiWebService,
                                aiProviderId = aiProvider,
                                aiModel = aiModel,
                                aiCustomBaseUrl = aiCustomBaseUrl,
                                aiSavedKeysByProvider = aiEncKeysByProvider.mapValues { it.value.isNotBlank() },
                                aiTesting = aiTesting,
                                aiStatusMessage = aiStatusMessage,
                                aiErrorMessage = aiErrorMessage,
                            ),
                            onThemeModeChange = { mode -> scope.launch { prefs.setThemeMode(mode.name) } },
                            onToolbarPlacementChange = { pos -> scope.launch { prefs.setToolbarPlacement(pos) } },
                            onToolbarItemsChange = { items ->
                                scope.launch { prefs.setToolbarItemsJson(ToolbarConfigCodec.encode(items)) }
                            },
                            onFingerDrawingChange = { enabled -> scope.launch { prefs.setFingerDrawingEnabled(enabled) } },
                            onPenBoxVisibleChange = { vis -> scope.launch { prefs.setPenBoxVisible(vis) } },
                            onHwrAutoIndexChange = { enabled -> scope.launch { prefs.setHwrAutoIndexEnabled(enabled) } },
                            onHwrLanguageChange = { tag -> scope.launch { prefs.setHwrLanguageTag(tag) } },
                            onDownloadHwrLanguage = { tag ->
                                scope.launch {
                                    com.notebelle.recognition.ocr.HandwritingRecognizer.downloadLanguage(tag)
                                }
                            },
                            onCancelHwrDownload = { tag ->
                                com.notebelle.recognition.ocr.HandwritingRecognizer.cancelDownload(tag)
                            },
                            onAudioQualityChange = { q -> scope.launch { prefs.setAudioQuality(q.name) } },
                            onAudioCleanupChange = { enabled ->
                                scope.launch {
                                    prefs.setAudioVoiceCleanup(enabled)
                                    prefs.setAudioTapFilter(enabled)
                                }
                            },
                            onAudioAutoTranscribeChange = { enabled -> scope.launch { prefs.setAudioAutoTranscribe(enabled) } },
                            onAiWebServiceChange = { svc -> scope.launch { prefs.setAiWebService(svc) } },
                            onSaveAndTestAi = { providerId, model, customBaseUrl, newApiKey, supportsVision ->
                                scope.launch {
                                    aiTesting = true
                                    aiStatusMessage = null
                                    aiErrorMessage = null
                                    val encKey = if (newApiKey != null) {
                                        val resEnc = com.notebelle.core.data.ai.AiCredentialStore.encryptResult(newApiKey)
                                        if (resEnc.isFailure) {
                                            aiErrorMessage = "Errore Android Keystore: ${resEnc.exceptionOrNull()?.message ?: "riprova"}"
                                            aiTesting = false
                                            return@launch
                                        }
                                        resEnc.getOrThrow()
                                    } else null
                                    prefs.saveAiStudioConfig(providerId, model, customBaseUrl, encKey, supportsVision)
                                    val storedEnc = aiEncKeysByProvider[providerId.uppercase()].orEmpty()
                                    val plainKey = newApiKey ?: com.notebelle.core.data.ai.AiCredentialStore.decrypt(storedEnc)
                                    val cfg = com.notebelle.core.data.ai.AiStudioConfig(
                                        provider = com.notebelle.core.data.ai.AiProviderType.fromId(providerId),
                                        model = model,
                                        apiKey = plainKey,
                                        customBaseUrl = customBaseUrl,
                                        supportsVision = supportsVision,
                                        consentAccepted = true,
                                    )
                                    val res = com.notebelle.core.data.ai.AiStudioClient.testConnection(cfg)
                                    aiTesting = false
                                    res.onSuccess { reply ->
                                        prefs.setAiConsentAccepted(true)
                                        aiStatusMessage = "Connesso ($model): $reply"
                                    }.onFailure { err ->
                                        aiErrorMessage = err.message ?: "Verifica connessione fallita"
                                    }
                                }
                            },
                            onEnterLiveEditorTour = {
                                scope.launch {
                                    val existingId = onboardingDemoDocId
                                    if (existingId != null) {
                                        if (currentEditorDocId != existingId) {
                                            navController.navigate(Routes.editor(existingId))
                                        }
                                        return@launch
                                    }
                                    val isIt = java.util.Locale.getDefault().language.equals("it", ignoreCase = true)
                                    val (demoId, createdNbId) = withContext(Dispatchers.IO) {
                                        val existingNbs = orgRepo.notebooks.first()
                                        val (nb, tempNbId) = if (existingNbs.isNotEmpty()) {
                                            existingNbs.first() to null
                                        } else {
                                            val created = orgRepo.createNotebook(if (isIt) "Tour" else "Tour")
                                            created to created.id
                                        }
                                        val sec = orgRepo.sections(nb.id).first().firstOrNull()
                                            ?: orgRepo.createSection(nb.id, if (isIt) "Generale" else "General")
                                        val paper = PaperColor.WHITE
                                        val inkArgb = 0xFF0F172A.toInt()
                                        val mutedInkArgb = 0xFF334155.toInt()
                                        val doc = orgRepo.createDocument(
                                            sectionId = sec.id,
                                            title = if (isIt) "Il tuo foglio" else "Your Canvas",
                                            canvasType = CanvasType.PAGED,
                                            template = Template.RULED,
                                            paperColor = paper,
                                            pageLayoutMode = PageLayoutMode.VERTICAL,
                                        )
                                        val welcomeObjs = listOf(
                                            com.notebelle.core.model.SceneObject(
                                                id = "tour-title",
                                                payload = com.notebelle.core.model.ObjectPayload.TextPayload(
                                                    text = if (isIt) "Il tuo foglio VGnotes" else "Your VGnotes Canvas",
                                                    fontSize = 36f,
                                                    colorArgb = inkArgb,
                                                    width = 620f,
                                                    height = 58f,
                                                    bold = true,
                                                ),
                                                transform = com.notebelle.core.model.AffineTransform(tx = 72f, ty = 92f),
                                                z = 1,
                                            ),
                                            com.notebelle.core.model.SceneObject(
                                                id = "tour-hint",
                                                payload = com.notebelle.core.model.ObjectPayload.TextPayload(
                                                    text = if (isIt) {
                                                        "Qui puoi provare penna e strumenti. Le modifiche fatte nel riquadro in basso aggiornano subito la barra — e potrai cambiarle quando vuoi nelle Impostazioni."
                                                    } else {
                                                        "Try writing or drawing here. Choices in the panel below update your toolbar right away — and you can change them anytime in Settings."
                                                    },
                                                    fontSize = 21f,
                                                    colorArgb = mutedInkArgb,
                                                    width = 656f,
                                                    height = 116f,
                                                ),
                                                transform = com.notebelle.core.model.AffineTransform(tx = 72f, ty = 158f),
                                                z = 2,
                                            ),
                                        )
                                        docStore.saveInitialScene(
                                            com.notebelle.core.model.Scene(
                                                documentId = doc.id,
                                                canvasType = CanvasType.PAGED,
                                                pageSetup = doc.pageSetup,
                                                template = Template.RULED,
                                                paperColor = PaperColor.WHITE,
                                                objects = welcomeObjs,
                                            ),
                                        )
                                        doc.id to tempNbId
                                    }
                                    onboardingDemoDocId = demoId
                                    onboardingDemoNotebookId = createdNbId
                                    navController.navigate(Routes.editor(demoId))
                                }
                            },
                            onExitLiveEditorTour = {
                                val demoId = onboardingDemoDocId
                                val tempNbId = onboardingDemoNotebookId
                                if (demoId != null) {
                                    onboardingDemoDocId = null
                                    onboardingDemoNotebookId = null
                                    if (currentEditorDocId == demoId) {
                                        navController.popBackStack()
                                    }
                                    scope.launch(Dispatchers.IO) {
                                        runCatching {
                                            orgRepo.deleteForever(
                                                com.notebelle.core.model.TrashItem(
                                                    targetType = com.notebelle.core.model.TargetType.DOCUMENT,
                                                    id = demoId,
                                                    title = "",
                                                    deletedAt = 0L,
                                                ),
                                            )
                                            File(filesDir, "store/documents/$demoId").deleteRecursively()
                                            if (tempNbId != null) {
                                                val remaining = orgRepo.allDocuments().first()
                                                if (remaining.isEmpty()) {
                                                    orgRepo.deleteForever(
                                                        com.notebelle.core.model.TrashItem(
                                                            targetType = com.notebelle.core.model.TargetType.NOTEBOOK,
                                                            id = tempNbId,
                                                            title = "",
                                                            deletedAt = 0L,
                                                        ),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            },
                            onComplete = {
                                manualOnboardingOpen = false
                                scope.launch { prefs.setOnboardingCompleted(true) }
                            },
                        )
                    }
                    if (showUpdateDialog) {
                        availableUpdate?.let { rel ->
                            val sizeLabel = rel.apkSizeBytes?.let {
                                String.format(java.util.Locale.US, " (%.1f MB)", it / (1024.0 * 1024.0))
                            }.orEmpty()
                            androidx.compose.material3.AlertDialog(
                                onDismissRequest = { if (!updateDownloading) showUpdateDialog = false },
                                title = {
                                    androidx.compose.material3.Text(
                                        com.notebelle.core.designsystem.locale.l10n(
                                            "Aggiornamento disponibile · ${rel.tagName}",
                                            "Update available · ${rel.tagName}",
                                        ),
                                    )
                                },
                                text = {
                                    androidx.compose.foundation.layout.Column(
                                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                                    ) {
                                        androidx.compose.material3.Text(
                                            com.notebelle.core.designsystem.locale.l10n(
                                                "È disponibile una nuova versione di VGnotes$sizeLabel (versione attuale: v$appVersionName).",
                                                "A new version of VGnotes$sizeLabel is available (current: v$appVersionName).",
                                            ),
                                        )
                                        if (rel.releaseNotes.isNotBlank()) {
                                            androidx.compose.material3.Text(
                                                text = rel.releaseNotes.take(550),
                                                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        if (updateDownloading) {
                                            val pct = (updateDownloadProgress * 100f).toInt().coerceIn(0, 100)
                                            if (updateDownloadProgress >= 0f) {
                                                androidx.compose.material3.LinearProgressIndicator(
                                                    progress = { updateDownloadProgress.coerceIn(0f, 1f) },
                                                )
                                                androidx.compose.material3.Text(
                                                    text = com.notebelle.core.designsystem.locale.l10n(
                                                        "Download in corso… $pct%",
                                                        "Downloading update… $pct%",
                                                    ),
                                                    style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                                                )
                                            } else {
                                                androidx.compose.material3.LinearProgressIndicator()
                                            }
                                        }
                                        if (updateStatusIsError && !updateStatusMessage.isNullOrBlank()) {
                                            androidx.compose.material3.Text(
                                                text = updateStatusMessage!!,
                                                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                                color = androidx.compose.material3.MaterialTheme.colorScheme.error,
                                            )
                                        }
                                    }
                                },
                                confirmButton = {
                                    if (!updateDownloading) {
                                        androidx.compose.material3.Button(
                                            onClick = { startInAppUpdate(rel) },
                                        ) {
                                            androidx.compose.material3.Text(
                                                com.notebelle.core.designsystem.locale.l10n("Aggiorna ora", "Update now"),
                                            )
                                        }
                                    }
                                },
                                dismissButton = {
                                    if (updateDownloading) {
                                        androidx.compose.material3.TextButton(
                                            onClick = { cancelInAppUpdateDownload() },
                                        ) {
                                            androidx.compose.material3.Text(
                                                com.notebelle.core.designsystem.locale.l10n("Annulla", "Cancel"),
                                            )
                                        }
                                    } else {
                                        androidx.compose.foundation.layout.Row(
                                            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp),
                                        ) {
                                            androidx.compose.material3.TextButton(
                                                onClick = {
                                                    showUpdateDialog = false
                                                    scope.launch { prefs.setIgnoredUpdateTag(rel.tagName) }
                                                },
                                            ) {
                                                androidx.compose.material3.Text(
                                                    com.notebelle.core.designsystem.locale.l10n("Ignora", "Skip"),
                                                )
                                            }
                                            androidx.compose.material3.TextButton(
                                                onClick = { showUpdateDialog = false },
                                            ) {
                                                androidx.compose.material3.Text(
                                                    com.notebelle.core.designsystem.locale.l10n("Più tardi", "Later"),
                                                )
                                            }
                                        }
                                    }
                                },
                            )
                        }
                    }
                    settingsImportReport?.let { rep ->
                        androidx.compose.material3.AlertDialog(
                            onDismissRequest = { settingsImportReport = null },
                            title = { androidx.compose.material3.Text(l10n("Riepilogo importazione", "Import summary")) },
                            text = {
                                androidx.compose.foundation.layout.Column {
                                    androidx.compose.material3.Text("${rep.title} (${rep.format})")
                                    androidx.compose.material3.Text(
                                        l10n("Elementi importati: ${rep.objectCount}", "Imported items: ${rep.objectCount}"),
                                    )
                                    rep.notes.forEach { n -> androidx.compose.material3.Text("• $n") }
                                    rep.warnings.forEach { w -> androidx.compose.material3.Text("⚠ $w") }
                                }
                            },
                            confirmButton = {
                                val docId = rep.documentId
                                if (docId != null) {
                                    androidx.compose.material3.TextButton(
                                        onClick = {
                                            settingsImportReport = null
                                            navController.navigate(Routes.editor(docId))
                                        },
                                    ) { androidx.compose.material3.Text(l10n("Apri nota", "Open note")) }
                                }
                            },
                            dismissButton = {
                                androidx.compose.material3.TextButton(
                                    onClick = { settingsImportReport = null },
                                ) { androidx.compose.material3.Text(l10n("Chiudi", "Close")) }
                            },
                        )
                    }
                }
            }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingPdfIntent(intent)
    }

    /**
     * Gestisce "Apri con VGnotes" / "Condividi PDF o PowerPoint (.pptx)":
     * - Se PDF: copia subito i byte in cache interna evitando revoche dei permessi URI su HyperOS.
     * - Se PPTX: converte offline le slide in un PDF vettoriale tramite PptxToPdfConverter.
     * Poi crea la nota PAGED e invia la route al NavController tramite canale sicuro.
     */
    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_RUNNING_LOW) {
            com.notebelle.export.LatexFormulaRenderer.clearCache()
        }
        if (level >= TRIM_MEMORY_BACKGROUND) {
            com.notebelle.feature.home.clearHomeCoverBitmapCache()
        }
    }

    private fun cleanupStaleCacheFiles() {
        lifecycleScope.launch(Dispatchers.IO) {
            val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
            listOf("exports", "incoming_pdfs").forEach { dirName ->
                val dir = File(cacheDir, dirName)
                if (dir.isDirectory) {
                    dir.listFiles()?.forEach { f ->
                        if (f.lastModified() < cutoff) runCatching { f.deleteRecursively() }
                    }
                }
            }
            cacheDir.listFiles()?.forEach { f ->
                if ((f.name.startsWith("vg_import_") || f.name.startsWith("sn_inspect_")) && f.lastModified() < cutoff) {
                    runCatching { f.delete() }
                }
            }
        }
    }

    private fun handleIncomingPdfIntent(intent: Intent?) {
        val uri = extractPdfUriFromIntent(intent) ?: return
        lifecycleScope.launch {
            val cached = withContext(Dispatchers.IO) {
                val title = queryPdfTitle(uri)
                val dir = File(cacheDir, "incoming_pdfs").apply { mkdirs() }
                val ts = System.currentTimeMillis()
                val staged = File(dir, "incoming_$ts.tmp")
                val copied = runCatching {
                    contentResolver.openInputStream(uri)?.use { ins ->
                        staged.outputStream().use { outs -> ins.copyTo(outs, bufferSize = 64 * 1024) }
                    } ?: 0L
                }.getOrDefault(0L)
                if (copied < 4L || !staged.isFile) {
                    runCatching { staged.delete() }
                    return@withContext null
                }
                val header = ByteArray(4)
                val readHeader = runCatching {
                    staged.inputStream().use { it.read(header) }
                }.getOrDefault(0)
                val isPdf = readHeader == 4 &&
                    header[0] == 0x25.toByte() && header[1] == 0x50.toByte() &&
                    header[2] == 0x44.toByte() && header[3] == 0x46.toByte()
                val isZip = readHeader == 4 &&
                    header[0] == 0x50.toByte() && header[1] == 0x4B.toByte() &&
                    header[2] == 0x03.toByte() && header[3] == 0x04.toByte()

                when {
                    isPdf -> {
                        val cachedFile = File(dir, "pdf_$ts.pdf")
                        if (!staged.renameTo(cachedFile)) {
                            staged.copyTo(cachedFile, overwrite = true)
                            staged.delete()
                        }
                        title to Uri.fromFile(cachedFile)
                    }
                    isZip -> {
                        val tmpPptx = File(dir, "pptx_$ts.pptx")
                        val outPdf = File(dir, "pptx_$ts.pdf")
                        try {
                            if (!staged.renameTo(tmpPptx)) {
                                staged.copyTo(tmpPptx, overwrite = true)
                                staged.delete()
                            }
                            val converted = runCatching {
                                com.notebelle.imports.pptx.PptxToPdfConverter.convertToPdf(tmpPptx, outPdf)
                            }.getOrNull() ?: return@withContext null
                            title to Uri.fromFile(converted.pdfFile)
                        } finally {
                            runCatching { tmpPptx.delete() }
                            runCatching { staged.delete() }
                        }
                    }
                    else -> {
                        runCatching { staged.delete() }
                        null
                    }
                }
            } ?: return@launch
            val (title, localUri) = cached
            val nb = orgRepo.notebooks.first().firstOrNull() ?: orgRepo.createNotebook(l10nText("Quaderno", "Notebook"))
            val sec = orgRepo.sections(nb.id).first().firstOrNull() ?: orgRepo.createSection(nb.id, l10nText("Generale", "General"))
            val doc = orgRepo.createDocument(
                sectionId = sec.id,
                title = title,
                canvasType = CanvasType.PAGED,
                template = Template.BLANK,
                paperColor = PaperColor.WHITE,
                pageLayoutMode = PageLayoutMode.VERTICAL,
                gridColumns = 0,
                coverStyle = NoteCoverStyle.PREVIEW.key,
            )
            pendingNavRoutes.send(Routes.editorWithPdf(doc.id, localUri.toString()))
        }
    }

    @Suppress("DEPRECATION")
    private fun extractPdfUriFromIntent(intent: Intent?): Uri? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_VIEW -> intent.data ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            Intent.ACTION_SEND -> {
                val extra = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                extra ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            }
            else -> null
        }
    }

    private suspend fun importExternalNoteFromSettings(uri: Uri): SettingsImportReport = withContext(Dispatchers.IO) {
        val fallbackTitle = queryPdfTitle(uri)
        val tmpImport = File.createTempFile("vg_import_", ".bin", cacheDir)
        try {
            val copiedBytes = runCatching {
                contentResolver.openInputStream(uri)?.use { ins ->
                    tmpImport.outputStream().use { outs -> ins.copyTo(outs, bufferSize = 64 * 1024) }
                } ?: 0L
            }.getOrDefault(0L)
            if (copiedBytes <= 0L || !tmpImport.isFile) {
                return@withContext SettingsImportReport(
                    null, fallbackTitle, l10nText("Sconosciuto", "Unknown"), 0, emptyList(),
                    listOf(l10nText("Impossibile leggere il file selezionato.", "Unable to read the selected file.")),
                )
            }
            val nb = orgRepo.notebooks.first().firstOrNull() ?: orgRepo.createNotebook(l10nText("Quaderno", "Notebook"))
            val sec = orgRepo.sections(nb.id).first().firstOrNull() ?: orgRepo.createSection(nb.id, l10nText("Generale", "General"))

            val isVgDoc = runCatching {
                var hasScenePb = false
                java.util.zip.ZipInputStream(java.io.BufferedInputStream(java.io.FileInputStream(tmpImport))).use { zis ->
                    var e = zis.nextEntry
                    while (e != null) {
                        if (e.name == "scene.pb") { hasScenePb = true; break }
                        zis.closeEntry()
                        e = zis.nextEntry
                    }
                }
                hasScenePb
            }.getOrDefault(false)

            if (isVgDoc) {
                val createdDoc = orgRepo.createDocument(sec.id, fallbackTitle.ifBlank { l10nText("Nota VGnotes", "VGnotes note") }, CanvasType.PAGED)
                val imported = runCatching {
                    java.io.BufferedInputStream(java.io.FileInputStream(tmpImport)).use { ins ->
                        com.notebelle.export.NbDocExporter.importNbDoc(
                            input = ins,
                            targetDocumentId = createdDoc.id,
                            assets = docStore.assets,
                            targetAudioDir = docStore.audio.audioDir(createdDoc.id),
                        )
                    }
                }.getOrNull()
                if (imported == null) {
                    orgRepo.deleteDocument(createdDoc.id)
                    return@withContext SettingsImportReport(
                        null, fallbackTitle, "VGnotes (.vgdoc)", 0, emptyList(),
                        listOf(l10nText("Archivio .vgdoc/.nbdoc danneggiato o non valido.", "Corrupted or invalid .vgdoc/.nbdoc archive.")),
                    )
                }
                if (imported.importedAudioFiles > 0) {
                    docStore.audio.rewriteManifestDocumentId(createdDoc.id)
                }
                val finalTitle = imported.title.ifBlank { fallbackTitle }
                if (finalTitle != createdDoc.title) orgRepo.renameDocument(createdDoc.id, finalTitle)
                docStore.saveInitialScene(imported.scene.copy(documentId = createdDoc.id))
                return@withContext SettingsImportReport(
                    documentId = createdDoc.id,
                    title = finalTitle,
                    format = "VGnotes (.vgdoc)",
                    objectCount = imported.scene.objects.size,
                    notes = listOf(
                        l10nText("${imported.scene.objects.size} elementi importati", "${imported.scene.objects.size} items imported"),
                        l10nText("${imported.importedAssetIds.size} asset preservati", "${imported.importedAssetIds.size} assets preserved"),
                    ),
                    warnings = emptyList(),
                )
            }

            val createdDoc = orgRepo.createDocument(
                sectionId = sec.id,
                title = fallbackTitle.ifBlank { l10nText("Nota StarNote", "StarNote note") },
                canvasType = CanvasType.PAGED,
                template = Template.BLANK,
                paperColor = PaperColor.WHITE,
                pageLayoutMode = PageLayoutMode.VERTICAL,
            )
            val pdfMgr = com.notebelle.engine.pdf.PdfManager(applicationContext)
            val parsed = try {
                java.io.BufferedInputStream(java.io.FileInputStream(tmpImport)).use { ins ->
                    com.notebelle.imports.starnote.StarNoteParser.parseToScene(
                        input = ins,
                        targetDocumentId = createdDoc.id,
                        assets = docStore.assets,
                        fallbackTitle = fallbackTitle,
                        pdfInspector = { pdfBytes ->
                            val tmp = File.createTempFile("sn_inspect_", ".pdf", cacheDir)
                            try {
                                tmp.writeBytes(pdfBytes)
                                val handle = pdfMgr.handle(tmp.name, tmp)
                                if (handle != null && handle.pageCount > 0) {
                                    val sizes = (0 until handle.pageCount).map { idx -> handle.pageSizePoints(idx) }
                                    com.notebelle.imports.starnote.StarNoteParser.PdfPageInfo(handle.pageCount, sizes)
                                } else null
                            } finally {
                                tmp.delete()
                            }
                        },
                    )
                }
            } finally {
                pdfMgr.closeAll()
            }
            if (parsed.title != createdDoc.title) orgRepo.renameDocument(createdDoc.id, parsed.title)
            if (parsed.scene.canvasType != createdDoc.canvasType || parsed.scene.pageSetup != null) {
                orgRepo.updateDocumentCanvas(createdDoc.id, parsed.scene.canvasType, parsed.scene.pageSetup)
            }
            docStore.saveInitialScene(parsed.scene)
            SettingsImportReport(
                documentId = createdDoc.id,
                title = parsed.title,
                format = parsed.report.format,
                objectCount = parsed.report.objectCount,
                notes = parsed.report.fidelityNotes,
                warnings = parsed.warnings,
            )
        } finally {
            runCatching { tmpImport.delete() }
        }
    }

    private fun loadLocalSavedAudioRecordings(
        docTitlesById: Map<String, String>,
        lockedDocIds: Set<String> = emptySet(),
    ): List<com.notebelle.feature.settings.SavedAudioRecordingItem> {
        // Migra eventuali registrazioni salvate nella vecchia directory filesDir/documents/*/audio
        // verso filesDir/store/documents/*/audio (root reale di DocumentStore).
        val legacyRoot = File(filesDir, "documents")
        val docsRoot = File(filesDir, "store/documents")
        if (legacyRoot.isDirectory) {
            legacyRoot.listFiles()?.forEach { legacyDocDir ->
                val legacyAudio = File(legacyDocDir, "audio")
                if (legacyAudio.isDirectory) {
                    val targetAudio = File(docsRoot, "${legacyDocDir.name}/audio").apply { mkdirs() }
                    legacyAudio.listFiles()?.forEach { f ->
                        val dst = File(targetAudio, f.name)
                        if (f.isFile && !dst.exists()) {
                            runCatching { f.copyTo(dst, overwrite = false); f.delete() }
                        }
                    }
                    runCatching { legacyAudio.delete() }
                }
            }
        }
        if (!docsRoot.exists()) return emptyList()
        val items = mutableListOf<com.notebelle.feature.settings.SavedAudioRecordingItem>()
        docsRoot.listFiles()?.forEach { docDir ->
            if (!docDir.isDirectory) return@forEach
            val docId = docDir.name
            // Non esporre mai audio/trascrizioni di note protette da biometria nelle Impostazioni
            if (docId in lockedDocIds) return@forEach
            val docTitle = docTitlesById[docId].orEmpty().ifBlank { l10nText("Nota locale", "Local note") }
            val audioDir = File(docDir, "audio")
            if (!audioDir.isDirectory) return@forEach
            val manifestTracks = docStore.audio.listTracks(docId)
            val listedNames = mutableSetOf<String>()
            manifestTracks.forEach { t ->
                val f = docStore.audio.trackFile(docId, t.fileName)
                if (f.isFile) {
                    listedNames += f.name
                    items += com.notebelle.feature.settings.SavedAudioRecordingItem(
                        documentId = docId,
                        documentTitle = docTitle,
                        trackId = t.id,
                        trackTitle = t.title,
                        filePath = f.absolutePath,
                        durationMs = t.durationMs,
                        sizeBytes = f.length(),
                        createdAtMs = t.createdAtMs,
                        markerCount = t.markers.size,
                        hasTranscript = docStore.audio.hasTranscript(docId, t.id),
                    )
                }
            }
            // Eventuali file audio non ancora nel manifest
            audioDir.listFiles()?.forEach { f ->
                if (f.isFile &&
                    f.name !in listedNames &&
                    (f.name.endsWith(".m4a", ignoreCase = true) || f.name.endsWith(".aac", ignoreCase = true))
                ) {
                    items += com.notebelle.feature.settings.SavedAudioRecordingItem(
                        documentId = docId,
                        documentTitle = docTitle,
                        trackId = f.nameWithoutExtension,
                        trackTitle = f.nameWithoutExtension,
                        filePath = f.absolutePath,
                        durationMs = 0L,
                        sizeBytes = f.length(),
                        createdAtMs = f.lastModified(),
                        markerCount = 0,
                    )
                }
            }
        }
        return items.sortedByDescending { it.createdAtMs }
    }

    private fun queryDisplayName(uri: Uri): String {
        val raw = runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment
        return raw?.substringAfterLast('/')?.trim()?.takeIf { it.isNotBlank() } ?: "backup.vgbackup"
    }

    private fun formatTreeFolderLabel(treeUri: Uri): String {
        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull().orEmpty()
        if (docId.isBlank()) return treeUri.lastPathSegment ?: l10nText("Cartella selezionata", "Selected folder")
        val parts = docId.split(':', limit = 2)
        if (parts.size == 2) {
            val volume = if (parts[0].equals("primary", ignoreCase = true)) {
                l10nText("Memoria interna", "Internal storage")
            } else {
                parts[0]
            }
            val subPath = parts[1].trim('/')
            return if (subPath.isBlank()) volume else "$volume / $subPath"
        }
        return docId
    }

    private fun queryPdfTitle(uri: Uri): String {
        val raw = runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment
        return raw?.substringAfterLast('/')?.substringBeforeLast('.')?.trim()?.takeIf { it.isNotBlank() }
            ?: l10nText("Documento PDF", "PDF document")
    }
}
