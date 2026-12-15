package com.notebelle.feature.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.runtime.snapshotFlow
import androidx.ink.strokes.Stroke
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.notebelle.core.data.OrganizationRepository
import com.notebelle.core.data.VersionRepository
import com.notebelle.core.model.AffineTransform
import com.notebelle.core.model.Bounds
import com.notebelle.core.model.BrushType
import com.notebelle.core.model.BrushSpec
import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.InkToolType
import com.notebelle.core.model.Layer
import com.notebelle.core.model.LinkInfo
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.Scene
import com.notebelle.core.model.SceneObject
import com.notebelle.core.model.ShapeKind
import com.notebelle.core.model.StrokeData
import com.notebelle.core.model.StrokePoint
import com.notebelle.core.model.Template
import com.notebelle.core.model.TextAlignment
import com.notebelle.core.model.VersionInfo
import com.notebelle.core.model.l10nText
import com.notebelle.engine.document.CanvasConverter
import com.notebelle.engine.document.DocumentSession
import com.notebelle.engine.document.DocumentStore
import com.notebelle.engine.document.ObjectGeometry
import com.notebelle.engine.document.ObjectTransformChange
import com.notebelle.engine.document.PageLayout
import com.notebelle.engine.document.SpatialIndex
import com.notebelle.engine.document.StrokeGeometry
import com.notebelle.engine.document.TemplateGenerator
import com.notebelle.engine.ink.InkRenderer
import com.notebelle.engine.ink.InkStrokeBridge
import com.notebelle.engine.ink.InkStrokeCache
import com.notebelle.engine.ink.RenderStroke
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class VersionPreview(
    val version: VersionInfo,
    val bitmap: Bitmap?,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class EditorViewModel @Inject constructor(
    private val store: DocumentStore,
    private val orgRepo: OrganizationRepository,
    private val versionRepo: VersionRepository,
    private val linkRepo: com.notebelle.core.data.LinkRepository,
    private val prefs: com.notebelle.core.data.AppPreferences,
    @ApplicationContext private val context: Context,
    private val bookmarkRepo: com.notebelle.core.data.BookmarkRepository? = null,
) : ViewModel() {

    // Costruttore 6 argomenti per compatibilità con la suite di test esistente.
    constructor(
        store: DocumentStore,
        orgRepo: OrganizationRepository,
        versionRepo: VersionRepository,
        linkRepo: com.notebelle.core.data.LinkRepository,
        prefs: com.notebelle.core.data.AppPreferences,
        context: Context,
    ) : this(store, orgRepo, versionRepo, linkRepo, prefs, context, null)

    private val _uiState = MutableStateFlow(EditorUiState())
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    private val _preview = MutableStateFlow<VersionPreview?>(null)
    val preview: StateFlow<VersionPreview?> = _preview.asStateFlow()

    private val _links = MutableStateFlow<List<com.notebelle.core.model.LinkInfo>>(emptyList())
    val links: StateFlow<List<com.notebelle.core.model.LinkInfo>> = _links.asStateFlow()

    private val _backlinks = MutableStateFlow<List<com.notebelle.core.model.LinkInfo>>(emptyList())
    val backlinks: StateFlow<List<com.notebelle.core.model.LinkInfo>> = _backlinks.asStateFlow()

    private val _bookmarks = MutableStateFlow<List<com.notebelle.core.model.Bookmark>>(emptyList())
    val bookmarks: StateFlow<List<com.notebelle.core.model.Bookmark>> = _bookmarks.asStateFlow()

    private val _allBookmarks = MutableStateFlow<List<com.notebelle.core.model.Bookmark>>(emptyList())
    val allBookmarks: StateFlow<List<com.notebelle.core.model.Bookmark>> = _allBookmarks.asStateFlow()
    private val _bookmarkPins = MutableStateFlow<List<com.notebelle.core.model.BookmarkPin>>(emptyList())
    val bookmarkPins: StateFlow<List<com.notebelle.core.model.BookmarkPin>> = _bookmarkPins.asStateFlow()
    private val _userMessage = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 4)
    val userMessage: kotlinx.coroutines.flow.SharedFlow<String> = _userMessage
    // Fase 5B: stato tracce audio + player locale sincronizzato ai tratti.
    private val audioPlayer = com.notebelle.feature.editor.audio.DocumentAudioPlayer(viewModelScope, context)
    val audioPlayback: StateFlow<com.notebelle.feature.editor.audio.AudioPlaybackState> = audioPlayer.state
    private val _audioTracks = MutableStateFlow<List<com.notebelle.core.model.AudioTrackMeta>>(emptyList())
    val audioTracks: StateFlow<List<com.notebelle.core.model.AudioTrackMeta>> = _audioTracks.asStateFlow()
    private val _audioTranscripts = MutableStateFlow<Map<String, com.notebelle.core.model.AudioTranscript>>(emptyMap())
    val audioTranscripts: StateFlow<Map<String, com.notebelle.core.model.AudioTranscript>> = _audioTranscripts.asStateFlow()
    private val _audioTranscriptLanguage = MutableStateFlow(com.notebelle.core.model.TranscriptLanguage.ITALIAN)
    val audioTranscriptLanguage: StateFlow<com.notebelle.core.model.TranscriptLanguage> = _audioTranscriptLanguage.asStateFlow()
    private val _audioWhisperModel = MutableStateFlow(com.notebelle.core.model.WhisperModelOption.FASTCONFORMER_EU)
    val audioWhisperModel: StateFlow<com.notebelle.core.model.WhisperModelOption> = _audioWhisperModel.asStateFlow()
    @Volatile private var transcriptPanelOpenFlag: Boolean = false
    private var lastAutoAudioFocusStrokeId: String? = null
    private var audioStrokeIndexSeq: Long = -1L
    private var audioStrokeIndexByTrack: Map<String, List<Pair<String, Long>>> = emptyMap()
    private var audioQualitySetting: com.notebelle.core.model.AudioQuality = com.notebelle.core.model.AudioQuality.STANDARD_96
    private var audioVoiceCleanupSetting: Boolean = true
    private var audioTapFilterSetting: Boolean = true
    private var audioNoiseGateSetting: Boolean = false
    private var audioAutoTranscribeSetting: Boolean = false
    private val ocrProvider = com.notebelle.recognition.ocr.MlKitOcrProvider()
    private val ocrTextByKey = java.util.concurrent.ConcurrentHashMap<String, String>()

    private var linksJob: Job? = null
    private var bookmarksJob: Job? = null

    private var documentId: String = ""
    private var session: DocumentSession? = null
    private var sessionJob: Job? = null
    private val pendingStrokes = mutableListOf<Stroke>()
    private val strokeCache = InkStrokeCache()
    private val fragmentPreviewCache = InkStrokeCache()
    private data class SceneSnapshot(
        val objectsById: Map<String, SceneObject>,
        val spatialIndex: SpatialIndex,
        val seq: Long,
    )

    private var spatialIndex = SpatialIndex.build(emptyList())
    private var objectsById: Map<String, SceneObject> = emptyMap()
    @Volatile
    private var sceneSnapshot = SceneSnapshot(emptyMap(), SpatialIndex.build(emptyList()), -1L)
    private var cachedSeq = -1L
    private val erasedIds = mutableSetOf<String>()
    private val eraseCenters = mutableListOf<Pair<Float, Float>>()
    private var lastErasePoint: Pair<Float, Float>? = null
    private var rulerPositioned = false
    private var rawRulerAngle = 0f
    private val inkRenderer by lazy { InkRenderer(context.resources).apply { preloadTextures() } }
    private val exitScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Trasformazioni live: originali catturati a inizio gesture, preview aggiornata
    // durante il drag, un'unica entry Transform nel journal al rilascio.
    private var transformOriginals: Map<String, AffineTransform> = emptyMap()
    private var transformStartBounds: Bounds? = null
    // Resize non deformante di una singola casella di testo: varia larghezza/fontSize
    // con reflow, salvato come singola entry Modify al rilascio.
    private var textResizeOriginal: SceneObject? = null
    private var textResizePreview: SceneObject? = null
    private var userPickedTextColor = false

    private var indexJob: Job? = null
    private var hwrIndexJob: Job? = null
    @Volatile
    private var lastIndexedBody: String? = null
    @Volatile
    private var lastIndexedOcrBody: String? = null
    @Volatile
    private var lastIndexedHwrSignature: Long? = null
    @Volatile
    private var hwrDirty: Boolean = false
    @Volatile
    private var hwrAutoIndexEnabledSetting: Boolean = true
    @Volatile
    private var hwrLanguageTagSetting: String = "it-IT"
    @Volatile
    private var lastStylusTouchUptimeMs: Long = 0L

    private var viewportWidthPx = 0
    private var viewportHeightPx = 0
    private var screenDensity = 1f
    // Centratura iniziale della vista per le note PAGED (una volta per apertura).
    private var pagedCentered = false
    private val viewportChanges = MutableStateFlow(0)

    // Un solo thread per la cache di mesh native: le coroutine annullate dal
    // collectLatest non devono mai accedervi in parallelo.
    private val inkDispatcher = Dispatchers.Default.limitedParallelism(1)

    // Dichiarati PRIMA del blocco init{} perché il collector DataStore toolMemoryJson
    // può eseguire sincronamente su Dispatchers.Main.immediate all'avvio.
    private val toolSettings = mutableMapOf(
        BrushType.PEN to ToolSettings(0xFF1B5FAA.toInt(), 4f, 1f),
        BrushType.PENCIL to ToolSettings(0xFF434343.toInt(), 4f, 1f),
        BrushType.HIGHLIGHTER to ToolSettings(0xFFE8A33D.toInt(), 20f, 0.4f),
    )

    private val toolPatterns = mutableMapOf(
        BrushType.PEN to com.notebelle.core.model.StrokePattern.SOLID,
        BrushType.PENCIL to com.notebelle.core.model.StrokePattern.SOLID,
        BrushType.HIGHLIGHTER to com.notebelle.core.model.StrokePattern.SOLID,
    )

    // Dichiarati PRIMA di init{} perché i collector DataStore (aiProvider/aiConsent/aiWebService)
    // possono eseguire sincronamente su Dispatchers.Main.immediate già durante il costruttore!
    private val _libraryItems = MutableStateFlow<List<com.notebelle.feature.library.LibraryItem>>(emptyList())
    val libraryItems: StateFlow<List<com.notebelle.feature.library.LibraryItem>> = _libraryItems.asStateFlow()

    private val _aiConfig = MutableStateFlow(com.notebelle.core.data.ai.AiStudioConfig())
    val aiConfig: StateFlow<com.notebelle.core.data.ai.AiStudioConfig> = _aiConfig.asStateFlow()

    private val _aiNoteState = MutableStateFlow(com.notebelle.core.data.ai.AiNoteStudioState())
    val aiNoteState: StateFlow<com.notebelle.core.data.ai.AiNoteStudioState> = _aiNoteState.asStateFlow()

    private val _aiBusy = MutableStateFlow(false)
    val aiBusy: StateFlow<Boolean> = _aiBusy.asStateFlow()

    private val _aiError = MutableStateFlow<String?>(null)
    val aiError: StateFlow<String?> = _aiError.asStateFlow()

    private val _aiVisionNotice = MutableStateFlow<String?>(null)
    val aiVisionNotice: StateFlow<String?> = _aiVisionNotice.asStateFlow()

    private val _aiStreamingText = MutableStateFlow("")
    val aiStreamingText: StateFlow<String> = _aiStreamingText.asStateFlow()

    private var activeStreamingSessionId: String? = null

    private val _aiDiscoveredModels = MutableStateFlow<List<com.notebelle.core.data.ai.AiDiscoveredModel>>(emptyList())
    val aiDiscoveredModels: StateFlow<List<com.notebelle.core.data.ai.AiDiscoveredModel>> = _aiDiscoveredModels.asStateFlow()

    private val _aiModelsLoading = MutableStateFlow(false)
    val aiModelsLoading: StateFlow<Boolean> = _aiModelsLoading.asStateFlow()

    private val _aiModelsError = MutableStateFlow<String?>(null)
    val aiModelsError: StateFlow<String?> = _aiModelsError.asStateFlow()

    private var aiModelsLoadedForKey: String = ""

    private var aiJob: Job? = null

    init {
        // Posizione e configurazione strumenti della barra persistente: ripristinate all'apertura.
        viewModelScope.launch {
            prefs.toolbarPlacement.collect { name ->
                val placement = runCatching { ToolbarPlacement.valueOf(name) }.getOrDefault(ToolbarPlacement.TOP)
                _uiState.update { it.copy(toolbarPlacement = placement) }
            }
        }
        viewModelScope.launch {
            prefs.toolbarItemsJson.collect { raw ->
                applyToolbarItems(com.notebelle.core.model.ToolbarConfigCodec.decode(raw))
            }
        }
        viewModelScope.launch {
            prefs.holdDelayMs.collect { ms -> _uiState.update { it.copy(holdDelayMs = ms) } }
        }
        // Fase 2: astucci nominati. penPresets è sempre derivato dall'astuccio attivo.
        // Migrazione one-shot: se pen_boxes_json è vuoto, i preset legacy confluiscono
        // nel primo astuccio "Astuccio 1" e vengono persistiti (senza perdita).
        viewModelScope.launch {
            // Migrazione one-shot PRIMA di osservare: se fatta dentro il collector,
            // il re-persist poteva atterrare dopo un salvataggio preset e sovrascrivere
            // penPresets con i default (race visibile nei test in suite completa).
            val initialRaw = prefs.penBoxesJson.first()
            if (initialRaw.isBlank()) {
                val legacy = prefs.penPresetsJson.first()
                val migrated = com.notebelle.core.model.PenBoxCodec.resolve(initialRaw, legacy)
                prefs.setPenBoxesJson(com.notebelle.core.model.PenBoxCodec.encode(migrated))
                prefs.setActivePenBoxId(migrated.first().id)
            }
            // Collector sola lettura: non persiste, quindi non clobbera lo stato.
            combine(prefs.penBoxesJson, prefs.activePenBoxId) { boxesRaw, activeId -> boxesRaw to activeId }
                .collect { (boxesRaw, activeId) ->
                    val boxes = com.notebelle.core.model.PenBoxCodec.decode(boxesRaw)
                        .ifEmpty { com.notebelle.core.model.PenBoxCodec.defaults() }
                    val active = if (boxes.any { it.id == activeId }) activeId else boxes.first().id
                    _uiState.update {
                        it.copy(
                            penBoxes = boxes,
                            activePenBoxId = active,
                            penPresets = com.notebelle.core.model.PenBoxCodec.activePresets(boxes, active),
                        )
                    }
                }
        }
        viewModelScope.launch {
            prefs.penBoxX.collect { x -> _uiState.update { it.copy(penBoxX = x) } }
        }
        viewModelScope.launch {
            prefs.penBoxY.collect { y -> _uiState.update { it.copy(penBoxY = y) } }
        }
        viewModelScope.launch {
            prefs.penBoxMinimized.collect { m -> _uiState.update { it.copy(penBoxMinimized = m) } }
        }
        viewModelScope.launch {
            prefs.penBoxHideNames.collect { h -> _uiState.update { it.copy(penBoxHideNames = h) } }
        }
        viewModelScope.launch {
            prefs.penBoxVisible.collect { v -> _uiState.update { it.copy(penBoxVisible = v) } }
        }
        viewModelScope.launch {
            prefs.penBoxOrientation.collect { o -> _uiState.update { it.copy(penBoxOrientation = o) } }
        }
        viewModelScope.launch {
            prefs.penBoxSnap.collect { s -> _uiState.update { it.copy(penBoxSnap = s) } }
        }
        viewModelScope.launch {
            prefs.autoAddPage.collect { v ->
                _uiState.update { it.copy(autoAddPage = v) }
                refreshPageCount()
            }
        }
        viewModelScope.launch {
            prefs.pressureGamma.collect { g -> _uiState.update { it.copy(pressureGamma = g) } }
        }
        viewModelScope.launch {
            prefs.velocityFallback.collect { v -> _uiState.update { it.copy(velocityFallback = v) } }
        }
        viewModelScope.launch {
            prefs.stylusPrimaryAction.collect { v -> _uiState.update { it.copy(stylusPrimaryAction = v) } }
        }
        viewModelScope.launch {
            prefs.stylusSecondaryAction.collect { v -> _uiState.update { it.copy(stylusSecondaryAction = v) } }
        }
        viewModelScope.launch {
            prefs.stylusPrimaryKeyCode.collect { code -> _uiState.update { it.copy(stylusPrimaryKeyCode = code) } }
        }
        viewModelScope.launch {
            prefs.stylusSecondaryKeyCode.collect { code -> _uiState.update { it.copy(stylusSecondaryKeyCode = code) } }
        }
        viewModelScope.launch {
            prefs.toolbarColorSlots.collect { raw ->
                val parsed = parseToolbarColorSlots(raw)
                _uiState.update { it.copy(toolbarColors = parsed) }
            }
        }
        // Fase 2: ripristina ultimo spessore/colore/opacità/pattern per strumento + gomma (one-shot all'avvio).
        viewModelScope.launch {
            val raw = prefs.toolMemoryJson.first()
            if (raw.isNotBlank()) {
                val mem = com.notebelle.core.model.ToolMemoryCodec.decode(raw)
                listOf(BrushType.PEN, BrushType.PENCIL, BrushType.HIGHLIGHTER).forEach { bt ->
                    val b = mem.brushFor(bt)
                    toolSettings[bt] = ToolSettings(b.colorArgb, b.size, b.opacity)
                    toolPatterns[bt] = b.pattern
                }
                val activeBrush = (_uiState.value.tool as? EditorTool.Ink)?.brush ?: BrushType.PEN
                val activeMem = mem.brushFor(activeBrush)
                _uiState.update {
                    it.copy(
                        colorArgb = activeMem.colorArgb,
                        brushSize = activeMem.size,
                        brushOpacity = activeMem.opacity,
                        strokePattern = activeMem.pattern,
                        eraserSize = mem.eraserSize,
                        toolColorArgb = toolSettings.mapValues { e -> e.value.colorArgb },
                    )
                }
            }
        }
        viewModelScope.launch {
            prefs.stabilizerStrength.collect { s -> _uiState.update { it.copy(stabilizerStrength = s) } }
        }
        viewModelScope.launch {
            prefs.arcMenuItemsCsv.collect { raw ->
                _uiState.update { it.copy(arcMenuActions = com.notebelle.core.model.ArcMenuConfigCodec.decode(raw)) }
            }
        }
        bookmarkRepo?.let { repo ->
            viewModelScope.launch {
                repo.allBookmarks().collect { list -> _allBookmarks.value = list }
            }
        }
        // Ripristina le capability stylus già rilevate nelle sessioni precedenti
        // così updateStylusCapabilities evita scritture DataStore superflue.
        viewModelScope.launch {
            combine(
                prefs.stylusHasPressure,
                prefs.stylusHasTilt,
                prefs.stylusHasButtons,
            ) { p, t, b -> Triple(p, t, b) }.collect { (p, t, b) ->
                _uiState.update { cur ->
                    val nextP = cur.stylusHasPressure || p
                    val nextT = cur.stylusHasTilt || t
                    val nextB = cur.stylusHasButtons || b
                    if (nextP == cur.stylusHasPressure && nextT == cur.stylusHasTilt && nextB == cur.stylusHasButtons) {
                        cur
                    } else {
                        cur.copy(stylusHasPressure = nextP, stylusHasTilt = nextT, stylusHasButtons = nextB)
                    }
                }
            }
        }
        viewModelScope.launch {
            // StateFlow.map (non snapshotFlow): fuori dalla composition snapshotFlow
            // non emette affidabilmente sui cambi di zoom/pan, quindi refreshVisible
            // non veniva rieseguito dopo uno zoom-out senza commit → la lista visibile
            // restava culled per la vecchia camera e porzioni di contenuto sparivano.
            val camera = _uiState
                .map { Triple(it.zoom, it.panX, it.panY) }
                .distinctUntilChanged()
            // conflate (NON collectLatest): collectLatest cancellava il refresh in
            // corso a ogni tick di camera → durante zoom/pan continui la lista visibile
            // restava culled per la vecchia camera e i tratti comparivano/sparivano a
            // scatti (pop-in). Con conflate ogni refresh COMPLETA e poi si rilegge la
            // camera più recente: contenuto continuo e fluido per tutta la gesture.
            combine(camera, viewportChanges) { _, _ -> Unit }
                .conflate()
                .collect {
                    refreshVisible()
                }
        }
        viewModelScope.launch {
            prefs.audioQuality.collect { raw ->
                audioQualitySetting = com.notebelle.core.model.AudioQuality.fromStored(raw)
            }
        }
        viewModelScope.launch {
            prefs.audioVoiceCleanup.collect { enabled ->
                audioVoiceCleanupSetting = enabled
            }
        }
        viewModelScope.launch {
            prefs.audioTapFilter.collect { enabled ->
                audioTapFilterSetting = enabled
            }
        }
        viewModelScope.launch {
            prefs.audioNoiseGate.collect { enabled ->
                audioNoiseGateSetting = enabled
            }
        }
        viewModelScope.launch {
            prefs.audioVoiceBoost.collect { enabled ->
                audioPlayer.setVoiceBoost(enabled)
            }
        }
        viewModelScope.launch {
            prefs.audioStrokeHighlightEnabled.collect { enabled ->
                _uiState.update { it.copy(audioStrokeHighlightEnabled = enabled) }
            }
        }
        viewModelScope.launch {
            prefs.audioAutoTranscribe.collect { enabled ->
                audioAutoTranscribeSetting = enabled
            }
        }
        viewModelScope.launch {
            prefs.audioTranscriptLanguage.collect { code ->
                _audioTranscriptLanguage.value = com.notebelle.core.model.TranscriptLanguage.fromCode(code)
            }
        }
        viewModelScope.launch {
            prefs.audioWhisperModelId.collect { id ->
                _audioWhisperModel.value = com.notebelle.core.model.WhisperModelOption.fromId(id)
            }
        }
        viewModelScope.launch {
            prefs.fingerDrawingEnabled.collect { enabled ->
                _uiState.update { it.copy(fingerDrawingEnabled = enabled) }
            }
        }
        viewModelScope.launch {
            com.notebelle.feature.editor.audio.AudioRecordingService.completedTracks.collect { saved ->
                if (saved.documentId == documentId) {
                    refreshAudioTracks()
                    _userMessage.tryEmit(l10nText("Registrazione salvata: ${saved.title}", "Recording saved: ${saved.title}"))
                    if (audioAutoTranscribeSetting) {
                        val installed = com.notebelle.engine.audio.WhisperModelManager.firstInstalledModel(
                            context,
                            _audioWhisperModel.value,
                        )
                        if (installed != null) {
                            transcribeAudioTrack(saved.id, installed, _audioTranscriptLanguage.value)
                        }
                    }
                }
            }
        }
        viewModelScope.launch {
            prefs.hwrAutoIndexEnabled.collect { enabled ->
                hwrAutoIndexEnabledSetting = enabled
                if (!enabled) hwrIndexJob?.cancel()
            }
        }
        viewModelScope.launch {
            prefs.hwrLanguageTag.collect { lang -> hwrLanguageTagSetting = lang }
        }
        viewModelScope.launch {
            prefs.visualBookmarksVisible.collect { visible ->
                _uiState.update { it.copy(visualBookmarksVisible = visible) }
            }
        }
        viewModelScope.launch {
            combine(
                prefs.aiProvider,
                prefs.aiModel,
                prefs.aiCustomBaseUrl,
                prefs.aiEncryptedApiKey,
                prefs.aiModelSupportsVision,
            ) { prov, model, baseUrl, encKey, vision ->
                val plainKey = com.notebelle.core.data.ai.AiCredentialStore.decrypt(encKey)
                com.notebelle.core.data.ai.AiStudioConfig(
                    provider = com.notebelle.core.data.ai.AiProviderType.fromId(prov),
                    model = model,
                    apiKey = plainKey,
                    customBaseUrl = baseUrl,
                    supportsVision = vision,
                    consentAccepted = _aiConfig.value.consentAccepted,
                )
            }.collect { cfg ->
                val cur = _aiConfig.value
                _aiConfig.value = cfg.copy(
                    consentAccepted = cur.consentAccepted,
                    responseStyle = cur.responseStyle,
                    webService = cur.webService,
                    customWebUrl = cur.customWebUrl,
                )
            }
        }
        viewModelScope.launch {
            prefs.aiConsentAccepted.collect { accepted ->
                _aiConfig.update { it.copy(consentAccepted = accepted) }
            }
        }
        viewModelScope.launch {
            combine(
                prefs.aiWebService,
                prefs.aiCustomWebUrl,
                prefs.aiResponseStyle,
            ) { svc, customUrl, style ->
                Triple(
                    com.notebelle.core.data.ai.AiWebServicePref.fromId(svc),
                    customUrl,
                    com.notebelle.core.data.ai.AiResponseStyle.fromId(style),
                )
            }.collect { (svc, customUrl, style) ->
                _aiConfig.update { it.copy(webService = svc, customWebUrl = customUrl, responseStyle = style) }
            }
        }
        viewModelScope.launch {
            com.notebelle.engine.audio.WhisperOfflineTranscriber.completed.collect { (docId, transcript) ->
                if (docId == documentId) {
                    _audioTranscripts.update { it + (transcript.trackId to transcript) }
                    _userMessage.tryEmit("Trascrizione completata (${transcript.segments.size} segmenti)")
                }
                // Fase 7C: indicizza sempre la trascrizione completata in FTS5 (escluse note bloccate gestite da orgRepo)
                val fullText = transcript.segments.joinToString("\n") { it.text.trim() }.trim()
                val trackTitle = withContext(Dispatchers.IO) {
                    store.audio.listTracks(docId).firstOrNull { it.id == transcript.trackId }?.title.orEmpty()
                }
                orgRepo.indexDocumentTranscript(docId, transcript.trackId, trackTitle, fullText)
            }
        }
        viewModelScope.launch {
            com.notebelle.feature.editor.audio.AudioRecordingService.quickMarkerEvents.collect { (docId, label) ->
                if (docId == documentId) {
                    refreshAudioTracks()
                    _userMessage.tryEmit("$label aggiunto")
                }
            }
        }
        viewModelScope.launch {
            audioPlayer.state.collect { pb ->
                val trackId = pb.trackId
                if (trackId == null || !pb.isPlaying) {
                    if (_uiState.value.audioHighlightStrokeIds.isNotEmpty()) {
                        _uiState.update { it.copy(audioHighlightStrokeIds = emptySet()) }
                    }
                } else {
                    val curScene = session?.scene?.value
                    val matched = if (curScene != null) {
                        val seqNow = _uiState.value.sceneSeq
                        if (audioStrokeIndexSeq != seqNow) {
                            val grouped = HashMap<String, MutableList<Pair<String, Long>>>()
                            for (obj in curScene.objects) {
                                val st = (obj.payload as? ObjectPayload.StrokePayload)?.stroke ?: continue
                                val recId = st.audioRecordingId ?: continue
                                grouped.getOrPut(recId) { ArrayList() }.add(obj.id to st.audioOffsetMs)
                            }
                            grouped.values.forEach { list -> list.sortBy { it.second } }
                            audioStrokeIndexByTrack = grouped
                            audioStrokeIndexSeq = seqNow
                        }
                        val entries = audioStrokeIndexByTrack[trackId]
                        if (entries.isNullOrEmpty()) {
                            emptySet()
                        } else {
                            val windowStart = pb.positionMs - 1400L
                            val windowEnd = pb.positionMs + 600L
                            // Ricerca binaria O(log N): evita scansioni di migliaia di tratti sul Main Thread ogni 60 ms
                            var lo = 0
                            var hi = entries.size
                            while (lo < hi) {
                                val mid = (lo + hi) ushr 1
                                if (entries[mid].second < windowStart) lo = mid + 1 else hi = mid
                            }
                            val res = HashSet<String>()
                            var idx = lo
                            while (idx < entries.size && entries[idx].second <= windowEnd) {
                                res.add(entries[idx].first)
                                idx++
                            }
                            res
                        }
                    } else {
                        emptySet()
                    }
                    if (_uiState.value.audioHighlightStrokeIds != matched) {
                        _uiState.update { it.copy(audioHighlightStrokeIds = matched) }
                        if (_uiState.value.audioStrokeHighlightEnabled && matched.isNotEmpty()) {
                            val firstId = matched.first()
                            if (firstId != lastAutoAudioFocusStrokeId) {
                                lastAutoAudioFocusStrokeId = firstId
                                focusPageForAudioTimestamp(trackId, pb.positionMs, force = false)
                            }
                        }
                    }
                }
            }
        }
    }

    fun open(id: String) {
        if (session?.documentId == id) return
        sessionJob?.cancel()
        indexJob?.cancel()
        hwrIndexJob?.cancel()
        searchLocateJob?.cancel()
        searchHighlightJob?.cancel()
        val prevSession = session
        session = null
        if (prevSession != null) {
            pdfCache.clear()
            pdfWordCache.evictAll()
            exitScope.launch {
                pdfManager.closeAll()
                store.releaseShared(prevSession)
            }
        }
        documentId = id
        audioPlayer.stop()
        audioStrokeIndexSeq = -1L
        audioStrokeIndexByTrack = emptyMap()
        refreshAudioTracks(id)
        loadAiNoteState(id)
        lastIndexedBody = null
        lastIndexedOcrBody = null
        lastIndexedHwrSignature = null
        hwrDirty = false
        pagedCentered = false
        baseContentPages = null
        strokeCache.clear()
        objectsById = emptyMap()
        spatialIndex = SpatialIndex.build(emptyList())
        sceneSnapshot = SceneSnapshot(emptyMap(), spatialIndex, -1L)
        cachedSeq = -1L
        erasedIds.clear()
        eraseCenters.clear()
        lastErasePoint = null
        rulerPositioned = false
        rawRulerAngle = 0f
        transformOriginals = emptyMap()
        transformStartBounds = null
        textResizeOriginal = null
        textResizePreview = null
        linksJob?.cancel()
        linksJob = viewModelScope.launch {
            launch {
                linkRepo.linksFrom(id).collect { list ->
                    _links.value = list
                    _uiState.update { it.copy(linkedObjectIds = list.mapNotNull { l -> l.sourceObjectId }.toSet()) }
                }
            }
            launch { linkRepo.backlinks(id).collect { _backlinks.value = it } }
        }
        bookmarksJob?.cancel()
        bookmarksJob = viewModelScope.launch {
            launch { bookmarkRepo?.bookmarksForDocument(id)?.collect { _bookmarks.value = it } }
            launch { bookmarkRepo?.pinsForDocument(id)?.collect { _bookmarkPins.value = it } }
        }
        _uiState.update {
            it.copy(
                documentId = id,
                documentTitle = "",
                sessionReady = false,
                strokeCount = 0,
                sceneSeq = 0L,
                renderStrokes = emptyList(),
                pdfTextSelection = null,
                renderObjects = emptyList(),
                selection = emptySet(),
                selectionBounds = null,
                transformPreview = emptyMap(),
                objectPreview = emptyMap(),
                editingTextId = null,
                guides = emptyList(),
                erasePreview = emptySet(),
                eraseFragments = emptyList(),
                layers = emptyList(),
                activeLayerId = null,
                zoom = 1f,
                panX = 0f,
                panY = 0f,
                canUndo = false,
                canRedo = false,
                activeSearchQuery = "",
                searchHits = emptyList(),
                searchHitIndex = 0,
                searchHighlightBounds = null,
                searchScanning = false,
            )
        }
        sessionJob = viewModelScope.launch {
            val meta = withContext(Dispatchers.IO) { orgRepo.document(id) }
            _uiState.update {
                it.copy(documentTitle = meta?.title ?: id, canvasType = meta?.canvasType ?: CanvasType.INFINITE)
            }
            val newSession = withContext(Dispatchers.IO) {
                store.openShared(
                    id,
                    meta?.canvasType ?: CanvasType.INFINITE,
                    meta?.pageSetup,
                    meta?.paperColor ?: com.notebelle.core.model.PaperColor.WHITE,
                    meta?.pageLayoutMode ?: com.notebelle.core.model.PageLayoutMode.VERTICAL,
                    meta?.gridColumns ?: 0,
                )
            }
            if (!isActive) {
                exitScope.launch { store.releaseShared(newSession) }
                return@launch
            }
            session = newSession
            _uiState.update { it.copy(sessionReady = true) }
            if (pendingStrokes.isNotEmpty()) {
                val queued = pendingStrokes.toList()
                pendingStrokes.clear()
                addInkStrokes(newSession, queued)
            }
            // Livello di default: ogni documento ha almeno un livello utente.
            if (newSession.scene.value.layers.isEmpty()) {
                val default = Layer(UUID.randomUUID().toString(), "Livello 1", 0)
                newSession.layers(emptyList(), listOf(default))
            }
            val firstLayer = newSession.scene.value.layers.first()
            _uiState.update {
                it.copy(layers = newSession.scene.value.layers, activeLayerId = firstLayer.id)
            }
            // Template scelto alla creazione: applicato alla prima apertura
            // (scene vuota). Lo sfondo è un pattern; gli elementi sono oggetti.
            val initialTemplate = meta?.template ?: Template.BLANK
            if (initialTemplate != Template.BLANK && newSession.scene.value.objects.isEmpty()) {
                if (initialTemplate.isPreset) insertPreset(initialTemplate) else applyBackground(initialTemplate)
            }
            newSession.scene.collect { scene ->
                val stateBefore = _uiState.value
                val hiddenLayerIds = scene.layers.filterNot { it.visible }.mapTo(HashSet()) { it.id }
                val vpW = viewportWidthPx
                val vpH = viewportHeightPx
                val density = screenDensity
                // Indicizzazione e preparazione render off-main-thread in un unico passaggio
                // su inkDispatcher: evita associateBy sul Main thread e coalesca tutti gli
                // aggiornamenti di scena (visible + metadati + pageCount) in un solo _uiState.update.
                val computed = withContext(inkDispatcher) {
                    val byId = scene.objects.associateBy { it.id }
                    strokeCache.pruneDeleted(byId.keys)
                    val idx = SpatialIndex.build(scene.objects) { ObjectGeometry.boundsOf(it, byId) }
                    val vis = if (vpW > 0 && vpH > 0 && density > 0f) {
                        computeVisibleLists(
                            snap = SceneSnapshot(byId, idx, scene.lastSeq),
                            zoom = stateBefore.zoom,
                            panX = stateBefore.panX,
                            panY = stateBefore.panY,
                            vpW = vpW,
                            vpH = vpH,
                            density = density,
                            hiddenLayerIds = hiddenLayerIds,
                        )
                    } else {
                        null
                    }
                    Triple(byId, idx, vis)
                }
                val (byId, idx, visiblePair) = computed
                objectsById = byId
                spatialIndex = idx
                sceneSnapshot = SceneSnapshot(byId, idx, scene.lastSeq)
                cachedSeq = scene.lastSeq
                val activeLayer = _uiState.value.activeLayerId
                    ?.takeIf { id -> scene.layers.any { it.id == id && it.visible && !it.locked } }
                    ?: scene.layers.firstOrNull { it.visible && !it.locked }?.id
                    ?: _uiState.value.activeLayerId?.takeIf { id -> scene.layers.any { it.id == id } }
                    ?: scene.layers.firstOrNull()?.id
                val lockedOrHiddenLayers = scene.layers.filter { !it.visible || it.locked }.mapTo(HashSet()) { it.id }
                val nextPageCount = computePageCount(scene, _uiState.value)
                _uiState.update {
                    val autoTextColor = if (userPickedTextColor) it.textColorArgb else defaultTextColorFor(scene.paperColor)
                    val filteredSelection = if (lockedOrHiddenLayers.isEmpty()) {
                        it.selection
                    } else {
                        it.selection.filter { selId -> byId[selId]?.layerId !in lockedOrHiddenLayers }.toSet()
                    }
                    it.copy(
                        strokeCount = scene.objects.size,
                        sceneSeq = scene.lastSeq,
                        renderStrokes = visiblePair?.first ?: it.renderStrokes,
                        renderObjects = visiblePair?.second ?: it.renderObjects,
                        canvasType = scene.canvasType,
                        pageSetup = scene.pageSetup,
                        pageCount = nextPageCount ?: it.pageCount,
                        pageLayoutMode = scene.pageLayoutMode,
                        gridColumns = scene.gridColumns,
                        template = scene.template,
                        paperColor = scene.paperColor,
                        textColorArgb = autoTextColor,
                        layers = scene.layers,
                        activeLayerId = activeLayer,
                        selection = filteredSelection,
                        linkedObjectIds = _links.value.mapNotNull { l -> l.sourceObjectId }.toSet(),
                        canUndo = newSession.canUndo,
                        canRedo = newSession.canRedo,
                        selectionBounds = computeSelectionBounds(filteredSelection, it.transformPreview, it.objectPreview),
                    )
                }
                centerPagedOnFirstLayout()
                scheduleTextIndexing(scene)
                applyPendingJump()
            }
        }
    }

    fun rename(title: String) {
        viewModelScope.launch {
            orgRepo.renameDocument(documentId, title)
            _uiState.update { it.copy(documentTitle = title.trim()) }
        }
    }

    fun convertCanvas(target: CanvasType) {
        val current = session ?: return
        val converted = CanvasConverter.convert(current.scene.value, target)
        current.replaceScene(converted.canvasType, converted.pageSetup, converted.objects)
        viewModelScope.launch {
            orgRepo.updateDocumentCanvas(documentId, converted.canvasType, converted.pageSetup)
        }
    }

    // Aggiunge una pagina bianca in coda (tele PAGED/GRID_PAGES). Manuale.
    fun addPage() {
        val minPages = if (_uiState.value.autoAddPage) null else _uiState.value.pageCount
        session?.addPage(gridColumns(), minCurrentPages = minPages)
    }

    // Conteggio pagine DISACCOPIATO dalla scrittura: con "aggiunta automatica" OFF
    // (default) le pagine non crescono scrivendo né scrollando (solo pulsante
    // manuale); ON = crescita automatica a fine documento. Catch-up una tantum
    // all'apertura per coprire il contenuto dei documenti legacy.
    // Pagine minime per coprire il contenuto esistente, congelate alla prima
    // apertura PAGED (niente op journal extra → non interferisce con undo/versioni).
    private var baseContentPages: Int? = null

    private fun computePageCount(scene: Scene, state: EditorUiState): Int? {
        if (scene.canvasType != CanvasType.PAGED) {
            baseContentPages = null
            return null
        }
        if (state.autoAddPage) {
            val setup = scene.pageSetup ?: com.notebelle.core.model.PageSetup()
            val columns = effectiveGridColumns(scene.gridColumns, state.zoom, scene.pageSetup)
            val derived = PageLayout.pageCountForContent(scene.objects, scene.pageLayoutMode, setup, columns)
            return maxOf(scene.pageCount, derived)
        }
        // Con aggiunta automatica OFF, evita la scansione O(N) di pageCountForContent
        // dopo che baseContentPages è stato congelato alla prima apertura.
        // Per note orizzontali (es. slide PDF landscape) non aggiunge la pagina bianca
        // automatica in coda (l'utente può comunque aggiungerla con '+').
        val isLandscape = (scene.pageSetup?.width ?: 0f) > (scene.pageSetup?.height ?: 0f) * 1.05f
        val base = baseContentPages ?: run {
            val setup = scene.pageSetup ?: com.notebelle.core.model.PageSetup()
            val columns = effectiveGridColumns(scene.gridColumns, state.zoom, scene.pageSetup)
            val raw = PageLayout.pageCountForContent(scene.objects, scene.pageLayoutMode, setup, columns)
            val effective = if (isLandscape) (raw - 1).coerceAtLeast(1) else raw
            effective.also { baseContentPages = it }
        }
        return maxOf(scene.pageCount, base)
    }

    fun refreshPageCount() {
        val current = session ?: return
        val newCount = computePageCount(current.scene.value, _uiState.value) ?: return
        if (_uiState.value.pageCount != newCount) {
            _uiState.update { it.copy(pageCount = newCount) }
        }
    }

    fun setAutoAddPage(value: Boolean) {
        _uiState.update { it.copy(autoAddPage = value) }
        viewModelScope.launch { prefs.setAutoAddPage(value) }
        refreshPageCount()
    }

    // WP4c: curva pressione (gamma 0.5–2.0).
    fun setPressureGamma(value: Float) {
        val g = value.coerceIn(0.5f, 2.0f)
        _uiState.update { it.copy(pressureGamma = g) }
        viewModelScope.launch { prefs.setPressureGamma(g) }
    }

    // WP4c fallback velocità→spessore (toggle manuale).
    fun setVelocityFallback(value: Boolean) {
        _uiState.update { it.copy(velocityFallback = value) }
        viewModelScope.launch { prefs.setVelocityFallback(value) }
    }

    // WP4e mapping pulsanti penna (multi-brand: MotionEvent + KeyEvent).
    fun setStylusPrimaryAction(value: String) {
        _uiState.update { it.copy(stylusPrimaryAction = value) }
        viewModelScope.launch { prefs.setStylusPrimaryAction(value) }
    }

    fun setStylusSecondaryAction(value: String) {
        _uiState.update { it.copy(stylusSecondaryAction = value) }
        viewModelScope.launch { prefs.setStylusSecondaryAction(value) }
    }

    fun setStylusPrimaryKeyCode(code: Int) {
        _uiState.update { it.copy(stylusPrimaryKeyCode = code) }
        viewModelScope.launch { prefs.setStylusPrimaryKeyCode(code) }
    }

    fun setStylusSecondaryKeyCode(code: Int) {
        _uiState.update { it.copy(stylusSecondaryKeyCode = code) }
        viewModelScope.launch { prefs.setStylusSecondaryKeyCode(code) }
    }

    fun executeStylusButtonAction(actionStr: String) {
        when (com.notebelle.core.model.StylusButtonAction.fromStored(actionStr)) {
            com.notebelle.core.model.StylusButtonAction.TOGGLE_ERASER -> {
                if (_uiState.value.tool == EditorTool.Eraser) {
                    setTool(EditorTool.Ink(lastInkBrush), openSubToolbar = false)
                } else {
                    setTool(EditorTool.Eraser, openSubToolbar = false)
                }
            }
            com.notebelle.core.model.StylusButtonAction.LASSO -> {
                val cur = _uiState.value
                if (cur.tool == EditorTool.Select && cur.selectMode == SelectMode.LASSO) {
                    setTool(EditorTool.Ink(lastInkBrush), openSubToolbar = false)
                } else {
                    setTool(EditorTool.Select, openSubToolbar = false)
                    setSelectMode(SelectMode.LASSO)
                }
            }
            com.notebelle.core.model.StylusButtonAction.UNDO -> undo()
            com.notebelle.core.model.StylusButtonAction.REDO -> redo()
            com.notebelle.core.model.StylusButtonAction.NEXT_TOOL -> {
                val next = when (val cur = _uiState.value.tool) {
                    is EditorTool.Ink -> when (cur.brush) {
                        BrushType.PEN -> EditorTool.Ink(BrushType.PENCIL)
                        BrushType.PENCIL -> EditorTool.Ink(BrushType.HIGHLIGHTER)
                        BrushType.HIGHLIGHTER -> EditorTool.Eraser
                        BrushType.ERASER -> EditorTool.Ink(BrushType.PEN)
                    }
                    else -> EditorTool.Ink(BrushType.PEN)
                }
                setTool(next, openSubToolbar = false)
            }
            com.notebelle.core.model.StylusButtonAction.ARC_MENU -> toggleArcMenu()
            com.notebelle.core.model.StylusButtonAction.NONE,
            com.notebelle.core.model.StylusButtonAction.ERASER_HOLD,
            -> Unit
        }
    }

    fun setStabilizerStrength(value: Float) {
        val clamped = value.coerceIn(0f, 1f)
        _uiState.update { it.copy(stabilizerStrength = clamped) }
        viewModelScope.launch { prefs.setStabilizerStrength(clamped) }
    }

    fun setArcMenuActions(actions: List<com.notebelle.core.model.ArcMenuAction>) {
        val normalized = com.notebelle.core.model.ArcMenuConfigCodec.normalize(actions)
        _uiState.update { it.copy(arcMenuActions = normalized) }
        viewModelScope.launch { prefs.setArcMenuItemsCsv(com.notebelle.core.model.ArcMenuConfigCodec.encode(normalized)) }
    }

    fun toggleArcMenu() {
        _uiState.update { it.copy(arcMenuOpen = !it.arcMenuOpen, subToolbarOpen = false, penBoxPanelOpen = false) }
    }

    fun closeArcMenu() {
        if (_uiState.value.arcMenuOpen) {
            _uiState.update { it.copy(arcMenuOpen = false) }
        }
    }

    fun setStrokePattern(pattern: com.notebelle.core.model.StrokePattern) {
        _uiState.update { it.copy(strokePattern = pattern) }
        val tool = _uiState.value.tool
        if (tool is EditorTool.Ink) {
            toolPatterns[tool.brush] = pattern
            persistToolMemory()
            syncEditingPreset()
        }
    }

    // Gestisce i KeyEvent hardware dei tasti laterali (Xiaomi/Redmi, Samsung S Pen,
    // Lenovo, Wacom, penne Bluetooth/USI). Ritorna true se l'evento è consumato.
    fun handleStylusKeyEvent(keyCode: Int, isDown: Boolean, repeatCount: Int = 0): Boolean {
        val state = _uiState.value
        val slot = com.notebelle.engine.ink.StylusInput.classifyStylusKeyCode(
            keyCode = keyCode,
            customPrimaryKeyCode = state.stylusPrimaryKeyCode,
            customSecondaryKeyCode = state.stylusSecondaryKeyCode,
        ) ?: return false
        if (!state.stylusHasButtons) {
            _uiState.update { it.copy(stylusHasButtons = true) }
            viewModelScope.launch {
                prefs.setStylusCapabilities(state.stylusHasPressure, state.stylusHasTilt, true)
            }
        }
        val actionStr = when (slot) {
            com.notebelle.engine.ink.StylusButtonSlot.PRIMARY -> state.stylusPrimaryAction
            com.notebelle.engine.ink.StylusButtonSlot.SECONDARY -> state.stylusSecondaryAction
        }
        val action = com.notebelle.core.model.StylusButtonAction.fromStored(actionStr)
        if (action == com.notebelle.core.model.StylusButtonAction.NONE) return false
        if (action == com.notebelle.core.model.StylusButtonAction.ERASER_HOLD) {
            _uiState.update { it.copy(stylusKeyEraserHeld = isDown) }
            return true
        }
        if (isDown && repeatCount == 0) {
            executeStylusButtonAction(action.storedValue)
        }
        return true
    }

    fun setToolbarColorSlot(index: Int, argb: Int) {
        val current = _uiState.value.toolbarColors
        if (index !in current.indices) return
        val updated = current.toMutableList().also { it[index] = argb }
        _uiState.update { it.copy(toolbarColors = updated) }
        setColor(argb)
        val encoded = updated.joinToString(",") { it.toString() }
        viewModelScope.launch { prefs.setToolbarColorSlots(encoded) }
    }

    fun resetToolbarColorSlots() {
        _uiState.update { it.copy(toolbarColors = EditorUiState.DEFAULT_TOOLBAR_COLORS) }
        viewModelScope.launch { prefs.setToolbarColorSlots("") }
    }

    private fun parseToolbarColorSlots(raw: String): List<Int> {
        if (raw.isBlank()) return EditorUiState.DEFAULT_TOOLBAR_COLORS
        val parts = raw.split(",").mapNotNull { it.trim().toIntOrNull() }
        return if (parts.size == EditorUiState.DEFAULT_TOOLBAR_COLORS.size) parts else EditorUiState.DEFAULT_TOOLBAR_COLORS
    }

    // Sheet "Penna avanzate" (sub-toolbar / Settings).
    fun setPenAdvancedOpen(value: Boolean) {
        _uiState.update { it.copy(penAdvancedOpen = value) }
    }

    // WP4a: capability rilevate dal MotionEvent dello stylus (OR monotono:
    // una volta osservata una capability non viene mai azzerata in hover o a
    // pulsante rilasciato → nessuna scrittura DataStore/ricomposizione a 240 Hz).
    fun updateStylusCapabilities(e: android.view.MotionEvent) {
        lastStylusTouchUptimeMs = android.os.SystemClock.uptimeMillis()
        val cur = _uiState.value
        if (cur.stylusHasPressure && cur.stylusHasTilt && cur.stylusHasButtons) return
        val next = com.notebelle.engine.ink.StylusCapabilities(
            hasPressure = cur.stylusHasPressure,
            hasTilt = cur.stylusHasTilt,
            hasButtons = cur.stylusHasButtons,
        ).merge(
            pressure = com.notebelle.engine.ink.StylusInput.hasRealPressure(e),
            tilt = com.notebelle.engine.ink.StylusInput.hasTilt(e),
            buttons = com.notebelle.engine.ink.StylusInput.hasButtons(e),
        )
        if (next.hasPressure != cur.stylusHasPressure ||
            next.hasTilt != cur.stylusHasTilt ||
            next.hasButtons != cur.stylusHasButtons
        ) {
            _uiState.update {
                it.copy(
                    stylusHasPressure = next.hasPressure,
                    stylusHasTilt = next.hasTilt,
                    stylusHasButtons = next.hasButtons,
                )
            }
            viewModelScope.launch {
                prefs.setStylusCapabilities(next.hasPressure, next.hasTilt, next.hasButtons)
            }
        }
    }

    // Cambia il colore della carta (bianco/beige/scuro).
    fun setPaperColor(color: com.notebelle.core.model.PaperColor) {
        val current = session ?: return
        val id = documentId
        current.setPaperColor(color)
        if (!userPickedTextColor) {
            _uiState.update { it.copy(textColorArgb = defaultTextColorFor(color)) }
        }
        viewModelScope.launch(Dispatchers.IO) {
            orgRepo.updateDocumentMetadata(id, paperColor = color)
        }
    }

    private fun defaultTextColorFor(paper: com.notebelle.core.model.PaperColor): Int =
        if (paper == com.notebelle.core.model.PaperColor.DARK) 0xFFF5F5F7.toInt() else 0xFF1A1A1A.toInt()

    // Cambia la disposizione delle pagine PAGED (Verticale/Griglia).
    // Gli oggetti seguono la pagina a cui appartengono.
    fun setPageLayoutMode(mode: com.notebelle.core.model.PageLayoutMode) {
        val current = session ?: return
        val id = documentId
        val state = _uiState.value
        val oldCols = if (state.pageLayoutMode == com.notebelle.core.model.PageLayoutMode.VERTICAL) {
            1
        } else {
            effectiveGridColumns(state.gridColumns, state.zoom, state.pageSetup)
        }
        val newCols = if (mode == com.notebelle.core.model.PageLayoutMode.VERTICAL) {
            1
        } else {
            effectiveGridColumns(state.gridColumns, state.zoom, state.pageSetup)
        }
        baseContentPages = null
        current.setPageLayoutMode(mode, effectiveOldColumns = oldCols, effectiveNewColumns = newCols)
        viewModelScope.launch(Dispatchers.IO) {
            orgRepo.updateDocumentMetadata(id, pageLayoutMode = mode)
        }
    }

    // Colonne effettive della griglia: quelle scelte dall'utente se > 0,
    // altrimenti adattive alla larghezza del viewport (a zoom di riferimento 1f,
    // così il pinch-zoom non rimescola le pagine né stacca il contenuto).
    private fun effectiveGridColumns(chosen: Int, zoom: Float, setup: com.notebelle.core.model.PageSetup?): Int {
        if (chosen > 0) return chosen
        return PageLayout.gridColumns(viewportWidthPx, 1f, screenDensity, setup ?: com.notebelle.core.model.PageSetup())
    }

    // Colonne della griglia correnti (per il rendering).
    fun gridColumns(): Int {
        val state = _uiState.value
        return effectiveGridColumns(state.gridColumns, state.zoom, state.pageSetup)
    }

    // Imposta il numero di colonne della griglia (0 = adattive).
    fun setGridColumns(columns: Int) {
        val current = session ?: return
        val id = documentId
        val state = _uiState.value
        val oldCols = effectiveGridColumns(state.gridColumns, state.zoom, state.pageSetup)
        val newCols = effectiveGridColumns(columns, state.zoom, state.pageSetup)
        baseContentPages = null
        current.setGridColumns(columns, effectiveOldColumns = oldCols, effectiveNewColumns = newCols)
        viewModelScope.launch(Dispatchers.IO) {
            orgRepo.updateDocumentMetadata(id, gridColumns = columns)
        }
    }

    fun versions(): Flow<List<VersionInfo>> = versionRepo.versions(documentId)

    fun saveManualVersion(label: String?) {
        val current = session ?: return
        viewModelScope.launch {
            versionRepo.saveVersion(documentId, current.scene.value, label, isManual = true)
        }
    }

    fun showVersionPreview(versionId: String) {
        viewModelScope.launch {
            val version = versionRepo.versions(documentId).first().find { it.id == versionId }
                ?: return@launch
            val scene = versionRepo.loadSnapshot(versionId) ?: return@launch
            val bitmap = withContext(Dispatchers.Default) { renderPreviewBitmap(scene) }
            _preview.value = VersionPreview(version, bitmap)
        }
    }

    fun dismissPreview() {
        _preview.value = null
    }

    fun restoreVersion(versionId: String) {
        val current = session ?: return
        val id = documentId
        viewModelScope.launch {
            val snapshot = versionRepo.loadSnapshot(versionId) ?: return@launch
            // Il ripristino non è mai distruttivo: prima salva la corrente.
            versionRepo.saveVersion(id, current.scene.value, "Pre-ripristino", isManual = true)
            val restoredLayers = snapshot.layers.ifEmpty { current.scene.value.layers }
            baseContentPages = null
            current.replaceScene(
                newType = snapshot.canvasType,
                newSetup = snapshot.pageSetup,
                newObjects = snapshot.objects,
                newTemplate = snapshot.template,
                newPageCount = snapshot.pageCount,
                newPaperColor = snapshot.paperColor,
                newPageLayoutMode = snapshot.pageLayoutMode,
                newGridColumns = snapshot.gridColumns,
                newLayers = restoredLayers,
            )
            orgRepo.updateDocumentMetadata(
                id = id,
                canvasType = snapshot.canvasType,
                pageSetup = snapshot.pageSetup,
                updatePageSetup = true,
                template = snapshot.template,
                paperColor = snapshot.paperColor,
                pageLayoutMode = snapshot.pageLayoutMode,
                gridColumns = snapshot.gridColumns,
            )
            _preview.value = null
        }
    }

    fun deleteDocument() {
        sessionJob?.cancel()
        indexJob?.cancel()
        hwrIndexJob?.cancel()
        searchLocateJob?.cancel()
        searchHighlightJob?.cancel()
        val current = session
        val id = documentId
        session = null
        exitScope.launch {
            current?.close()
            if (id.isNotEmpty()) orgRepo.deleteDocument(id)
        }
    }

    // Chiamato all'uscita dall'editor: snapshot automatico coalesced + chiusura.
    fun onExit() {
        sessionJob?.cancel()
        indexJob?.cancel()
        hwrIndexJob?.cancel()
        searchLocateJob?.cancel()
        searchHighlightJob?.cancel()
        pdfCache.clear()
        val current = session
        session = null
        if (current == null) {
            exitScope.launch { pdfManager.closeAll() }
            return
        }
        val scene = current.scene.value
        val id = documentId
        val prevIndexed = lastIndexedBody
        val prevOcr = lastIndexedOcrBody
        val shouldFlushHwr = hwrDirty && hwrAutoIndexEnabledSetting
        val hwrLang = hwrLanguageTagSetting
        hwrDirty = false
        exitScope.launch {
            val body = extractTypedBody(scene)
            if (body != prevIndexed) {
                orgRepo.indexDocumentBody(id, body)
                lastIndexedBody = body
            }
            val ocrBody = extractOcrBody(scene)
            if (ocrBody != prevOcr) {
                orgRepo.indexDocumentOcr(id, ocrBody)
                lastIndexedOcrBody = ocrBody
            }
            if (shouldFlushHwr) {
                runCatching {
                    val res = com.notebelle.recognition.ocr.HandwritingRecognizer.recognizeSceneWithBounds(scene, hwrLang)
                    com.notebelle.recognition.ocr.HandwritingRecognizer.saveLineBoxes(
                        java.io.File(context.filesDir, "store/documents/$id"),
                        res.lines,
                    )
                    orgRepo.indexDocumentHandwriting(id, res.fullText)
                }
            }
            versionRepo.maybeAutoSnapshot(id, scene)
            // Salva anteprima reale del foglio per la copertina di default in Home.
            runCatching {
                val thumb = com.notebelle.export.ScenePageRasterizer.generateCoverThumbnail(
                    scene = scene,
                    assets = store.assets,
                    pdfManager = pdfManager,
                )
                val coversDir = java.io.File(context.filesDir, "covers").apply { mkdirs() }
                val target = java.io.File(coversDir, "$id.png")
                if (thumb != null) {
                    try {
                        val tmp = java.io.File(coversDir, "$id.png.tmp")
                        java.io.FileOutputStream(tmp).use { out ->
                            thumb.compress(Bitmap.CompressFormat.PNG, 90, out)
                        }
                        if (!tmp.renameTo(target)) {
                            tmp.copyTo(target, overwrite = true)
                            tmp.delete()
                        }
                    } finally {
                        if (!thumb.isRecycled) thumb.recycle()
                    }
                } else if (target.exists()) {
                    target.delete()
                }
            }
            orgRepo.touchDocument(id)
            pdfManager.closeAll()
            store.releaseShared(current)
        }
    }

    // --- Fase 5 (5A — Split-view in-app) ---

    fun allDocumentsFlow(): Flow<List<com.notebelle.core.model.DocumentMeta>> = orgRepo.allDocuments()

    fun lockedDocumentIdsFlow(): Flow<Set<String>> = kotlinx.coroutines.flow.combine(
        orgRepo.allDocuments(),
        orgRepo.notebooks,
        orgRepo.allSections,
    ) { docs, notebooks, sections ->
        val lockedNbIds = notebooks.filter { it.isLocked }.mapTo(HashSet()) { it.id }
        val lockedSecIds = sections.filter { it.notebookId in lockedNbIds }.mapTo(HashSet()) { it.id }
        docs.filter { it.isLocked || it.sectionId in lockedSecIds }.mapTo(HashSet()) { it.id }
    }

    suspend fun createBlankNoteForSplit(): String = withContext(Dispatchers.IO) {
        val currentMeta = if (documentId.isNotBlank()) orgRepo.document(documentId) else null
        val targetSectionId = currentMeta?.sectionId
            ?: orgRepo.notebooks.first().firstOrNull()?.let { nb ->
                orgRepo.sections(nb.id).first().firstOrNull()?.id
            }
            ?: run {
                val nb = orgRepo.createNotebook("Appunti")
                orgRepo.createSection(nb.id, "Generale").id
            }
        val created = orgRepo.createDocument(
            sectionId = targetSectionId,
            title = l10nText("Nuova nota", "New note"),
            canvasType = CanvasType.PAGED,
        )
        created.id
    }

    /** Sincronizza strumento e stile dalla toolbar condivisa quando si cambia pannello attivo nello Split-view. */
    fun syncToolStyleFrom(source: EditorUiState) {
        _uiState.update {
            it.copy(
                tool = source.tool,
                colorArgb = source.colorArgb,
                brushSize = source.brushSize,
                brushOpacity = source.brushOpacity,
                strokePattern = source.strokePattern,
                eraserMode = source.eraserMode,
                eraserSize = source.eraserSize,
                selectMode = source.selectMode,
                shapeBrushType = source.shapeBrushType,
                shapeFillEnabled = source.shapeFillEnabled,
                shapeDashed = source.shapeDashed,
                highlighterStraightLine = source.highlighterStraightLine,
                rulerEnabled = source.rulerEnabled,
                subToolbarOpen = false,
                penBoxPanelOpen = false,
            )
        }
    }

    fun currentPageDisplay(): Pair<Int, Int>? {
        val st = _uiState.value
        val (cx, cy) = currentViewportWorldCenter()
        if (st.canvasType != CanvasType.INFINITE && st.pageCount > 0) {
            val setup = st.pageSetup ?: com.notebelle.core.model.PageSetup()
            val columns = if (st.gridColumns > 0) st.gridColumns
                else PageLayout.gridColumns(st.viewportWidthPx, 1f, screenDensity, setup)
            var bestIdx = 0
            var bestDist = Float.POSITIVE_INFINITY
            for (i in 0 until st.pageCount) {
                val rect = PageLayout.pageRect(st.pageLayoutMode, setup, i, columns)
                if (rect.contains(cx, cy)) {
                    return (i + 1) to st.pageCount
                }
                val dx = when {
                    cx < rect.minX -> rect.minX - cx
                    cx > rect.maxX -> cx - rect.maxX
                    else -> 0f
                }
                val dy = when {
                    cy < rect.minY -> rect.minY - cy
                    cy > rect.maxY -> cy - rect.maxY
                    else -> 0f
                }
                val d = dx * dx + dy * dy
                if (d < bestDist) {
                    bestDist = d
                    bestIdx = i
                }
            }
            return (bestIdx + 1).coerceIn(1, st.pageCount) to st.pageCount
        }
        // Tela infinita con PDF importato: mostra comunque pagina corrente / totale PDF.
        val pdfPages = st.renderObjects
            .filter { !it.hidden && it.payload is ObjectPayload.PdfPagePayload }
            .sortedWith(compareBy<SceneObject> { it.transform.ty }.thenBy { it.transform.tx })
        if (pdfPages.isEmpty()) return null
        var bestIdx = 0
        var bestDist = Float.POSITIVE_INFINITY
        pdfPages.forEachIndexed { idx, obj ->
            val p = obj.payload as ObjectPayload.PdfPagePayload
            val minX = obj.transform.tx
            val minY = obj.transform.ty
            val maxX = minX + p.width
            val maxY = minY + p.height
            if (cx in minX..maxX && cy in minY..maxY) {
                return (idx + 1) to pdfPages.size
            }
            val dy = when {
                cy < minY -> minY - cy
                cy > maxY -> cy - maxY
                else -> 0f
            }
            val dx = when {
                cx < minX -> minX - cx
                cx > maxX -> cx - maxX
                else -> 0f
            }
            val d = dx * dx + dy * dy
            if (d < bestDist) {
                bestDist = d
                bestIdx = idx
            }
        }
        return (bestIdx + 1) to pdfPages.size
    }

    private fun renderPreviewBitmap(scene: Scene): Bitmap? {
        val visibleLayerIds = scene.layers.filter { it.visible }.mapTo(HashSet()) { it.id }
        val hasLayers = scene.layers.isNotEmpty()
        val visible = scene.objects.filter { obj ->
            !obj.hidden && (!hasLayers || obj.layerId == null || obj.layerId in visibleLayerIds)
        }
        if (visible.isEmpty()) return null
        val strokes = InkStrokeCache().sync(visible)
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        val byId = scene.objects.associateBy { it.id }
        visible.forEach { obj ->
            val b = ObjectGeometry.boundsOf(obj, byId)
            if (b.minX < minX) minX = b.minX
            if (b.minY < minY) minY = b.minY
            if (b.maxX > maxX) maxX = b.maxX
            if (b.maxY > maxY) maxY = b.maxY
        }
        val width = 640
        val height = 440
        val padding = 16f
        val availW = width - padding * 2f
        val availH = height - padding * 2f
        val contentW = (maxX - minX).coerceAtLeast(1f)
        val contentH = (maxY - minY).coerceAtLeast(1f)
        val zoom = minOf(availW / contentW, availH / contentH)
        val panX = (width - contentW * zoom) / 2f - minX * zoom
        val panY = (height - contentH * zoom) / 2f - minY * zoom
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        canvas.drawColor(scene.paperColor.paperArgb)
        val matrix = android.graphics.Matrix().apply {
            setScale(zoom, zoom)
            postTranslate(panX, panY)
        }
        val renderer = ObjectRenderer(assetFile = { assetId -> store.assets.file(scene.documentId, assetId) }, pdfSource = pdfSource)
        val save = canvas.save()
        canvas.concat(matrix)
        val darkPaper = scene.paperColor == com.notebelle.core.model.PaperColor.DARK
        visible.filter { it.payload !is ObjectPayload.StrokePayload }
            .sortedBy { it.z }
            .forEach { renderer.draw(canvas, it, byId, darkPaper = darkPaper, scalePxPerWorld = zoom) }
        for (rs in strokes) {
            inkRenderer.drawStrokeOffscreen(canvas, rs, matrix)
        }
        canvas.restoreToCount(save)
        return bitmap
    }

    fun onViewportChanged(widthPx: Int, heightPx: Int, density: Float) {
        if (widthPx == viewportWidthPx && heightPx == viewportHeightPx && density == screenDensity) return
        viewportWidthPx = widthPx
        viewportHeightPx = heightPx
        screenDensity = density
        _uiState.update { it.copy(viewportWidthPx = widthPx, viewportHeightPx = heightPx) }
        viewportChanges.value++
        centerPagedOnFirstLayout()
        applyPendingJump()
    }

    // All'apertura di una nota PAGED, centra la vista sulla prima pagina (colonna
    // centrata orizzontalmente, pagina in alto) con la larghezza pagina adattata
    // al viewport. Una sola volta per apertura; poi lo scroll è libero in verticale.
    private fun centerPagedOnFirstLayout() {
        val state = _uiState.value
        if (state.canvasType != CanvasType.PAGED || pagedCentered) return
        if (state.pageLayoutMode != com.notebelle.core.model.PageLayoutMode.VERTICAL) return
        if (viewportWidthPx == 0 || screenDensity <= 0f) return
        val setup = state.pageSetup ?: com.notebelle.core.model.PageSetup()
        val zoom = ((viewportWidthPx * 0.9f) / (setup.width * screenDensity))
            .coerceIn(EditorUiState.MIN_ZOOM, EditorUiState.MAX_ZOOM)
        _uiState.update { it.copy(zoom = zoom, panX = pagedCenterPanX(it, zoom), panY = 40f) }
        pagedCentered = true
    }

    data class StrokePatternOverride(
        val pattern: com.notebelle.core.model.StrokePattern,
        val colorArgb: Int,
        val opacity: Float,
    )

    fun onStrokesFinished(
        strokes: List<Stroke>,
        patternOverrides: List<StrokePatternOverride?> = emptyList(),
    ): List<String> {
        // Hold-to-shape: il tratto wet è stato abbandonato perché snapped a una
        // forma (commit manuale). Non deve essere committato come tratto libero.
        if (suppressNextFinish) {
            suppressNextFinish = false
            return emptyList()
        }
        val current = session
        if (current == null) {
            // La sessione si apre in modo asincrono: i tratti completati nel
            // frattempo vengono accodati e applicati appena la sessione è pronta.
            pendingStrokes.addAll(strokes)
            return emptyList()
        }
        return addInkStrokes(current, strokes, patternOverrides)
    }

    // Hold-to-shape: sopprime il commit del tratto wet abbandonato allo snap.
    private var suppressNextFinish = false

    fun beginShapeHold() {
        suppressNextFinish = true
    }

    fun cancelShapeHold() {
        suppressNextFinish = false
    }

    fun isActiveLayerWritable(): Boolean {
        val state = _uiState.value
        val activeId = state.activeLayerId ?: return true
        val layer = state.layers.find { it.id == activeId } ?: return true
        return layer.visible && !layer.locked
    }

    // Commit della forma riconosciuta/manipolata durante l'hold (penna premuta).
    // brushType/opacity conservano l'aspetto dello strumento: una forma
    // riconosciuta con l'evidenziatore resta traslucida (multiply), non opaca.
    fun commitHeldShape(
        kind: ShapeKind,
        width: Float,
        height: Float,
        transform: AffineTransform,
        colorArgb: Int,
        strokeWidth: Float,
        brushType: BrushType = BrushType.PEN,
        opacity: Float = 1f,
    ) {
        suppressNextFinish = false
        val current = session ?: return
        if (!isActiveLayerWritable()) return
        val baseZ = current.scene.value.objects.maxOfOrNull { it.z } ?: 0
        val obj = SceneObject(
            id = UUID.randomUUID().toString(),
            payload = ObjectPayload.ShapePayload(
                kind, width, height, colorArgb, strokeWidth,
                brushType = brushType, opacity = opacity,
            ),
            transform = transform,
            z = baseZ + 1,
            layerId = _uiState.value.activeLayerId,
        )
        current.add(listOf(obj))
        // Come per i tratti: la forma è visibile subito, senza attendere il
        // collector della scena (niente buco tra anteprima hold e commit).
        _uiState.update { it.copy(renderObjects = it.renderObjects + obj) }
    }

    private fun addInkStrokes(
        current: DocumentSession,
        strokes: List<Stroke>,
        patternOverrides: List<StrokePatternOverride?> = emptyList(),
    ): List<String> {
        if (!isActiveLayerWritable()) return emptyList()
        val baseZ = current.scene.value.objects.maxOfOrNull { it.z } ?: 0
        val ruler = _uiState.value.rulerEnabled
        val straightHl = _uiState.value.highlighterStraightLine
        val stabilizer = _uiState.value.stabilizerStrength
        val activePattern = _uiState.value.strokePattern
        val layerId = _uiState.value.activeLayerId
        val objects = strokes.mapIndexedNotNull { index, ink ->
            val id = UUID.randomUUID().toString()
            var data = InkStrokeBridge.toStrokeData(ink, id)
            if (ruler && data.points.size > 2) {
                data = snapToRuler(data)
            } else if (straightHl && data.brush.type == BrushType.HIGHLIGHTER && data.points.size > 2) {
                data = straightenLine(data)
            } else if (stabilizer > 0.01f && data.points.size >= 3) {
                data = data.copy(points = com.notebelle.engine.document.StrokeStabilizer.smooth(data.points, stabilizer))
            }
            // Applica stile speciale (Stilografica / Tratteggiato / Puntinato) a Penna e Matita,
            // ripristinando il colore/opacità ESATTI catturati all'avvio del tratto (evita sia il
            // cambio colore se l'utente cambia tinta subito dopo, sia qualsiasi sbalzo wet→dry).
            val override = patternOverrides.getOrNull(index)
            if (override != null && override.pattern != com.notebelle.core.model.StrokePattern.SOLID &&
                (data.brush.type == BrushType.PEN || data.brush.type == BrushType.PENCIL)
            ) {
                data = data.copy(
                    brush = data.brush.copy(
                        colorArgb = override.colorArgb,
                        opacity = override.opacity,
                        pattern = override.pattern,
                    ),
                )
            } else if (activePattern != com.notebelle.core.model.StrokePattern.SOLID &&
                (data.brush.type == BrushType.PEN || data.brush.type == BrushType.PENCIL)
            ) {
                data = data.copy(
                    brush = data.brush.copy(
                        colorArgb = _uiState.value.colorArgb,
                        opacity = _uiState.value.brushOpacity,
                        pattern = activePattern,
                    ),
                )
            }
            // Fase 5B: se è attiva una registrazione audio su questa nota, associa il timestamp esatto al tratto.
            val recState = com.notebelle.feature.editor.audio.AudioRecordingService.state.value
            if (recState.isRecording && !recState.isPaused && recState.documentId == documentId && recState.trackId.isNotBlank()) {
                data = data.copy(
                    audioRecordingId = recState.trackId,
                    audioOffsetMs = recState.elapsedMs.coerceAtLeast(0L),
                )
            }
            // Niente eliminazione dei punti vicino al bordo: il clipping grafico
            // esatto al PageRect reale è fatto dalla maschera dry (drawOutsidePageMask).
            // Filtrare i punti tagliava l'inchiostro ai margini e poteva svuotare il
            // tratto → StrokeData "must have at least one point" (crash).
            if (data.points.size < 2) return@mapIndexedNotNull null
            SceneObject(
                id = id,
                payload = ObjectPayload.StrokePayload(data),
                z = baseZ + index + 1,
                layerId = layerId,
            )
        }
        // Fase 4A — Scribble-to-erase: se l'utente fa uno scarabocchio rapido avanti-indietro
        // sopra tratti o forme esistenti, li cancella al volo invece di aggiungere lo scarabocchio.
        if (_uiState.value.scribbleToEraseEnabled && !ruler && objects.size == 1) {
            val single = (objects.first().payload as? ObjectPayload.StrokePayload)?.stroke
            if (single != null &&
                (single.brush.type == BrushType.PEN || single.brush.type == BrushType.PENCIL) &&
                com.notebelle.engine.document.ScribbleEraseDetector.isScribble(single.points)
            ) {
                syncCaches()
                val scribbleBounds = com.notebelle.engine.document.ScribbleEraseDetector.boundsOf(single.points)
                val hitRadius = maxOf(10f, single.brush.size * 1.5f)
                val victims = spatialIndex.query(scribbleBounds.expand(hitRadius))
                    .filter { !it.hidden && isLayerVisible(it) && !it.locked && !isLayerLocked(it) }
                    .filter { it.payload is ObjectPayload.StrokePayload || it.payload is ObjectPayload.ShapePayload }
                    .filter { obj ->
                        // Verifica che almeno un punto dello scarabocchio tocchi realmente il bersaglio.
                        val step = maxOf(1, single.points.size / 18)
                        var hit = false
                        var i = 0
                        while (i < single.points.size && !hit) {
                            val pt = single.points[i]
                            if (ObjectGeometry.hitTest(obj, pt.x, pt.y, hitRadius, objectsById, filledInterior = false)) {
                                hit = true
                            }
                            i += step
                        }
                        hit
                    }
                if (victims.isNotEmpty()) {
                    current.delete(victims)
                    syncCaches()
                    return emptyList()
                }
            }
        }
        current.add(objects)
        // Transizione wet→dry senza buchi: il wet ink viene pulito al rilascio,
        // quindi il tratto deve essere già nel layer persistente nello STESSO
        // aggiornamento di stato. Collector della scena e rigenerazione async
        // della cache raster arrivano dopo: senza questo append il tratto
        // spariva per una frazione di secondo tra i due eventi (flicker).
        val immediate = objects.map { obj ->
            strokeCache.prime(obj) ?: run {
                val data = (obj.payload as ObjectPayload.StrokePayload).stroke
                strokeCache.transformed(data, obj.transform, obj.id)
            }
        }
        _uiState.update { it.copy(renderStrokes = it.renderStrokes + immediate) }
        return objects.map { it.id }
    }

    fun toggleHighlighterStraightLine() {
        _uiState.update { it.copy(highlighterStraightLine = !it.highlighterStraightLine) }
    }

    // Evidenziatore rubber-banding: commit della linea dritta costruita durante
    // il trascinamento (già dritta, nessun riconoscimento necessario).
    fun addStraightHighlighter(startX: Float, startY: Float, endX: Float, endY: Float) {
        val current = session ?: return
        if (!isActiveLayerWritable()) return
        val len = kotlin.math.hypot(endX - startX, endY - startY)
        if (len < 2f) return
        val state = _uiState.value
        // Stesso campionatore dell'anteprima live: geometria identica tra i due stati.
        val data = StrokeGeometry.straightStroke(
            UUID.randomUUID().toString(),
            BrushSpec(BrushType.HIGHLIGHTER, state.colorArgb, state.brushSize, state.brushOpacity),
            startX, startY, endX, endY,
        )
        if (data.points.size < 2) return
        val baseZ = current.scene.value.objects.maxOfOrNull { it.z } ?: 0
        val obj = SceneObject(
            id = data.id,
            payload = ObjectPayload.StrokePayload(data),
            z = baseZ + 1,
            layerId = state.activeLayerId,
        )
        current.add(listOf(obj))
        val immediate = strokeCache.prime(obj) ?: strokeCache.transformed(data, obj.transform, obj.id)
        _uiState.update { it.copy(renderStrokes = it.renderStrokes + immediate) }
    }

    // Proiezione sul righello: se il punto iniziale cade entro il corpo del righello
    // o nella fascia magnetica dei suoi due bordi (±RULER_HALF_WIDTH_DP), aggancia la
    // linea al bordo più vicino del righello; se cade più lontano sul foglio, guida
    // comunque una linea dritta parallela all'angolo del righello dal punto di tocco.
    fun projectOntoRuler(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
    ): Pair<Pair<Float, Float>, Pair<Float, Float>> {
        val s = _uiState.value
        val dx = kotlin.math.cos(s.rulerAngle)
        val dy = kotlin.math.sin(s.rulerAngle)
        val nx = -dy
        val ny = dx
        val ax = s.rulerAnchorX
        val ay = s.rulerAnchorY
        val zoom = s.zoom.coerceAtLeast(0.1f)
        val halfW = RULER_HALF_WIDTH_DP / zoom
        val snapMargin = RULER_SNAP_MARGIN_DP / zoom
        val d0 = (startX - ax) * nx + (startY - ay) * ny
        val dLine = if (kotlin.math.abs(d0) <= halfW + snapMargin) {
            if (d0 >= 0f) halfW else -halfW
        } else {
            d0
        }
        val bx = ax + nx * dLine
        val by = ay + ny * dLine
        val t0 = (startX - bx) * dx + (startY - by) * dy
        val t1 = (endX - bx) * dx + (endY - by) * dy
        return Pair(
            Pair(bx + dx * t0, by + dy * t0),
            Pair(bx + dx * t1, by + dy * t1),
        )
    }

    // Commit diretto di un tratto disegnato col righello attivo: usa la stessa
    // proiezione e lo stesso campionamento dell'anteprima live in InkCanvas.
    fun addRulerStroke(startX: Float, startY: Float, endX: Float, endY: Float) {
        val current = session ?: return
        if (!isActiveLayerWritable()) return
        val state = _uiState.value
        val brushType = (state.tool as? EditorTool.Ink)?.brush ?: lastInkBrush
        val (p0, p1) = projectOntoRuler(startX, startY, endX, endY)
        val len = kotlin.math.hypot(p1.first - p0.first, p1.second - p0.second)
        if (len < 1f) return
        val data = StrokeGeometry.straightStroke(
            UUID.randomUUID().toString(),
            BrushSpec(brushType, state.colorArgb, state.brushSize, state.brushOpacity),
            p0.first, p0.second, p1.first, p1.second,
        )
        if (data.points.size < 2) return
        val baseZ = current.scene.value.objects.maxOfOrNull { it.z } ?: 0
        val obj = SceneObject(
            id = data.id,
            payload = ObjectPayload.StrokePayload(data),
            z = baseZ + 1,
            layerId = state.activeLayerId,
        )
        current.add(listOf(obj))
        val immediate = strokeCache.prime(obj) ?: strokeCache.transformed(data, obj.transform, obj.id)
        _uiState.update { it.copy(renderStrokes = it.renderStrokes + immediate) }
    }

    // Linea dritta immediata: retta dal primo all'ultimo punto, ricampionata
    // (un tratto di 2 soli punti non viene renderizzato dal motore Ink).
    private fun straightenLine(data: StrokeData): StrokeData {
        val first = data.points.first()
        val last = data.points.last()
        val len = kotlin.math.hypot(last.x - first.x, last.y - first.y)
        if (len < 1f) return data
        val n = (len / 2f).toInt().coerceIn(2, 512)
        val pts = (0..n).map { i ->
            val t = i.toFloat() / n
            first.copy(
                x = first.x + (last.x - first.x) * t,
                y = first.y + (last.y - first.y) * t,
                tMs = first.tMs + ((last.tMs - first.tMs) * t).toLong(),
            )
        }
        return data.copy(points = pts)
    }

    // Righello: proietta i punti lungo la direzione rulerAngle (agganciando il
    // bordo del righello quando il tratto parte in prossimità del righello) e
    // ricampiona in N punti lungo il segmento risultante.
    private fun snapToRuler(data: StrokeData): StrokeData {
        val rawFirst = data.points.first()
        val rawLast = data.points.last()
        val (p0, p1) = projectOntoRuler(rawFirst.x, rawFirst.y, rawLast.x, rawLast.y)
        val len = kotlin.math.hypot(p1.first - p0.first, p1.second - p0.second)
        if (len < 1f) {
            return data.copy(
                points = listOf(
                    rawFirst.copy(x = p0.first, y = p0.second),
                    rawLast.copy(x = p1.first, y = p1.second),
                ),
            )
        }
        val n = (len / 2f).toInt().coerceIn(2, 512)
        val pts = (0..n).map { i ->
            val t = i.toFloat() / n
            rawFirst.copy(
                x = p0.first + (p1.first - p0.first) * t,
                y = p0.second + (p1.second - p0.second) * t,
                tMs = rawFirst.tMs + ((rawLast.tMs - rawFirst.tMs) * t).toLong(),
            )
        }
        return data.copy(points = pts)
    }

    fun moveRuler(dxWorld: Float, dyWorld: Float) {
        rulerPositioned = true
        _uiState.update { it.copy(rulerAnchorX = it.rulerAnchorX + dxWorld, rulerAnchorY = it.rulerAnchorY + dyWorld) }
    }

    fun rotateRuler(deltaRadians: Float) {
        rawRulerAngle += deltaRadians
        val snapped = snapRulerAngle(rawRulerAngle)
        _uiState.update { it.copy(rulerAngle = snapped) }
    }

    private fun snapRulerAngle(rawRadians: Float): Float {
        val deg = Math.toDegrees(rawRadians.toDouble())
        for (step in doubleArrayOf(45.0, 30.0)) {
            val nearest = Math.round(deg / step) * step
            if (kotlin.math.abs(deg - nearest) < 2.5) {
                return Math.toRadians(nearest).toFloat()
            }
        }
        return rawRadians
    }

    // Riconoscimento forme: SOLO hold-to-shape (penna ancora appoggiata e ferma),
    // gestito dal monitor di quiete in InkCanvas. Il vecchio timer post-rilascio
    // raddrizzava involontariamente i tratti liberi dell'evidenziatore e li
    // sostituiva con forme opache da penna: rimosso.

    fun undo() {
        session?.undo()
    }

    fun redo() {
        session?.redo()
    }

    // Ultimo strumento di disegno usato: permette di salvare un preset anche quando
    // è attivo uno strumento non-Ink (il Pen Box è sempre visibile, riapertura garantita).
    private var lastInkBrush = BrushType.PEN

    private var lastShapeKind: ShapeKind = ShapeKind.RECT

    fun selectShapeTool() {
        if (_uiState.value.tool is EditorTool.Shape) {
            toggleSubToolbar()
        } else {
            setTool(EditorTool.Shape(lastShapeKind), openSubToolbar = true)
        }
    }

    fun setTool(tool: EditorTool, openSubToolbar: Boolean = true) {
        val opensSub = openSubToolbar && (tool is EditorTool.Ink || tool == EditorTool.Eraser ||
            tool == EditorTool.Text || tool == EditorTool.Select || tool is EditorTool.Shape ||
            tool == EditorTool.Laser || tool == EditorTool.Tape)
        if (tool != EditorTool.Select) {
            _uiState.update { it.copy(cropStickerMode = false) }
        }
        if (tool is EditorTool.Shape) {
            lastShapeKind = tool.kind
            val sBrush = _uiState.value.shapeBrushType
            val sOpacity = when (sBrush) {
                BrushType.HIGHLIGHTER -> 0.40f
                BrushType.PENCIL -> 0.85f
                else -> 1f
            }
            val sSize = when (sBrush) {
                BrushType.HIGHLIGHTER -> _uiState.value.brushSize.coerceAtLeast(12f)
                else -> (_uiState.value.brushSize).let { if (it > 14f) (toolSettings[sBrush]?.size ?: 4f) else it }
            }
            _uiState.update {
                it.copy(
                    tool = tool,
                    brushOpacity = sOpacity,
                    brushSize = sSize,
                    subToolbarOpen = opensSub,
                    penBoxPanelOpen = false,
                )
            }
            clearSelection()
            return
        }
        if (tool is EditorTool.Ink) {
            lastInkBrush = tool.brush
            val s = toolSettings.getValue(tool.brush)
            val pattern = toolPatterns[tool.brush] ?: com.notebelle.core.model.StrokePattern.SOLID
            _uiState.update {
                it.copy(
                    tool = tool,
                    colorArgb = s.colorArgb,
                    brushSize = s.size,
                    brushOpacity = s.opacity,
                    strokePattern = pattern,
                    subToolbarOpen = opensSub,
                    penBoxPanelOpen = false,
                )
            }
        } else {
            _uiState.update { it.copy(tool = tool, subToolbarOpen = opensSub, penBoxPanelOpen = false) }
        }
        if (tool !is EditorTool.Select) clearSelection()
    }

    fun toggleSubToolbar() {
        _uiState.update { it.copy(subToolbarOpen = !it.subToolbarOpen, penBoxPanelOpen = false) }
    }

    // Sub-toolbar DEDICATA alla Pen Box: apre/chiude il pannello di gestione astucci
    // + visibilità. NON tocca la visibilità dell'astuccio flottante (toggle a parte).
    fun togglePenBoxPanel() {
        _uiState.update { it.copy(penBoxPanelOpen = !it.penBoxPanelOpen, subToolbarOpen = false, editingPresetId = null) }
    }

    // Entry dal Pen Box (anche in focus mode): apre il pannello dedicato.
    fun openPenBoxSubToolbar() {
        _uiState.update { it.copy(penBoxPanelOpen = true, subToolbarOpen = false, editingPresetId = null) }
    }

    fun closeSubToolbar() {
        _uiState.update { it.copy(subToolbarOpen = false, editingPresetId = null, penBoxPanelOpen = false) }
    }

    fun setTool(brush: BrushType) {
        setTool(if (brush == BrushType.ERASER) EditorTool.Eraser else EditorTool.Ink(brush))
    }

    fun setColor(colorArgb: Int) {
        _uiState.update { it.copy(colorArgb = colorArgb) }
        saveCurrentToolSettings()
        syncEditingPreset()
    }

    fun setBrushSize(size: Float) {
        _uiState.update { it.copy(brushSize = size) }
        saveCurrentToolSettings()
        syncEditingPreset()
    }

    fun setBrushOpacity(opacity: Float) {
        _uiState.update { it.copy(brushOpacity = opacity.coerceIn(0.05f, 1f)) }
        saveCurrentToolSettings()
        syncEditingPreset()
    }

    // ---- Stile testo e modifica inline ------------------------------------

    fun setEditingTextId(id: String?) {
        _uiState.update { it.copy(editingTextId = id) }
    }

    fun syncTextDefaults(
        fontSize: Float,
        colorArgb: Int,
        bold: Boolean,
        italic: Boolean,
        underline: Boolean,
        alignment: TextAlignment,
        markColorPicked: Boolean = false,
    ) {
        if (markColorPicked) userPickedTextColor = true
        _uiState.update {
            it.copy(
                textFontSize = fontSize.coerceIn(TextLayoutHelper.MIN_FONT_SIZE, TextLayoutHelper.MAX_FONT_SIZE),
                textColorArgb = colorArgb,
                textBold = bold,
                textItalic = italic,
                textUnderline = underline,
                textAlignment = alignment,
            )
        }
    }

    fun setTextFontSize(size: Float) {
        val clamped = size.coerceIn(TextLayoutHelper.MIN_FONT_SIZE, TextLayoutHelper.MAX_FONT_SIZE)
        _uiState.update { it.copy(textFontSize = clamped) }
        applySelectedTextStyle { payload, _ -> payload.copy(fontSize = clamped) }
    }

    fun setTextColor(colorArgb: Int) {
        userPickedTextColor = true
        _uiState.update { it.copy(textColorArgb = colorArgb) }
        applySelectedTextStyle { payload, _ -> payload.copy(colorArgb = colorArgb) }
    }

    fun toggleTextBold() {
        val next = !_uiState.value.textBold
        _uiState.update { it.copy(textBold = next) }
        applySelectedTextStyle { payload, _ -> payload.copy(bold = next) }
    }

    fun toggleTextItalic() {
        val next = !_uiState.value.textItalic
        _uiState.update { it.copy(textItalic = next) }
        applySelectedTextStyle { payload, _ -> payload.copy(italic = next) }
    }

    fun toggleTextUnderline() {
        val next = !_uiState.value.textUnderline
        _uiState.update { it.copy(textUnderline = next) }
        applySelectedTextStyle { payload, _ -> payload.copy(underline = next) }
    }

    fun setTextAlignment(alignment: TextAlignment) {
        _uiState.update { it.copy(textAlignment = alignment) }
        applySelectedTextStyle { payload, _ -> payload.copy(alignment = alignment) }
    }

    private fun applySelectedTextStyle(update: (ObjectPayload.TextPayload, Float) -> ObjectPayload.TextPayload) {
        val state = _uiState.value
        if (state.editingTextId != null || state.selection.size != 1) return
        val current = session ?: return
        val obj = textObjectOf(state.selection.first()) ?: return
        val basis = extractNormalizedTextBasis(obj) ?: return
        val basePayload = basis.payload.copy(fontSize = basis.effFontSize, width = basis.effWidth)
        val styled = update(basePayload, basis.effFontSize)
        val (w, h) = TextLayoutHelper.measure(
            text = styled.text,
            fontSize = styled.fontSize,
            bold = styled.bold,
            italic = styled.italic,
            underline = styled.underline,
            alignment = styled.alignment,
            fixedWidth = styled.width,
        )
        val nextObj = obj.copy(
            payload = styled.copy(width = w, height = h),
            transform = AffineTransform(basis.ux, basis.uy, basis.vx, basis.vy, obj.transform.tx, obj.transform.ty),
        )
        if (nextObj != obj) current.modify(listOf(obj), listOf(nextObj))
    }

    // Modifica istantanea del preset in editing: ogni variazione di colore/spessore/
    // opacità/strumento si applica SUBITO al preset (persistente), senza conferma.
    private fun syncEditingPreset() {
        val state = _uiState.value
        val id = state.editingPresetId ?: return
        val tool = state.tool as? EditorTool.Ink ?: return
        val existing = state.penPresets.firstOrNull { it.id == id } ?: return
        val updated = existing.copy(
            brushType = tool.brush, colorArgb = state.colorArgb,
            size = state.brushSize, opacity = state.brushOpacity,
            straightLine = state.highlighterStraightLine,
            strokePattern = state.strokePattern,
        )
        if (updated != existing) updatePenPreset(updated)
    }

    // Cambia lo strumento del preset in editing mantenendo colore/spessore/opacità
    // correnti e restando in modifica (il preset resta attivo e selezionabile).
    fun setEditingPresetBrush(brush: BrushType) {
        val state = _uiState.value
        val id = state.editingPresetId ?: return
        val existing = state.penPresets.firstOrNull { it.id == id } ?: return
        updatePenPreset(existing.copy(brushType = brush))
        lastInkBrush = brush
        toolSettings[brush] = ToolSettings(state.colorArgb, state.brushSize, state.brushOpacity)
        pushToolColors()
        _uiState.update {
            it.copy(tool = EditorTool.Ink(brush), editingPresetId = id, subToolbarOpen = true, penBoxPanelOpen = false)
        }
    }

    // Pen Box: applica un preset con 1 tap (strumento + colore + spessore + opacità).
    // NON apre la sottobarra di configurazione: il preset è già pronto per scrivere.
    // La sottobarra si apre solo dal tap sullo strumento nella toolbar principale.
    fun applyPenPreset(preset: com.notebelle.core.model.PenPreset) {
        lastInkBrush = preset.brushType
        toolSettings[preset.brushType] = ToolSettings(preset.colorArgb, preset.size, preset.opacity)
        toolPatterns[preset.brushType] = preset.strokePattern
        pushToolColors()
        persistToolMemory()
        _uiState.update {
            it.copy(
                tool = EditorTool.Ink(preset.brushType),
                colorArgb = preset.colorArgb,
                brushSize = preset.size,
                brushOpacity = preset.opacity,
                strokePattern = preset.strokePattern,
                highlighterStraightLine = preset.straightLine,
                subToolbarOpen = false,
                editingPresetId = null,
            )
        }
        clearSelection()
    }

    // Persiste gli astucci e riallinea penPresets all'astuccio attivo.
    private fun persistBoxes(boxes: List<com.notebelle.core.model.PenBox>, activeId: String) {
        _uiState.update {
            it.copy(
                penBoxes = boxes,
                activePenBoxId = activeId,
                penPresets = com.notebelle.core.model.PenBoxCodec.activePresets(boxes, activeId),
            )
        }
        viewModelScope.launch {
            prefs.setPenBoxesJson(com.notebelle.core.model.PenBoxCodec.encode(boxes))
            prefs.setActivePenBoxId(activeId)
        }
    }

    // Sostituisce i preset dell'astuccio attivo: tutte le CRUD preset passano di qui.
    private fun updateActivePresets(presets: List<com.notebelle.core.model.PenPreset>) {
        val state = _uiState.value
        val boxes = state.penBoxes.map {
            if (it.id == state.activePenBoxId) it.copy(presets = presets) else it
        }
        persistBoxes(boxes, state.activePenBoxId)
    }

    // Salva le impostazioni correnti dello strumento di disegno come nuovo preset
    // nell'astuccio ATTIVO. False se l'astuccio è pieno (16 penne).
    fun saveCurrentAsPenPreset(name: String): Boolean {
        val state = _uiState.value
        if (state.penPresets.size >= com.notebelle.core.model.PenBoxCodec.MAX_PRESETS) return false
        val brush = (state.tool as? EditorTool.Ink)?.brush ?: lastInkBrush
        val preset = com.notebelle.core.model.PenPreset(
            id = java.util.UUID.randomUUID().toString(),
            name = name.ifBlank { "Preset" },
            brushType = brush,
            colorArgb = state.colorArgb,
            size = state.brushSize,
            opacity = state.brushOpacity,
            straightLine = state.highlighterStraightLine,
            strokePattern = state.strokePattern,
        )
        updateActivePresets(state.penPresets + preset)
        return true
    }

    // Riordina drag-and-drop: sposta il preset dall'indice `from` all'indice `to`
    // (clampato agli estremi della lista).
    fun reorderPenPreset(from: Int, to: Int) {
        val list = _uiState.value.penPresets.toMutableList()
        if (from !in list.indices) return
        val target = to.coerceIn(0, list.size - 1)
        if (from == target) return
        val item = list.removeAt(from)
        list.add(target, item)
        updateActivePresets(list)
    }

    fun removePenPreset(id: String) {
        updateActivePresets(_uiState.value.penPresets.filter { it.id != id })
    }

    // Sostituisce un preset esistente (rinomina / modifica strumento/colore/
    // spessore/opacità), mantenendo l'id e la posizione.
    fun updatePenPreset(preset: com.notebelle.core.model.PenPreset) {
        updateActivePresets(_uiState.value.penPresets.map { if (it.id == preset.id) preset else it })
    }

    // Riordina un preset di una posizione (direction = -1 su, +1 giù).
    fun movePenPreset(id: String, direction: Int) {
        val list = _uiState.value.penPresets.toMutableList()
        val i = list.indexOfFirst { it.id == id }
        if (i < 0) return
        val j = i + direction
        if (j !in list.indices) return
        val tmp = list[i]; list[i] = list[j]; list[j] = tmp
        updateActivePresets(list)
    }

    // ---- CRUD astucci (Fase 2). Limiti: 8 astucci × 16 penne, nomi ≤ 16 char. ----

    // Crea un astuccio vuoto e lo attiva. False se si è già a 8 astucci.
    fun createPenBox(name: String): Boolean {
        val state = _uiState.value
        if (state.penBoxes.size >= com.notebelle.core.model.PenBoxCodec.MAX_BOXES) return false
        val box = com.notebelle.core.model.PenBox(
            id = java.util.UUID.randomUUID().toString(),
            name = com.notebelle.core.model.PenBoxCodec.clampName(name)
                .ifBlank { "Astuccio ${state.penBoxes.size + 1}" },
            presets = emptyList(),
        )
        persistBoxes(state.penBoxes + box, box.id)
        _uiState.update { it.copy(editingPresetId = null, penBoxManageMode = false) }
        return true
    }

    fun renamePenBox(id: String, name: String) {
        val state = _uiState.value
        val boxes = state.penBoxes.map {
            if (it.id == id) it.copy(name = com.notebelle.core.model.PenBoxCodec.clampName(name).ifBlank { it.name }) else it
        }
        persistBoxes(boxes, state.activePenBoxId)
    }

    // Elimina un astuccio (i suoi preset sono persi). False se è l'ultimo.
    // Se era attivo, passa al primo astuccio rimasto.
    fun deletePenBox(id: String): Boolean {
        val state = _uiState.value
        if (state.penBoxes.size <= 1) return false
        val boxes = state.penBoxes.filter { it.id != id }
        val active = if (state.activePenBoxId == id) boxes.first().id else state.activePenBoxId
        persistBoxes(boxes, active)
        _uiState.update { it.copy(editingPresetId = null, penBoxManageMode = false) }
        return true
    }

    // Commuta astuccio attivo: penPresets si riallinea; editing/manage mode azzerati
    // (gli id dei preset appartengono al vecchio astuccio).
    fun setActivePenBox(id: String) {
        val state = _uiState.value
        if (id == state.activePenBoxId || state.penBoxes.none { it.id == id }) return
        persistBoxes(state.penBoxes, id)
        _uiState.update { it.copy(editingPresetId = null, penBoxManageMode = false) }
    }

    // UI Pen Box flottante: posizione, minimizzato, nascondi nomi.
    fun setPenBoxPosition(x: Float, y: Float) {
        _uiState.update { it.copy(penBoxX = x, penBoxY = y) }
        viewModelScope.launch { prefs.setPenBoxPosition(x, y) }
    }

    fun setPenBoxMinimized(value: Boolean) {
        _uiState.update { it.copy(penBoxMinimized = value) }
        viewModelScope.launch { prefs.setPenBoxMinimized(value) }
    }

    fun setPenBoxHideNames(value: Boolean) {
        _uiState.update { it.copy(penBoxHideNames = value) }
        viewModelScope.launch { prefs.setPenBoxHideNames(value) }
    }

    // Fase 1: visibilità master (riapertura garantita), orientamento, snap ai bordi.
    fun setPenBoxVisible(value: Boolean) {
        _uiState.update { it.copy(penBoxVisible = value) }
        viewModelScope.launch { prefs.setPenBoxVisible(value) }
    }

    fun togglePenBox() {
        setPenBoxVisible(!_uiState.value.penBoxVisible)
    }

    fun setPenBoxOrientation(value: String) {
        _uiState.update { it.copy(penBoxOrientation = value) }
        viewModelScope.launch { prefs.setPenBoxOrientation(value) }
    }

    fun setPenBoxSnap(value: Boolean) {
        _uiState.update { it.copy(penBoxSnap = value) }
        viewModelScope.launch { prefs.setPenBoxSnap(value) }
    }


    // Modalità gestione (long-press slot): jiggle + x elimina + drag riordino.
    // Transiente (non persistita); un tap sul canvas la chiude.
    fun setPenBoxManageMode(value: Boolean) {
        _uiState.update { it.copy(penBoxManageMode = value) }
    }

    // Preset che corrisponde esattamente alle impostazioni correnti dello strumento
    // (per l'azione 1-tap "Rimuovi dal Pen Box" nella sub-toolbar).
    fun matchingPreset(): com.notebelle.core.model.PenPreset? {
        val state = _uiState.value
        val tool = state.tool as? EditorTool.Ink ?: return null
        return state.penPresets.firstOrNull {
            it.brushType == tool.brush && it.colorArgb == state.colorArgb &&
                kotlin.math.abs(it.size - state.brushSize) < 0.01f &&
                kotlin.math.abs(it.opacity - state.brushOpacity) < 0.01f &&
                it.strokePattern == state.strokePattern
        }
    }

    // Aggiunta 1-tap dalla sub-toolbar: nome auto-generato dal tipo strumento,
    // nessun TextInputDialog obbligatorio.
    // False se l'astuccio attivo è pieno (16 penne): la UI mostra un toast.
    fun addCurrentToPenBox(): Boolean {
        val tool = _uiState.value.tool as? EditorTool.Ink ?: return false
        val label = when (tool.brush) {
            BrushType.PEN -> l10nText("Penna", "Pen")
            BrushType.PENCIL -> l10nText("Matita", "Pencil")
            BrushType.HIGHLIGHTER -> l10nText("Evidenziatore", "Highlighter")
            BrushType.ERASER -> "Gomma"
        }
        return saveCurrentAsPenPreset(label)
    }

    fun removeMatchingPreset() {
        matchingPreset()?.let { removePenPreset(it.id) }
    }

    // Re-tap sullo slot già attivo: applica il preset e apre la sub-toolbar in
    // modalità "modifica preset" (azioni Aggiorna/Rimuovi).
    fun openPresetEditor(id: String) {
        val preset = _uiState.value.penPresets.firstOrNull { it.id == id } ?: return
        applyPenPreset(preset)
        _uiState.update { it.copy(editingPresetId = id, subToolbarOpen = true, penBoxPanelOpen = false) }
    }

    // Salva le impostazioni correnti nel preset in editing (mantiene id e nome).
    fun updateEditingPreset() {
        val state = _uiState.value
        val id = state.editingPresetId ?: return
        val tool = state.tool as? EditorTool.Ink ?: return
        val existing = state.penPresets.firstOrNull { it.id == id } ?: return
        updatePenPreset(
            existing.copy(
                brushType = tool.brush, colorArgb = state.colorArgb,
                size = state.brushSize, opacity = state.brushOpacity,
                straightLine = state.highlighterStraightLine,
                strokePattern = state.strokePattern,
            ),
        )
    }

    fun removeEditingPreset() {
        val id = _uiState.value.editingPresetId ?: return
        removePenPreset(id)
        _uiState.update { it.copy(editingPresetId = null, subToolbarOpen = false) }
    }

    // Impostazioni per strumento (stile OneNote): ogni strumento di disegno
    // ricorda colore, spessore e opacità.
    private fun saveCurrentToolSettings() {
        val tool = _uiState.value.tool
        if (tool is EditorTool.Ink) {
            val state = _uiState.value
            toolSettings[tool.brush] = ToolSettings(state.colorArgb, state.brushSize, state.brushOpacity)
            toolPatterns[tool.brush] = state.strokePattern
        }
        pushToolColors()
        persistToolMemory()
    }

    private fun persistToolMemory() {
        val map = listOf(BrushType.PEN, BrushType.PENCIL, BrushType.HIGHLIGHTER).associateWith { bt ->
            val s = toolSettings.getValue(bt)
            com.notebelle.core.model.ToolBrushMemory(
                colorArgb = s.colorArgb,
                size = s.size,
                opacity = s.opacity,
                pattern = toolPatterns[bt] ?: com.notebelle.core.model.StrokePattern.SOLID,
            )
        }
        val encoded = com.notebelle.core.model.ToolMemoryCodec.encode(
            com.notebelle.core.model.ToolMemoryState(brushes = map, eraserSize = _uiState.value.eraserSize),
        )
        viewModelScope.launch { prefs.setToolMemoryJson(encoded) }
    }

    // Colori ricordati per strumento, esposti alla toolbar per la tinta delle icone.
    private fun pushToolColors() {
        _uiState.update { it.copy(toolColorArgb = toolSettings.mapValues { e -> e.value.colorArgb }) }
    }

    fun toggleRuler() {
        _uiState.update { state ->
            val nextEnabled = !state.rulerEnabled
            if (!nextEnabled) {
                state.copy(rulerEnabled = false)
            } else {
                rawRulerAngle = state.rulerAngle
                val k = (state.zoom * screenDensity).coerceAtLeast(1e-3f)
                val hasViewport = viewportWidthPx > 0 && viewportHeightPx > 0
                val sx = state.rulerAnchorX * k + state.panX
                val sy = state.rulerAnchorY * k + state.panY
                val margin = 48f * screenDensity
                val needsCenter = hasViewport && (
                    !rulerPositioned ||
                        sx < margin || sx > viewportWidthPx - margin ||
                        sy < margin || sy > viewportHeightPx - margin
                    )
                if (needsCenter) {
                    rulerPositioned = true
                    state.copy(
                        rulerEnabled = true,
                        rulerAnchorX = (viewportWidthPx / 2f - state.panX) / k,
                        rulerAnchorY = (viewportHeightPx / 2f - state.panY) / k,
                    )
                } else {
                    if (hasViewport) rulerPositioned = true
                    state.copy(rulerEnabled = true)
                }
            }
        }
    }

    fun toggleFocusMode() {
        _uiState.update { it.copy(focusMode = !it.focusMode) }
    }

    // Fase 6C: Penna Laser (scia 1.8s, 4 colori) + Modalità Presentazione + Penna Temporanea.
    fun setLaserColor(colorArgb: Int) {
        _uiState.update { it.copy(laserColorArgb = colorArgb) }
    }

    // Fase 7A: Study Tape (nastro copri-studio) + Ritaglio regione → Sticker.
    fun setTapeColor(colorArgb: Int) {
        _uiState.update { it.copy(tapeColorArgb = colorArgb) }
    }

    fun setTapeHeight(height: Float) {
        _uiState.update { it.copy(tapeHeight = height.coerceIn(18f, 100f)) }
    }

    fun setTapeRectMode(rectMode: Boolean) {
        _uiState.update { it.copy(tapeRectMode = rectMode) }
    }

    fun setCropStickerMode(enabled: Boolean) {
        _uiState.update {
            it.copy(
                cropStickerMode = enabled,
                tool = if (enabled) EditorTool.Select else it.tool,
                subToolbarOpen = if (enabled) false else it.subToolbarOpen,
            )
        }
        if (enabled) clearSelection()
    }

    fun addStudyTape(startX: Float, startY: Float, endX: Float, endY: Float) {
        val current = session ?: return
        if (!isActiveLayerWritable()) return
        val state = _uiState.value
        val dx = kotlin.math.abs(endX - startX)
        val dy = kotlin.math.abs(endY - startY)
        if (dx < 8f && dy < 8f) return
        val x: Float
        val y: Float
        val w: Float
        val h: Float
        if (!state.tapeRectMode) {
            // Modalità Striscia (stile evidenziatore coprente): sempre dritta e pulita anche se la mano oscilla.
            x = minOf(startX, endX)
            val midY = (startY + endY) / 2f
            h = state.tapeHeight.coerceIn(18f, 100f)
            y = midY - h / 2f
            w = dx.coerceAtLeast(36f)
        } else {
            // Modalità Riquadro: rettangolo libero per coprire paragrafi, formule o immagini intere.
            x = minOf(startX, endX)
            y = minOf(startY, endY)
            w = dx.coerceAtLeast(28f)
            h = dy.coerceAtLeast(22f)
        }
        val baseZ = current.scene.value.objects.maxOfOrNull { it.z } ?: 0
        val obj = SceneObject(
            id = UUID.randomUUID().toString(),
            payload = ObjectPayload.TapePayload(
                width = w,
                height = h,
                colorArgb = state.tapeColorArgb,
                revealed = false,
            ),
            transform = AffineTransform.translation(x, y),
            z = baseZ + 1,
            layerId = state.activeLayerId,
        )
        current.add(listOf(obj))
        syncCaches()
    }

    /** 1 tap su un Study Tape: rivela o ricopre il contenuto sottostante. */
    fun toggleStudyTapeAt(worldX: Float, worldY: Float): Boolean {
        val current = session ?: return false
        syncCaches()
        val hit = current.scene.value.objects
            .asReversed()
            .firstOrNull { obj ->
                if (obj.hidden || obj.payload !is ObjectPayload.TapePayload) return@firstOrNull false
                val b = ObjectGeometry.boundsOf(obj, objectsById)
                worldX in b.minX..b.maxX && worldY in b.minY..b.maxY
            } ?: return false
        val p = hit.payload as ObjectPayload.TapePayload
        current.modify(listOf(hit), listOf(hit.copy(payload = p.copy(revealed = !p.revealed))))
        syncCaches()
        return true
    }

    fun setAllStudyTapesRevealed(revealed: Boolean) {
        val current = session ?: return
        val tapes = current.scene.value.objects.filter { !it.hidden && it.payload is ObjectPayload.TapePayload }
        if (tapes.isEmpty()) return
        val after = tapes.map { obj ->
            val p = obj.payload as ObjectPayload.TapePayload
            obj.copy(payload = p.copy(revealed = revealed))
        }
        current.modify(tapes, after)
        syncCaches()
    }

    fun hasAnyStudyTapes(): Boolean =
        session?.scene?.value?.objects?.any { !it.hidden && it.payload is ObjectPayload.TapePayload } == true

    fun allStudyTapesRevealed(): Boolean {
        val tapes = session?.scene?.value?.objects
            ?.mapNotNull { if (!it.hidden) it.payload as? ObjectPayload.TapePayload else null }
            .orEmpty()
        return tapes.isNotEmpty() && tapes.all { it.revealed }
    }

    /** Cattura una regione (selezione o area libera su PDF/appunti) in una Bitmap Sticker. */
    suspend fun captureRegionAsStickerBitmap(
        bounds: Bounds,
        clipPolygonWorld: List<Pair<Float, Float>>? = null,
    ): Bitmap? = withContext(Dispatchers.IO) {
        val scene = session?.scene?.value ?: return@withContext null
        val hasPdfInBounds = scene.objects.any { obj ->
            obj.payload is ObjectPayload.PdfPagePayload &&
                ObjectGeometry.boundsOf(obj, scene.objects.associateBy { it.id }).intersects(bounds)
        }
        val pdfMgr = com.notebelle.engine.pdf.PdfManager(context)
        try {
            com.notebelle.export.ScenePageRasterizer.rasterizeRegion(
                scene = scene,
                bounds = bounds,
                assets = store.assets,
                pdfManager = pdfMgr,
                maxSidePx = 1024,
                includePaperBackground = !hasPdfInBounds,
                clipPolygonWorld = clipPolygonWorld,
            )
        } finally {
            pdfMgr.closeAll()
        }
    }

    /** Incolla una Bitmap Sticker catturata come immagine mobile nella nota corrente. */
    fun pasteStickerBitmap(bitmap: Bitmap, bounds: Bounds) {
        val current = session ?: return
        if (!isActiveLayerWritable()) return
        val docId = documentId
        val worldW = (bounds.maxX - bounds.minX).coerceIn(48f, 640f)
        val worldH = (bounds.maxY - bounds.minY).coerceIn(48f, 640f)
        val targetX = bounds.minX + 24f
        val targetY = bounds.minY + 24f
        val activeLayer = _uiState.value.activeLayerId
        viewModelScope.launch {
            val assetId = withContext(Dispatchers.IO) {
                val baos = java.io.ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.PNG, 95, baos)
                store.assets.save(docId, baos.toByteArray(), "png")
            }
            val baseZ = current.scene.value.objects.maxOfOrNull { it.z } ?: 0
            val obj = SceneObject(
                id = UUID.randomUUID().toString(),
                payload = ObjectPayload.ImagePayload(assetId, worldW, worldH),
                transform = AffineTransform.translation(targetX, targetY),
                z = baseZ + 1,
                layerId = activeLayer,
            )
            current.add(listOf(obj))
            syncCaches()
            select(obj.id)
            _userMessage.tryEmit(l10nText("Sticker incollato nella nota", "Sticker pasted into note"))
        }
    }

    /** Salva direttamente una Bitmap Sticker nella Libreria personale. */
    fun saveStickerBitmapToLibrary(bitmap: Bitmap, bounds: Bounds, name: String, category: String) {
        val docId = documentId
        val worldW = (bounds.maxX - bounds.minX).coerceIn(48f, 480f)
        val worldH = (bounds.maxY - bounds.minY).coerceIn(48f, 480f)
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val baos = java.io.ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.PNG, 95, baos)
                val assetId = store.assets.save(docId, baos.toByteArray(), "png")
                val stickerObj = SceneObject(
                    id = UUID.randomUUID().toString(),
                    payload = ObjectPayload.ImagePayload(assetId, worldW, worldH),
                )
                libraryStore.saveSelection(
                    name = name.ifBlank { "Sticker" },
                    category = category.ifBlank { "Sticker" },
                    objects = listOf(stickerObj),
                    sourceDocumentId = docId,
                    sourceAssets = store.assets,
                )
            }
            _libraryItems.value = withContext(Dispatchers.IO) { libraryStore.listItems() }
            _userMessage.tryEmit(l10nText("Sticker salvato nella Libreria", "Sticker saved to Library"))
        }
    }

    fun enterPresentationMode() {
        clearSelection()
        clearPdfTextSelection()
        _uiState.update {
            it.copy(
                presentationMode = true,
                presentationTool = PresentationTool.LASER,
                presentationTempStrokes = emptyList(),
                subToolbarOpen = false,
                penBoxPanelOpen = false,
                penBoxManageMode = false,
                editingTextId = null,
            )
        }
    }

    fun setPresentationTool(tool: PresentationTool) {
        _uiState.update { it.copy(presentationTool = tool) }
    }

    fun setPresentationTempPenColor(colorArgb: Int) {
        _uiState.update { it.copy(presentationTempPenColorArgb = colorArgb) }
    }

    fun addPresentationTempStroke(points: List<StrokePoint>, colorArgb: Int, width: Float) {
        if (points.size < 2) return
        val stroke = TempAnnotationStroke(
            id = UUID.randomUUID().toString(),
            points = points,
            colorArgb = colorArgb,
            width = width,
        )
        _uiState.update { it.copy(presentationTempStrokes = it.presentationTempStrokes + stroke) }
    }

    fun undoPresentationTempStroke() {
        _uiState.update { state ->
            if (state.presentationTempStrokes.isEmpty()) state
            else state.copy(presentationTempStrokes = state.presentationTempStrokes.dropLast(1))
        }
    }

    fun clearPresentationTempStrokes() {
        _uiState.update { it.copy(presentationTempStrokes = emptyList()) }
    }

    fun exitPresentationMode(saveTempAnnotations: Boolean) {
        val state = _uiState.value
        val tempStrokes = state.presentationTempStrokes
        if (saveTempAnnotations && tempStrokes.isNotEmpty()) {
            val current = session
            if (current != null && isActiveLayerWritable()) {
                val baseZ = current.scene.value.objects.maxOfOrNull { it.z } ?: 0
                val newObjects = tempStrokes.mapIndexedNotNull { idx, ts ->
                    val resampled = resampleTempStroke(ts.points)
                    if (resampled.size < 2) return@mapIndexedNotNull null
                    val data = StrokeData(
                        id = ts.id,
                        brush = BrushSpec(BrushType.PEN, ts.colorArgb, ts.width, 1f),
                        points = resampled,
                        toolType = InkToolType.STYLUS,
                    )
                    SceneObject(
                        id = data.id,
                        payload = ObjectPayload.StrokePayload(data),
                        z = baseZ + idx + 1,
                        layerId = state.activeLayerId,
                    )
                }
                if (newObjects.isNotEmpty()) {
                    current.add(newObjects)
                    val immediate = newObjects.mapNotNull { obj ->
                        val payload = obj.payload as? ObjectPayload.StrokePayload ?: return@mapNotNull null
                        strokeCache.prime(obj) ?: strokeCache.transformed(payload.stroke, obj.transform, obj.id)
                    }
                    _uiState.update {
                        it.copy(
                            renderStrokes = it.renderStrokes + immediate,
                            presentationMode = false,
                            presentationTempStrokes = emptyList(),
                        )
                    }
                    viewModelScope.launch {
                        _userMessage.tryEmit(
                            l10nText(
                                "${newObjects.size} annotazioni salvate nella nota",
                                "${newObjects.size} annotations saved to note",
                            ),
                        )
                    }
                    return
                }
            }
        }
        _uiState.update {
            it.copy(
                presentationMode = false,
                presentationTempStrokes = emptyList(),
            )
        }
    }

    private fun resampleTempStroke(raw: List<StrokePoint>): List<StrokePoint> {
        if (raw.size >= 3) return raw
        if (raw.size < 2) return raw
        val a = raw.first()
        val b = raw.last()
        val mid = a.copy(
            x = (a.x + b.x) / 2f,
            y = (a.y + b.y) / 2f,
            tMs = (a.tMs + b.tMs) / 2L,
        )
        return listOf(a, mid, b)
    }

    fun jumpPresentationPage(delta: Int) {
        val state = _uiState.value
        if (state.canvasType != CanvasType.PAGED) return
        val setup = state.pageSetup ?: com.notebelle.core.model.PageSetup()
        val total = state.pageCount.coerceAtLeast(1)
        val k = state.zoom * screenDensity
        if (k <= 0f) return
        val stepY = setup.height + setup.gap
        val centerWorldY = (viewportHeightPx / 2f - state.panY) / k
        val currentIdx = kotlin.math.floor(centerWorldY / stepY).toInt().coerceIn(0, total - 1)
        val targetIdx = (currentIdx + delta).coerceIn(0, total - 1)
        if (targetIdx == currentIdx) return
        val targetTopWorldY = targetIdx * stepY
        val targetPanY = -(targetTopWorldY - 12f) * k
        val (clampedX, clampedY) = clampPagedPan(state, state.zoom, state.panX, targetPanY)
        _uiState.update { it.copy(panX = clampedX, panY = clampedY) }
    }

    fun onGesture(centroidX: Float, centroidY: Float, panX: Float, panY: Float, zoomFactor: Float) {
        _uiState.update { state ->
            val newZoom = (state.zoom * zoomFactor).coerceIn(EditorUiState.MIN_ZOOM, EditorUiState.MAX_ZOOM)
            val scale = newZoom / state.zoom
            val freePanX = centroidX - (centroidX - state.panX) * scale + panX
            val freePanY = centroidY - (centroidY - state.panY) * scale + panY
            // PAGED (Verticale e Griglia): pan orizzontale+verticale LIBERO ma
            // limitato all'ingombro reale delle pagine (+ piccolo margine). I limiti
            // si adattano allo zoom: zoom-in → più esplorazione dei bordi. Infinito:
            // pan completamente libero.
            val (cx, cy) = if (state.canvasType == CanvasType.PAGED) {
                clampPagedPan(state, newZoom, freePanX, freePanY)
            } else {
                freePanX to freePanY
            }
            state.copy(zoom = newZoom, panX = cx, panY = cy)
        }
    }

    // panX che centra la colonna di pagine PAGED (world x[0,width]) nel viewport.
    private fun pagedCenterPanX(state: EditorUiState, zoom: Float): Float {
        val setup = state.pageSetup ?: com.notebelle.core.model.PageSetup()
        return viewportWidthPx / 2f - (setup.width / 2f) * zoom * screenDensity
    }

    // Insets del viewport occupati dalla toolbar flottante (per lato, px). Il
    // clamping deve lasciare raggiungibile il bordo pagina anche sotto la toolbar:
    // senza questi, la cima della prima pagina restava nascosta dietro la barra.
    private var insetTopPx = 0f
    private var insetBottomPx = 0f
    private var insetLeftPx = 0f
    private var insetRightPx = 0f

    fun setViewportInsets(top: Float, bottom: Float, left: Float, right: Float) {
        insetTopPx = top
        insetBottomPx = bottom
        insetLeftPx = left
        insetRightPx = right
    }

    // Il punto world è dentro un foglio? (tele PAGED: blocca la scrittura fuori
    // pagina; INFINITE: sempre consentito.)
    fun isInsidePage(worldX: Float, worldY: Float, inset: Float = 0f): Boolean {
        val state = _uiState.value
        if (state.canvasType != CanvasType.PAGED) return true
        val setup = state.pageSetup ?: com.notebelle.core.model.PageSetup()
        val columns = if (state.pageLayoutMode == com.notebelle.core.model.PageLayoutMode.VERTICAL) {
            1
        } else {
            effectiveGridColumns(state.gridColumns, state.zoom, state.pageSetup)
        }
        return PageLayout.isInsidePage(state.pageLayoutMode, setup, worldX, worldY, columns, state.pageCount, inset)
    }

    // Limita il pan delle pagine all'ingombro reale della riga/griglia (con un
    // piccolo margine visivo + insets toolbar), così non si deriva nello spazio
    // vuoto e tutti i bordi pagina restano raggiungibili. Verticale = colonna
    // singola; Griglia = colonne scelte/adattive. Se l'ingombro entra nell'area
    // visibile, centra; allo zoom-in i limiti si allargano.
    private fun clampPagedPan(state: EditorUiState, zoom: Float, panX: Float, panY: Float): Pair<Float, Float> {
        val setup = state.pageSetup ?: com.notebelle.core.model.PageSetup()
        val columns = if (state.pageLayoutMode == com.notebelle.core.model.PageLayoutMode.VERTICAL) {
            1
        } else {
            effectiveGridColumns(state.gridColumns, zoom, state.pageSetup)
        }
        val bounds = PageLayout.contentBounds(state.pageLayoutMode, setup, state.pageCount, columns)
        val k = zoom * screenDensity
        val marginPx = 40f * screenDensity
        val mt = marginPx + insetTopPx
        val mb = marginPx + insetBottomPx
        val ml = marginPx + insetLeftPx
        val mr = marginPx + insetRightPx
        val wpx = bounds.maxX * k
        val hpx = bounds.maxY * k
        val cx = if (wpx + ml + mr <= viewportWidthPx) {
            ml + (viewportWidthPx - ml - mr - wpx) / 2f
        } else {
            panX.coerceIn(viewportWidthPx - wpx - mr, ml)
        }
        val cy = if (hpx + mt + mb <= viewportHeightPx) {
            mt + (viewportHeightPx - mt - mb - hpx) / 2f
        } else {
            panY.coerceIn(viewportHeightPx - hpx - mb, mt)
        }
        return cx to cy
    }

    fun onErasePoint(worldX: Float, worldY: Float) {
        val current = session ?: return
        val state = _uiState.value
        if (state.eraserMode == EraserMode.LASSO) return
        val radius = (state.eraserSize / 2f) / state.zoom
        val prev = lastErasePoint
        val newPoints = ArrayList<Pair<Float, Float>>(8)
        if (prev != null) {
            val dx = worldX - prev.first
            val dy = worldY - prev.second
            val dist = kotlin.math.hypot(dx, dy)
            val step = maxOf(0.5f, radius * 0.5f)
            if (dist > step) {
                val steps = (dist / step).toInt().coerceAtMost(64)
                for (i in 1 until steps) {
                    val t = i.toFloat() / steps
                    newPoints.add(Pair(prev.first + dx * t, prev.second + dy * t))
                }
            }
        }
        newPoints.add(Pair(worldX, worldY))
        lastErasePoint = Pair(worldX, worldY)
        eraseCenters.addAll(newPoints)
        if (state.eraserMode == EraserMode.FRAGMENT) {
            // Anteprima esatta: il tratto interessato resta sbiadito, i frammenti
            // sopravvissuti sono ridisegnati normali sopra (si vede cosa sparisce).
            syncCaches()
            val ids = mutableSetOf<String>()
            val previewObjs = mutableListOf<SceneObject>()
            for (obj in fragmentAffected(radius)) {
                val parts = strokesForFragment(obj)
                if (parts.isEmpty()) continue
                var changed = false
                val surviving = ArrayList<StrokeData>(parts.size * 2)
                for (part in parts) {
                    val frags = StrokeGeometry.split(part, eraseCenters, radius)
                    if (frags.size != 1 || frags[0].id != part.id) changed = true
                    surviving.addAll(frags)
                }
                if (!changed) continue
                ids.add(obj.id)
                surviving.forEach {
                    previewObjs.add(
                        obj.copy(
                            id = it.id,
                            payload = ObjectPayload.StrokePayload(it),
                            transform = AffineTransform.IDENTITY,
                        ),
                    )
                }
            }
            val renderFrags = fragmentPreviewCache.sync(previewObjs)
            _uiState.update { it.copy(erasePreview = ids, eraseFragments = renderFrags) }
            return
        }
        // Margine generous sul window dello spatial index: il broad-phase non
        // deve escludere tratti il cui bounds è appena fuori dal raggio (il
        // hitTest preciso filtra poi i falsi positivi). Stabile allo zoom-out.
        syncCaches()
        val margin = radius + 64f
        for ((cx, cy) in newPoints) {
            val window = Bounds(cx - margin, cy - margin, cx + margin, cy + margin)
            for (obj in spatialIndex.query(window)) {
                if (obj.hidden || !isLayerVisible(obj) || obj.locked || isLayerLocked(obj) || obj.id in erasedIds) continue
                // Le foto e le pagine PDF (raggruppate o singole) non si cancellano con la gomma: solo selezione + Elimina.
                if (obj.payload is ObjectPayload.ImagePayload || obj.payload is ObjectPayload.PdfPagePayload) continue
                if (ObjectGeometry.hitTest(obj, cx, cy, radius, objectsById, filledInterior = false)) {
                    erasedIds.add(obj.id)
                }
            }
        }
        // Anteprima opacizzata: il tratto resta visibile sbiadito finché non si
        // rilascia, poi viene eliminato definitivamente.
        _uiState.update { it.copy(erasePreview = erasedIds.toSet()) }
    }

    // Tratti e forme riconosciute intersecati dai centri della gomma a frammenti.
    private fun fragmentAffected(radius: Float): List<SceneObject> {
        val affected = LinkedHashMap<String, SceneObject>()
        // Stesso margine del broad-phase della gomma intera: senza, i tratti
        // spessi appena fuori dal window venivano saltati (miss allo zoom-out).
        val margin = radius + 64f
        for ((cx, cy) in eraseCenters) {
            val window = Bounds(cx - margin, cy - margin, cx + margin, cy + margin)
            for (obj in spatialIndex.query(window)) {
                if (obj.hidden || !isLayerVisible(obj) || obj.locked || isLayerLocked(obj) || obj.id in affected) continue
                val erasable = obj.payload is ObjectPayload.StrokePayload ||
                    obj.payload is ObjectPayload.ShapePayload
                if (erasable && ObjectGeometry.hitTest(obj, cx, cy, radius, objectsById, filledInterior = false)) {
                    affected[obj.id] = obj
                }
            }
        }
        return affected.values.toList()
    }

    // Tratti equivalenti in coordinate MONDO per la gomma a frammenti:
    // - i tratti liberi vengono portati in coordinate mondo applicando obj.transform
    //   (così anche i tratti spostati/ruotati/scalati si tagliano nel punto esatto);
    // - le forme vengono campionate sul loro perimetro reale (senza chiudere ad
    //   anello LINE/ARROW, e campionando anche le due alette di ARROW come tratti
    //   distinti così punta e asta si tagliano in modo indipendente);
    // - i frammenti risultanti vengono salvati con transform = IDENTITY, evitando
    //   la doppia trasformazione.
    private fun strokesForFragment(obj: SceneObject): List<StrokeData> = when (val p = obj.payload) {
        is ObjectPayload.StrokePayload -> listOf(strokeInWorld(obj, p.stroke))
        is ObjectPayload.ShapePayload -> shapeToStrokes(obj, p)
        else -> emptyList()
    }

    private fun strokeInWorld(obj: SceneObject, stroke: StrokeData): StrokeData {
        val t = obj.transform
        if (t == AffineTransform.IDENTITY) return stroke
        val scale = kotlin.math.sqrt(kotlin.math.abs(t.determinant())).coerceAtLeast(0.1f)
        val worldPts = stroke.points.map { pt ->
            pt.copy(x = t.applyX(pt.x, pt.y), y = t.applyY(pt.x, pt.y))
        }
        val worldBrush = if (kotlin.math.abs(scale - 1f) < 1e-3f) {
            stroke.brush
        } else {
            stroke.brush.copy(size = stroke.brush.size * scale)
        }
        return stroke.copy(brush = worldBrush, points = worldPts)
    }

    private fun shapeToStrokes(obj: SceneObject, p: ObjectPayload.ShapePayload): List<StrokeData> {
        val w = p.width
        val h = p.height
        val t = obj.transform
        val scale = kotlin.math.sqrt(kotlin.math.abs(t.determinant())).coerceAtLeast(0.1f)
        val brush = BrushSpec(p.brushType, p.strokeColorArgb, p.strokeWidth * scale, p.opacity)

        fun buildWorldStroke(idSuffix: String, localPoints: List<Pair<Float, Float>>): StrokeData {
            val pts = localPoints.mapIndexed { i, (lx, ly) ->
                StrokePoint(t.applyX(lx, ly), t.applyY(lx, ly), i * 8L, 0.5f)
            }
            return StrokeData("${obj.id}$idSuffix", brush, pts, InkToolType.STYLUS)
        }

        fun openSegmentPoints(a: Pair<Float, Float>, b: Pair<Float, Float>, n: Int): List<Pair<Float, Float>> {
            val list = ArrayList<Pair<Float, Float>>(n + 1)
            for (k in 0..n) {
                val u = k.toFloat() / n
                list.add(Pair(a.first + (b.first - a.first) * u, a.second + (b.second - a.second) * u))
            }
            return list
        }

        fun appendEdge(target: MutableList<Pair<Float, Float>>, a: Pair<Float, Float>, b: Pair<Float, Float>, n: Int) {
            for (k in 0 until n) {
                val u = k.toFloat() / n
                target.add(Pair(a.first + (b.first - a.first) * u, a.second + (b.second - a.second) * u))
            }
        }

        return when (p.kind) {
            ShapeKind.LINE -> listOf(
                buildWorldStroke("-line", openSegmentPoints(Pair(0f, 0f), Pair(w, h), 24)),
            )
            ShapeKind.ARROW -> {
                val len = kotlin.math.hypot(w, h)
                val angle = kotlin.math.atan2(h, w)
                val head = minOf(maxOf(12f, p.strokeWidth * 4.5f), len * 0.65f).coerceAtLeast(1f)
                val half = 0.42f
                val a1 = angle + Math.PI.toFloat() - half
                val a2 = angle - Math.PI.toFloat() + half
                val w1 = Pair(w + head * kotlin.math.cos(a1), h + head * kotlin.math.sin(a1))
                val w2 = Pair(w + head * kotlin.math.cos(a2), h + head * kotlin.math.sin(a2))
                val tip = Pair(w, h)
                listOf(
                    buildWorldStroke("-shaft", openSegmentPoints(Pair(0f, 0f), tip, 24)),
                    buildWorldStroke("-wing1", openSegmentPoints(tip, w1, 8)),
                    buildWorldStroke("-wing2", openSegmentPoints(tip, w2, 8)),
                )
            }
            ShapeKind.RECT -> {
                // Quattro lati dritti indipendenti (uno per lato): evita che lo
                // spline smoother di Ink arrotondi gli angoli di 90° quando il
                // rettangolo/quadrato viene tagliato a frammenti.
                val c = listOf(Pair(0f, 0f), Pair(w, 0f), Pair(w, h), Pair(0f, h))
                c.indices.map { i ->
                    buildWorldStroke("-rect$i", openSegmentPoints(c[i], c[(i + 1) % c.size], 16))
                }
            }
            ShapeKind.TRIANGLE -> {
                // Tre lati dritti indipendenti: mantiene gli spigoli vivi dopo il taglio.
                val c = listOf(Pair(w / 2f, 0f), Pair(w, h), Pair(0f, h))
                c.indices.map { i ->
                    buildWorldStroke("-tri$i", openSegmentPoints(c[i], c[(i + 1) % c.size], 16))
                }
            }
            ShapeKind.ELLIPSE -> {
                val n = 48
                val local = ArrayList<Pair<Float, Float>>(n + 1)
                val cx = w / 2f
                val cy = h / 2f
                for (i in 0 until n) {
                    val a = i.toFloat() / n * 2f * Math.PI.toFloat()
                    local.add(Pair(cx + cx * kotlin.math.cos(a), cy + cy * kotlin.math.sin(a)))
                }
                local.add(local.first())
                listOf(buildWorldStroke("-ell", local))
            }
            ShapeKind.DIAMOND -> {
                val c = listOf(Pair(w / 2f, 0f), Pair(w, h / 2f), Pair(w / 2f, h), Pair(0f, h / 2f))
                c.indices.map { i ->
                    buildWorldStroke("-dia$i", openSegmentPoints(c[i], c[(i + 1) % c.size], 16))
                }
            }
            ShapeKind.POLYLINE -> {
                val c = if (p.points.size >= 2) p.points else listOf(
                    Pair(w * 0.25f, 0f), Pair(w * 0.75f, 0f), Pair(w, h * 0.5f),
                    Pair(w * 0.75f, h), Pair(w * 0.25f, h), Pair(0f, h * 0.5f),
                )
                val closed = p.points.size < 2 || p.fillColorArgb != null
                val edgeCount = if (closed) c.size else c.size - 1
                (0 until edgeCount).map { i ->
                    buildWorldStroke("-poly$i", openSegmentPoints(c[i], c[(i + 1) % c.size], 12))
                }
            }
        }
    }

    fun onEraseEnd() {
        val current = session ?: return
        syncCaches()
        val mode = _uiState.value.eraserMode
        val radius = (_uiState.value.eraserSize / 2f) / _uiState.value.zoom
        when (mode) {
            EraserMode.FRAGMENT -> {
                val removed = mutableListOf<SceneObject>()
                val added = mutableListOf<SceneObject>()
                for (obj in fragmentAffected(radius)) {
                    val parts = strokesForFragment(obj)
                    if (parts.isEmpty()) continue
                    var changed = false
                    val surviving = ArrayList<StrokeData>(parts.size * 2)
                    for (part in parts) {
                        val fragments = StrokeGeometry.split(part, eraseCenters, radius)
                        if (fragments.size != 1 || fragments[0].id != part.id) changed = true
                        surviving.addAll(fragments)
                    }
                    if (!changed) continue
                    removed.add(obj)
                    surviving.forEach { frag ->
                        added.add(
                            obj.copy(
                                id = frag.id,
                                payload = ObjectPayload.StrokePayload(frag),
                                transform = AffineTransform.IDENTITY,
                            ),
                        )
                    }
                }
                if (removed.isNotEmpty() || added.isNotEmpty()) current.swap(removed, added)
            }
            else -> {
                val affected = current.scene.value.objects.filter { it.id in erasedIds }
                if (affected.isNotEmpty()) current.delete(affected)
            }
        }
        erasedIds.clear()
        eraseCenters.clear()
        lastErasePoint = null
        _uiState.update { it.copy(erasePreview = emptySet(), eraseFragments = emptyList()) }
    }

    fun onEraseCancel() {
        erasedIds.clear()
        eraseCenters.clear()
        lastErasePoint = null
        _uiState.update { it.copy(erasePreview = emptySet(), eraseFragments = emptyList()) }
    }

    // Gomma a lazzo: cancella tutti i tratti dentro il poligono.
    fun eraseByLasso(worldPoints: List<Pair<Float, Float>>) {
        val current = session ?: return
        if (worldPoints.size < 3) return
        syncCaches()
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        worldPoints.forEach { (x, y) ->
            if (x < minX) minX = x
            if (y < minY) minY = y
            if (x > maxX) maxX = x
            if (y > maxY) maxY = y
        }
        val removed = spatialIndex.query(Bounds(minX, minY, maxX, maxY))
            .filter { !it.hidden && isLayerVisible(it) && !it.locked && !isLayerLocked(it) }
            .filter { it.payload !is ObjectPayload.ImagePayload && it.payload !is ObjectPayload.PdfPagePayload }
            .filter { ObjectGeometry.lassoSelects(it, worldPoints, objectsById) }
        if (removed.isNotEmpty()) current.delete(removed)
        _uiState.update { it.copy(erasePreview = emptySet(), eraseFragments = emptyList()) }
    }

    fun previewEraseLasso(worldPoints: List<Pair<Float, Float>>) {
        if (worldPoints.size < 3) {
            _uiState.update { it.copy(erasePreview = emptySet(), eraseFragments = emptyList()) }
            return
        }
        syncCaches()
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        worldPoints.forEach { (x, y) ->
            if (x < minX) minX = x
            if (y < minY) minY = y
            if (x > maxX) maxX = x
            if (y > maxY) maxY = y
        }
        val ids = spatialIndex.query(Bounds(minX, minY, maxX, maxY))
            .filter { !it.hidden && isLayerVisible(it) && !it.locked && !isLayerLocked(it) }
            .filter { it.payload !is ObjectPayload.ImagePayload && it.payload !is ObjectPayload.PdfPagePayload }
            .filter { ObjectGeometry.lassoSelects(it, worldPoints, objectsById) }
            .map { it.id }
            .toSet()
        _uiState.update { it.copy(erasePreview = ids, eraseFragments = emptyList()) }
    }

    fun setEraserMode(mode: EraserMode) {
        _uiState.update { it.copy(eraserMode = mode, erasePreview = emptySet(), eraseFragments = emptyList()) }
        erasedIds.clear()
        eraseCenters.clear()
        lastErasePoint = null
    }

    fun setEraserSize(size: Float) {
        _uiState.update { it.copy(eraserSize = size) }
        persistToolMemory()
    }

    private fun isLayerLocked(obj: SceneObject): Boolean {
        val layerId = obj.layerId ?: return false
        return _uiState.value.layers.find { it.id == layerId }?.locked == true
    }

    // ---- Selezione --------------------------------------------------------

    // Le cache (objectsById/spatialIndex) si aggiornano nel collect della scena,
    // che è asincrono: un'azione subito dopo una modifica (tap, lasso, select)
    // deve vedere lo stato corrente, non quello dell'ultima emissione.
    private fun syncCaches() {
        val current = session ?: return
        val scene = current.scene.value
        if (scene.lastSeq == cachedSeq) return
        cachedSeq = scene.lastSeq
        val byId = scene.objects.associateBy { it.id }
        val idx = SpatialIndex.build(scene.objects) { ObjectGeometry.boundsOf(it, byId) }
        objectsById = byId
        spatialIndex = idx
        sceneSnapshot = SceneSnapshot(byId, idx, scene.lastSeq)
    }

    fun hitTestObject(worldX: Float, worldY: Float, includeLocked: Boolean = false): String? {
        syncCaches()
        val radius = (SELECTION_RADIUS_PX * screenDensity.coerceAtLeast(1f)) / _uiState.value.zoom
        // Margine generous come per la gomma: il window deve includere anche i
        // tratti spessi (evidenziatore) il cui bounds è appena fuori dal raggio
        // di tap, altrimenti la selezione "fallisce" sui tratti liberi.
        val margin = radius + 64f
        val window = Bounds(worldX - margin, worldY - margin, worldX + margin, worldY + margin)
        return spatialIndex.query(window)
            .filter {
                !it.hidden && isLayerVisible(it) && !isLayerLocked(it) &&
                    (includeLocked || !it.locked)
            }
            .sortedByDescending { it.z }
            .firstOrNull { ObjectGeometry.hitTest(it, worldX, worldY, radius, objectsById) }
            ?.id
    }

    fun hitTestTextObject(worldX: Float, worldY: Float): String? {
        syncCaches()
        val radius = (TEXT_HIT_RADIUS_DP / _uiState.value.zoom).coerceAtLeast(4f)
        val window = Bounds(worldX - radius, worldY - radius, worldX + radius, worldY + radius)
        return spatialIndex.query(window)
            .filter {
                it.payload is ObjectPayload.TextPayload &&
                    !it.hidden && !it.locked &&
                    isLayerVisible(it) && !isLayerLocked(it)
            }
            .sortedByDescending { it.z }
            .firstOrNull { ObjectGeometry.hitTest(it, worldX, worldY, radius, objectsById) }
            ?.id
    }

    fun select(id: String?, allowLocked: Boolean = false) {
        if (id == null) {
            clearSelection()
            return
        }
        syncCaches()
        val obj = objectsById[id] ?: return
        if (obj.hidden || (!allowLocked && obj.locked) || !isLayerVisible(obj) || isLayerLocked(obj)) return
        val group = obj.groupId
        val ids = if (group != null) {
            objectsById.values
                .filter {
                    it.groupId == group && !it.hidden && (allowLocked || !it.locked) &&
                        isLayerVisible(it) && !isLayerLocked(it)
                }
                .map { it.id }
                .toSet()
        } else {
            setOf(id)
        }
        if (ids.isEmpty()) return
        val singleText = if (ids.size == 1 && !obj.locked) obj.payload as? ObjectPayload.TextPayload else null
        _uiState.update {
            it.copy(
                selection = ids,
                selectionBounds = computeSelectionBounds(ids, it.transformPreview, it.objectPreview),
                textFontSize = singleText?.let { tp ->
                    val s = kotlin.math.hypot(obj.transform.a, obj.transform.b).coerceAtLeast(0.1f)
                    (tp.fontSize * s).coerceIn(TextLayoutHelper.MIN_FONT_SIZE, TextLayoutHelper.MAX_FONT_SIZE)
                } ?: it.textFontSize,
                textColorArgb = singleText?.colorArgb ?: it.textColorArgb,
                textBold = singleText?.bold ?: it.textBold,
                textItalic = singleText?.italic ?: it.textItalic,
                textUnderline = singleText?.underline ?: it.textUnderline,
                textAlignment = singleText?.alignment ?: it.textAlignment,
            )
        }
    }

    fun selectByLasso(worldPoints: List<Pair<Float, Float>>) {
        if (worldPoints.size < 3) return
        syncCaches()
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        worldPoints.forEach { (x, y) ->
            if (x < minX) minX = x
            if (y < minY) minY = y
            if (x > maxX) maxX = x
            if (y > maxY) maxY = y
        }
        val candidates = spatialIndex.query(Bounds(minX, minY, maxX, maxY))
        val ids = candidates
            .filter { !it.hidden && !it.locked && isLayerVisible(it) && !isLayerLocked(it) }
            .filter { ObjectGeometry.lassoSelects(it, worldPoints, objectsById) }
            .map { it.id }
            .toSet()
        _uiState.update {
            it.copy(selection = ids, selectionBounds = computeSelectionBounds(ids, it.transformPreview))
        }
    }

    // Selezione rettangolare (marquee) della freccia: il drag sul vuoto sostituisce
    // la selezione con gli oggetti il cui bounds mondo interseca il rect.
    fun selectInRect(rect: Bounds) {
        syncCaches()
        val ids = spatialIndex.query(rect)
            .filter { !it.hidden && !it.locked && isLayerVisible(it) && !isLayerLocked(it) }
            .filter { obj ->
                val b = ObjectGeometry.boundsOf(obj, objectsById)
                b.minX <= rect.maxX && b.maxX >= rect.minX && b.minY <= rect.maxY && b.maxY >= rect.minY
            }
            .map { it.id }
            .toSet()
        _uiState.update {
            it.copy(selection = ids, selectionBounds = computeSelectionBounds(ids, it.transformPreview))
        }
    }

    // Ricolora tratti, forme (bordo + eventuale riempimento), testo, connettori e frame
    // selezionati preservando alpha (opacità), spessore e geometria.
    fun recolorSelection(argb: Int) {
        if (selectionHasLocked()) return
        val rgb = argb and 0x00FFFFFF
        modifySelection { obj ->
            when (val p = obj.payload) {
                is ObjectPayload.StrokePayload -> obj.copy(
                    payload = p.copy(
                        stroke = p.stroke.copy(
                            brush = p.stroke.brush.copy(colorArgb = rgb or (p.stroke.brush.colorArgb and 0xFF000000.toInt())),
                        ),
                    ),
                )
                is ObjectPayload.ShapePayload -> obj.copy(
                    payload = p.copy(
                        strokeColorArgb = rgb or (p.strokeColorArgb and 0xFF000000.toInt()),
                        fillColorArgb = p.fillColorArgb?.let { fill -> rgb or (fill and 0xFF000000.toInt()) },
                    ),
                )
                is ObjectPayload.TextPayload -> obj.copy(
                    payload = p.copy(colorArgb = rgb or (p.colorArgb and 0xFF000000.toInt())),
                )
                is ObjectPayload.ConnectorPayload -> obj.copy(
                    payload = p.copy(colorArgb = rgb or (p.colorArgb and 0xFF000000.toInt())),
                )
                is ObjectPayload.FramePayload -> obj.copy(
                    payload = p.copy(colorArgb = rgb or (p.colorArgb and 0xFF000000.toInt())),
                )
                is ObjectPayload.TapePayload -> obj.copy(
                    payload = p.copy(colorArgb = rgb or (p.colorArgb and 0xFF000000.toInt())),
                )
                is ObjectPayload.FormulaPayload -> obj.copy(
                    payload = p.copy(colorArgb = rgb or (p.colorArgb and 0xFF000000.toInt())),
                )
                else -> obj
            }
        }
        syncCaches()
    }

    fun selectionPrimaryColor(): Int? {
        val ids = _uiState.value.selection
        if (ids.isEmpty()) return null
        syncCaches()
        for (id in ids) {
            val p = objectsById[id]?.payload ?: continue
            return when (p) {
                is ObjectPayload.StrokePayload -> p.stroke.brush.colorArgb
                is ObjectPayload.ShapePayload -> p.strokeColorArgb
                is ObjectPayload.TextPayload -> p.colorArgb
                is ObjectPayload.ConnectorPayload -> p.colorArgb
                is ObjectPayload.FramePayload -> p.colorArgb
                is ObjectPayload.TapePayload -> p.colorArgb
                is ObjectPayload.FormulaPayload -> p.colorArgb
                else -> continue
            }
        }
        return null
    }

    fun selectionHasLocked(): Boolean {
        val ids = _uiState.value.selection
        if (ids.isEmpty()) return false
        syncCaches()
        return ids.any { id -> objectsById[id]?.locked == true }
    }

    fun isPdfPageObject(id: String): Boolean {
        syncCaches()
        return objectsById[id]?.payload is ObjectPayload.PdfPagePayload
    }

    fun hasLockedNonPdfObjects(): Boolean =
        allObjects().any { it.locked && it.payload !is ObjectPayload.PdfPagePayload }

    fun unlockAllLockedObjects() {
        val current = session ?: return
        val before = current.scene.value.objects.filter {
            it.locked && it.payload !is ObjectPayload.PdfPagePayload
        }
        if (before.isEmpty()) return
        current.modify(before, before.map { it.copy(locked = false) })
        syncCaches()
    }

    fun selectionHasGroup(): Boolean {
        val ids = _uiState.value.selection
        if (ids.isEmpty()) return false
        syncCaches()
        return ids.any { id -> objectsById[id]?.groupId != null }
    }

    fun selectionAllRecolorable(): Boolean {
        val ids = _uiState.value.selection
        if (ids.isEmpty()) return false
        syncCaches()
        var found = false
        for (id in ids) {
            val obj = objectsById[id] ?: continue
            found = true
            val ok = when (obj.payload) {
                is ObjectPayload.StrokePayload,
                is ObjectPayload.ShapePayload,
                is ObjectPayload.TextPayload,
                is ObjectPayload.ConnectorPayload,
                is ObjectPayload.FramePayload,
                is ObjectPayload.TapePayload,
                is ObjectPayload.FormulaPayload,
                -> true
                else -> false
            }
            if (!ok) return false
        }
        return found
    }

    fun clearSelection() {
        transformOriginals = emptyMap()
        transformStartBounds = null
        textResizeOriginal = null
        textResizePreview = null
        _uiState.update {
            it.copy(
                selection = emptySet(),
                selectionBounds = null,
                transformPreview = emptyMap(),
                objectPreview = emptyMap(),
            )
        }
    }

    fun deleteSelection() {
        val current = session ?: return
        if (selectionHasLocked()) return
        val ids = _uiState.value.selection
        val removed = current.scene.value.objects.filter { it.id in ids }
        if (removed.isEmpty()) return
        current.delete(removed)
        clearSelection()
    }

    fun duplicateSelection() {
        val current = session ?: return
        if (selectionHasLocked()) return
        val ids = _uiState.value.selection
        val selected = current.scene.value.objects.filter { it.id in ids }.sortedBy { it.z }
        if (selected.isEmpty()) return
        val baseZ = current.scene.value.objects.maxOfOrNull { it.z } ?: 0
        val groupMap = mutableMapOf<String, String>()
        val idMap = selected.associate { it.id to UUID.randomUUID().toString() }
        val clones = selected.mapIndexed { index, obj ->
            val newId = idMap.getValue(obj.id)
            val newGroup = obj.groupId?.let { groupMap.getOrPut(it) { UUID.randomUUID().toString() } }
            val newPayload = when (val p = obj.payload) {
                is ObjectPayload.ConnectorPayload -> p.copy(
                    fromId = idMap[p.fromId] ?: p.fromId,
                    toId = idMap[p.toId] ?: p.toId,
                )
                else -> p
            }
            obj.copy(
                id = newId,
                payload = newPayload,
                transform = AffineTransform.translation(DUPLICATE_OFFSET, DUPLICATE_OFFSET) * obj.transform,
                z = baseZ + index + 1,
                groupId = newGroup,
            )
        }
        current.add(clones)
        syncCaches()
        val newIds = clones.map { it.id }.toSet()
        _uiState.update {
            it.copy(selection = newIds, selectionBounds = computeSelectionBounds(newIds, emptyMap()))
        }
    }

    fun groupSelection() {
        // Un unico id condiviso: il lambda di modifySelection è invocato per
        // ogni oggetto, generare l'id lì dentro creerebbe gruppi diversi.
        val groupId = UUID.randomUUID().toString()
        modifySelection { it.copy(groupId = groupId) }
    }

    fun ungroupSelection() {
        modifySelection { it.copy(groupId = null) }
    }

    fun setSelectionLocked(locked: Boolean) {
        modifySelection { it.copy(locked = locked) }
        syncCaches()
        if (locked) clearSelection()
    }

    fun setSelectionHidden(hidden: Boolean) {
        if (selectionHasLocked()) return
        modifySelection { it.copy(hidden = hidden) }
        if (hidden) clearSelection()
    }

    fun bringSelectionToFront() {
        val current = session ?: return
        val ids = _uiState.value.selection
        val before = current.scene.value.objects.filter { it.id in ids }.sortedBy { it.z }
        if (before.isEmpty()) return
        val maxZ = current.scene.value.objects.maxOfOrNull { it.z } ?: 0
        val after = before.mapIndexed { index, obj -> obj.copy(z = maxZ + index + 1) }
        current.modify(before, after)
    }

    fun sendSelectionToBack() {
        val current = session ?: return
        val ids = _uiState.value.selection
        val before = current.scene.value.objects.filter { it.id in ids }.sortedBy { it.z }
        if (before.isEmpty()) return
        val minZ = current.scene.value.objects.minOfOrNull { it.z } ?: 0
        val baseZ = minZ - before.size
        val after = before.mapIndexed { index, obj -> obj.copy(z = baseZ + index) }
        current.modify(before, after)
    }

    private fun modifySelection(change: (SceneObject) -> SceneObject) {
        val current = session ?: return
        val ids = _uiState.value.selection
        val before = current.scene.value.objects.filter { it.id in ids }
        if (before.isEmpty()) return
        current.modify(before, before.map(change))
    }

    // ---- Trasformazioni (coalescing in singola entry) ---------------------

    private data class NormalizedTextBasis(
        val obj: SceneObject,
        val payload: ObjectPayload.TextPayload,
        val ux: Float,
        val uy: Float,
        val vx: Float,
        val vy: Float,
        val effFontSize: Float,
        val effWidth: Float,
        val effHeight: Float,
    )

    private fun extractNormalizedTextBasis(obj: SceneObject): NormalizedTextBasis? {
        val payload = obj.payload as? ObjectPayload.TextPayload ?: return null
        val t = obj.transform
        val sx = kotlin.math.hypot(t.a, t.b)
        val sy = kotlin.math.hypot(t.c, t.d)
        val ux = if (sx > 1e-4f) t.a / sx else 1f
        val uy = if (sx > 1e-4f) t.b / sx else 0f
        val vx = -uy
        val vy = ux
        val scaleX = if (sx > 1e-4f) sx else 1f
        val scaleY = if (sy > 1e-4f) sy else 1f
        val effScale = (scaleX + scaleY) / 2f
        val effFontSize = (payload.fontSize * effScale).coerceIn(
            TextLayoutHelper.MIN_FONT_SIZE,
            TextLayoutHelper.MAX_FONT_SIZE,
        )
        val effWidth = (payload.width * scaleX).coerceAtLeast(
            maxOf(TextLayoutHelper.MIN_TEXT_WIDTH, effFontSize * 1.5f),
        )
        val effHeight = (payload.height * scaleY).coerceAtLeast(
            effFontSize * TextLayoutHelper.LINE_SPACING_MULT,
        )
        return NormalizedTextBasis(obj, payload, ux, uy, vx, vy, effFontSize, effWidth, effHeight)
    }

    fun textObjectOf(id: String): SceneObject? {
        syncCaches()
        val obj = objectsById[id] ?: return null
        return if (obj.payload is ObjectPayload.TextPayload) obj else null
    }

    fun isSingleTextSelection(): Boolean {
        val sel = _uiState.value.selection
        return sel.size == 1 && textObjectOf(sel.first()) != null
    }

    /**
     * Solo Nastro studio (Tape) e Cornice (Frame) singoli consentono il ridimensionamento libero
     * sui lati N/S/E/W. Sticker, immagini, tratti, forme, tabelle e gruppi scalano SEMPRE in
     * proporzione 1:1 per non rompere mai il formato originale.
     */
    fun selectionAllowsFreeSideResize(): Boolean {
        val sel = _uiState.value.selection
        if (sel.size != 1) return false
        syncCaches()
        val p = objectsById[sel.first()]?.payload ?: return false
        return p is ObjectPayload.TapePayload || p is ObjectPayload.FramePayload
    }

    fun beginTransform(includeFrameChildren: Boolean = false) {
        syncCaches()
        val ids = _uiState.value.selection
        val originals = HashMap<String, AffineTransform>()
        objectsById.filterKeys { it in ids }.forEach { (id, obj) ->
            if (!obj.locked) originals[id] = obj.transform
        }
        if (originals.isEmpty()) return
        // Fase 7B (6A): spostando una Cornice (Frame), trascina automaticamente tutti gli oggetti
        // non bloccati contenuti al suo interno come un vero contenitore Miro/Freeform.
        if (includeFrameChildren) {
            val selectedFrames = ids.mapNotNull { objectsById[it] }
                .filter { it.payload is ObjectPayload.FramePayload }
            if (selectedFrames.isNotEmpty()) {
                val frameBoundsList = selectedFrames.map { ObjectGeometry.boundsOf(it, objectsById) }
                allObjects().forEach { candidate ->
                    if (candidate.id in originals || candidate.locked || candidate.hidden) return@forEach
                    if (candidate.payload is ObjectPayload.PdfPagePayload ||
                        candidate.payload is ObjectPayload.ConnectorPayload ||
                        candidate.payload is ObjectPayload.FramePayload
                    ) return@forEach
                    val cb = ObjectGeometry.boundsOf(candidate, objectsById)
                    val cx = (cb.minX + cb.maxX) / 2f
                    val cy = (cb.minY + cb.maxY) / 2f
                    if (frameBoundsList.any { fb -> cx in fb.minX..fb.maxX && cy in fb.minY..fb.maxY }) {
                        originals[candidate.id] = candidate.transform
                    }
                }
            }
        }
        transformOriginals = originals
        transformStartBounds = computeSelectionBounds(ids, emptyMap())
        textResizeOriginal = if (ids.size == 1) textObjectOf(ids.first()) else null
        textResizePreview = null
    }

    // Maniglie laterali (E/W) su casella di testo: cambiano solo larghezza + reflow,
    // mantenendo invariata la dimensione del font e nessuna distorsione della matrice.
    fun previewTextSideResize(isLeftEdge: Boolean, worldX: Float, worldY: Float) {
        val orig = textResizeOriginal ?: return
        val basis = extractNormalizedTextBasis(orig) ?: return
        val payload = basis.payload
        val t = orig.transform
        val rawWidth = if (isLeftEdge) {
            val rightX = t.tx + basis.effWidth * basis.ux
            val rightY = t.ty + basis.effWidth * basis.uy
            (rightX - worldX) * basis.ux + (rightY - worldY) * basis.uy
        } else {
            (worldX - t.tx) * basis.ux + (worldY - t.ty) * basis.uy
        }
        val (w, h) = TextLayoutHelper.measure(
            text = payload.text,
            fontSize = basis.effFontSize,
            bold = payload.bold,
            italic = payload.italic,
            underline = payload.underline,
            alignment = payload.alignment,
            fixedWidth = rawWidth,
        )
        val newTx = if (isLeftEdge) (t.tx + basis.effWidth * basis.ux) - w * basis.ux else t.tx
        val newTy = if (isLeftEdge) (t.ty + basis.effWidth * basis.uy) - w * basis.uy else t.ty
        val updated = orig.copy(
            payload = payload.copy(fontSize = basis.effFontSize, width = w, height = h),
            transform = AffineTransform(basis.ux, basis.uy, basis.vx, basis.vy, newTx, newTy),
        )
        setObjectPreview(updated)
    }

    // Maniglie d'angolo su casella di testo: scalano font e larghezza in proporzione,
    // tenendo fisso l'angolo opposto senza mai schiacciare le lettere.
    fun previewTextCornerResize(
        anchorWorldX: Float,
        anchorWorldY: Float,
        cornerWorldX: Float,
        cornerWorldY: Float,
        curWorldX: Float,
        curWorldY: Float,
        isLeftCorner: Boolean,
        isTopCorner: Boolean,
    ) {
        val orig = textResizeOriginal ?: return
        val basis = extractNormalizedTextBasis(orig) ?: return
        val payload = basis.payload
        val dx0 = cornerWorldX - anchorWorldX
        val dy0 = cornerWorldY - anchorWorldY
        val len2 = dx0 * dx0 + dy0 * dy0
        val rawScale = if (len2 > 1e-4f) {
            ((curWorldX - anchorWorldX) * dx0 + (curWorldY - anchorWorldY) * dy0) / len2
        } else {
            1f
        }
        val newFontSize = (basis.effFontSize * rawScale.coerceAtLeast(0.1f)).coerceIn(
            TextLayoutHelper.MIN_FONT_SIZE,
            TextLayoutHelper.MAX_FONT_SIZE,
        )
        val actualScale = newFontSize / basis.effFontSize
        val targetWidth = basis.effWidth * actualScale
        val (w, h) = TextLayoutHelper.measure(
            text = payload.text,
            fontSize = newFontSize,
            bold = payload.bold,
            italic = payload.italic,
            underline = payload.underline,
            alignment = payload.alignment,
            fixedWidth = targetWidth,
        )
        val dxLocal = if (isLeftCorner) basis.effWidth - w else 0f
        val dyLocal = if (isTopCorner) basis.effHeight - h else 0f
        val newTx = orig.transform.tx + dxLocal * basis.ux + dyLocal * basis.vx
        val newTy = orig.transform.ty + dxLocal * basis.uy + dyLocal * basis.vy
        val updated = orig.copy(
            payload = payload.copy(fontSize = newFontSize, width = w, height = h),
            transform = AffineTransform(basis.ux, basis.uy, basis.vx, basis.vy, newTx, newTy),
        )
        setObjectPreview(updated)
    }

    private fun setObjectPreview(updated: SceneObject) {
        textResizePreview = updated
        _uiState.update { state ->
            val replaced = state.renderObjects.any { it.id == updated.id }
            val nextObjects = if (replaced) {
                state.renderObjects.map { if (it.id == updated.id) updated else it }
            } else {
                state.renderObjects + updated
            }
            val objPreview = mapOf(updated.id to updated)
            state.copy(
                renderObjects = nextObjects,
                objectPreview = objPreview,
                selectionBounds = computeSelectionBounds(state.selection, emptyMap(), objPreview),
            )
        }
    }

    fun previewMove(dxWorld: Float, dyWorld: Float) {
        if (transformOriginals.isEmpty()) return
        val state = _uiState.value
        var dx = dxWorld
        var dy = dyWorld
        var guides: List<Guide> = emptyList()
        val baseBounds = transformStartBounds ?: state.selectionBounds
        if (baseBounds != null) {
            val moved = Bounds(baseBounds.minX + dx, baseBounds.minY + dy, baseBounds.maxX + dx, baseBounds.maxY + dy)
            val align = computeAlignment(moved, state.selection)
            dx += align.first
            dy += align.second
            guides = align.third
        }
        val delta = AffineTransform.translation(dx, dy)
        _uiState.update { it.copy(guides = guides) }
        setPreview(transformOriginals.mapValues { delta * it.value })
    }

    // Smart guides: aggancio leggero (non vincolante) di bordi/centro del bounds
    // mosso con bordi/centro delle altre figure. Ritorna (snapDx, snapDy, guide).
    private fun computeAlignment(moved: Bounds, exclude: Set<String>): Triple<Float, Float, List<Guide>> {
        val state = _uiState.value
        val threshold = 6f / state.zoom
        val guides = mutableListOf<Guide>()
        val mxs = listOf(moved.minX, moved.maxX, (moved.minX + moved.maxX) / 2f)
        val mys = listOf(moved.minY, moved.maxY, (moved.minY + moved.maxY) / 2f)
        var bestX = threshold
        var bestY = threshold
        var snapDx = 0f
        var snapDy = 0f
        var guideX: Float? = null
        var guideY: Float? = null
        val scale = (state.zoom * screenDensity).coerceAtLeast(0.1f)
        val searchSpan = maxOf(2000f, maxOf(viewportWidthPx, viewportHeightPx) / scale)
        val candidates = spatialIndex.query(moved.expand(searchSpan))
        for (obj in candidates) {
            if (obj.id in exclude || obj.hidden || !isLayerVisible(obj)) continue
            val b = ObjectGeometry.boundsOf(obj, objectsById)
            val oxs = listOf(b.minX, b.maxX, (b.minX + b.maxX) / 2f)
            val oys = listOf(b.minY, b.maxY, (b.minY + b.maxY) / 2f)
            for (mx in mxs) for (ox in oxs) {
                val d = ox - mx
                if (kotlin.math.abs(d) < bestX) {
                    bestX = kotlin.math.abs(d); snapDx = d; guideX = ox
                }
            }
            for (my in mys) for (oy in oys) {
                val d = oy - my
                if (kotlin.math.abs(d) < bestY) {
                    bestY = kotlin.math.abs(d); snapDy = d; guideY = oy
                }
            }
        }
        guideX?.let { guides.add(Guide.Vertical(it)) }
        guideY?.let { guides.add(Guide.Horizontal(it)) }
        return Triple(snapDx, snapDy, guides)
    }

    fun previewResize(anchorX: Float, anchorY: Float, scaleX: Float, scaleY: Float) {
        if (transformOriginals.isEmpty()) return
        val sx = scaleX.coerceAtLeast(MIN_SCALE)
        val sy = scaleY.coerceAtLeast(MIN_SCALE)
        val around = AffineTransform.translation(anchorX, anchorY) *
            AffineTransform.scale(sx, sy) *
            AffineTransform.translation(-anchorX, -anchorY)
        setPreview(transformOriginals.mapValues { around * it.value })
    }

    fun previewRotate(centerX: Float, centerY: Float, radians: Float) {
        if (transformOriginals.isEmpty()) return
        val around = AffineTransform.translation(centerX, centerY) *
            AffineTransform.rotation(radians) *
            AffineTransform.translation(-centerX, -centerY)
        setPreview(transformOriginals.mapValues { around * it.value })
    }

    private fun setPreview(preview: Map<String, AffineTransform>) {
        val state = _uiState.value
        // La preview va applicata anche al contenuto renderizzato (tratti e
        // oggetti), non solo al riquadro di selezione: altrimenti bbox/maniglie
        // si muovono mentre l'oggetto resta fermo (riquadro "scollegato").
        // Si riparte sempre dai dati committati, così i delta non si cumulano.
        val strokes = state.renderStrokes.map { rs ->
            val t = preview[rs.objectId] ?: return@map rs
            val data = (objectsById[rs.objectId]?.payload as? ObjectPayload.StrokePayload)?.stroke
                ?: return@map rs
            strokeCache.transformed(data, t, rs.objectId)
        }
        val objects = state.renderObjects.map { o -> preview[o.id]?.let { o.copy(transform = it) } ?: o }
        _uiState.update {
            it.copy(
                transformPreview = preview,
                selectionBounds = computeSelectionBounds(it.selection, preview),
                renderStrokes = strokes,
                renderObjects = objects,
            )
        }
    }

    fun commitTransform() {
        val current = session
        val textBefore = textResizeOriginal
        val textAfter = textResizePreview
        textResizeOriginal = null
        textResizePreview = null
        transformStartBounds = null
        if (textBefore != null && textAfter != null) {
            transformOriginals = emptyMap()
            if (current != null && textAfter != textBefore) {
                val tp = textAfter.payload as ObjectPayload.TextPayload
                val objPreview = mapOf(textAfter.id to textAfter)
                _uiState.update { state ->
                    state.copy(
                        transformPreview = emptyMap(),
                        objectPreview = emptyMap(),
                        guides = emptyList(),
                        textFontSize = tp.fontSize,
                        renderObjects = state.renderObjects.map { if (it.id == textAfter.id) textAfter else it },
                        selectionBounds = computeSelectionBounds(state.selection, emptyMap(), objPreview),
                    )
                }
                current.modify(listOf(textBefore), listOf(textAfter))
            } else {
                cancelTransform()
            }
            return
        }
        val preview = _uiState.value.transformPreview
        if (current == null || preview.isEmpty() || transformOriginals.isEmpty()) {
            cancelTransform()
            return
        }
        val changes = transformOriginals.mapNotNull { (id, before) ->
            val after = preview[id] ?: return@mapNotNull null
            if (after == before) null else ObjectTransformChange(id, before, after)
        }
        transformOriginals = emptyMap()
        _uiState.update { it.copy(transformPreview = emptyMap(), objectPreview = emptyMap(), guides = emptyList()) }
        if (changes.isNotEmpty()) current.transform(changes)
    }

    fun cancelTransform() {
        transformOriginals = emptyMap()
        transformStartBounds = null
        textResizeOriginal = null
        textResizePreview = null
        _uiState.update {
            it.copy(
                transformPreview = emptyMap(),
                objectPreview = emptyMap(),
                guides = emptyList(),
                selectionBounds = computeSelectionBounds(it.selection, emptyMap()),
            )
        }
        // Ripristina il contenuto committato (renderStrokes/renderObjects erano
        // stati ricalcolati con la preview).
        viewModelScope.launch { refreshVisible() }
    }

    // ---- Inserimento oggetti ----------------------------------------------

    fun addTextAt(
        worldX: Float,
        worldY: Float,
        text: String,
        fontSize: Float = _uiState.value.textFontSize,
        colorArgb: Int = _uiState.value.textColorArgb,
        bold: Boolean = _uiState.value.textBold,
        italic: Boolean = _uiState.value.textItalic,
        underline: Boolean = _uiState.value.textUnderline,
        alignment: TextAlignment = _uiState.value.textAlignment,
        boxWidth: Float? = null,
    ) {
        val current = session ?: return
        if (!isActiveLayerWritable()) return
        if (text.isBlank()) return
        val clampedSize = fontSize.coerceIn(TextLayoutHelper.MIN_FONT_SIZE, TextLayoutHelper.MAX_FONT_SIZE)
        val (width, height) = TextLayoutHelper.measure(
            text = text,
            fontSize = clampedSize,
            bold = bold,
            italic = italic,
            underline = underline,
            alignment = alignment,
            fixedWidth = boxWidth,
        )
        val baseZ = current.scene.value.objects.maxOfOrNull { it.z } ?: 0
        val obj = SceneObject(
            id = UUID.randomUUID().toString(),
            payload = ObjectPayload.TextPayload(
                text = text,
                fontSize = clampedSize,
                colorArgb = colorArgb,
                width = width,
                height = height,
                bold = bold,
                italic = italic,
                underline = underline,
                alignment = alignment,
            ),
            transform = AffineTransform.translation(worldX, worldY),
            z = baseZ + 1,
            layerId = _uiState.value.activeLayerId,
        )
        current.add(listOf(obj))
        select(obj.id)
    }

    fun updateText(
        id: String,
        newText: String,
        fontSize: Float? = null,
        colorArgb: Int? = null,
        bold: Boolean? = null,
        italic: Boolean? = null,
        underline: Boolean? = null,
        alignment: TextAlignment? = null,
        boxWidth: Float? = null,
        worldX: Float? = null,
        worldY: Float? = null,
        normalizeTransform: Boolean = false,
    ) {
        if (newText.isBlank()) {
            deleteObject(id)
            return
        }
        val current = session ?: return
        syncCaches()
        val obj = objectsById[id] ?: return
        val payload = obj.payload as? ObjectPayload.TextPayload ?: return
        val basis = extractNormalizedTextBasis(obj)
        val effSize = (fontSize ?: basis?.effFontSize ?: payload.fontSize)
            .coerceIn(TextLayoutHelper.MIN_FONT_SIZE, TextLayoutHelper.MAX_FONT_SIZE)
        val effBold = bold ?: payload.bold
        val effItalic = italic ?: payload.italic
        val effUnderline = underline ?: payload.underline
        val effAlign = alignment ?: payload.alignment
        val effColor = colorArgb ?: payload.colorArgb
        val targetWidth = boxWidth ?: basis?.effWidth ?: payload.width
        val (width, height) = TextLayoutHelper.measure(
            text = newText,
            fontSize = effSize,
            bold = effBold,
            italic = effItalic,
            underline = effUnderline,
            alignment = effAlign,
            fixedWidth = targetWidth,
        )
        val baseTransform = obj.transform
        val nextTransform = when {
            normalizeTransform && basis != null -> AffineTransform(
                basis.ux, basis.uy, basis.vx, basis.vy,
                worldX ?: baseTransform.tx,
                worldY ?: baseTransform.ty,
            )
            worldX != null || worldY != null -> baseTransform.copy(
                tx = worldX ?: baseTransform.tx,
                ty = worldY ?: baseTransform.ty,
            )
            else -> baseTransform
        }
        val updated = obj.copy(
            payload = payload.copy(
                text = newText,
                fontSize = effSize,
                colorArgb = effColor,
                width = width,
                height = height,
                bold = effBold,
                italic = effItalic,
                underline = effUnderline,
                alignment = effAlign,
            ),
            transform = nextTransform,
        )
        if (updated == obj) return
        current.modify(listOf(obj), listOf(updated))
    }

    fun deleteObject(id: String) {
        val current = session ?: return
        syncCaches()
        val obj = objectsById[id] ?: return
        current.delete(listOf(obj))
        if (id in _uiState.value.selection) clearSelection()
    }

    fun textOf(id: String): String? {
        syncCaches()
        return (objectsById[id]?.payload as? ObjectPayload.TextPayload)?.text
    }

    fun assetFile(assetId: String): java.io.File? =
        runCatching { store.assets.file(documentId, assetId) }.getOrNull()

    // Pannello livelli: tutti gli oggetti in ordine z discendente.
    fun allObjects(): List<SceneObject> =
        session?.scene?.value?.objects?.sortedByDescending { it.z } ?: emptyList()

    fun setObjectLocked(id: String, locked: Boolean) {
        val current = session ?: return
        syncCaches()
        val obj = objectsById[id] ?: return
        current.modify(listOf(obj), listOf(obj.copy(locked = locked)))
        if (locked && id in _uiState.value.selection) {
            val nextSel = _uiState.value.selection - id
            _uiState.update {
                it.copy(
                    selection = nextSel,
                    selectionBounds = computeSelectionBounds(nextSel, it.transformPreview, it.objectPreview),
                )
            }
        }
    }

    fun setObjectHidden(id: String, hidden: Boolean) {
        val current = session ?: return
        syncCaches()
        val obj = objectsById[id] ?: return
        current.modify(listOf(obj), listOf(obj.copy(hidden = hidden)))
        if (hidden && id in _uiState.value.selection) {
            val nextSel = _uiState.value.selection - id
            _uiState.update {
                it.copy(
                    selection = nextSel,
                    selectionBounds = computeSelectionBounds(nextSel, it.transformPreview, it.objectPreview),
                )
            }
        }
    }

    fun addImage(uri: Uri, worldX: Float, worldY: Float) {
        val current = session ?: return
        if (!isActiveLayerWritable()) return
        val activeLayer = _uiState.value.activeLayerId
        val resolver = context.contentResolver
        viewModelScope.launch {
            val inserted = withContext(Dispatchers.IO) {
                val bytes = runCatching { resolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
                    ?: return@withContext null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
                val exifOrientation = runCatching {
                    android.media.ExifInterface(java.io.ByteArrayInputStream(bytes))
                        .getAttributeInt(
                            android.media.ExifInterface.TAG_ORIENTATION,
                            android.media.ExifInterface.ORIENTATION_NORMAL,
                        )
                }.getOrDefault(android.media.ExifInterface.ORIENTATION_NORMAL)
                val swapped = exifOrientation == android.media.ExifInterface.ORIENTATION_ROTATE_90 ||
                    exifOrientation == android.media.ExifInterface.ORIENTATION_ROTATE_270 ||
                    exifOrientation == android.media.ExifInterface.ORIENTATION_TRANSPOSE ||
                    exifOrientation == android.media.ExifInterface.ORIENTATION_TRANSVERSE
                val rawW = if (swapped) bounds.outHeight else bounds.outWidth
                val rawH = if (swapped) bounds.outWidth else bounds.outHeight
                val extension = resolver.getType(uri)?.substringAfterLast('/') ?: "jpg"
                val assetId = store.assets.save(documentId, bytes, extension)
                val scale = minOf(
                    IMAGE_MAX_DISPLAY / rawW,
                    IMAGE_MAX_DISPLAY / rawH,
                    1f,
                )
                val width = rawW * scale
                val height = rawH * scale
                val baseZ = current.scene.value.objects.maxOfOrNull { it.z } ?: 0
                SceneObject(
                    id = UUID.randomUUID().toString(),
                    payload = ObjectPayload.ImagePayload(assetId, width, height),
                    transform = AffineTransform.translation(worldX - width / 2f, worldY - height / 2f),
                    z = baseZ + 1,
                    layerId = activeLayer,
                )
            } ?: return@launch
            current.add(listOf(inserted))
            select(inserted.id)
        }
    }

    fun addImageAtCenter(uri: Uri) {
        val state = _uiState.value
        val k = state.zoom * screenDensity
        if (k <= 0f) return
        addImage(
            uri,
            (viewportWidthPx / 2f - state.panX) / k,
            (viewportHeightPx / 2f - state.panY) / k,
        )
    }

    // ---- PDF (M4a) ---------------------------------------------------------
    private val pdfManager = com.notebelle.engine.pdf.PdfManager(context)
    private val pdfCache = com.notebelle.engine.pdf.PdfPageCache(pdfManager)

    // Accesso pubblico alla cache adattiva (test/strumentazione e anteprime).
    fun pdfPageBitmap(assetId: String, pageIndex: Int, worldWidth: Float, scalePxPerWorld: Float): android.graphics.Bitmap? =
        pdfSource.load(assetId, pageIndex, worldWidth, scalePxPerWorld)

    fun pdfPagePeek(assetId: String, pageIndex: Int, scalePxPerWorld: Float): android.graphics.Bitmap? =
        pdfSource.peek(assetId, pageIndex, scalePxPerWorld)

    fun pdfPagePeekAny(assetId: String, pageIndex: Int): android.graphics.Bitmap? =
        pdfSource.peekAny(assetId, pageIndex)

    internal val pdfSource = object : PdfPageSource {
        override fun peek(assetId: String, pageIndex: Int, scalePxPerWorld: Float): android.graphics.Bitmap? =
            pdfCache.peek(assetId, pageIndex, scalePxPerWorld)

        override fun load(assetId: String, pageIndex: Int, worldWidth: Float, scalePxPerWorld: Float): android.graphics.Bitmap? {
            val file = store.assets.file(documentId, assetId)
            if (!file.exists()) return null
            return pdfCache.load(assetId, file, pageIndex, worldWidth, scalePxPerWorld)
        }

        override fun peekAny(assetId: String, pageIndex: Int): android.graphics.Bitmap? =
            pdfCache.peekAny(assetId, pageIndex)

        override fun prefetchAround(assetId: String, pageIndex: Int, worldWidth: Float, scalePxPerWorld: Float) {
            val file = store.assets.file(documentId, assetId)
            if (!file.exists()) return
            val count = pdfManager.handle(assetId, file)?.pageCount ?: return
            pdfCache.prefetch(assetId, file, pageIndex, count, worldWidth, scalePxPerWorld)
        }
    }

    // ---- M4b: testo in ricerca, link, import annotazioni ---------------------
    private val pdfTextCache = android.util.LruCache<String, String>(256)
    private val pdfWordCache = android.util.LruCache<String, List<com.notebelle.engine.pdf.PdfDocumentHandle.PdfWord>>(64)
    private val ocrWordCache = java.util.concurrent.ConcurrentHashMap<String, List<com.notebelle.engine.pdf.PdfDocumentHandle.PdfWord>>()
    private var pdfSelectJob: Job? = null

    fun pdfPageText(assetId: String, pageIndex: Int): String {
        val k = "$assetId:$pageIndex"
        pdfTextCache.get(k)?.let { return it }
        val file = store.assets.file(documentId, assetId)
        if (!file.exists()) return ""
        val text = pdfManager.handle(assetId, file)?.text(pageIndex) ?: ""
        pdfTextCache.put(k, text)
        return text
    }

    fun pdfPageAt(worldX: Float, worldY: Float): SceneObject? {
        syncCaches()
        val window = Bounds(worldX - 4f, worldY - 4f, worldX + 4f, worldY + 4f)
        return spatialIndex.query(window)
            .filter { it.payload is ObjectPayload.PdfPagePayload && !it.hidden && isLayerVisible(it) }
            .sortedByDescending { it.z }
            .firstOrNull { obj ->
                val b = ObjectGeometry.boundsOf(obj, objectsById)
                worldX >= b.minX && worldX <= b.maxX && worldY >= b.minY && worldY <= b.maxY
            }
    }

    /** Trova una pagina PDF o un'immagine sotto (worldX, worldY) su cui si può selezionare testo (nativo o OCR). */
    fun selectableTextTargetAt(worldX: Float, worldY: Float): SceneObject? {
        syncCaches()
        val window = Bounds(worldX - 4f, worldY - 4f, worldX + 4f, worldY + 4f)
        return spatialIndex.query(window)
            .filter {
                (it.payload is ObjectPayload.PdfPagePayload || it.payload is ObjectPayload.ImagePayload) &&
                    !it.hidden && isLayerVisible(it)
            }
            .sortedByDescending { it.z }
            .firstOrNull { obj ->
                val b = ObjectGeometry.boundsOf(obj, objectsById)
                worldX >= b.minX && worldX <= b.maxX && worldY >= b.minY && worldY <= b.maxY
            }
    }

    // Long-press col dito su una pagina PDF (nativa o OCR) o su un'immagine con OCR:
    // estrae le parole (off-main se non in cache) e seleziona la parola sotto il dito per Copia / Evidenzia / Traduci.
    fun startPdfTextSelectionAt(worldX: Float, worldY: Float) {
        val targetObj = selectableTextTargetAt(worldX, worldY) ?: return
        when (val payload = targetObj.payload) {
            is ObjectPayload.PdfPagePayload -> {
                val nativeKey = "${payload.assetId}:${payload.pageIndex}"
                val ocrKey = "pdf:${payload.assetId}:${payload.pageIndex}"
                val cachedNative = pdfWordCache.get(nativeKey)
                if (cachedNative != null && cachedNative.isNotEmpty()) {
                    applySelectableWordSelection(targetObj, payload.assetId, payload.pageIndex, payload.width, payload.height, cachedNative, worldX, worldY)
                    return
                }
                val cachedOcr = ocrWordCache[ocrKey]
                if (cachedOcr != null && cachedOcr.isNotEmpty()) {
                    applySelectableWordSelection(targetObj, payload.assetId, payload.pageIndex, payload.width, payload.height, cachedOcr, worldX, worldY)
                    return
                }
                pdfSelectJob?.cancel()
                pdfSelectJob = viewModelScope.launch {
                    val extracted = withContext(Dispatchers.IO) {
                        val nativeWords = if (cachedNative != null) {
                            cachedNative
                        } else {
                            val file = store.assets.file(documentId, payload.assetId)
                            val w = if (!file.exists()) emptyList()
                            else pdfManager.handle(payload.assetId, file)?.words(payload.pageIndex) ?: emptyList()
                            pdfWordCache.put(nativeKey, w)
                            w
                        }
                        if (nativeWords.isNotEmpty()) nativeWords else loadPersistedOcrWords(ocrKey)
                    }
                    applySelectableWordSelection(targetObj, payload.assetId, payload.pageIndex, payload.width, payload.height, extracted, worldX, worldY)
                }
            }
            is ObjectPayload.ImagePayload -> {
                val ocrKey = "img:${payload.assetId}"
                val cachedOcr = ocrWordCache[ocrKey]
                if (cachedOcr != null && cachedOcr.isNotEmpty()) {
                    applySelectableWordSelection(targetObj, payload.assetId, 0, payload.width, payload.height, cachedOcr, worldX, worldY)
                    return
                }
                pdfSelectJob?.cancel()
                pdfSelectJob = viewModelScope.launch {
                    val words = withContext(Dispatchers.IO) { loadPersistedOcrWords(ocrKey) }
                    applySelectableWordSelection(targetObj, payload.assetId, 0, payload.width, payload.height, words, worldX, worldY)
                }
            }
            else -> Unit
        }
    }

    private fun applySelectableWordSelection(
        targetObj: SceneObject,
        assetId: String,
        pageIndex: Int,
        localWidth: Float,
        localHeight: Float,
        rawWords: List<com.notebelle.engine.pdf.PdfDocumentHandle.PdfWord>,
        worldX: Float,
        worldY: Float,
    ) {
        if (rawWords.isEmpty()) return
        val t = targetObj.transform
        val worldWords = rawWords.map { w ->
            val lx0 = w.x * localWidth
            val ly0 = w.y * localHeight
            val lx1 = (w.x + w.w) * localWidth
            val ly1 = (w.y + w.h) * localHeight
            val wx0 = t.a * lx0 + t.c * ly0 + t.tx
            val wy0 = t.b * lx0 + t.d * ly0 + t.ty
            val wx1 = t.a * lx1 + t.c * ly1 + t.tx
            val wy1 = t.b * lx1 + t.d * ly1 + t.ty
            PdfWordWorld(
                text = w.text,
                minX = minOf(wx0, wx1),
                minY = minOf(wy0, wy1),
                maxX = maxOf(wx0, wx1),
                maxY = maxOf(wy0, wy1),
            )
        }
        val tol = maxOf(28f, 24f / _uiState.value.zoom)
        val idx = findNearestPdfWordIndex(worldWords, worldX, worldY, maxDistance = tol) ?: return
        clearSelection()
        _uiState.update {
            it.copy(
                pdfTextSelection = PdfTextSelection(
                    objectId = targetObj.id,
                    assetId = assetId,
                    pageIndex = pageIndex,
                    words = worldWords,
                    startIndex = idx,
                    endIndex = idx,
                ),
            )
        }
    }

    fun updatePdfTextSelectionHandle(isStartHandle: Boolean, worldX: Float, worldY: Float) {
        val sel = _uiState.value.pdfTextSelection ?: return
        if (sel.words.isEmpty()) return
        val idx = findNearestPdfWordIndex(sel.words, worldX, worldY, maxDistance = Float.POSITIVE_INFINITY) ?: return
        _uiState.update { state ->
            val cur = state.pdfTextSelection ?: return@update state
            val updated = if (isStartHandle) {
                cur.copy(startIndex = idx)
            } else {
                cur.copy(endIndex = idx)
            }
            state.copy(pdfTextSelection = updated)
        }
    }

    fun clearPdfTextSelection() {
        pdfSelectJob?.cancel()
        if (_uiState.value.pdfTextSelection != null) {
            _uiState.update { it.copy(pdfTextSelection = null) }
        }
    }

    // Evidenzia il testo PDF selezionato creando tratti evidenziatore editabili
    // raggruppati per riga visiva (singola operazione annullabile).
    fun highlightPdfTextSelection(colorArgb: Int = 0xFFE8A33D.toInt()) {
        val current = session ?: return
        if (!isActiveLayerWritable()) return
        val sel = _uiState.value.pdfTextSelection ?: return
        val words = sel.selectedWords
        if (words.isEmpty()) return

        data class LineSpan(var minX: Float, var maxX: Float, var minY: Float, var maxY: Float)
        val lines = mutableListOf<LineSpan>()
        for (w in words) {
            val existing = lines.lastOrNull { line ->
                val lineMidY = (line.minY + line.maxY) / 2f
                val lineH = (line.maxY - line.minY).coerceAtLeast(w.height)
                kotlin.math.abs(w.centerY - lineMidY) <= lineH * 0.65f
            }
            if (existing != null) {
                existing.minX = minOf(existing.minX, w.minX)
                existing.maxX = maxOf(existing.maxX, w.maxX)
                existing.minY = minOf(existing.minY, w.minY)
                existing.maxY = maxOf(existing.maxY, w.maxY)
            } else {
                lines.add(LineSpan(w.minX, w.maxX, w.minY, w.maxY))
            }
        }
        val baseZ = current.scene.value.objects.maxOfOrNull { it.z } ?: 0
        val layerId = _uiState.value.activeLayerId
        val strokes = lines.mapIndexed { idx, line ->
            val midY = (line.minY + line.maxY) / 2f
            val h = (line.maxY - line.minY).coerceIn(8f, 48f)
            val brush = BrushSpec(BrushType.HIGHLIGHTER, colorArgb, h, 0.4f)
            val strokeData = StrokeGeometry.straightStroke(
                id = UUID.randomUUID().toString(),
                brush = brush,
                startX = line.minX,
                startY = midY,
                endX = maxOf(line.maxX, line.minX + 2f),
                endY = midY,
            )
            SceneObject(
                id = UUID.randomUUID().toString(),
                payload = ObjectPayload.StrokePayload(strokeData),
                transform = AffineTransform.IDENTITY,
                z = baseZ + 1 + idx,
                layerId = layerId,
            )
        }
        if (strokes.isNotEmpty()) {
            current.add(strokes)
            syncCaches()
        }
        clearPdfTextSelection()
    }

    private fun findNearestPdfWordIndex(
        words: List<PdfWordWorld>,
        worldX: Float,
        worldY: Float,
        maxDistance: Float,
    ): Int? {
        var bestIdx = -1
        var bestDist = Float.POSITIVE_INFINITY
        words.forEachIndexed { idx, w ->
            val dx = when {
                worldX < w.minX -> w.minX - worldX
                worldX > w.maxX -> worldX - w.maxX
                else -> 0f
            }
            val dy = when {
                worldY < w.minY -> w.minY - worldY
                worldY > w.maxY -> worldY - w.maxY
                else -> 0f
            }
            // Peso verticale leggermente maggiore così il drag orizzontale resta sulla riga.
            val dist = kotlin.math.hypot(dx, dy * 1.4f)
            if (dist < bestDist) {
                bestDist = dist
                bestIdx = idx
            }
        }
        return if (bestIdx >= 0 && bestDist <= maxDistance) bestIdx else null
    }

    // Link di tutto il documento raggruppati per pagina (pannello "Link PDF").
    fun pdfLinks(): List<Pair<Int, com.notebelle.engine.pdf.PdfDocumentHandle.PdfLink>> {
        val out = mutableListOf<Pair<Int, com.notebelle.engine.pdf.PdfDocumentHandle.PdfLink>>()
        val pages = allObjects().filter { it.payload is ObjectPayload.PdfPagePayload }
        pages.forEach { obj ->
            val p = obj.payload as ObjectPayload.PdfPagePayload
            val file = store.assets.file(documentId, p.assetId)
            if (!file.exists()) return@forEach
            pdfManager.handle(p.assetId, file)?.links(p.pageIndex)?.forEach { out.add(p.pageIndex to it) }
        }
        return out.sortedBy { it.first }
    }

    // Importa le annotazioni PDF esistenti come oggetti editabili sopra la pagina.
    fun importPdfAnnotations() {
        val current = session ?: return
        val pages = current.scene.value.objects.filter { it.payload is ObjectPayload.PdfPagePayload }
        if (pages.isEmpty()) return
        val baseZ = current.scene.value.objects.maxOfOrNull { it.z } ?: 0
        val added = mutableListOf<SceneObject>()
        var z = baseZ + 1
        pages.forEach { pageObj ->
            val p = pageObj.payload as ObjectPayload.PdfPagePayload
            val file = store.assets.file(documentId, p.assetId)
            if (!file.exists()) return@forEach
            val handle = pdfManager.handle(p.assetId, file) ?: return@forEach
            handle.annotations(p.pageIndex).forEach { ann ->
                val lx = ann.x * p.width; val ly = ann.y * p.height
                val lw = ann.w * p.width; val lh = ann.h * p.height
                val payload: ObjectPayload? = when (ann.kind) {
                    "highlight" -> {
                        // Un tratto evidenziatore per quad (linea mediana orizzontale).
                        ann.quads.forEach { q ->
                            val ml = Pair((q[0] + q[6]) / 2f * p.width, (q[1] + q[7]) / 2f * p.height)
                            val mr = Pair((q[2] + q[4]) / 2f * p.width, (q[3] + q[5]) / 2f * p.height)
                            val size = kotlin.math.max(2f, kotlin.math.hypot((q[0] - q[6]) * p.width, (q[1] - q[7]) * p.height))
                            added.add(
                                SceneObject(
                                    id = UUID.randomUUID().toString(),
                                    payload = ObjectPayload.StrokePayload(
                                        StrokeData(
                                            id = UUID.randomUUID().toString(),
                                            brush = BrushSpec(BrushType.HIGHLIGHTER, ann.colorArgb, size, 0.4f),
                                            points = listOf(StrokePoint(ml.first, ml.second, 0L), StrokePoint(mr.first, mr.second, 1L)),
                                        ),
                                    ),
                                    transform = pageObj.transform, z = z++, layerId = _uiState.value.activeLayerId,
                                ),
                            )
                        }
                        null
                    }
                    "ink" -> {
                        ann.inkPaths.forEach { path ->
                            if (path.size >= 2) {
                                added.add(
                                    SceneObject(
                                        id = UUID.randomUUID().toString(),
                                        payload = ObjectPayload.StrokePayload(
                                            StrokeData(
                                                id = UUID.randomUUID().toString(),
                                                brush = BrushSpec(BrushType.PEN, ann.colorArgb, 3f),
                                                points = path.mapIndexed { i, pt -> StrokePoint(pt.first * p.width, pt.second * p.height, i.toLong()) },
                                            ),
                                        ),
                                        transform = pageObj.transform, z = z++, layerId = _uiState.value.activeLayerId,
                                    ),
                                )
                            }
                        }
                        null
                    }
                    "square" -> ObjectPayload.ShapePayload(ShapeKind.RECT, lw, lh, ann.colorArgb, 3f)
                    "circle" -> ObjectPayload.ShapePayload(ShapeKind.ELLIPSE, lw, lh, ann.colorArgb, 3f)
                    "text" -> if (ann.contents.isBlank()) null else ObjectPayload.TextPayload(ann.contents, 16f, ann.colorArgb, kotlin.math.max(lw, 40f), kotlin.math.max(lh, 20f))
                    else -> null
                }
                if (payload != null) {
                    added.add(
                        SceneObject(
                            id = UUID.randomUUID().toString(), payload = payload,
                            transform = pageObj.transform.let { t -> com.notebelle.core.model.AffineTransform(t.a, t.b, t.c, t.d, t.tx + lx, t.ty + ly) },
                            z = z++, layerId = _uiState.value.activeLayerId,
                        ),
                    )
                }
            }
        }
        if (added.isNotEmpty()) {
            current.add(added)
            syncCaches()
        }
    }

    fun hasPdfPages(): Boolean = allObjects().any { it.payload is ObjectPayload.PdfPagePayload }

    fun hasLockedPdfPages(): Boolean =
        allObjects().any { it.payload is ObjectPayload.PdfPagePayload && it.locked }

    // Import: PDF originale salvato come asset (checksum invariato).
    // - Su tele PAGED: ogni pagina del PDF si adatta ESATTAMENTE alle dimensioni di una pagina
    //   della nota (espandendo pageCount), così dopo l'ultima pagina del PDF l'utente può
    //   continuare a scorrere o premere '+' per aggiungere normali pagine classiche!
    // - Su tele INFINITE: pagine impilate verticali a dimensione reale.
    // Sequenza BLOCCATA di default (locked+groupId): annotazioni sempre possibili.
    fun importPdf(uri: Uri) {
        val current = session ?: return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                val bytes = runCatching {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                }.getOrNull() ?: return@withContext null
                if (bytes.size < 4 || bytes[0] != 0x25.toByte() || bytes[1] != 0x50.toByte() ||
                    bytes[2] != 0x44.toByte() || bytes[3] != 0x46.toByte()
                ) return@withContext null
                val assetId = store.assets.save(documentId, bytes, "pdf")
                val file = store.assets.file(documentId, assetId)
                val handle = pdfManager.handle(assetId, file) ?: return@withContext null
                val count = handle.pageCount
                val group = UUID.randomUUID().toString()
                val scene = current.scene.value
                val baseZ = scene.objects.maxOfOrNull { it.z } ?: 0

                if (scene.canvasType == CanvasType.PAGED) {
                    val baseSetup = scene.pageSetup ?: com.notebelle.core.model.PageSetup()
                    val (pw0, ph0) = if (count > 0) handle.pageSizePoints(0) else (baseSetup.width to baseSetup.height)
                    val isLandscapePdf = pw0 > ph0 * 1.05f
                    val adaptSetupToLandscape = scene.objects.isEmpty() && isLandscapePdf
                    val setup = if (adaptSetupToLandscape) {
                        val lw = 842f
                        val lh = (lw * ph0 / pw0.coerceAtLeast(1f)).coerceIn(360f, 842f)
                        com.notebelle.core.model.PageSetup(width = lw, height = lh, gap = baseSetup.gap)
                    } else {
                        baseSetup
                    }
                    val mode = scene.pageLayoutMode
                    val cols = gridColumns().coerceAtLeast(1)
                    val startPage = if (scene.objects.isEmpty()) {
                        0
                    } else {
                        PageLayout.pageCountForContent(scene.objects, mode, setup, cols)
                    }
                    val objs = (0 until count).map { i ->
                        val (pw, ph) = handle.pageSizePoints(i)
                        val pageRect = PageLayout.pageRect(mode, setup, startPage + i, cols)
                        val targetW = (pageRect.maxX - pageRect.minX).coerceAtLeast(1f)
                        val targetH = (pageRect.maxY - pageRect.minY).coerceAtLeast(1f)
                        val scale = minOf(targetW / pw.coerceAtLeast(1f), targetH / ph.coerceAtLeast(1f))
                        val fitW = pw * scale
                        val fitH = ph * scale
                        val tx = pageRect.minX + (targetW - fitW) / 2f
                        val ty = pageRect.minY + (targetH - fitH) / 2f
                        SceneObject(
                            id = UUID.randomUUID().toString(),
                            payload = ObjectPayload.PdfPagePayload(assetId, i, fitW, fitH),
                            transform = AffineTransform.translation(tx, ty),
                            z = baseZ + 1 + i,
                            locked = true,
                            groupId = group,
                            layerId = _uiState.value.activeLayerId,
                        )
                    }
                    // PDF orizzontale: pagine grandi quanto il PDF e NESSUNA pagina bianca automatica in coda.
                    // PDF verticale: +1 pagina bianca rettangolare standard in coda per continuare a scrivere.
                    val targetPages = if (isLandscapePdf) (startPage + count) else (startPage + count + 1)
                    Triple(objs, targetPages, if (adaptSetupToLandscape) setup else null)
                } else {
                    var y = 0f
                    val objs = (0 until count).map { i ->
                        val (pw, ph) = handle.pageSizePoints(i)
                        val obj = SceneObject(
                            id = UUID.randomUUID().toString(),
                            payload = ObjectPayload.PdfPagePayload(assetId, i, pw, ph),
                            transform = AffineTransform.translation(0f, y),
                            z = baseZ + 1 + i,
                            locked = true,
                            groupId = group,
                            layerId = _uiState.value.activeLayerId,
                        )
                        y += ph + PDF_PAGE_GAP
                        obj
                    }
                    Triple(objs, null, null)
                }
            } ?: return@launch
            val (inserted, minPages, newLandscapeSetup) = result
            if (newLandscapeSetup != null) {
                baseContentPages = minPages
                current.replaceScene(
                    newType = CanvasType.PAGED,
                    newSetup = newLandscapeSetup,
                    newObjects = inserted,
                    newPageCount = (minPages ?: inserted.size).coerceAtLeast(1),
                )
                withContext(Dispatchers.IO) {
                    orgRepo.updateDocumentCanvas(documentId, CanvasType.PAGED, newLandscapeSetup)
                }
            } else {
                if (minPages != null) {
                    current.ensurePageCount(minPages)
                }
                current.add(inserted)
            }
            syncCaches()
            // Annotazioni esistenti → oggetti editabili (PdfBox off-main).
            withContext(Dispatchers.IO) { importPdfAnnotations() }
        }
    }

    fun unlockPdfSequence() {
        val current = session ?: return
        val before = current.scene.value.objects.filter {
            it.payload is ObjectPayload.PdfPagePayload && it.locked
        }
        if (before.isEmpty()) return
        current.modify(before, before.map { it.copy(locked = false, groupId = null) })
        syncCaches()
    }

    fun pdfToc(): List<com.notebelle.engine.pdf.PdfDocumentHandle.TocEntry> {
        val assetId = allObjects().firstNotNullOfOrNull {
            (it.payload as? ObjectPayload.PdfPagePayload)?.assetId
        } ?: return emptyList()
        val file = store.assets.file(documentId, assetId)
        return pdfManager.handle(assetId, file)?.toc() ?: emptyList()
    }

    fun jumpToPdfPage(pageIndex: Int) {
        val obj = allObjects().firstOrNull {
            (it.payload as? ObjectPayload.PdfPagePayload)?.pageIndex == pageIndex
        } ?: return
        val p = obj.payload as ObjectPayload.PdfPagePayload
        jumpToWorld(obj.transform.tx + p.width / 2f, obj.transform.ty + p.height / 2f)
    }

    fun addShape(kind: ShapeKind, startX: Float, startY: Float, endX: Float, endY: Float) {
        val current = session ?: return
        if (!isActiveLayerWritable()) return
        val dx = endX - startX
        val dy = endY - startY
        if (dx * dx + dy * dy < MIN_SHAPE_DRAG * MIN_SHAPE_DRAG) return
        val payload: ObjectPayload.ShapePayload
        val originX: Float
        val originY: Float
        val brushType = when (val t = _uiState.value.tool) {
            is EditorTool.Ink -> t.brush
            is EditorTool.Shape -> _uiState.value.shapeBrushType
            else -> BrushType.PEN
        }
        val opacity = when (brushType) {
            BrushType.HIGHLIGHTER -> _uiState.value.brushOpacity.coerceIn(0.15f, 0.55f)
            BrushType.PENCIL -> _uiState.value.brushOpacity.coerceIn(0.35f, 0.90f)
            else -> _uiState.value.brushOpacity
        }
        val dashed = _uiState.value.shapeDashed
        val fillColor: Int? = if (_uiState.value.shapeFillEnabled) {
            (_uiState.value.colorArgb and 0x00FFFFFF) or (0x48 shl 24)
        } else {
            null
        }
        when (kind) {
            ShapeKind.RECT, ShapeKind.ELLIPSE, ShapeKind.TRIANGLE, ShapeKind.DIAMOND, ShapeKind.POLYLINE -> {
                originX = minOf(startX, endX)
                originY = minOf(startY, endY)
                payload = ObjectPayload.ShapePayload(
                    kind, kotlin.math.abs(dx), kotlin.math.abs(dy),
                    _uiState.value.colorArgb, _uiState.value.brushSize,
                    fillColorArgb = fillColor,
                    brushType = brushType, opacity = opacity, dashed = dashed,
                )
            }
            ShapeKind.LINE, ShapeKind.ARROW -> {
                originX = startX
                originY = startY
                payload = ObjectPayload.ShapePayload(
                    kind, dx, dy, _uiState.value.colorArgb, _uiState.value.brushSize,
                    brushType = brushType, opacity = opacity, dashed = dashed,
                )
            }
        }
        val baseZ = current.scene.value.objects.maxOfOrNull { it.z } ?: 0
        val obj = SceneObject(
            id = UUID.randomUUID().toString(),
            payload = payload,
            transform = AffineTransform.translation(originX, originY),
            z = baseZ + 1,
            layerId = _uiState.value.activeLayerId,
        )
        current.add(listOf(obj))
        _uiState.update { it.copy(renderObjects = it.renderObjects + obj) }
    }

    fun addConnector(fromId: String, toId: String) {
        val current = session ?: return
        if (!isActiveLayerWritable()) return
        if (fromId == toId) return
        syncCaches()
        if (objectsById[fromId] == null || objectsById[toId] == null) return
        val baseZ = current.scene.value.objects.maxOfOrNull { it.z } ?: 0
        current.add(
            listOf(
                SceneObject(
                    id = UUID.randomUUID().toString(),
                    payload = ObjectPayload.ConnectorPayload(fromId, toId, _uiState.value.colorArgb, 2.5f),
                    z = baseZ + 1,
                    layerId = _uiState.value.activeLayerId,
                ),
            ),
        )
        syncCaches()
    }

    // ---- Fase 7B: Connettori smart (4 pallini), Cornici & Tabelle interattive ----

    fun isSingleConnectableSelection(): Boolean {
        val sel = _uiState.value.selection
        if (sel.size != 1 || selectionHasLocked()) return false
        syncCaches()
        val obj = objectsById[sel.first()] ?: return false
        return when (obj.payload) {
            is ObjectPayload.ShapePayload,
            is ObjectPayload.TextPayload,
            is ObjectPayload.ImagePayload,
            is ObjectPayload.FramePayload,
            is ObjectPayload.TablePayload,
            is ObjectPayload.FormulaPayload,
            -> true
            else -> false
        }
    }

    fun connectableTargetAt(worldX: Float, worldY: Float, excludeId: String): Pair<String, Bounds>? {
        syncCaches()
        val hit = allObjects()
            .asReversed()
            .firstOrNull { obj ->
                if (obj.id == excludeId || obj.hidden || !isLayerVisible(obj)) return@firstOrNull false
                val connectable = when (obj.payload) {
                    is ObjectPayload.ShapePayload,
                    is ObjectPayload.TextPayload,
                    is ObjectPayload.ImagePayload,
                    is ObjectPayload.FramePayload,
                    is ObjectPayload.TablePayload,
                    is ObjectPayload.FormulaPayload,
                    -> true
                    else -> false
                }
                if (!connectable) return@firstOrNull false
                val b = ObjectGeometry.boundsOf(obj, objectsById)
                worldX in (b.minX - 10f)..(b.maxX + 10f) && worldY in (b.minY - 10f)..(b.maxY + 10f)
            } ?: return null
        return hit.id to ObjectGeometry.boundsOf(hit, objectsById)
    }

    fun frameObjectOf(id: String): SceneObject? {
        syncCaches()
        return objectsById[id]?.takeIf { it.payload is ObjectPayload.FramePayload }
    }

    fun tableObjectOf(id: String): SceneObject? {
        syncCaches()
        return objectsById[id]?.takeIf { it.payload is ObjectPayload.TablePayload }
    }

    fun listFrames(): List<SceneObject> =
        allObjects().filter { !it.hidden && it.payload is ObjectPayload.FramePayload }

    fun addFrameAtCenter(
        title: String,
        colorArgb: Int,
        width: Float = 420f,
        height: Float = 300f,
    ) {
        val current = session ?: return
        if (!isActiveLayerWritable()) return
        val (cx, cy) = currentViewportWorldCenter()
        val minZ = (current.scene.value.objects.minOfOrNull { it.z } ?: 0) - 1
        val obj = SceneObject(
            id = UUID.randomUUID().toString(),
            payload = ObjectPayload.FramePayload(
                title = title.trim().ifBlank { "Sezione" },
                width = width,
                height = height,
                colorArgb = colorArgb,
            ),
            transform = AffineTransform.translation(cx - width / 2f, cy - height / 2f),
            z = minZ,
            layerId = _uiState.value.activeLayerId,
        )
        current.add(listOf(obj))
        syncCaches()
        select(obj.id)
    }

    fun renameFrame(id: String, newTitle: String) {
        val current = session ?: return
        syncCaches()
        val obj = objectsById[id] ?: return
        val p = obj.payload as? ObjectPayload.FramePayload ?: return
        val clean = newTitle.trim().ifBlank { p.title }
        current.modify(listOf(obj), listOf(obj.copy(payload = p.copy(title = clean))))
        syncCaches()
    }

    fun jumpToFrame(frameId: String) {
        syncCaches()
        val obj = objectsById[frameId] ?: return
        val b = ObjectGeometry.boundsOf(obj, objectsById)
        val cx = (b.minX + b.maxX) / 2f
        val cy = (b.minY + b.maxY) / 2f
        val w = (b.maxX - b.minX).coerceAtLeast(100f)
        val h = (b.maxY - b.minY).coerceAtLeast(100f)
        val fitZoom = if (viewportWidthPx > 0 && viewportHeightPx > 0 && screenDensity > 0f) {
            minOf(
                (viewportWidthPx * 0.82f) / (w * screenDensity),
                (viewportHeightPx * 0.78f) / (h * screenDensity),
            ).coerceIn(EditorUiState.MIN_ZOOM, 2.0f)
        } else {
            _uiState.value.zoom
        }
        jumpToWorld(cx, cy, fitZoom)
    }

    fun addTableAtCenter(rows: Int, cols: Int, cellWidth: Float = 132f, cellHeight: Float = 44f) {
        val current = session ?: return
        if (!isActiveLayerWritable()) return
        val r = rows.coerceIn(1, 12)
        val c = cols.coerceIn(1, 8)
        val (cx, cy) = currentViewportWorldCenter()
        val totalW = c * cellWidth
        val totalH = r * cellHeight
        val baseZ = current.scene.value.objects.maxOfOrNull { it.z } ?: 0
        val obj = SceneObject(
            id = UUID.randomUUID().toString(),
            payload = ObjectPayload.TablePayload(
                rows = r,
                cols = c,
                cellWidth = cellWidth,
                cellHeight = cellHeight,
                cells = List(r * c) { "" },
            ),
            transform = AffineTransform.translation(cx - totalW / 2f, cy - totalH / 2f),
            z = baseZ + 1,
            layerId = _uiState.value.activeLayerId,
        )
        current.add(listOf(obj))
        syncCaches()
        select(obj.id)
    }

    // ---- Fase 8A: Formule LaTeX ----------------------------------------------

    fun formulaObjectOf(id: String): SceneObject? {
        syncCaches()
        return objectsById[id]?.takeIf { it.payload is ObjectPayload.FormulaPayload }
    }

    fun addFormulaAtCenter(latex: String, fontSize: Float, colorArgb: Int) {
        val current = session ?: return
        if (!isActiveLayerWritable()) return
        val clean = latex.trim()
        if (clean.isEmpty()) return
        val (w, h) = com.notebelle.export.LatexFormulaRenderer.measureWorldSize(context, clean, fontSize, colorArgb)
        val (cx, cy) = currentViewportWorldCenter()
        val baseZ = current.scene.value.objects.maxOfOrNull { it.z } ?: 0
        val obj = SceneObject(
            id = UUID.randomUUID().toString(),
            payload = ObjectPayload.FormulaPayload(
                latex = clean,
                fontSize = fontSize.coerceIn(16f, 64f),
                colorArgb = colorArgb,
                width = w,
                height = h,
            ),
            transform = AffineTransform.translation(cx - w / 2f, cy - h / 2f),
            z = baseZ + 1,
            layerId = _uiState.value.activeLayerId,
        )
        current.add(listOf(obj))
        syncCaches()
        select(obj.id)
    }

    fun updateFormula(id: String, latex: String, fontSize: Float, colorArgb: Int) {
        val current = session ?: return
        if (!isActiveLayerWritable()) return
        syncCaches()
        val obj = objectsById[id] ?: return
        val old = obj.payload as? ObjectPayload.FormulaPayload ?: return
        val clean = latex.trim()
        if (clean.isEmpty()) return
        val (w, h) = com.notebelle.export.LatexFormulaRenderer.measureWorldSize(context, clean, fontSize, colorArgb)
        val updated = obj.copy(
            payload = old.copy(
                latex = clean,
                fontSize = fontSize.coerceIn(16f, 64f),
                colorArgb = colorArgb,
                width = w,
                height = h,
            ),
        )
        current.modify(listOf(obj), listOf(updated))
        syncCaches()
    }

    fun updateTableCell(tableId: String, row: Int, col: Int, text: String) {
        val current = session ?: return
        syncCaches()
        val obj = objectsById[tableId] ?: return
        val p = obj.payload as? ObjectPayload.TablePayload ?: return
        if (row !in 0 until p.rows || col !in 0 until p.cols) return
        val nextCells = MutableList(p.rows * p.cols) { idx -> p.cells.getOrElse(idx) { "" } }
        nextCells[row * p.cols + col] = text
        current.modify(listOf(obj), listOf(obj.copy(payload = p.copy(cells = nextCells))))
        syncCaches()
    }

    fun addTableRow(tableId: String) {
        val current = session ?: return
        syncCaches()
        val obj = objectsById[tableId] ?: return
        val p = obj.payload as? ObjectPayload.TablePayload ?: return
        if (p.rows >= 16) return
        val nextCells = List(p.rows * p.cols) { idx -> p.cells.getOrElse(idx) { "" } } + List(p.cols) { "" }
        current.modify(listOf(obj), listOf(obj.copy(payload = p.copy(rows = p.rows + 1, cells = nextCells))))
        syncCaches()
    }

    fun removeTableRow(tableId: String) {
        val current = session ?: return
        syncCaches()
        val obj = objectsById[tableId] ?: return
        val p = obj.payload as? ObjectPayload.TablePayload ?: return
        if (p.rows <= 1) return
        val newRows = p.rows - 1
        val nextCells = List(newRows * p.cols) { idx -> p.cells.getOrElse(idx) { "" } }
        current.modify(listOf(obj), listOf(obj.copy(payload = p.copy(rows = newRows, cells = nextCells))))
        syncCaches()
    }

    fun addTableColumn(tableId: String) {
        val current = session ?: return
        syncCaches()
        val obj = objectsById[tableId] ?: return
        val p = obj.payload as? ObjectPayload.TablePayload ?: return
        if (p.cols >= 10) return
        val newCols = p.cols + 1
        val nextCells = ArrayList<String>(p.rows * newCols)
        for (r in 0 until p.rows) {
            for (c in 0 until p.cols) nextCells.add(p.cells.getOrElse(r * p.cols + c) { "" })
            nextCells.add("")
        }
        current.modify(listOf(obj), listOf(obj.copy(payload = p.copy(cols = newCols, cells = nextCells))))
        syncCaches()
    }

    fun removeTableColumn(tableId: String) {
        val current = session ?: return
        syncCaches()
        val obj = objectsById[tableId] ?: return
        val p = obj.payload as? ObjectPayload.TablePayload ?: return
        if (p.cols <= 1) return
        val newCols = p.cols - 1
        val nextCells = ArrayList<String>(p.rows * newCols)
        for (r in 0 until p.rows) {
            for (c in 0 until newCols) nextCells.add(p.cells.getOrElse(r * p.cols + c) { "" })
        }
        current.modify(listOf(obj), listOf(obj.copy(payload = p.copy(cols = newCols, cells = nextCells))))
        syncCaches()
    }

    // ---- Sfondi ed elementi (due concetti separati) -------------------------

    // Sfondo: solo pattern procedurale (righe/griglia/punti/foglio largo),
    // nessun oggetto. Undoabile come singola entry leggera.
    fun applyBackground(template: Template) {
        val current = session ?: return
        if (!template.isBackground) return
        val id = documentId
        current.setTemplate(template)
        viewModelScope.launch(Dispatchers.IO) {
            orgRepo.updateDocumentMetadata(id, template = template)
        }
    }

    // Elementi: contenuto inseribile (Cornell/timeline/mind map/tabella).
    // Aggiunge oggetti reali, spostabili/eliminabili, senza toccare lo sfondo.
    // Se il viewport è attivo, li posiziona nella pagina/area attualmente visibile
    // e adatta i colori alla carta scura.
    fun insertPreset(template: Template) {
        val current = session ?: return
        if (!isActiveLayerWritable()) return
        if (!template.isPreset) return
        val scene = current.scene.value
        val state = _uiState.value
        val darkPaper = scene.paperColor == com.notebelle.core.model.PaperColor.DARK
        val generated = TemplateGenerator.objectsFor(template, darkPaper = darkPaper)
        if (generated.isEmpty()) return
        val (offsetX, offsetY) = if (viewportWidthPx > 0 && viewportHeightPx > 0 && screenDensity > 0f) {
            val k = (state.zoom * screenDensity).coerceAtLeast(0.1f)
            if (scene.canvasType == CanvasType.PAGED) {
                val setup = scene.pageSetup ?: com.notebelle.core.model.PageSetup()
                val cols = if (scene.pageLayoutMode == com.notebelle.core.model.PageLayoutMode.VERTICAL) 1 else gridColumns()
                val vcx = ((viewportWidthPx / 2f - state.panX) / k).coerceAtLeast(0f)
                val vcy = ((viewportHeightPx / 2f - state.panY) / k).coerceAtLeast(0f)
                val pageIdx = PageLayout.pageIndexAt(scene.pageLayoutMode, setup, vcx, vcy, cols)
                    .coerceIn(0, (state.pageCount - 1).coerceAtLeast(0))
                val rect = PageLayout.pageRect(scene.pageLayoutMode, setup, pageIdx, cols)
                rect.minX to rect.minY
            } else if (kotlin.math.abs(state.panX) > 1f || kotlin.math.abs(state.panY) > 1f) {
                (-state.panX / k) to (-state.panY / k)
            } else {
                0f to 0f
            }
        } else {
            0f to 0f
        }
        val shift = if (kotlin.math.abs(offsetX) > 1e-3f || kotlin.math.abs(offsetY) > 1e-3f) {
            AffineTransform.translation(offsetX, offsetY)
        } else {
            null
        }
        val baseZ = scene.objects.maxOfOrNull { it.z } ?: 0
        val layerId = state.activeLayerId
        val added = generated.mapIndexed { index, obj ->
            obj.copy(
                transform = if (shift != null) shift * obj.transform else obj.transform,
                z = baseZ + index + 1,
                layerId = layerId,
            )
        }
        current.add(added)
        _uiState.update { it.copy(renderObjects = it.renderObjects + added) }
    }

    // ---- Livelli utente ------------------------------------------------------

    fun createLayer(name: String) {
        val current = session ?: return
        val before = current.scene.value.layers
        val layer = Layer(
            id = UUID.randomUUID().toString(),
            name = name.ifBlank { "Livello ${before.size + 1}" },
            sortOrder = before.size,
        )
        current.layers(before, before + layer)
        _uiState.update { it.copy(activeLayerId = layer.id) }
    }

    fun renameLayer(id: String, name: String) {
        val current = session ?: return
        val before = current.scene.value.layers
        current.layers(before, before.map { if (it.id == id) it.copy(name = name) else it })
    }

    fun deleteLayer(id: String) {
        val current = session ?: return
        val before = current.scene.value.layers
        if (before.size <= 1) return
        val remaining = before.filter { it.id != id }
        // Gli oggetti del livello eliminato tornano al primo livello rimasto
        // nella STESSA entry JournalOp.Layers, così un singolo Undo ripristina
        // sia il livello sia l'assegnazione originale degli oggetti.
        val fallback = remaining.firstOrNull { it.visible && !it.locked }?.id ?: remaining.first().id
        val orphans = current.scene.value.objects.filter { it.layerId == id }
        val reassigned = orphans.map { it.copy(layerId = fallback) }
        current.layers(before, remaining, orphans, reassigned)
        if (_uiState.value.activeLayerId == id) {
            _uiState.update { it.copy(activeLayerId = fallback) }
        }
    }

    fun setLayerVisible(id: String, visible: Boolean) {
        val current = session ?: return
        val before = current.scene.value.layers
        val after = before.map { if (it.id == id) it.copy(visible = visible) else it }
        current.layers(before, after)
        if (!visible) {
            onLayerRestricted(id, after)
        }
    }

    fun setLayerLocked(id: String, locked: Boolean) {
        val current = session ?: return
        val before = current.scene.value.layers
        val after = before.map { if (it.id == id) it.copy(locked = locked) else it }
        current.layers(before, after)
        if (locked) {
            onLayerRestricted(id, after)
        }
    }

    private fun onLayerRestricted(restrictedLayerId: String, updatedLayers: List<Layer>) {
        syncCaches()
        _uiState.update { state ->
            val keptSelection = state.selection.filter { selId ->
                objectsById[selId]?.layerId != restrictedLayerId
            }.toSet()
            val nextActive = if (state.activeLayerId == restrictedLayerId) {
                updatedLayers.firstOrNull { it.visible && !it.locked }?.id ?: state.activeLayerId
            } else {
                state.activeLayerId
            }
            state.copy(
                layers = updatedLayers,
                activeLayerId = nextActive,
                selection = keptSelection,
                selectionBounds = computeSelectionBounds(keptSelection, state.transformPreview, state.objectPreview),
            )
        }
    }

    fun setActiveLayer(id: String) {
        _uiState.update { it.copy(activeLayerId = id) }
    }

    fun moveSelectionToLayer(id: String) {
        modifySelection { it.copy(layerId = id) }
    }

    // ---- Toggle interfaccia ---------------------------------------------------

    fun setToolbarPlacement(placement: ToolbarPlacement) {
        _uiState.update { it.copy(toolbarPlacement = placement) }
        viewModelScope.launch { prefs.setToolbarPlacement(placement.name) }
    }

    fun setToolbarItems(items: List<com.notebelle.core.model.ToolbarItemConfig>) {
        val normalized = com.notebelle.core.model.ToolbarConfigCodec.normalize(items)
        applyToolbarItems(normalized)
        viewModelScope.launch {
            prefs.setToolbarItemsJson(com.notebelle.core.model.ToolbarConfigCodec.encode(normalized))
        }
    }

    fun moveToolbarItem(action: com.notebelle.core.model.ToolbarAction, delta: Int) {
        setToolbarItems(com.notebelle.core.model.ToolbarConfigCodec.move(_uiState.value.toolbarItems, action, delta))
    }

    fun setToolbarItemVisible(action: com.notebelle.core.model.ToolbarAction, visible: Boolean) {
        setToolbarItems(com.notebelle.core.model.ToolbarConfigCodec.setVisible(_uiState.value.toolbarItems, action, visible))
    }

    fun resetToolbarItems() {
        setToolbarItems(com.notebelle.core.model.ToolbarConfigCodec.defaults())
    }

    private fun applyToolbarItems(rawItems: List<com.notebelle.core.model.ToolbarItemConfig>) {
        val items = com.notebelle.core.model.ToolbarConfigCodec.normalize(rawItems)
        val visibleActions = items.filter { it.visible }.mapTo(HashSet()) { it.action }
        _uiState.update { state ->
            val currentAction = when (val t = state.tool) {
                is EditorTool.Ink -> when (t.brush) {
                    BrushType.PEN -> com.notebelle.core.model.ToolbarAction.PEN
                    BrushType.PENCIL -> com.notebelle.core.model.ToolbarAction.PENCIL
                    BrushType.HIGHLIGHTER -> com.notebelle.core.model.ToolbarAction.HIGHLIGHTER
                    BrushType.ERASER -> com.notebelle.core.model.ToolbarAction.ERASER
                }
                EditorTool.Eraser -> com.notebelle.core.model.ToolbarAction.ERASER
                EditorTool.Select -> com.notebelle.core.model.ToolbarAction.SELECT
                EditorTool.Text -> com.notebelle.core.model.ToolbarAction.TEXT
                EditorTool.Image -> com.notebelle.core.model.ToolbarAction.IMAGE
                is EditorTool.Shape -> com.notebelle.core.model.ToolbarAction.SHAPE
                EditorTool.Laser -> com.notebelle.core.model.ToolbarAction.LASER
                EditorTool.Tape -> com.notebelle.core.model.ToolbarAction.TAPE
            }
            val nextTool = if (currentAction in visibleActions) {
                state.tool
            } else {
                items.firstNotNullOfOrNull { cfg ->
                    if (!cfg.visible) null else when (cfg.action) {
                        com.notebelle.core.model.ToolbarAction.PEN -> EditorTool.Ink(BrushType.PEN)
                        com.notebelle.core.model.ToolbarAction.PENCIL -> EditorTool.Ink(BrushType.PENCIL)
                        com.notebelle.core.model.ToolbarAction.HIGHLIGHTER -> EditorTool.Ink(BrushType.HIGHLIGHTER)
                        com.notebelle.core.model.ToolbarAction.ERASER -> EditorTool.Eraser
                        com.notebelle.core.model.ToolbarAction.SELECT -> EditorTool.Select
                        com.notebelle.core.model.ToolbarAction.TEXT -> EditorTool.Text
                        com.notebelle.core.model.ToolbarAction.SHAPE -> EditorTool.Shape(ShapeKind.RECT)
                        else -> null
                    }
                } ?: state.tool
            }
            val nextRuler = if (com.notebelle.core.model.ToolbarAction.RULER in visibleActions) state.rulerEnabled else false
            val nextPenBoxPanel = if (com.notebelle.core.model.ToolbarAction.PEN_BOX in visibleActions) state.penBoxPanelOpen else false
            state.copy(
                toolbarItems = items,
                tool = nextTool,
                rulerEnabled = nextRuler,
                penBoxPanelOpen = nextPenBoxPanel,
            )
        }
    }

    fun setShapeBrushType(brush: BrushType) {
        val current = _uiState.value
        val nextOpacity = when (brush) {
            BrushType.HIGHLIGHTER -> 0.40f
            BrushType.PENCIL -> 0.85f
            else -> 1f
        }
        val nextSize = when (brush) {
            BrushType.HIGHLIGHTER -> current.brushSize.coerceAtLeast(12f)
            else -> if (current.brushSize > 14f) 4f else current.brushSize
        }
        _uiState.update {
            it.copy(
                shapeBrushType = brush,
                brushOpacity = nextOpacity,
                brushSize = nextSize,
            )
        }
    }

    fun toggleShapeFill() {
        _uiState.update { it.copy(shapeFillEnabled = !it.shapeFillEnabled) }
    }

    fun toggleShapeDashed() {
        _uiState.update { it.copy(shapeDashed = !it.shapeDashed) }
    }

    fun toggleScribbleToErase() {
        _uiState.update { it.copy(scribbleToEraseEnabled = !it.scribbleToEraseEnabled) }
    }

    fun selectionHasFillableShape(): Boolean {
        val sel = _uiState.value.selection
        if (sel.isEmpty()) return false
        syncCaches()
        return sel.any { id ->
            val p = objectsById[id]?.payload as? ObjectPayload.ShapePayload ?: return@any false
            p.kind != ShapeKind.LINE && p.kind != ShapeKind.ARROW
        }
    }

    fun selectionHasAnyShape(): Boolean {
        val sel = _uiState.value.selection
        if (sel.isEmpty()) return false
        syncCaches()
        return sel.any { objectsById[it]?.payload is ObjectPayload.ShapePayload }
    }

    /** Bucket Fill: applica (o rimuove se null) il colore di riempimento alle forme chiuse selezionate. */
    fun fillSelectionShapes(colorArgb: Int?) {
        val current = session ?: return
        val sel = _uiState.value.selection
        if (sel.isEmpty()) return
        syncCaches()
        val before = sel.mapNotNull { objectsById[it] }.filter {
            val p = it.payload as? ObjectPayload.ShapePayload
            p != null && p.kind != ShapeKind.LINE && p.kind != ShapeKind.ARROW && !it.locked
        }
        if (before.isEmpty()) return
        val effectiveFill = colorArgb?.let { (it and 0x00FFFFFF) or (0x55 shl 24) }
        val after = before.map { obj ->
            val p = obj.payload as ObjectPayload.ShapePayload
            obj.copy(payload = p.copy(fillColorArgb = effectiveFill))
        }
        current.modify(before, after)
        syncCaches()
    }

    /** Alterna contorno continuo/tratteggiato sulle forme selezionate. */
    fun toggleSelectionShapesDashed() {
        val current = session ?: return
        val sel = _uiState.value.selection
        if (sel.isEmpty()) return
        syncCaches()
        val before = sel.mapNotNull { objectsById[it] }.filter {
            it.payload is ObjectPayload.ShapePayload && !it.locked
        }
        if (before.isEmpty()) return
        val targetDashed = before.none { (it.payload as ObjectPayload.ShapePayload).dashed }
        val after = before.map { obj ->
            val p = obj.payload as ObjectPayload.ShapePayload
            obj.copy(payload = p.copy(dashed = targetDashed))
        }
        current.modify(before, after)
        syncCaches()
    }

    fun toggleShapeRecognition() {
        _uiState.update { it.copy(shapeRecognitionEnabled = !it.shapeRecognitionEnabled) }
    }

    // Sotto-barra dello strumento Selezione: lazo a mano libera o freccia.
    fun setSelectMode(mode: SelectMode) {
        _uiState.update { it.copy(selectMode = mode) }
    }

    // Durata hold-to-shape persistente (Impostazioni), con clamp 200–1500 ms.
    fun setHoldDelayMs(ms: Int) {
        val clamped = ms.coerceIn(
            com.notebelle.core.data.AppPreferences.MIN_HOLD_DELAY_MS,
            com.notebelle.core.data.AppPreferences.MAX_HOLD_DELAY_MS,
        )
        _uiState.update { it.copy(holdDelayMs = clamped) }
        viewModelScope.launch { prefs.setHoldDelayMs(clamped) }
    }

    // ---- Mini-mappa ---------------------------------------------------------

    fun jumpToWorld(x: Float, y: Float, targetZoom: Float? = null) {
        val state = _uiState.value
        val nextZoom = targetZoom?.coerceIn(EditorUiState.MIN_ZOOM, EditorUiState.MAX_ZOOM) ?: state.zoom
        val k = nextZoom * screenDensity
        _uiState.update {
            it.copy(
                zoom = nextZoom,
                panX = viewportWidthPx / 2f - x * k,
                panY = viewportHeightPx / 2f - y * k,
            )
        }
    }

    // ---- Segnalibri visivi (intra-pagina e cross-nota, Fase 2) ---------------

    fun currentViewportWorldCenter(): Pair<Float, Float> {
        val state = _uiState.value
        val k = (state.zoom * screenDensity).coerceAtLeast(1e-3f)
        val cx = (viewportWidthPx / 2f - state.panX) / k
        val cy = (viewportHeightPx / 2f - state.panY) / k
        return cx to cy
    }

    fun addBookmarkAtCurrentView(title: String, colorArgb: Int = com.notebelle.core.model.Bookmark.DEFAULT_COLOR) {
        if (documentId.isBlank()) return
        val state = _uiState.value
        val (cx, cy) = currentViewportWorldCenter()
        val pageIdx = state.pageSetup?.let { setup ->
            val step = setup.height + setup.gap
            if (step > 0f && cy >= 0f) (cy / step).toInt() else 0
        }
        val resolvedTitle = title.trim().ifBlank {
            if (pageIdx != null) {
                l10nText("Pagina ${pageIdx + 1}", "Page ${pageIdx + 1}")
            } else {
                l10nText("Zona (${cx.toInt()}, ${cy.toInt()})", "Area (${cx.toInt()}, ${cy.toInt()})")
            }
        }
        val repo = bookmarkRepo
        // Fase 7A (4A): di default crea anche una bandierina segnalibro visiva cliccabile
        // direttamente sulla nota (sia su note PAGED sia su note INFINITE).
        val existingPins = _bookmarkPins.value
        val (pinX, pinY) = if (state.canvasType == CanvasType.PAGED && state.pageSetup != null && pageIdx != null) {
            val setup = state.pageSetup
            val step = setup.height + setup.gap
            val baseY = pageIdx * step + 18f
            val samePagePins = existingPins.count {
                it.worldY >= pageIdx * step && it.worldY < (pageIdx + 1) * step
            }
            ((setup.width - 28f).coerceAtLeast(16f)) to (baseY + samePagePins * 34f)
        } else {
            // Nota infinita: posiziona la bandierina nel punto salvato (sfalsata se sovrapposta)
            val nearby = existingPins.count {
                kotlin.math.hypot((it.worldX - cx).toDouble(), (it.worldY - cy).toDouble()) < 80.0
            }
            (cx - 72f) to (cy - 36f + nearby * 34f)
        }
        if (repo != null) {
            viewModelScope.launch {
                val created = repo.create(documentId, resolvedTitle, colorArgb, cx, cy, state.zoom, pageIdx)
                repo.createPin(documentId, created, pinX, pinY)
            }
        } else {
            val local = com.notebelle.core.model.Bookmark(
                id = UUID.randomUUID().toString(),
                documentId = documentId,
                title = resolvedTitle,
                colorArgb = colorArgb,
                worldX = cx,
                worldY = cy,
                zoom = state.zoom,
                pageIndex = pageIdx,
                createdAt = System.currentTimeMillis(),
            )
            _bookmarks.value = listOf(local) + _bookmarks.value
            _allBookmarks.value = listOf(local) + _allBookmarks.value
            val pin = com.notebelle.core.model.BookmarkPin(
                id = UUID.randomUUID().toString(),
                sourceDocId = documentId,
                targetBookmarkId = local.id,
                targetDocId = local.documentId,
                title = local.title,
                colorArgb = local.colorArgb,
                worldX = pinX,
                worldY = pinY,
                targetWorldX = local.worldX,
                targetWorldY = local.worldY,
                targetZoom = local.zoom,
                createdAt = local.createdAt,
            )
            _bookmarkPins.value = _bookmarkPins.value + pin
        }
    }

    fun renameBookmark(id: String, title: String, colorArgb: Int? = null) {
        val repo = bookmarkRepo
        if (repo != null) {
            viewModelScope.launch { repo.rename(id, title, colorArgb) }
        } else {
            _bookmarks.value = _bookmarks.value.map {
                if (it.id == id) it.copy(title = title.trim().ifBlank { it.title }, colorArgb = colorArgb ?: it.colorArgb) else it
            }
            _allBookmarks.value = _allBookmarks.value.map {
                if (it.id == id) it.copy(title = title.trim().ifBlank { it.title }, colorArgb = colorArgb ?: it.colorArgb) else it
            }
        }
    }

    fun deleteBookmark(id: String) {
        val repo = bookmarkRepo
        if (repo != null) {
            viewModelScope.launch { repo.delete(id) }
        } else {
            _bookmarks.value = _bookmarks.value.filterNot { it.id == id }
            _allBookmarks.value = _allBookmarks.value.filterNot { it.id == id }
        }
    }

    fun jumpToBookmark(bookmark: com.notebelle.core.model.Bookmark) {
        jumpToWorld(bookmark.worldX, bookmark.worldY, bookmark.zoom)
    }

    /** Posiziona una bandierina segnalibro visiva al centro della vista corrente collegata a [target]. */
    fun placeBookmarkPinOnSheet(target: com.notebelle.core.model.Bookmark) {
        if (documentId.isBlank()) return
        val (cx, cy) = currentViewportWorldCenter()
        val repo = bookmarkRepo
        if (repo != null) {
            viewModelScope.launch {
                repo.createPin(documentId, target, cx, cy)
            }
        } else {
            val local = com.notebelle.core.model.BookmarkPin(
                id = UUID.randomUUID().toString(),
                sourceDocId = documentId,
                targetBookmarkId = target.id,
                targetDocId = target.documentId,
                title = target.title,
                colorArgb = target.colorArgb,
                worldX = cx,
                worldY = cy,
                targetWorldX = target.worldX,
                targetWorldY = target.worldY,
                targetZoom = target.zoom,
                createdAt = System.currentTimeMillis(),
            )
            _bookmarkPins.value = _bookmarkPins.value + local
        }
    }

    fun moveBookmarkPin(id: String, worldX: Float, worldY: Float) {
        _bookmarkPins.value = _bookmarkPins.value.map {
            if (it.id == id) it.copy(worldX = worldX, worldY = worldY) else it
        }
        bookmarkRepo?.let { repo ->
            viewModelScope.launch { repo.movePin(id, worldX, worldY) }
        }
    }

    fun setVisualBookmarksVisible(visible: Boolean) {
        _uiState.update { it.copy(visualBookmarksVisible = visible) }
        viewModelScope.launch { prefs.setVisualBookmarksVisible(visible) }
    }

    fun connectorObjectOf(id: String): SceneObject? {
        syncCaches()
        val obj = objectsById[id] ?: return null
        return if (obj.payload is ObjectPayload.ConnectorPayload) obj else null
    }

    fun arrowOrLineShapeOf(id: String): SceneObject? {
        syncCaches()
        val obj = objectsById[id] ?: return null
        val p = obj.payload as? ObjectPayload.ShapePayload ?: return null
        return if (p.kind == ShapeKind.ARROW || p.kind == ShapeKind.LINE) obj else null
    }

    fun updateConnectorStyle(
        id: String,
        colorArgb: Int,
        strokeWidth: Float,
        dashed: Boolean,
        bidirectional: Boolean,
        showArrowHead: Boolean,
        reverseDirection: Boolean = false,
    ) {
        val current = session ?: return
        syncCaches()
        val obj = objectsById[id] ?: return
        val p = obj.payload as? ObjectPayload.ConnectorPayload ?: return
        val nextPayload = p.copy(
            fromId = if (reverseDirection) p.toId else p.fromId,
            toId = if (reverseDirection) p.fromId else p.toId,
            colorArgb = colorArgb,
            strokeWidth = strokeWidth.coerceIn(1f, 20f),
            dashed = dashed,
            bidirectional = bidirectional,
            showArrowHead = showArrowHead,
        )
        current.modify(listOf(obj), listOf(obj.copy(payload = nextPayload)))
        syncCaches()
    }

    fun updateArrowShapeStyle(
        id: String,
        colorArgb: Int,
        strokeWidth: Float,
        dashed: Boolean,
        asArrow: Boolean,
        reverseDirection: Boolean = false,
    ) {
        val current = session ?: return
        syncCaches()
        val obj = objectsById[id] ?: return
        val p = obj.payload as? ObjectPayload.ShapePayload ?: return
        val nextKind = if (asArrow) ShapeKind.ARROW else ShapeKind.LINE
        val nextObj = if (reverseDirection) {
            val t = obj.transform
            val endX = t.applyX(p.width, p.height)
            val endY = t.applyY(p.width, p.height)
            obj.copy(
                payload = p.copy(
                    kind = nextKind,
                    width = -p.width,
                    height = -p.height,
                    strokeColorArgb = colorArgb,
                    strokeWidth = strokeWidth.coerceIn(1f, 20f),
                    dashed = dashed,
                ),
                transform = t.copy(tx = endX, ty = endY),
            )
        } else {
            obj.copy(
                payload = p.copy(
                    kind = nextKind,
                    strokeColorArgb = colorArgb,
                    strokeWidth = strokeWidth.coerceIn(1f, 20f),
                    dashed = dashed,
                ),
            )
        }
        current.modify(listOf(obj), listOf(nextObj))
        syncCaches()
    }

    fun deleteBookmarkPin(id: String) {
        _bookmarkPins.value = _bookmarkPins.value.filterNot { it.id == id }
        bookmarkRepo?.let { repo ->
            viewModelScope.launch { repo.deletePin(id) }
        }
    }

    // Navigazione da link: la richiesta resta in sospeso finché sessione e
    // viewport non sono pronti, poi centra la vista sul punto esatto.
    private sealed interface JumpRequest {
        data class ToObject(val objectId: String) : JumpRequest
        data class ToPoint(val x: Float, val y: Float) : JumpRequest
        data class ToSearch(val query: String, val source: String?) : JumpRequest
    }

    private var pendingJump: JumpRequest? = null
    private var searchHighlightJob: Job? = null
    private var searchLocateJob: Job? = null

    fun requestInitialJump(objectId: String?, x: Float?, y: Float?) {
        pendingJump = when {
            objectId != null -> JumpRequest.ToObject(objectId)
            x != null && y != null -> JumpRequest.ToPoint(x, y)
            else -> null
        }
        applyPendingJump()
    }

    fun requestInitialSearchJump(query: String?, source: String?) {
        val clean = query?.trim().orEmpty()
        if (clean.isEmpty()) return
        pendingJump = JumpRequest.ToSearch(clean, source)
        _uiState.update {
            it.copy(
                activeSearchQuery = clean,
                searchHits = emptyList(),
                searchHitIndex = 0,
                searchHighlightBounds = null,
                searchScanning = true,
            )
        }
        applyPendingJump()
    }

    private fun applyPendingJump() {
        val request = pendingJump ?: return
        val current = session ?: return
        if (viewportWidthPx == 0 || viewportHeightPx == 0) return
        when (request) {
            is JumpRequest.ToPoint -> {
                pendingJump = null
                jumpToWorld(request.x, request.y)
            }
            is JumpRequest.ToObject -> {
                val scene = current.scene.value
                val obj = scene.objects.find { it.id == request.objectId }
                if (obj != null) {
                    pendingJump = null
                    val b = ObjectGeometry.boundsOf(obj, scene.objects.associateBy { it.id })
                    jumpToWorld((b.minX + b.maxX) / 2f, (b.minY + b.maxY) / 2f)
                }
                // Oggetto non ancora nella scena (replay async): si riprova
                // alla prossima emissione.
            }
            is JumpRequest.ToSearch -> {
                val scene = current.scene.value
                if (scene.objects.isEmpty()) return
                pendingJump = null
                val docId = documentId
                searchLocateJob?.cancel()
                _uiState.update {
                    it.copy(
                        activeSearchQuery = request.query,
                        searchHits = emptyList(),
                        searchHitIndex = 0,
                        searchScanning = true,
                    )
                }
                searchLocateJob = viewModelScope.launch {
                    val accumulated = mutableListOf<SearchHitLocation>()
                    var jumpedFirst = false

                    suspend fun emitBatch(newHits: List<SearchHitLocation>) {
                        if (newHits.isEmpty()) return
                        accumulated.addAll(newHits)
                        val sorted = accumulated.sortedWith(
                            compareBy<SearchHitLocation> { it.bounds.minY }.thenBy { it.bounds.minX },
                        )
                        withContext(Dispatchers.Main) {
                            if (docId != documentId) return@withContext
                            if (!jumpedFirst) {
                                jumpedFirst = true
                                _uiState.update {
                                    it.copy(
                                        activeSearchQuery = request.query,
                                        searchHits = sorted,
                                        searchHitIndex = 0,
                                    )
                                }
                                jumpToSearchHitIndex(0)
                            } else {
                                // Mantiene selezionato il risultato attuale mentre si aggiungono le pagine successive.
                                val prevState = _uiState.value
                                val currentHit = prevState.searchHits.getOrNull(prevState.searchHitIndex)
                                val preservedIdx = if (currentHit != null) {
                                    sorted.indexOfFirst { it.bounds == currentHit.bounds }
                                        .takeIf { it >= 0 } ?: prevState.searchHitIndex.coerceIn(0, sorted.lastIndex)
                                } else 0
                                _uiState.update {
                                    it.copy(
                                        activeSearchQuery = request.query,
                                        searchHits = sorted,
                                        searchHitIndex = preservedIdx,
                                    )
                                }
                            }
                        }
                    }

                    withContext(Dispatchers.IO) {
                        locateSearchHitsProgressive(docId, scene, request.query, request.source, ::emitBatch)
                    }

                    if (docId == documentId) {
                        if (accumulated.isEmpty()) {
                            _uiState.update {
                                it.copy(
                                    activeSearchQuery = "",
                                    searchHits = emptyList(),
                                    searchHitIndex = 0,
                                    searchHighlightBounds = null,
                                    searchScanning = false,
                                )
                            }
                        } else {
                            _uiState.update { it.copy(searchScanning = false) }
                        }
                    }
                }
            }
        }
    }

    fun stepSearchHit(delta: Int) {
        val hits = _uiState.value.searchHits
        if (hits.isEmpty()) return
        val next = ((_uiState.value.searchHitIndex + delta) % hits.size + hits.size) % hits.size
        jumpToSearchHitIndex(next)
    }

    fun clearSearchOverlay() {
        searchLocateJob?.cancel()
        searchHighlightJob?.cancel()
        _uiState.update {
            it.copy(
                activeSearchQuery = "",
                searchHits = emptyList(),
                searchHitIndex = 0,
                searchHighlightBounds = null,
                searchScanning = false,
            )
        }
    }

    private fun jumpToSearchHitIndex(index: Int) {
        val hits = _uiState.value.searchHits
        if (index !in hits.indices) return
        val hit = hits[index]
        val b = hit.bounds
        val cx = (b.minX + b.maxX) / 2f
        val cy = (b.minY + b.maxY) / 2f
        val currentZoom = _uiState.value.zoom
        val targetZoom = if (currentZoom < 0.85f) 1.0f else currentZoom
        _uiState.update { it.copy(searchHitIndex = index) }
        jumpToWorld(cx, cy, targetZoom)
        flashSearchHighlight(b)
    }

    private fun flashSearchHighlight(bounds: Bounds) {
        searchHighlightJob?.cancel()
        _uiState.update { it.copy(searchHighlightBounds = bounds) }
        searchHighlightJob = viewModelScope.launch {
            delay(3_200L)
            _uiState.update { it.copy(searchHighlightBounds = null) }
        }
    }

    private suspend fun locateSearchHitsProgressive(
        docId: String,
        scene: Scene,
        query: String,
        source: String?,
        onBatch: suspend (List<SearchHitLocation>) -> Unit,
    ) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        val tokens = trimmed.split(Regex("\\s+")).filter { it.length >= 2 }
        fun matchesText(text: String): Boolean {
            if (text.contains(trimmed, ignoreCase = true)) return true
            return tokens.isNotEmpty() && tokens.any { tok -> text.contains(tok, ignoreCase = true) }
        }

        val byId = scene.objects.associateBy { it.id }
        val pageSetup = scene.pageSetup
        fun pageNumberForY(cy: Float): Int? {
            if (scene.canvasType != CanvasType.PAGED || pageSetup == null) return null
            val step = pageSetup.height + pageSetup.gap
            if (step <= 0f) return null
            return ((cy.coerceAtLeast(0f)) / step).toInt() + 1
        }

        val docDir = java.io.File(context.filesDir, "store/documents/$docId")
        var totalFound = 0

        suspend fun emit(hits: List<SearchHitLocation>) {
            if (hits.isNotEmpty()) {
                totalFound += hits.size
                onBatch(hits)
            }
        }

        fun collectTypedSync(): List<SearchHitLocation> {
            val out = mutableListOf<SearchHitLocation>()
            for (obj in scene.objects) {
                if (obj.hidden) continue
                val text = when (val p = obj.payload) {
                    is ObjectPayload.TextPayload -> p.text
                    is ObjectPayload.TablePayload -> p.cells.joinToString(" ")
                    is ObjectPayload.FramePayload -> p.title
                    is ObjectPayload.FormulaPayload -> p.latex
                    else -> null
                } ?: continue
                if (matchesText(text)) {
                    val b = ObjectGeometry.boundsOf(obj, byId)
                    out += SearchHitLocation(
                        bounds = b,
                        pageNumber = pageNumberForY((b.minY + b.maxY) * 0.5f),
                        label = l10nText("Testo", "Text"),
                    )
                }
            }
            return out
        }

        fun collectCachedHwrSync(): Pair<Boolean, List<SearchHitLocation>> {
            val boxes = com.notebelle.recognition.ocr.HandwritingRecognizer.loadLineBoxes(docDir)
            if (boxes.isEmpty()) return Pair(false, emptyList())
            val hits = com.notebelle.recognition.ocr.HandwritingRecognizer.findAllMatchingBoxes(boxes, trimmed)
                .map { h ->
                    val b = Bounds(h.minX, h.minY, h.maxX, h.maxY)
                    SearchHitLocation(
                        bounds = b,
                        pageNumber = pageNumberForY((b.minY + b.maxY) * 0.5f),
                        label = "Scritto a mano",
                    )
                }
            return Pair(true, hits)
        }

        fun collectImageOcrSync(): List<SearchHitLocation> {
            val out = mutableListOf<SearchHitLocation>()
            for (obj in scene.objects) {
                if (obj.hidden) continue
                val p = obj.payload as? ObjectPayload.ImagePayload ?: continue
                val imgTxt = ocrTextByKey["img:${p.assetId}"].orEmpty()
                if (matchesText(imgTxt)) {
                    val b = ObjectGeometry.boundsOf(obj, byId)
                    out += SearchHitLocation(
                        bounds = b,
                        pageNumber = pageNumberForY((b.minY + b.maxY) * 0.5f),
                        label = "OCR",
                    )
                }
            }
            return out
        }

        suspend fun streamPdfPages() {
            // Ordina le pagine PDF dall'alto verso il basso così il primo risultato appare subito su pagina 1.
            val pdfObjs = scene.objects
                .filter { !it.hidden && it.payload is ObjectPayload.PdfPagePayload }
                .sortedWith(
                    compareBy<SceneObject> { ObjectGeometry.boundsOf(it, byId).minY }
                        .thenBy { ObjectGeometry.boundsOf(it, byId).minX },
                )
            if (pdfObjs.isEmpty()) return

            val byAsset = linkedMapOf<String, MutableList<Pair<SceneObject, ObjectPayload.PdfPagePayload>>>()
            for (obj in pdfObjs) {
                val p = obj.payload as ObjectPayload.PdfPagePayload
                byAsset.getOrPut(p.assetId) { mutableListOf() }.add(obj to p)
            }

            for ((assetId, entries) in byAsset) {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                val file = runCatching { store.assets.file(docId, assetId) }.getOrNull()
                if (file == null || !file.exists()) continue

                // Carica la cache binaria da disco (~2 ms per 200 pagine): evita PDFBox su tutte le pagine!
                val diskCached = com.notebelle.engine.pdf.PdfPageTextDiskCache.load(docDir, assetId, file)
                val pageTexts = HashMap<Int, String>(diskCached ?: emptyMap())
                if (diskCached != null) {
                    diskCached.forEach { (pIdx, txt) -> pdfTextCache.put("$assetId:$pIdx", txt) }
                }
                var cacheDirty = diskCached == null
                var lazyHandle: com.notebelle.engine.pdf.PdfDocumentHandle? = null
                fun handle(): com.notebelle.engine.pdf.PdfDocumentHandle? {
                    if (lazyHandle == null) {
                        lazyHandle = runCatching { pdfManager.handle(assetId, file) }.getOrNull()
                        if (diskCached != null) lazyHandle?.seedTextCache(diskCached)
                    }
                    return lazyHandle
                }

                try {
                    for ((obj, p) in entries) {
                        kotlinx.coroutines.currentCoroutineContext().ensureActive()
                        val nativeTxt = pageTexts[p.pageIndex] ?: pdfTextCache.get("$assetId:${p.pageIndex}") ?: run {
                            val extracted = runCatching { handle()?.text(p.pageIndex) }.getOrNull().orEmpty()
                            pageTexts[p.pageIndex] = extracted
                            pdfTextCache.put("$assetId:${p.pageIndex}", extracted)
                            cacheDirty = true
                            extracted
                        }
                        val ocrExtra = ocrTextByKey["pdf:${p.assetId}:${p.pageIndex}"].orEmpty()
                        val combinedTxt = if (ocrExtra.isEmpty()) nativeTxt else "$nativeTxt\n$ocrExtra"
                        if (!matchesText(combinedTxt)) continue

                        val words = runCatching { handle()?.words(p.pageIndex) }.getOrNull().orEmpty()
                        val wordHits = words.filter { w -> matchesText(w.text) }
                        val pageHits = if (wordHits.isNotEmpty()) {
                            val t = obj.transform
                            wordHits.map { wordHit ->
                                val lx0 = wordHit.x * p.width
                                val ly0 = wordHit.y * p.height
                                val lx1 = (wordHit.x + wordHit.w) * p.width
                                val ly1 = (wordHit.y + wordHit.h) * p.height
                                val b = Bounds(
                                    minOf(t.applyX(lx0, ly0), t.applyX(lx1, ly1)),
                                    minOf(t.applyY(lx0, ly0), t.applyY(lx1, ly1)),
                                    maxOf(t.applyX(lx0, ly0), t.applyX(lx1, ly1)),
                                    maxOf(t.applyY(lx0, ly0), t.applyY(lx1, ly1)),
                                )
                                SearchHitLocation(
                                    bounds = b,
                                    pageNumber = pageNumberForY((b.minY + b.maxY) * 0.5f) ?: (p.pageIndex + 1),
                                    label = "PDF",
                                )
                            }
                        } else {
                            val b = ObjectGeometry.boundsOf(obj, byId)
                            listOf(
                                SearchHitLocation(
                                    bounds = b,
                                    pageNumber = pageNumberForY((b.minY + b.maxY) * 0.5f) ?: (p.pageIndex + 1),
                                    label = "PDF",
                                ),
                            )
                        }
                        // Emette subito i risultati di questa pagina: il salto al 1° risultato è immediato!
                        emit(pageHits)
                    }
                } finally {
                    if (cacheDirty && pageTexts.isNotEmpty()) {
                        com.notebelle.engine.pdf.PdfPageTextDiskCache.save(docDir, assetId, file, pageTexts)
                    }
                }
            }
        }

        suspend fun runLiveHwrIfNeeded() {
            val res = com.notebelle.recognition.ocr.HandwritingRecognizer.recognizeSceneWithBounds(
                scene,
                hwrLanguageTagSetting,
            )
            if (res.lines.isNotEmpty()) {
                com.notebelle.recognition.ocr.HandwritingRecognizer.saveLineBoxes(docDir, res.lines)
                val hits = com.notebelle.recognition.ocr.HandwritingRecognizer.findAllMatchingBoxes(res.lines, trimmed)
                    .map { h ->
                        val b = Bounds(h.minX, h.minY, h.maxX, h.maxY)
                        SearchHitLocation(
                            bounds = b,
                            pageNumber = pageNumberForY((b.minY + b.maxY) * 0.5f),
                            label = "Scritto a mano",
                        )
                    }
                emit(hits)
            }
        }

        // Fase 1 (< 5 ms): sorgenti istantanee in memoria/cache disco (testo, immagini OCR, HWR cached).
        val (hasCachedHwr, cachedHwrHits) = collectCachedHwrSync()
        when (source) {
            OrganizationRepository.SOURCE_TYPED -> {
                emit(collectTypedSync())
                if (totalFound == 0) {
                    emit(cachedHwrHits + collectImageOcrSync())
                    streamPdfPages()
                }
            }
            OrganizationRepository.SOURCE_HWR -> {
                emit(cachedHwrHits)
                if (!hasCachedHwr) runLiveHwrIfNeeded()
                if (totalFound == 0) {
                    emit(collectTypedSync() + collectImageOcrSync())
                    streamPdfPages()
                }
            }
            OrganizationRepository.SOURCE_OCR -> {
                emit(collectImageOcrSync())
                streamPdfPages()
                if (totalFound == 0) {
                    emit(collectTypedSync() + cachedHwrHits)
                }
            }
            else -> {
                emit(collectTypedSync() + cachedHwrHits + collectImageOcrSync())
                streamPdfPages()
                if (totalFound == 0 && !hasCachedHwr) {
                    runLiveHwrIfNeeded()
                }
            }
        }
    }

    // ---- Link e backlink -----------------------------------------------------

    fun allDocuments(): Flow<List<com.notebelle.core.model.DocumentMeta>> = orgRepo.allDocuments()

    // Link ipertestuale: ancorato a un oggetto sorgente (testo/tratto/forma…),
    // punta a un documento (anche la stessa nota!) e opzionalmente a un oggetto/punto preciso di esso.
    fun createLinkFromObject(
        sourceObjectId: String?,
        targetDocId: String,
        targetObjectId: String? = null,
        targetX: Float? = null,
        targetY: Float? = null,
        label: String? = null,
    ) {
        if (targetDocId.isBlank()) return
        viewModelScope.launch {
            linkRepo.createLink(
                sourceDocId = documentId,
                targetDocId = targetDocId,
                sourceObjectId = sourceObjectId,
                targetObjectId = targetObjectId,
                targetX = targetX,
                targetY = targetY,
                label = label,
            )
        }
    }

    fun updateLink(
        id: String,
        targetDocId: String,
        targetObjectId: String?,
        targetX: Float?,
        targetY: Float?,
        label: String?,
    ) {
        viewModelScope.launch {
            val existing = linkRepo.linksFrom(documentId).first().find { it.id == id } ?: return@launch
            linkRepo.createLink(
                sourceDocId = documentId,
                targetDocId = targetDocId,
                sourceObjectId = existing.sourceObjectId,
                targetObjectId = targetObjectId,
                targetX = targetX,
                targetY = targetY,
                label = label,
            ).let { created ->
                // createLink genera un nuovo id: rimuoviamo il vecchio.
                if (created.id != id) linkRepo.deleteLink(id)
            }
        }
    }

    // Oggetti del documento destinazione (per scegliere "a quale parte porta").
    // Se il target è la nota attualmente aperta in sessione, usa gli oggetti live in memoria.
    suspend fun documentObjects(docId: String): List<SceneObject> = withContext(Dispatchers.IO) {
        val current = session
        if (current != null && docId == documentId) {
            current.scene.value.objects
        } else {
            store.readScene(docId).objects
        }
    }

    fun linkForObject(objectId: String): LinkInfo? =
        _links.value.find { it.sourceObjectId == objectId }

    fun deleteLink(id: String) {
        viewModelScope.launch { linkRepo.deleteLink(id) }
    }

    // ---- Indicizzazione testo (TYPED + PDF/OCR + HWR background zero-lag) ----

    private fun scheduleTextIndexing(scene: Scene) {
        // Debounce: la costruzione del corpo testuale avviene off-main-thread
        // (le scene cambiano a ogni tratto, niente lavoro pesante sul main).
        indexJob?.cancel()
        val id = documentId
        indexJob = viewModelScope.launch {
            delay(TEXT_INDEX_DEBOUNCE_MS)
            val typedBody = withContext(Dispatchers.Default) { extractTypedBody(scene) }
            if (typedBody != lastIndexedBody) {
                orgRepo.indexDocumentBody(id, typedBody)
                lastIndexedBody = typedBody
            }
            val ocrBody = withContext(Dispatchers.Default) { extractOcrBody(scene) }
            if (ocrBody != lastIndexedOcrBody) {
                orgRepo.indexDocumentOcr(id, ocrBody)
                lastIndexedOcrBody = ocrBody
            }
        }
        scheduleHandwritingIndexing(scene)
    }

    /**
     * Fase 7C: indicizzazione scrittura a mano in background (ML Kit Digital Ink).
     * Non gira MAI durante la scrittura attiva: aspetta >=5.5s di inattività effettiva della penna
     * ed esegue esclusivamente su Dispatchers.Default.
     */
    private fun scheduleHandwritingIndexing(scene: Scene) {
        if (!hwrAutoIndexEnabledSetting) return
        val sig = computeHandwritingSignature(scene)
        if (sig == lastIndexedHwrSignature) return
        hwrDirty = true
        hwrIndexJob?.cancel()
        val id = documentId
        val lang = hwrLanguageTagSetting
        hwrIndexJob = viewModelScope.launch {
            delay(HWR_INDEX_DEBOUNCE_MS)
            // Se la penna ha toccato lo schermo di recente, posticipa ulteriormente per zero lag
            while (android.os.SystemClock.uptimeMillis() - lastStylusTouchUptimeMs < HWR_INDEX_DEBOUNCE_MS) {
                delay(1_500L)
            }
            if (!hwrAutoIndexEnabledSetting || id != documentId) return@launch
            val res = com.notebelle.recognition.ocr.HandwritingRecognizer.recognizeSceneWithBounds(scene, lang)
            com.notebelle.recognition.ocr.HandwritingRecognizer.saveLineBoxes(
                java.io.File(context.filesDir, "store/documents/$id"),
                res.lines,
            )
            orgRepo.indexDocumentHandwriting(id, res.fullText)
            lastIndexedHwrSignature = sig
            hwrDirty = false
        }
    }

    private fun computeHandwritingSignature(scene: Scene): Long {
        var h = 1125899906842597L
        var count = 0
        for (obj in scene.objects) {
            val payload = obj.payload as? ObjectPayload.StrokePayload ?: continue
            val bt = payload.stroke.brush.type
            if (bt == BrushType.HIGHLIGHTER || bt == BrushType.ERASER) continue
            count++
            h = h * 31L + obj.id.hashCode()
            h = h * 31L + obj.transform.tx.toBits()
            h = h * 31L + obj.transform.ty.toBits()
        }
        return (h shl 16) xor count.toLong()
    }

    private fun extractTypedBody(scene: Scene): String = buildString {
        scene.objects.forEach { obj ->
            when (val p = obj.payload) {
                is ObjectPayload.TextPayload -> append(p.text).append('\n')
                is ObjectPayload.TablePayload -> append(p.cells.joinToString(" ")).append('\n')
                is ObjectPayload.FramePayload -> if (p.title.isNotBlank()) append(p.title).append('\n')
                is ObjectPayload.FormulaPayload -> if (p.latex.isNotBlank()) append(p.latex).append('\n')
                else -> Unit
            }
        }
    }.trim()

    private fun extractOcrBody(scene: Scene): String = buildString {
        scene.objects.forEach { obj ->
            when (val p = obj.payload) {
                is ObjectPayload.PdfPagePayload -> {
                    val native = pdfPageText(p.assetId, p.pageIndex)
                    if (native.isNotBlank()) append(native).append('\n')
                    ocrTextByKey["pdf:${p.assetId}:${p.pageIndex}"]?.takeIf { it.isNotBlank() }?.let {
                        append(it).append('\n')
                    }
                }
                is ObjectPayload.ImagePayload -> {
                    ocrTextByKey["img:${p.assetId}"]?.takeIf { it.isNotBlank() }?.let {
                        append(it).append('\n')
                    }
                }
                else -> Unit
            }
        }
    }.trim()

    // ---- Fase 3: Export (PDF Vettoriale/Immagine, PNG, .nbdoc, Stampa, Condividi), Scanner & OCR ----

    fun exportPageCount(): Int {
        val scene = session?.scene?.value ?: return 1
        return com.notebelle.export.ScenePageRasterizer.computeExportPages(scene).size.coerceAtLeast(1)
    }

    fun currentExportPageIndex(): Int {
        val scene = session?.scene?.value ?: return 0
        if (scene.canvasType == CanvasType.INFINITE) return 0
        val (cx, cy) = currentViewportWorldCenter()
        val pages = com.notebelle.export.ScenePageRasterizer.computeExportPages(scene)
        val hit = pages.indexOfFirst { it.bounds.contains(cx, cy) }
        if (hit >= 0) return hit
        return pages.indices.minByOrNull { idx ->
            val b = pages[idx].bounds
            val my = (b.minY + b.maxY) / 2f
            kotlin.math.abs(my - cy)
        } ?: 0
    }

    fun exportPdfToUri(
        uri: android.net.Uri,
        options: com.notebelle.export.PdfExportOptions = com.notebelle.export.PdfExportOptions(),
    ) {
        val scene = session?.scene?.value ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(exportBusy = true) }
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        com.notebelle.export.PdfVectorExporter.exportPdf(
                            context = context,
                            scene = scene,
                            assets = store.assets,
                            pdfManager = pdfManager,
                            output = out,
                            mode = options.quality.mode,
                            flattenDpi = options.quality.dpi,
                            includeBackground = options.includeBackground,
                            selectedPageIndices = options.selectedPageIndices,
                        )
                    } != null
                }.getOrDefault(false)
            }
            _uiState.update { it.copy(exportBusy = false) }
            _userMessage.tryEmit(
                context.getString(if (ok) R.string.export_success else R.string.export_error),
            )
        }
    }

    fun exportPngToUri(
        uri: android.net.Uri,
        includeBackground: Boolean = true,
        selectedPageIndices: Set<Int>? = null,
    ) {
        val scene = session?.scene?.value ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(exportBusy = true) }
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        com.notebelle.export.ImageExporter.exportPng(
                            scene = scene,
                            assets = store.assets,
                            pdfManager = pdfManager,
                            output = out,
                            includeBackground = includeBackground,
                            selectedPageIndices = selectedPageIndices,
                        )
                    } != null
                }.getOrDefault(false)
            }
            _uiState.update { it.copy(exportBusy = false) }
            _userMessage.tryEmit(
                context.getString(if (ok) R.string.export_success else R.string.export_error),
            )
        }
    }

    fun exportNbDocToUri(uri: android.net.Uri) {
        val scene = session?.scene?.value ?: return
        val title = _uiState.value.documentTitle.ifBlank { documentId }
        viewModelScope.launch {
            _uiState.update { it.copy(exportBusy = true) }
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        com.notebelle.export.NbDocExporter.exportNbDoc(
                            scene = scene,
                            title = title,
                            assets = store.assets,
                            output = out,
                            audioDir = store.audio.audioDir(documentId),
                        )
                    } != null
                }.getOrDefault(false)
            }
            _uiState.update { it.copy(exportBusy = false) }
            _userMessage.tryEmit(
                context.getString(if (ok) R.string.export_success else R.string.export_error),
            )
        }
    }

    /** Esporta in cache/exports e apre subito il foglio di condivisione Android (Share Sheet). */
    fun shareExport(
        activityContext: Context,
        format: String, // "PDF" | "PNG" | "NBDOC"
        baseFileName: String,
        pdfOptions: com.notebelle.export.PdfExportOptions = com.notebelle.export.PdfExportOptions(),
    ) {
        val scene = session?.scene?.value ?: return
        val title = _uiState.value.documentTitle.ifBlank { documentId }
        val cleanName = baseFileName.trim().ifBlank { "VGnotes" }.replace(Regex("[^a-zA-Z0-9._ -]"), "_")
        viewModelScope.launch {
            _uiState.update { it.copy(exportBusy = true) }
            val resultPair = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = java.io.File(context.cacheDir, "exports").apply { mkdirs() }
                    val (ext, mime) = when (format) {
                        "PNG" -> "png" to "image/png"
                        "NBDOC" -> "vgdoc" to "application/octet-stream"
                        else -> "pdf" to "application/pdf"
                    }
                    val file = java.io.File(dir, "$cleanName.$ext")
                    java.io.FileOutputStream(file).use { out ->
                        when (format) {
                            "PNG" -> com.notebelle.export.ImageExporter.exportPng(
                                scene = scene,
                                assets = store.assets,
                                pdfManager = pdfManager,
                                output = out,
                                includeBackground = pdfOptions.includeBackground,
                                selectedPageIndices = pdfOptions.selectedPageIndices,
                            )
                            "NBDOC" -> com.notebelle.export.NbDocExporter.exportNbDoc(
                                scene = scene,
                                title = title,
                                assets = store.assets,
                                output = out,
                            )
                            else -> com.notebelle.export.PdfVectorExporter.exportPdf(
                                context = context,
                                scene = scene,
                                assets = store.assets,
                                pdfManager = pdfManager,
                                output = out,
                                mode = pdfOptions.quality.mode,
                                flattenDpi = pdfOptions.quality.dpi,
                                includeBackground = pdfOptions.includeBackground,
                                selectedPageIndices = pdfOptions.selectedPageIndices,
                            )
                        }
                    }
                    file to mime
                }.getOrNull()
            }
            _uiState.update { it.copy(exportBusy = false) }
            if (resultPair != null) {
                val (file, mime) = resultPair
                runCatching {
                    val uri = androidx.core.content.FileProvider.getUriForFile(
                        activityContext,
                        "${activityContext.packageName}.fileprovider",
                        file,
                    )
                    val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = mime
                        putExtra(android.content.Intent.EXTRA_STREAM, uri)
                        putExtra(android.content.Intent.EXTRA_SUBJECT, cleanName)
                        clipData = android.content.ClipData.newRawUri(cleanName, uri)
                        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    activityContext.startActivity(
                        android.content.Intent.createChooser(intent, cleanName),
                    )
                }.onFailure {
                    _userMessage.tryEmit(context.getString(R.string.export_error))
                }
            } else {
                _userMessage.tryEmit(context.getString(R.string.export_error))
            }
        }
    }

    fun printCurrentDocument(activityContext: Context) {
        val scene = session?.scene?.value ?: return
        val title = _uiState.value.documentTitle.ifBlank { "VGnotes" }
        com.notebelle.export.DocumentPrintHelper.printScene(
            context = activityContext,
            jobName = title,
            scene = scene,
            assets = store.assets,
            pdfManager = pdfManager,
        )
    }

    suspend fun exportPdfToStream(
        output: java.io.OutputStream,
        mode: com.notebelle.export.PdfExportMode,
    ): com.notebelle.export.ExportResult? {
        val scene = session?.scene?.value ?: return null
        return withContext(Dispatchers.IO) {
            com.notebelle.export.PdfVectorExporter.exportPdf(
                context = context,
                scene = scene,
                assets = store.assets,
                pdfManager = pdfManager,
                output = output,
                mode = mode,
            )
        }
    }

    suspend fun exportPngToStream(output: java.io.OutputStream): com.notebelle.export.ExportResult? {
        val scene = session?.scene?.value ?: return null
        return withContext(Dispatchers.IO) {
            com.notebelle.export.ImageExporter.exportPng(
                scene = scene,
                assets = store.assets,
                pdfManager = pdfManager,
                output = output,
            )
        }
    }

    suspend fun exportNbDocToStream(output: java.io.OutputStream): com.notebelle.export.ExportResult? {
        val scene = session?.scene?.value ?: return null
        val title = _uiState.value.documentTitle.ifBlank { documentId }
        return withContext(Dispatchers.IO) {
            com.notebelle.export.NbDocExporter.exportNbDoc(
                scene = scene,
                title = title,
                assets = store.assets,
                output = output,
                audioDir = store.audio.audioDir(documentId),
            )
        }
    }

    fun importScannedImageUri(photoUri: android.net.Uri) {
        val current = session ?: return
        viewModelScope.launch {
            val inserted = withContext(Dispatchers.IO) {
                val bmp = runCatching {
                    context.contentResolver.openInputStream(photoUri)?.use {
                        android.graphics.BitmapFactory.decodeStream(it)
                    }
                }.getOrNull() ?: return@withContext null
                try {
                    val pdfBytes = com.notebelle.export.CameraScanToPdf.bitmapsToPdfBytes(
                        context = context,
                        bitmaps = listOf(bmp),
                        enhance = true,
                    )
                    insertPdfBytesAsObjects(current, pdfBytes)
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
            }
            if (inserted != null && inserted.isNotEmpty()) {
                current.add(inserted)
                syncCaches()
                runOcrOnDocument()
            } else {
                _userMessage.tryEmit(context.getString(R.string.export_error))
            }
        }
    }

    suspend fun importScannedBitmaps(bitmaps: List<android.graphics.Bitmap>): Int {
        val current = session ?: return 0
        if (bitmaps.isEmpty()) return 0
        val inserted = withContext(Dispatchers.IO) {
            val pdfBytes = com.notebelle.export.CameraScanToPdf.bitmapsToPdfBytes(
                context = context,
                bitmaps = bitmaps,
                enhance = true,
            )
            insertPdfBytesAsObjects(current, pdfBytes)
        } ?: return 0
        current.add(inserted)
        syncCaches()
        return inserted.size
    }

    private fun insertPdfBytesAsObjects(current: DocumentSession, bytes: ByteArray): List<SceneObject>? {
        val assetId = store.assets.save(documentId, bytes, "pdf")
        val file = store.assets.file(documentId, assetId)
        val handle = pdfManager.handle(assetId, file) ?: return null
        val count = handle.pageCount
        val group = UUID.randomUUID().toString()
        val existing = current.scene.value.objects
        val baseZ = existing.maxOfOrNull { it.z } ?: 0
        val startY = existing
            .filter { it.payload is ObjectPayload.PdfPagePayload }
            .maxOfOrNull { it.transformedBounds().maxY + PDF_PAGE_GAP } ?: 0f
        var y = startY
        return (0 until count).map { i ->
            val (pw, ph) = handle.pageSizePoints(i)
            val obj = SceneObject(
                id = UUID.randomUUID().toString(),
                payload = ObjectPayload.PdfPagePayload(assetId, i, pw, ph),
                transform = AffineTransform.translation(0f, y),
                z = baseZ + 1 + i,
                locked = true,
                groupId = group,
                layerId = _uiState.value.activeLayerId,
            )
            y += ph + PDF_PAGE_GAP
            obj
        }
    }

    /**
     * M4d: OCR on-device su pagine PDF scansionate (senza testo nativo) e immagini.
     * Gira off-main-thread su Dispatchers.Default e indicizza il testo riconosciuto in FTS5.
     */
    fun runOcrOnDocument() {
        val current = session ?: return
        val docId = documentId
        if (docId.isBlank() || _uiState.value.ocrBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(ocrBusy = true) }
            _userMessage.tryEmit(context.getString(R.string.ocr_running))
            val totalChars = withContext(Dispatchers.Default) {
                executeOcrInternal(current.scene.value, docId)
            }
            _uiState.update { it.copy(ocrBusy = false) }
            val msg = if (totalChars > 0) {
                context.getString(R.string.ocr_done, totalChars)
            } else {
                context.getString(R.string.ocr_no_text)
            }
            _userMessage.tryEmit(msg)
        }
    }

    fun selectionSupportsOcr(): Boolean {
        val sel = _uiState.value.selection
        if (sel.isEmpty()) return false
        syncCaches()
        return sel.any { id ->
            val p = objectsById[id]?.payload
            p is ObjectPayload.ImagePayload || p is ObjectPayload.PdfPagePayload
        }
    }

    /** Esegue OCR on-demand sugli elementi selezionati (foto o pagine PDF) abilitando selezione/copia/evidenziazione testo sopra l'elemento. */
    fun runOcrOnSelection() {
        val current = session ?: return
        val docId = documentId
        if (docId.isBlank()) return
        val sel = _uiState.value.selection
        if (sel.isEmpty()) return
        syncCaches()
        val targets = sel.mapNotNull { objectsById[it] }.filter {
            it.payload is ObjectPayload.ImagePayload || it.payload is ObjectPayload.PdfPagePayload
        }
        if (targets.isEmpty()) return
        viewModelScope.launch {
            _userMessage.tryEmit(context.getString(R.string.ocr_running))
            val recognizedWords = withContext(Dispatchers.Default) {
                executeOcrOnObjects(current.scene.value, docId, targets, forcePdfOcr = true)
            }
            if (recognizedWords > 0) {
                clearSelection()
                _userMessage.tryEmit(context.getString(R.string.ocr_selection_ready, recognizedWords))
            } else {
                _userMessage.tryEmit(context.getString(R.string.ocr_no_text))
            }
        }
    }

    suspend fun runOcrSync(): Int {
        val current = session ?: return 0
        val docId = documentId
        if (docId.isBlank()) return 0
        return withContext(Dispatchers.Default) {
            executeOcrInternal(current.scene.value, docId)
        }
    }

    private suspend fun executeOcrInternal(scene: Scene, docId: String): Int {
        var addedChars = 0
        val options = com.notebelle.recognition.ocr.OcrOptions(language = "it")
        for (obj in scene.objects) {
            addedChars += recognizeSingleObjectOcr(docId, obj, options, forcePdfOcr = false).first
        }
        val typedBody = extractTypedBody(scene)
        orgRepo.indexDocumentBody(docId, typedBody)
        lastIndexedBody = typedBody
        val ocrBody = extractOcrBody(scene)
        orgRepo.indexDocumentOcr(docId, ocrBody)
        lastIndexedOcrBody = ocrBody
        return addedChars
    }

    private suspend fun executeOcrOnObjects(
        scene: Scene,
        docId: String,
        targets: List<SceneObject>,
        forcePdfOcr: Boolean,
    ): Int {
        var totalWords = 0
        val options = com.notebelle.recognition.ocr.OcrOptions(language = "it")
        for (obj in targets) {
            totalWords += recognizeSingleObjectOcr(docId, obj, options, forcePdfOcr = forcePdfOcr).second
        }
        val typedBody = extractTypedBody(scene)
        orgRepo.indexDocumentBody(docId, typedBody)
        lastIndexedBody = typedBody
        val ocrBody = extractOcrBody(scene)
        orgRepo.indexDocumentOcr(docId, ocrBody)
        lastIndexedOcrBody = ocrBody
        return totalWords
    }

    /** Ritorna Pair(charCount, wordCount) riconosciuti per una singola foto o pagina PDF, salvando anche le parole selezionabili. */
    private suspend fun recognizeSingleObjectOcr(
        docId: String,
        obj: SceneObject,
        options: com.notebelle.recognition.ocr.OcrOptions,
        forcePdfOcr: Boolean,
    ): Pair<Int, Int> {
        when (val p = obj.payload) {
            is ObjectPayload.PdfPagePayload -> {
                if (!forcePdfOcr) {
                    val nativeText = pdfPageText(p.assetId, p.pageIndex).trim()
                    if (nativeText.length >= 20) return 0 to 0
                } else {
                    val file = runCatching { store.assets.file(docId, p.assetId) }.getOrNull()
                    val nativeWords = if (file != null && file.exists()) {
                        pdfManager.handle(p.assetId, file)?.words(p.pageIndex).orEmpty()
                    } else emptyList()
                    if (nativeWords.size >= 3) {
                        pdfWordCache.put("${p.assetId}:${p.pageIndex}", nativeWords)
                        return nativeWords.sumOf { it.text.length } to nativeWords.size
                    }
                }
                val file = runCatching { store.assets.file(docId, p.assetId) }.getOrNull() ?: return 0 to 0
                val handle = pdfManager.handle(p.assetId, file) ?: return 0 to 0
                val bmp = runCatching { handle.renderPage(p.pageIndex, 1400) }.getOrNull() ?: return 0 to 0
                try {
                    val res = runCatching { ocrProvider.recognize(bmp, options) }.getOrNull() ?: return 0 to 0
                    val recognized = res.text.trim()
                    val key = "pdf:${p.assetId}:${p.pageIndex}"
                    if (recognized.isNotEmpty()) {
                        ocrTextByKey[key] = recognized
                    }
                    val pdfWords = res.words.map { w ->
                        com.notebelle.engine.pdf.PdfDocumentHandle.PdfWord(w.text, w.x, w.y, w.w, w.h)
                    }
                    if (pdfWords.isNotEmpty()) {
                        ocrWordCache[key] = pdfWords
                        persistOcrWords(docId, key, pdfWords)
                    }
                    return recognized.length to pdfWords.size
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
            }
            is ObjectPayload.ImagePayload -> {
                val file = runCatching { store.assets.file(docId, p.assetId) }.getOrNull() ?: return 0 to 0
                val bmp = decodeImageWithExifForOcr(file) ?: return 0 to 0
                try {
                    val res = runCatching { ocrProvider.recognize(bmp, options) }.getOrNull() ?: return 0 to 0
                    val recognized = res.text.trim()
                    val key = "img:${p.assetId}"
                    if (recognized.isNotEmpty()) {
                        ocrTextByKey[key] = recognized
                    }
                    val pdfWords = res.words.map { w ->
                        com.notebelle.engine.pdf.PdfDocumentHandle.PdfWord(w.text, w.x, w.y, w.w, w.h)
                    }
                    if (pdfWords.isNotEmpty()) {
                        ocrWordCache[key] = pdfWords
                        persistOcrWords(docId, key, pdfWords)
                    }
                    return recognized.length to pdfWords.size
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
            }
            else -> return 0 to 0
        }
    }

    private fun decodeImageWithExifForOcr(file: java.io.File): android.graphics.Bitmap? {
        if (!file.exists()) return null
        val raw = runCatching { android.graphics.BitmapFactory.decodeFile(file.absolutePath) }.getOrNull() ?: return null
        val orientation = runCatching {
            android.media.ExifInterface(file.absolutePath).getAttributeInt(
                android.media.ExifInterface.TAG_ORIENTATION,
                android.media.ExifInterface.ORIENTATION_NORMAL,
            )
        }.getOrDefault(android.media.ExifInterface.ORIENTATION_NORMAL)
        val m = android.graphics.Matrix()
        when (orientation) {
            android.media.ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
            android.media.ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
            android.media.ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
            android.media.ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
            android.media.ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
            android.media.ExifInterface.ORIENTATION_TRANSPOSE -> { m.postRotate(90f); m.postScale(-1f, 1f) }
            android.media.ExifInterface.ORIENTATION_TRANSVERSE -> { m.postRotate(270f); m.postScale(-1f, 1f) }
            else -> return raw
        }
        return runCatching {
            val rotated = android.graphics.Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
            if (rotated !== raw) raw.recycle()
            rotated
        }.getOrDefault(raw)
    }

    private fun ocrWordsFile(docId: String, key: String): java.io.File {
        val dir = java.io.File(context.filesDir, "ocr_words").apply { mkdirs() }
        val safe = "${docId}_${key}".replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return java.io.File(dir, "$safe.tsv")
    }

    private fun persistOcrWords(
        docId: String,
        key: String,
        words: List<com.notebelle.engine.pdf.PdfDocumentHandle.PdfWord>,
    ) {
        runCatching {
            val sb = StringBuilder(words.size * 32)
            for (w in words) {
                val clean = w.text.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')
                sb.append(w.x).append('\t').append(w.y).append('\t')
                    .append(w.w).append('\t').append(w.h).append('\t')
                    .append(clean).append('\n')
            }
            ocrWordsFile(docId, key).writeText(sb.toString())
        }
    }

    private fun loadPersistedOcrWords(key: String): List<com.notebelle.engine.pdf.PdfDocumentHandle.PdfWord> {
        ocrWordCache[key]?.let { return it }
        val docId = documentId
        if (docId.isBlank()) return emptyList()
        val file = ocrWordsFile(docId, key)
        if (!file.exists()) return emptyList()
        val loaded = runCatching {
            file.readLines().mapNotNull { line ->
                val parts = line.split('\t', limit = 5)
                if (parts.size < 5) return@mapNotNull null
                val x = parts[0].toFloatOrNull() ?: return@mapNotNull null
                val y = parts[1].toFloatOrNull() ?: return@mapNotNull null
                val w = parts[2].toFloatOrNull() ?: return@mapNotNull null
                val h = parts[3].toFloatOrNull() ?: return@mapNotNull null
                val text = parts[4].trim()
                if (text.isEmpty()) return@mapNotNull null
                com.notebelle.engine.pdf.PdfDocumentHandle.PdfWord(text, x, y, w, h)
            }
        }.getOrDefault(emptyList())
        if (loaded.isNotEmpty()) ocrWordCache[key] = loaded
        return loaded
    }

    // ---- Fase 4B: Librerie personali VGnotes (.vglib) + .excalidrawlib v2 -----

    private val libraryStore by lazy {
        com.notebelle.feature.library.LibraryStore(java.io.File(context.filesDir, "vg_libraries"))
    }

    fun refreshLibrary() {
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) { libraryStore.listItems() }
            _libraryItems.value = loaded
        }
    }

    data class LibraryTextCustomization(
        val text: String,
        val fontSize: Float,
        val colorArgb: Int,
        val bold: Boolean,
        val italic: Boolean,
        val underline: Boolean,
        val alignment: com.notebelle.core.model.TextAlignment,
    )

    fun selectedSingleText(): ObjectPayload.TextPayload? {
        val sel = _uiState.value.selection
        if (sel.size != 1) return null
        syncCaches()
        val obj = objectsById[sel.first()] ?: return null
        return obj.payload as? ObjectPayload.TextPayload
    }

    fun saveSelectionToLibrary(
        name: String,
        category: String,
        textCustomization: LibraryTextCustomization? = null,
        recolorArgb: Int? = null,
        forceGroup: Boolean = false,
    ) {
        val sel = _uiState.value.selection
        if (sel.isEmpty()) return
        syncCaches()
        val baseObjs = sel.mapNotNull { objectsById[it] }
            .filter { it.payload !is ObjectPayload.PdfPagePayload }
        if (baseObjs.isEmpty()) return
        val groupUuid = if (forceGroup && baseObjs.size >= 2) UUID.randomUUID().toString() else null
        val rgb = recolorArgb?.and(0x00FFFFFF)
        val objs = baseObjs.map { obj ->
            var updated = obj
            if (textCustomization != null && baseObjs.size == 1 && updated.payload is ObjectPayload.TextPayload) {
                val tp = updated.payload as ObjectPayload.TextPayload
                val clampedSize = textCustomization.fontSize.coerceIn(
                    TextLayoutHelper.MIN_FONT_SIZE,
                    TextLayoutHelper.MAX_FONT_SIZE,
                )
                val (measuredW, measuredH) = TextLayoutHelper.measure(
                    text = textCustomization.text,
                    fontSize = clampedSize,
                    bold = textCustomization.bold,
                    italic = textCustomization.italic,
                    underline = textCustomization.underline,
                    alignment = textCustomization.alignment,
                    fixedWidth = tp.width.takeIf { it > TextLayoutHelper.MIN_TEXT_WIDTH },
                )
                updated = updated.copy(
                    payload = tp.copy(
                        text = textCustomization.text,
                        fontSize = clampedSize,
                        colorArgb = textCustomization.colorArgb,
                        width = measuredW,
                        height = measuredH,
                        bold = textCustomization.bold,
                        italic = textCustomization.italic,
                        underline = textCustomization.underline,
                        alignment = textCustomization.alignment,
                    ),
                )
            } else if (rgb != null) {
                updated = when (val p = updated.payload) {
                    is ObjectPayload.StrokePayload -> updated.copy(
                        payload = p.copy(
                            stroke = p.stroke.copy(
                                brush = p.stroke.brush.copy(colorArgb = rgb or (p.stroke.brush.colorArgb and 0xFF000000.toInt())),
                            ),
                        ),
                    )
                    is ObjectPayload.ShapePayload -> updated.copy(
                        payload = p.copy(
                            strokeColorArgb = rgb or (p.strokeColorArgb and 0xFF000000.toInt()),
                            fillColorArgb = p.fillColorArgb?.let { f -> rgb or (f and 0xFF000000.toInt()) },
                        ),
                    )
                    is ObjectPayload.TextPayload -> updated.copy(
                        payload = p.copy(colorArgb = rgb or (p.colorArgb and 0xFF000000.toInt())),
                    )
                    is ObjectPayload.ConnectorPayload -> updated.copy(
                        payload = p.copy(colorArgb = rgb or (p.colorArgb and 0xFF000000.toInt())),
                    )
                    is ObjectPayload.FramePayload -> updated.copy(
                        payload = p.copy(colorArgb = rgb or (p.colorArgb and 0xFF000000.toInt())),
                    )
                    is ObjectPayload.TapePayload -> updated.copy(
                        payload = p.copy(colorArgb = rgb or (p.colorArgb and 0xFF000000.toInt())),
                    )
                    else -> updated
                }
            }
            if (groupUuid != null) updated = updated.copy(groupId = groupUuid)
            updated
        }
        val docId = documentId
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                libraryStore.saveSelection(
                    name = name,
                    category = category,
                    objects = objs,
                    sourceDocumentId = docId,
                    sourceAssets = store.assets,
                )
            }
            _libraryItems.value = withContext(Dispatchers.IO) { libraryStore.listItems() }
            _userMessage.tryEmit(context.getString(R.string.library_saved_msg))
        }
    }

    fun savePdfTextToLibrary(
        name: String,
        category: String,
        textCustomization: LibraryTextCustomization,
    ) {
        val cleanText = textCustomization.text.trim()
        if (cleanText.isEmpty()) return
        val clampedSize = textCustomization.fontSize.coerceIn(
            TextLayoutHelper.MIN_FONT_SIZE,
            TextLayoutHelper.MAX_FONT_SIZE,
        )
        val (measuredW, measuredH) = TextLayoutHelper.measure(
            text = cleanText,
            fontSize = clampedSize,
            bold = textCustomization.bold,
            italic = textCustomization.italic,
            underline = textCustomization.underline,
            alignment = textCustomization.alignment,
            fixedWidth = TextLayoutHelper.DEFAULT_TEXT_BOX_WIDTH,
        )
        val textObj = SceneObject(
            id = UUID.randomUUID().toString(),
            payload = ObjectPayload.TextPayload(
                text = cleanText,
                fontSize = clampedSize,
                colorArgb = textCustomization.colorArgb,
                width = measuredW,
                height = measuredH,
                bold = textCustomization.bold,
                italic = textCustomization.italic,
                underline = textCustomization.underline,
                alignment = textCustomization.alignment,
            ),
            z = 1,
        )
        clearPdfTextSelection()
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                libraryStore.saveSelection(
                    name = name,
                    category = category,
                    objects = listOf(textObj),
                )
            }
            _libraryItems.value = withContext(Dispatchers.IO) { libraryStore.listItems() }
            _userMessage.tryEmit(context.getString(R.string.library_saved_msg))
        }
    }

    fun insertLibraryItem(item: com.notebelle.feature.library.LibraryItem) {
        val current = session ?: return
        if (!isActiveLayerWritable()) return
        val (cx, cy) = currentViewportWorldCenter()
        val baseZ = current.scene.value.objects.maxOfOrNull { it.z } ?: 0
        val layerId = _uiState.value.activeLayerId
        val docId = documentId
        viewModelScope.launch {
            val cloned = withContext(Dispatchers.IO) {
                libraryStore.instantiateForCanvas(
                    item = item,
                    centerX = cx,
                    centerY = cy,
                    baseZ = baseZ,
                    layerId = layerId,
                    targetDocumentId = docId,
                    targetAssets = store.assets,
                )
            }
            if (cloned.isNotEmpty()) {
                current.add(cloned)
                syncCaches()
                val clonedIds = cloned.map { o -> o.id }.toSet()
                _uiState.update {
                    it.copy(
                        tool = EditorTool.Select,
                        selectMode = SelectMode.ARROW,
                        subToolbarOpen = false,
                        penBoxPanelOpen = false,
                        selection = clonedIds,
                        selectionBounds = computeSelectionBounds(clonedIds, emptyMap()),
                    )
                }
                withContext(Dispatchers.IO) { libraryStore.markItemUsed(item.id) }
                _libraryItems.value = withContext(Dispatchers.IO) { libraryStore.listItems() }
            }
        }
    }

    fun deleteLibraryItem(item: com.notebelle.feature.library.LibraryItem) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { libraryStore.deleteItem(item.id) }
            _libraryItems.value = withContext(Dispatchers.IO) { libraryStore.listItems() }
        }
    }

    fun deleteLibraryCategory(category: String) {
        viewModelScope.launch {
            val removed = withContext(Dispatchers.IO) { libraryStore.deleteCategory(category) }
            _libraryItems.value = withContext(Dispatchers.IO) { libraryStore.listItems() }
            if (removed > 0) {
                _userMessage.tryEmit("Pacchetto \"$category\" eliminato ($removed elementi)")
            }
        }
    }

    fun exportLibraryToUri(uri: android.net.Uri) {
        viewModelScope.launch {
            val count = withContext(Dispatchers.IO) {
                runCatching {
                    val items = libraryStore.listItems()
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        libraryStore.exportVgLib(items, out)
                    } ?: 0
                }.getOrDefault(0)
            }
            _userMessage.tryEmit(
                if (count > 0) context.getString(R.string.library_export_done, count)
                else context.getString(R.string.export_error),
            )
        }
    }

    fun importLibraryFromUri(uri: android.net.Uri) {
        viewModelScope.launch {
            val importedCount = withContext(Dispatchers.IO) {
                runCatching {
                    val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching 0
                    val isZip = raw.size >= 2 && raw[0] == 0x50.toByte() && raw[1] == 0x4B.toByte()
                    val added = if (isZip) {
                        libraryStore.importVgLib(java.io.ByteArrayInputStream(raw))
                    } else {
                        val displayName = runCatching {
                            context.contentResolver.query(
                                uri,
                                arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                                null,
                                null,
                                null,
                            )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                        }.getOrNull() ?: uri.lastPathSegment
                        val packName = displayName
                            ?.substringAfterLast('/')
                            ?.substringBeforeLast('.')
                            ?.replace('-', ' ')
                            ?.replace('_', ' ')
                            ?.trim()
                            ?.takeIf { it.isNotBlank() }
                            ?.replaceFirstChar { it.uppercase() }
                            ?: "Excalidraw"
                        libraryStore.importExcalidrawLib(java.io.ByteArrayInputStream(raw), defaultCategory = packName)
                    }
                    added.size
                }.getOrDefault(0)
            }
            _libraryItems.value = withContext(Dispatchers.IO) { libraryStore.listItems() }
            _userMessage.tryEmit(
                if (importedCount > 0) context.getString(R.string.library_import_done, importedCount)
                else context.getString(R.string.library_import_empty),
            )
        }
    }

    // ---- Rendering viewport ---------------------------------------------------

    private fun computeVisibleLists(
        snap: SceneSnapshot,
        zoom: Float,
        panX: Float,
        panY: Float,
        vpW: Int,
        vpH: Int,
        density: Float,
        hiddenLayerIds: Set<String>,
    ): Pair<List<RenderStroke>, List<SceneObject>> {
        val scale = zoom * density
        // Unico passaggio con margine generoso (senza doppio pass warmMargin): evita
        // di svuotare e ricostruire i tratti sul bordo tra una query e la successiva.
        val marginPx = maxOf(VIEWPORT_MARGIN_PX * 1.5f, maxOf(vpW, vpH) * 0.75f)
        val cullMargin = marginPx / scale
        val base = Bounds(
            minX = -panX / scale - cullMargin,
            minY = -panY / scale - cullMargin,
            maxX = (vpW - panX) / scale + cullMargin,
            maxY = (vpH - panY) / scale + cullMargin,
        )
        val visible = snap.spatialIndex.query(base).filter { it.id in snap.objectsById }
        val layerVisible = visible.filter { it.layerId == null || it.layerId !in hiddenLayerIds }
        val renderStrokes = strokeCache.sync(layerVisible)
        val renderObjects = visibleObjects(layerVisible, snap.objectsById, checkLayerVisible = false)
        return renderStrokes to renderObjects
    }

    private suspend fun refreshVisible() {
        val state = _uiState.value
        if (viewportWidthPx == 0 || viewportHeightPx == 0 || screenDensity <= 0f) return
        val snap = sceneSnapshot
        val hiddenLayerIds = state.layers.filterNot { it.visible }.mapTo(HashSet()) { it.id }
        val (renderStrokes, renderObjects) = withContext(inkDispatcher) {
            computeVisibleLists(
                snap = snap,
                zoom = state.zoom,
                panX = state.panX,
                panY = state.panY,
                vpW = viewportWidthPx,
                vpH = viewportHeightPx,
                density = screenDensity,
                hiddenLayerIds = hiddenLayerIds,
            )
        }
        _uiState.update { it.copy(renderStrokes = renderStrokes, renderObjects = renderObjects) }
    }

    // Query sincrona sullo snapshot corrente per il fallback vettoriale di InkCanvas:
    // durante zoom-out/pan rapidi garantisce che i tratti dentro la viewport siano
    // subito disegnati fin dal primo frame senza attendere il ciclo async di refreshVisible.
    fun visibleStrokesFor(viewport: Bounds): List<RenderStroke> {
        val state = _uiState.value
        if (state.transformPreview.isNotEmpty() || state.objectPreview.isNotEmpty()) {
            return state.renderStrokes.filter { it.bounds.intersects(viewport) }
        }
        val liveSeq = session?.scene?.value?.lastSeq
        if (liveSeq != null && liveSeq != sceneSnapshot.seq) syncCaches()
        val snap = sceneSnapshot
        val hits = snap.spatialIndex.query(viewport)
        val result = ArrayList<RenderStroke>(hits.size)
        val seenIds = HashSet<String>(hits.size)
        for (obj in hits.sortedBy { it.z }) {
            if (obj.hidden || !isLayerVisible(obj)) continue
            val rs = strokeCache.getOrBuild(obj) ?: continue
            result.add(rs)
            seenIds.add(obj.id)
        }
        for (rs in state.renderStrokes) {
            if (rs.objectId !in snap.objectsById &&
                rs.objectId !in seenIds &&
                rs.bounds.intersects(viewport)
            ) {
                result.add(rs)
            }
        }
        return result
    }

    fun visibleObjectsFor(viewport: Bounds): List<SceneObject> {
        val state = _uiState.value
        if (state.transformPreview.isNotEmpty() || state.objectPreview.isNotEmpty()) {
            return state.renderObjects.sortedBy { it.z }
        }
        val liveSeq = session?.scene?.value?.lastSeq
        if (liveSeq != null && liveSeq != sceneSnapshot.seq) syncCaches()
        val snap = sceneSnapshot
        val hits = snap.spatialIndex.query(viewport)
        val base = visibleObjects(hits, snap.objectsById)
        val seenIds = base.mapTo(HashSet()) { it.id }
        val extras = state.renderObjects.filter { it.id !in snap.objectsById && it.id !in seenIds }
        return (if (extras.isEmpty()) base else base + extras).sortedBy { it.z }
    }

    // Oggetti non-inchiostro visibili + endpoint dei connettori (anche tratti):
    // il renderer deve poter risolvere le ancore dei connettori.
    private fun visibleObjects(
        visible: List<SceneObject>,
        byId: Map<String, SceneObject> = objectsById,
        checkLayerVisible: Boolean = true,
    ): List<SceneObject> {
        val objects = visible.filter {
            it.payload !is ObjectPayload.StrokePayload && !it.hidden && (!checkLayerVisible || isLayerVisible(it))
        }
        val endpoints = objects.flatMap { obj ->
            val payload = obj.payload
            if (payload is ObjectPayload.ConnectorPayload) {
                listOfNotNull(byId[payload.fromId], byId[payload.toId])
            } else {
                emptyList()
            }
        }
        return (objects + endpoints).distinctBy { it.id }
    }

    private fun isLayerVisible(obj: SceneObject): Boolean {
        val layerId = obj.layerId ?: return true
        return _uiState.value.layers.find { it.id == layerId }?.visible != false
    }

    private fun computeSelectionBounds(
        ids: Set<String>,
        preview: Map<String, AffineTransform>,
        objPreview: Map<String, SceneObject> = emptyMap(),
    ): Bounds? {
        if (ids.isEmpty()) return null
        // Risolvi TUTTI gli oggetti con preview/objPreview così anche i ConnectorPayload
        // nella selezione usano le coordinate spostate degli endpoint invece di quelle vecchie!
        val resolvedById = if (preview.isEmpty() && objPreview.isEmpty()) {
            objectsById
        } else {
            objectsById.mapValues { (k, v) ->
                objPreview[k] ?: preview[k]?.let { v.copy(transform = it) } ?: v
            }
        }
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        var found = false
        ids.forEach { id ->
            val resolved = resolvedById[id] ?: return@forEach
            val b = ObjectGeometry.boundsOf(resolved, resolvedById)
            found = true
            if (b.minX < minX) minX = b.minX
            if (b.minY < minY) minY = b.minY
            if (b.maxX > maxX) maxX = b.maxX
            if (b.maxY > maxY) maxY = b.maxY
        }
        return if (found) Bounds(minX, minY, maxX, maxY) else null
    }

    // --- Fase 5 (5B — Audio sync) ---

    fun setAudioPanelOpen(open: Boolean) {
        _uiState.update { it.copy(audioPanelOpen = open) }
    }

    fun setTranscriptPanelOpen(open: Boolean) {
        transcriptPanelOpenFlag = open
    }

    fun isAudioSyncSessionActive(): Boolean =
        transcriptPanelOpenFlag || _uiState.value.audioPanelOpen || audioPlayer.state.value.trackId != null

    fun refreshAudioTracks(docId: String = documentId) {
        if (docId.isBlank()) return
        viewModelScope.launch {
            val (loaded, transcripts) = withContext(Dispatchers.IO) {
                val list = store.audio.listTracks(docId)
                val map = buildMap {
                    list.forEach { t ->
                        store.audio.loadTranscript(docId, t.id)?.let { put(t.id, it) }
                    }
                }
                list to map
            }
            if (docId == documentId) {
                _audioTracks.value = loaded
                _audioTranscripts.value = transcripts
            }
            // Assicura che le trascrizioni già presenti sul documento siano indicizzate in FTS5
            withContext(Dispatchers.IO) {
                loaded.forEach { track ->
                    val tr = transcripts[track.id] ?: return@forEach
                    val text = tr.segments.joinToString("\n") { it.text.trim() }.trim()
                    if (text.isNotEmpty()) {
                        orgRepo.indexDocumentTranscript(docId, track.id, track.title, text)
                    }
                }
            }
        }
    }

    fun setAudioStrokeHighlightEnabled(enabled: Boolean) {
        _uiState.update { it.copy(audioStrokeHighlightEnabled = enabled) }
        viewModelScope.launch { prefs.setAudioStrokeHighlightEnabled(enabled) }
    }

    fun setAudioWhisperModel(model: com.notebelle.core.model.WhisperModelOption) {
        _audioWhisperModel.value = model
        viewModelScope.launch { prefs.setAudioWhisperModelId(model.id) }
    }

    fun transcribeAudioTrack(
        trackId: String,
        model: com.notebelle.core.model.WhisperModelOption = _audioWhisperModel.value,
        language: com.notebelle.core.model.TranscriptLanguage = _audioTranscriptLanguage.value,
    ) {
        if (documentId.isBlank()) return
        val track = _audioTracks.value.firstOrNull { it.id == trackId }
            ?: store.audio.listTracks(documentId).firstOrNull { it.id == trackId }
            ?: return
        val file = store.audio.trackFile(documentId, track.fileName)
        com.notebelle.feature.editor.audio.AudioTranscriptionService.start(
            context = context,
            documentId = documentId,
            trackId = trackId,
            trackTitle = track.title,
            audioFile = file,
            model = model,
            language = language,
        )
    }

    fun cancelAudioTranscription() {
        com.notebelle.feature.editor.audio.AudioTranscriptionService.cancel(context)
    }

    fun updateTranscriptSegment(trackId: String, segmentId: String, newText: String) {
        if (documentId.isBlank()) return
        val docId = documentId
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                store.audio.updateTranscriptSegment(docId, trackId, segmentId, newText)
            }
            if (updated != null && docId == documentId) {
                _audioTranscripts.update { it + (trackId to updated) }
            }
            if (updated != null) {
                val trackTitle = _audioTracks.value.firstOrNull { it.id == trackId }?.title.orEmpty()
                val text = updated.segments.joinToString("\n") { it.text.trim() }.trim()
                orgRepo.indexDocumentTranscript(docId, trackId, trackTitle, text)
            }
        }
    }

    fun replaceInTranscript(
        trackId: String,
        find: String,
        replaceWith: String,
        ignoreCase: Boolean = true,
        onResult: (Int) -> Unit = {},
    ) {
        if (documentId.isBlank() || find.isEmpty()) {
            onResult(0)
            return
        }
        val docId = documentId
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                store.audio.replaceInTranscript(docId, trackId, find, replaceWith, ignoreCase)
            }
            if (res != null && docId == documentId) {
                if (res.second > 0) {
                    _audioTranscripts.update { it + (trackId to res.first) }
                    val trackTitle = _audioTracks.value.firstOrNull { it.id == trackId }?.title.orEmpty()
                    val text = res.first.segments.joinToString("\n") { it.text.trim() }.trim()
                    orgRepo.indexDocumentTranscript(docId, trackId, trackTitle, text)
                }
                onResult(res.second)
            } else {
                onResult(0)
            }
        }
    }

    fun insertTextAtViewportCenter(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val st = _uiState.value
        val k = (st.zoom * screenDensity).coerceAtLeast(0.1f)
        val cx = if (viewportWidthPx > 0) (viewportWidthPx * 0.5f - st.panX) / k else 120f
        val cy = if (viewportHeightPx > 0) (viewportHeightPx * 0.5f - st.panY) / k else 160f
        addTextAt(worldX = cx - 120f, worldY = cy - 20f, text = clean, boxWidth = 280f)
        _userMessage.tryEmit(l10nText("Testo inserito nella nota", "Text inserted into note"))
    }

    fun startAudioRecording(title: String = "") {
        if (documentId.isBlank()) return
        audioPlayer.stop()
        if (!transcriptPanelOpenFlag) {
            _uiState.update { it.copy(audioPanelOpen = true) }
        }
        val resolvedTitle = title.trim().ifBlank {
            val stamp = java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.ITALY).format(java.util.Date())
            val docLabel = _uiState.value.documentTitle.trim().take(28)
            if (docLabel.isNotBlank()) "$docLabel · $stamp" else "Lezione $stamp"
        }
        com.notebelle.feature.editor.audio.AudioRecordingService.start(
            context = context,
            documentId = documentId,
            quality = audioQualitySetting,
            title = resolvedTitle,
            voiceCleanup = audioVoiceCleanupSetting,
            tapFilter = audioTapFilterSetting,
            noiseGate = audioNoiseGateSetting,
        )
    }

    fun importAudioFile(uri: Uri, onImported: (com.notebelle.core.model.AudioTrackMeta) -> Unit = {}) {
        if (documentId.isBlank()) return
        val docId = documentId
        viewModelScope.launch {
            val imported = withContext(Dispatchers.IO) {
                runCatching {
                    val cr = context.contentResolver
                    var displayName: String? = null
                    cr.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                        if (c.moveToFirst()) displayName = c.getString(0)
                    }
                    val rawExt = displayName?.substringAfterLast('.', "")?.lowercase(java.util.Locale.ROOT).orEmpty()
                    val mime = cr.getType(uri).orEmpty().lowercase(java.util.Locale.ROOT)
                    val ext = when {
                        rawExt in setOf("m4a", "mp3", "wav", "ogg", "aac", "opus", "flac", "3gp") -> rawExt
                        mime.contains("mpeg") || mime.contains("mp3") -> "mp3"
                        mime.contains("wav") -> "wav"
                        mime.contains("ogg") || mime.contains("opus") -> "ogg"
                        mime.contains("flac") -> "flac"
                        else -> "m4a"
                    }
                    val trackId = java.util.UUID.randomUUID().toString()
                    val fileName = "$trackId.$ext"
                    val dir = store.audio.audioDir(docId).apply { mkdirs() }
                    val target = java.io.File(dir, fileName)
                    cr.openInputStream(uri)?.use { input ->
                        target.outputStream().use { output -> input.copyTo(output, bufferSize = 64 * 1024) }
                    } ?: error(l10nText("Impossibile leggere il file audio selezionato", "Unable to read the selected audio file"))
                    if (!target.isFile || target.length() <= 0L) {
                        target.delete()
                        error("File audio vuoto")
                    }
                    var durationMs = 0L
                    var bitrateBps = audioQualitySetting.bitrateBps
                    val mmr = android.media.MediaMetadataRetriever()
                    try {
                        mmr.setDataSource(target.absolutePath)
                        durationMs = mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                        bitrateBps = mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull()
                            ?.coerceIn(32_000, 320_000) ?: bitrateBps
                    } catch (_: Throwable) {
                    } finally {
                        runCatching { mmr.release() }
                    }
                    val cleanTitle = displayName
                        ?.substringBeforeLast('.')
                        ?.trim()
                        ?.ifBlank { null }
                        ?: run {
                            val stamp = java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.ITALY).format(java.util.Date())
                            "Audio importato · $stamp"
                        }
                    val meta = com.notebelle.core.model.AudioTrackMeta(
                        id = trackId,
                        documentId = docId,
                        title = cleanTitle,
                        fileName = fileName,
                        durationMs = durationMs.coerceAtLeast(500L),
                        createdAtMs = System.currentTimeMillis(),
                        bitrateBps = bitrateBps,
                    )
                    store.audio.upsertTrack(meta)
                    meta
                }.getOrNull()
            }
            if (imported != null && docId == documentId) {
                refreshAudioTracks(docId)
                _userMessage.tryEmit("Audio importato: ${imported.title}")
                onImported(imported)
            } else {
                _userMessage.tryEmit(l10nText("Impossibile importare il file audio", "Unable to import audio file"))
            }
        }
    }

    fun toggleAudioRecordingPause() {
        val st = com.notebelle.feature.editor.audio.AudioRecordingService.state.value
        if (!st.isRecording) return
        if (st.isPaused) {
            com.notebelle.feature.editor.audio.AudioRecordingService.resume(context)
        } else {
            com.notebelle.feature.editor.audio.AudioRecordingService.pause(context)
        }
    }

    fun stopAudioRecording() {
        com.notebelle.feature.editor.audio.AudioRecordingService.stop(context)
        // Il pannello volante resta aperto (si riduce a icona compatta in AudioOverlayUi).
    }

    fun playAudioTrack(trackId: String, startMs: Long = 0L, focusPage: Boolean = true) {
        val track = _audioTracks.value.firstOrNull { it.id == trackId } ?: return
        val file = store.audio.trackFile(documentId, track.fileName)
        if (!file.exists()) {
            _userMessage.tryEmit(l10nText("File audio non trovato", "Audio file not found"))
            return
        }
        if (!transcriptPanelOpenFlag) {
            _uiState.update { it.copy(audioPanelOpen = true) }
        }
        audioPlayer.playTrack(file, track.id, track.title, startMs)
        if (focusPage && _uiState.value.audioStrokeHighlightEnabled) {
            focusPageForAudioTimestamp(trackId, startMs, force = false)
        }
    }

    /**
     * Scorre la nota sul punto/pagina in cui l'utente stava scrivendo al minutaggio [positionMs]
     * della traccia [trackId], evitando però movimenti inutili se il tratto è già visibile in viewport.
     */
    fun focusPageForAudioTimestamp(trackId: String, positionMs: Long, force: Boolean = false) {
        val curScene = session?.scene?.value ?: return
        var bestObj: SceneObject? = null
        var bestDelta = Long.MAX_VALUE
        for (obj in curScene.objects) {
            if (obj.hidden) continue
            val st = (obj.payload as? ObjectPayload.StrokePayload)?.stroke ?: continue
            if (st.audioRecordingId != trackId) continue
            val delta = kotlin.math.abs(st.audioOffsetMs - positionMs)
            if (delta <= 12_000L && delta < bestDelta) {
                bestDelta = delta
                bestObj = obj
            }
        }
        val target = bestObj ?: return
        val st = (target.payload as? ObjectPayload.StrokePayload)?.stroke ?: return
        if (st.points.isEmpty()) return
        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        for (p in st.points) {
            if (p.x < minX) minX = p.x
            if (p.x > maxX) maxX = p.x
            if (p.y < minY) minY = p.y
            if (p.y > maxY) maxY = p.y
        }
        val cx = target.transform.tx + (minX + maxX) * 0.5f
        val cy = target.transform.ty + (minY + maxY) * 0.5f
        val state = _uiState.value
        val k = (state.zoom * screenDensity).coerceAtLeast(1e-3f)
        val viewLeft = (0f - state.panX) / k
        val viewRight = (viewportWidthPx - state.panX) / k
        val viewTop = (0f - state.panY) / k
        val viewBottom = (viewportHeightPx - state.panY) / k
        val marginX = (viewRight - viewLeft) * 0.08f
        val marginY = (viewBottom - viewTop) * 0.08f
        val alreadyVisible = cx in (viewLeft + marginX)..(viewRight - marginX) &&
            cy in (viewTop + marginY)..(viewBottom - marginY)
        if (force || !alreadyVisible) {
            jumpToWorld(cx, cy)
        }
    }

    fun toggleAudioPlayPause() {
        audioPlayer.togglePlayPause()
    }

    fun seekAudioTo(ms: Long) {
        audioPlayer.seekTo(ms)
    }

    fun seekAudioBy(deltaMs: Long) {
        audioPlayer.seekBy(deltaMs)
    }

    fun setAudioSpeed(speed: Float) {
        audioPlayer.setSpeed(speed)
    }

    fun renameAudioTrack(trackId: String, newTitle: String) {
        if (documentId.isBlank()) return
        val docId = documentId
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) { store.audio.renameTrack(docId, trackId, newTitle) }
            _audioTracks.value = updated
            updated.firstOrNull { it.id == trackId }?.let { meta ->
                audioPlayer.updateLoadedTrackTitle(meta.id, meta.title)
                _audioTranscripts.value[meta.id]?.let { tr ->
                    val text = tr.segments.joinToString("\n") { s -> s.text.trim() }.trim()
                    if (text.isNotEmpty()) orgRepo.indexDocumentTranscript(docId, meta.id, meta.title, text)
                }
            }
        }
    }

    /** Prepara la traccia in pausa al timestamp cercato (apertura da Ricerca Globale), pronta per il Play 1-tap. */
    fun prepareAudioTrack(trackId: String, startMs: Long = 0L) {
        val track = _audioTracks.value.firstOrNull { it.id == trackId } ?: return
        val file = store.audio.trackFile(documentId, track.fileName)
        if (!file.exists()) return
        audioPlayer.prepareTrack(file, track.id, track.title, startMs)
    }

    fun deleteAudioTrack(trackId: String) {
        if (documentId.isBlank()) return
        if (audioPlayer.state.value.trackId == trackId) {
            audioPlayer.stop()
        }
        val docId = documentId
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) { store.audio.deleteTrack(docId, trackId) }
            orgRepo.deleteDocumentTranscriptIndex(docId, trackId)
            _audioTracks.value = updated
            _userMessage.tryEmit(l10nText("Registrazione eliminata", "Recording deleted"))
        }
    }

    fun setFingerDrawingEnabled(enabled: Boolean) {
        _uiState.update { it.copy(fingerDrawingEnabled = enabled) }
        viewModelScope.launch { prefs.setFingerDrawingEnabled(enabled) }
    }

    fun addQuickAudioMarker(trackId: String, positionMs: Long) {
        val label = "Segnalibro ${formatAudioClock(positionMs)}"
        addAudioMarker(trackId, positionMs, label)
    }

    fun addAudioMarker(trackId: String, positionMs: Long, label: String) {
        if (documentId.isBlank() || trackId.isBlank()) return
        val docId = documentId
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                store.audio.addMarker(docId, trackId, positionMs, label)
            }
            _audioTracks.value = updated
            _userMessage.tryEmit("Segnalibro audio aggiunto")
        }
    }

    fun renameAudioMarker(trackId: String, markerId: String, newLabel: String) {
        if (documentId.isBlank()) return
        val docId = documentId
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                store.audio.renameMarker(docId, trackId, markerId, newLabel)
            }
            _audioTracks.value = updated
        }
    }

    fun deleteAudioMarker(trackId: String, markerId: String) {
        if (documentId.isBlank()) return
        val docId = documentId
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) { store.audio.deleteMarker(docId, trackId, markerId) }
            _audioTracks.value = updated
        }
    }

    fun audioTrackFile(track: com.notebelle.core.model.AudioTrackMeta): java.io.File =
        store.audio.trackFile(documentId, track.fileName)

    /** Ritorna (trackId, offsetMs) se la selezione contiene un tratto collegato a una registrazione audio. */
    fun selectionAudioTarget(): Pair<String, Long>? {
        val sel = _uiState.value.selection
        if (sel.isEmpty()) return null
        syncCaches()
        for (id in sel) {
            val st = (objectsById[id]?.payload as? ObjectPayload.StrokePayload)?.stroke ?: continue
            val recId = st.audioRecordingId ?: continue
            if (_audioTracks.value.any { it.id == recId }) {
                return recId to st.audioOffsetMs
            }
        }
        return null
    }

    /** Tap-su-tratto → salta al millisecondo esatto della registrazione audio collegata. */
    fun seekAudioForStrokeAt(worldX: Float, worldY: Float): Boolean {
        if (_audioTracks.value.isEmpty()) return false
        syncCaches()
        val radius = (18f / (_uiState.value.zoom.coerceAtLeast(0.25f))).coerceIn(8f, 48f)
        val candidates = spatialIndex.query(Bounds(worldX - radius, worldY - radius, worldX + radius, worldY + radius))
            .filter { !it.hidden && isLayerVisible(it) && it.payload is ObjectPayload.StrokePayload }
            .sortedByDescending { it.z }
        for (obj in candidates) {
            val st = (obj.payload as? ObjectPayload.StrokePayload)?.stroke ?: continue
            val recId = st.audioRecordingId ?: continue
            if (_audioTracks.value.none { it.id == recId }) continue
            if (ObjectGeometry.hitTest(obj, worldX, worldY, radius, objectsById, filledInterior = false)) {
                playAudioTrack(recId, st.audioOffsetMs, focusPage = false)
                val sec = (st.audioOffsetMs.coerceAtLeast(0L) / 1000L).toInt()
                val stamp = String.format(java.util.Locale.US, "%02d:%02d", sec / 60, sec % 60)
                _userMessage.tryEmit("Audio → $stamp")
                return true
            }
        }
        return false
    }

    // ---- Fase 9A: AI Studio (Gemini / OpenRouter / OpenAI-compat + Vision + stato per nota) ----

    enum class AiContextScope(private val itLabel: String, private val enLabel: String) {
        CURRENT_PAGE("Pagina attuale", "Current page"),
        PAGE_RANGE("Intervallo pagine", "Page range"),
        WHOLE_NOTE("Tutta la nota", "Whole note"),
        TRANSCRIPT_ONLY("Trascrizione", "Transcript"),
        SELECTION("Selezione", "Selection"),
        ;

        val label: String get() = l10nText(itLabel, enLabel)
    }

    private fun aiDocDir(docId: String = documentId): java.io.File =
        java.io.File(context.filesDir, "store/documents/$docId")

    private fun loadAiNoteState(docId: String) {
        aiJob?.cancel()
        _aiBusy.value = false
        _aiError.value = null
        _aiVisionNotice.value = null
        _aiStreamingText.value = ""
        activeStreamingSessionId = null
        _aiNoteState.value = com.notebelle.core.data.ai.AiNoteStudioState()
        if (docId.isBlank()) return
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                com.notebelle.core.data.ai.AiNoteStateStore.load(aiDocDir(docId))
            }
            if (docId == documentId) {
                _aiNoteState.value = loaded
            }
        }
    }

    private fun persistAiNoteState(docId: String, next: com.notebelle.core.data.ai.AiNoteStudioState) {
        _aiNoteState.value = next
        if (docId.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            com.notebelle.core.data.ai.AiNoteStateStore.save(aiDocDir(docId), next)
        }
    }

    fun acceptAiConsent() {
        viewModelScope.launch {
            prefs.setAiConsentAccepted(true)
        }
    }

    fun clearAiError() {
        _aiError.value = null
    }

    fun refreshAiModels(force: Boolean = false) {
        val cfg = _aiConfig.value
        val cacheKey = "${cfg.provider.id}|${cfg.effectiveBaseUrl}|${cfg.apiKey.isNotBlank()}"
        if (!force && aiModelsLoadedForKey == cacheKey && _aiDiscoveredModels.value.isNotEmpty()) return
        if (!force) {
            com.notebelle.core.data.ai.AiStudioClient.getCachedModels(cfg)?.let { cached ->
                aiModelsLoadedForKey = cacheKey
                _aiDiscoveredModels.value = cached
                _aiModelsError.value = null
                return
            }
        }
        viewModelScope.launch {
            _aiModelsLoading.value = true
            _aiModelsError.value = null
            val res = com.notebelle.core.data.ai.AiStudioClient.fetchModels(cfg, forceRefresh = force)
            _aiModelsLoading.value = false
            res.onSuccess { list ->
                aiModelsLoadedForKey = cacheKey
                _aiDiscoveredModels.value = list
            }.onFailure { err ->
                _aiModelsError.value = err.message ?: l10nText("Impossibile caricare i modelli dall'API", "Unable to load models from API")
            }
        }
    }

    fun stopAiGeneration() {
        aiJob?.cancel()
        aiJob = null
        val partial = _aiStreamingText.value.trim()
        val sessId = activeStreamingSessionId
        _aiStreamingText.value = ""
        activeStreamingSessionId = null
        _aiBusy.value = false
        if (partial.isNotEmpty() && !sessId.isNullOrBlank()) {
            val docId = documentId
            val latest = _aiNoteState.value
            val sessions = latest.normalizedSessions()
            val target = sessions.firstOrNull { it.id == sessId }
            if (target != null) {
                val aiMsg = com.notebelle.core.data.ai.AiChatMessage(role = "assistant", content = partial)
                val updated = target.copy(
                    messages = target.messages + aiMsg,
                    updatedAtMs = System.currentTimeMillis(),
                )
                persistAiNoteState(
                    docId,
                    latest.copy(
                        chatMessages = emptyList(),
                        chatSessions = listOf(updated) + sessions.filterNot { it.id == updated.id },
                        activeChatSessionId = updated.id,
                    ),
                )
            }
        }
    }

    fun switchAiModel(modelId: String, supportsVision: Boolean) {
        val clean = modelId.trim()
        if (clean.isEmpty()) return
        val cfg = _aiConfig.value
        viewModelScope.launch {
            prefs.saveAiStudioConfig(
                provider = cfg.provider.id,
                model = clean,
                customBaseUrl = cfg.customBaseUrl,
                encryptedApiKey = null,
                supportsVision = supportsVision,
            )
        }
    }

    fun selectAiChatService(service: com.notebelle.core.data.ai.AiWebServicePref) {
        viewModelScope.launch {
            prefs.setAiWebService(service.id)
        }
    }

    fun createNewAiChatSession() {
        val docId = documentId
        val cur = _aiNoteState.value
        val existing = cur.normalizedSessions()
        val newSession = com.notebelle.core.data.ai.AiChatSession(
            id = UUID.randomUUID().toString(),
            title = l10nText("Nuova chat", "New chat"),
            messages = emptyList(),
            updatedAtMs = System.currentTimeMillis(),
        )
        persistAiNoteState(
            docId,
            cur.copy(
                chatMessages = emptyList(),
                chatSessions = listOf(newSession) + existing,
                activeChatSessionId = newSession.id,
            ),
        )
    }

    fun selectAiChatSession(sessionId: String) {
        val docId = documentId
        val cur = _aiNoteState.value
        val sessions = cur.normalizedSessions()
        if (sessions.none { it.id == sessionId }) return
        persistAiNoteState(
            docId,
            cur.copy(
                chatMessages = emptyList(),
                chatSessions = sessions,
                activeChatSessionId = sessionId,
            ),
        )
    }

    fun deleteAiChatSession(sessionId: String) {
        val docId = documentId
        val cur = _aiNoteState.value
        val remaining = cur.normalizedSessions().filterNot { it.id == sessionId }
        val nextActive = if (cur.activeChatSessionId == sessionId) {
            remaining.firstOrNull()?.id.orEmpty()
        } else {
            cur.activeChatSessionId
        }
        persistAiNoteState(
            docId,
            cur.copy(
                chatMessages = emptyList(),
                chatSessions = remaining,
                activeChatSessionId = nextActive,
            ),
        )
    }

    fun clearAiChat() {
        val docId = documentId
        val cur = _aiNoteState.value
        val active = cur.activeSession() ?: return
        deleteAiChatSession(active.id)
    }

    fun clearAiNoteState() {
        val docId = documentId
        _aiNoteState.value = com.notebelle.core.data.ai.AiNoteStudioState()
        viewModelScope.launch(Dispatchers.IO) {
            com.notebelle.core.data.ai.AiNoteStateStore.clear(aiDocDir(docId))
        }
    }

    fun selectAiQuizOption(questionIndex: Int, optionIndex: Int) {
        val docId = documentId
        val cur = _aiNoteState.value
        if (questionIndex !in cur.quiz.indices) return
        val updated = cur.quiz.mapIndexed { idx, q ->
            if (idx == questionIndex) q.copy(selectedIndex = optionIndex) else q
        }
        persistAiNoteState(docId, cur.copy(quiz = updated))
    }

    fun retryAiQuizWrongOnly() {
        val docId = documentId
        val cur = _aiNoteState.value
        val wrong = cur.quiz.filter { it.selectedIndex >= 0 && it.selectedIndex != it.correctIndex }
            .map { it.copy(selectedIndex = -1) }
        if (wrong.isEmpty()) return
        persistAiNoteState(docId, cur.copy(quiz = wrong))
    }

    fun resetAiQuizAnswers() {
        val docId = documentId
        val cur = _aiNoteState.value
        if (cur.quiz.isEmpty()) return
        persistAiNoteState(docId, cur.copy(quiz = cur.quiz.map { it.copy(selectedIndex = -1) }))
    }

    /** Restituisce `(paginaCorrente1Based, totalePagine)` per lo selettore ambito AI. */
    fun currentPageNumberAndTotal(): Pair<Int, Int> {
        val st = _uiState.value
        val setup = st.pageSetup
        if (st.canvasType != CanvasType.PAGED || setup == null) return 1 to 1
        val total = st.pageCount.coerceAtLeast(1)
        val step = (setup.height + setup.gap).coerceAtLeast(1f)
        val k = (st.zoom * screenDensity).coerceAtLeast(1e-3f)
        val cy = (viewportHeightPx * 0.5f - st.panY) / k
        val page = ((cy.coerceAtLeast(0f) / step).toInt() + 1).coerceIn(1, total)
        return page to total
    }

    /**
     * Estrae il contesto testuale della nota secondo l'ambito scelto dall'utente
     * (testo digitato, formule LaTeX, tabelle, cornici, testo PDF con cache disco, HWR cached, trascrizioni audio).
     */
    suspend fun extractAiContextText(
        scope: AiContextScope,
        fromPage: Int = 1,
        toPage: Int = 1,
    ): String = withContext(Dispatchers.IO) {
        val docId = documentId
        val scene = session?.scene?.value ?: return@withContext ""
        val byId = scene.objects.associateBy { it.id }
        val docDir = aiDocDir(docId)

        if (scope == AiContextScope.TRANSCRIPT_ONLY) {
            return@withContext buildTranscriptContextText(docId)
        }

        if (scope == AiContextScope.SELECTION) {
            val pdfSel = _uiState.value.pdfTextSelection?.selectedText?.trim().orEmpty()
            val selIds = _uiState.value.selection
            val selBounds = _uiState.value.selectionBounds
            return@withContext buildString {
                if (pdfSel.isNotEmpty()) append(pdfSel).append("\n\n")
                for (id in selIds) {
                    val obj = byId[id] ?: continue
                    appendObjectText(obj, docId, docDir)
                }
                if (selBounds != null) {
                    val boxes = com.notebelle.recognition.ocr.HandwritingRecognizer.loadLineBoxes(docDir)
                    val matchingHwr = boxes.filter { b ->
                        b.maxX >= selBounds.minX && b.minX <= selBounds.maxX &&
                            b.maxY >= selBounds.minY && b.minY <= selBounds.maxY
                    }
                    if (matchingHwr.isNotEmpty()) {
                        append(matchingHwr.joinToString("\n") { it.text }).append('\n')
                    }
                }
            }.trim()
        }

        val pageSetup = scene.pageSetup
        val isPaged = scene.canvasType == CanvasType.PAGED && pageSetup != null
        val step = if (isPaged && pageSetup != null) (pageSetup.height + pageSetup.gap).coerceAtLeast(1f) else 0f

        val (minPage, maxPage) = when (scope) {
            AiContextScope.CURRENT_PAGE -> {
                val (cur, _) = currentPageNumberAndTotal()
                cur to cur
            }
            AiContextScope.PAGE_RANGE -> {
                val a = fromPage.coerceAtLeast(1)
                val b = toPage.coerceAtLeast(a)
                a to b
            }
            else -> 1 to Int.MAX_VALUE
        }

        fun inSelectedPages(bounds: Bounds): Boolean {
            if (!isPaged || scope == AiContextScope.WHOLE_NOTE) return true
            val cy = ((bounds.minY + bounds.maxY) * 0.5f).coerceAtLeast(0f)
            val pNum = (cy / step).toInt() + 1
            return pNum in minPage..maxPage
        }

        // Precarica eventuali cache disco testo PDF
        val pdfDiskMaps = HashMap<String, Map<Int, String>>()
        val sortedObjs = scene.objects
            .filter { !it.hidden }
            .sortedWith(compareBy<SceneObject> { ObjectGeometry.boundsOf(it, byId).minY }.thenBy { ObjectGeometry.boundsOf(it, byId).minX })

        buildString {
            for (obj in sortedObjs) {
                val b = ObjectGeometry.boundsOf(obj, byId)
                if (!inSelectedPages(b)) continue
                when (val p = obj.payload) {
                    is ObjectPayload.PdfPagePayload -> {
                        val diskMap = pdfDiskMaps.getOrPut(p.assetId) {
                            val file = runCatching { store.assets.file(docId, p.assetId) }.getOrNull()
                            if (file != null && file.exists()) {
                                com.notebelle.engine.pdf.PdfPageTextDiskCache.load(docDir, p.assetId, file).orEmpty()
                            } else emptyMap()
                        }
                        val txt = diskMap[p.pageIndex] ?: pdfPageText(p.assetId, p.pageIndex)
                        val ocr = ocrTextByKey["pdf:${p.assetId}:${p.pageIndex}"].orEmpty()
                        val merged = (txt + "\n" + ocr).trim()
                        if (merged.isNotEmpty()) {
                            append("[Pagina PDF ${p.pageIndex + 1}]\n").append(merged).append("\n\n")
                        }
                    }
                    else -> appendObjectText(obj, docId, docDir)
                }
            }

            // Testo scritto a mano riconosciuto (HWR cached) nell'intervallo scelto
            val hwrBoxes = com.notebelle.recognition.ocr.HandwritingRecognizer.loadLineBoxes(docDir)
                .filter { box -> inSelectedPages(Bounds(box.minX, box.minY, box.maxX, box.maxY)) }
            if (hwrBoxes.isNotEmpty()) {
                append("[Appunti scritti a mano]\n")
                append(hwrBoxes.joinToString("\n") { it.text }).append("\n\n")
            }

            // Su "Tutta la nota" include anche le eventuali trascrizioni audio
            if (scope == AiContextScope.WHOLE_NOTE) {
                val trTxt = buildTranscriptContextText(docId)
                if (trTxt.isNotEmpty()) {
                    append("[Trascrizione audio]\n").append(trTxt).append('\n')
                }
            }
        }.trim()
    }

    private fun StringBuilder.appendObjectText(obj: SceneObject, docId: String, docDir: java.io.File) {
        when (val p = obj.payload) {
            is ObjectPayload.TextPayload -> if (p.text.isNotBlank()) append(p.text.trim()).append("\n\n")
            is ObjectPayload.FormulaPayload -> if (p.latex.isNotBlank()) append("Formula LaTeX: $$${p.latex.trim()}$$\n")
            is ObjectPayload.TablePayload -> {
                val rows = (0 until p.rows).map { r ->
                    (0 until p.cols).joinToString(" | ") { c -> p.cells.getOrElse(r * p.cols + c) { "" }.trim() }
                }.filter { it.replace("|", "").isNotBlank() }
                if (rows.isNotEmpty()) append(rows.joinToString("\n")).append("\n\n")
            }
            is ObjectPayload.FramePayload -> if (p.title.isNotBlank()) append("# ${p.title.trim()}\n")
            is ObjectPayload.ImagePayload -> {
                val ocr = ocrTextByKey["img:${p.assetId}"].orEmpty().trim()
                if (ocr.isNotEmpty()) append("[Testo immagine]\n").append(ocr).append("\n\n")
            }
            else -> Unit
        }
    }

    private suspend fun buildTranscriptContextText(docId: String): String {
        val loadedMap = _audioTranscripts.value
        val tracks = _audioTracks.value
        return buildString {
            for (track in tracks) {
                val tr = loadedMap[track.id] ?: store.audio.loadTranscript(docId, track.id) ?: continue
                val txt = tr.segments.joinToString(" ") { it.text.trim() }.trim()
                if (txt.isNotEmpty()) {
                    append("${track.title}:\n").append(txt).append("\n\n")
                }
            }
        }.trim()
    }

    private suspend fun captureAiVisionJpeg(scope: AiContextScope): ByteArray? = withContext(Dispatchers.IO) {
        val scene = session?.scene?.value ?: return@withContext null
        val rawBmp: Bitmap? = when {
            scope == AiContextScope.SELECTION && _uiState.value.selectionBounds != null -> {
                captureRegionAsStickerBitmap(_uiState.value.selectionBounds!!, null)
            }
            scene.canvasType == CanvasType.PAGED && scene.pageSetup != null -> {
                val (curPage, _) = currentPageNumberAndTotal()
                val pages = com.notebelle.export.ScenePageRasterizer.computeExportPages(scene, setOf(curPage - 1))
                val spec = pages.firstOrNull() ?: return@withContext null
                com.notebelle.export.ScenePageRasterizer.rasterizePage(
                    scene = scene,
                    page = spec,
                    assets = store.assets,
                    pdfManager = pdfManager,
                    dpi = 120,
                    includeBackground = true,
                )
            }
            else -> {
                val st = _uiState.value
                val k = (st.zoom * screenDensity).coerceAtLeast(1e-3f)
                val x0 = -st.panX / k
                val y0 = -st.panY / k
                val x1 = (viewportWidthPx - st.panX) / k
                val y1 = (viewportHeightPx - st.panY) / k
                if (x1 > x0 + 20f && y1 > y0 + 20f) {
                    com.notebelle.export.ScenePageRasterizer.rasterizeRegion(
                        scene = scene,
                        bounds = Bounds(x0, y0, x1, y1),
                        assets = store.assets,
                        pdfManager = pdfManager,
                        maxSidePx = 1280,
                        includePaperBackground = true,
                    )
                } else null
            }
        }
        if (rawBmp == null || rawBmp.isRecycled) return@withContext null
        try {
            val maxDim = 1280
            val scale = minOf(1f, maxDim.toFloat() / maxOf(rawBmp.width, rawBmp.height).toFloat())
            val outBmp = if (scale < 0.99f) {
                Bitmap.createScaledBitmap(
                    rawBmp,
                    (rawBmp.width * scale).toInt().coerceAtLeast(1),
                    (rawBmp.height * scale).toInt().coerceAtLeast(1),
                    true,
                )
            } else rawBmp
            try {
                java.io.ByteArrayOutputStream().use { bos ->
                    outBmp.compress(Bitmap.CompressFormat.JPEG, 82, bos)
                    bos.toByteArray()
                }
            } finally {
                if (outBmp !== rawBmp && !outBmp.isRecycled) outBmp.recycle()
            }
        } finally {
            if (!rawBmp.isRecycled) rawBmp.recycle()
        }
    }

    fun runAiSummary(scope: AiContextScope, fromPage: Int, toPage: Int, attachImage: Boolean) {
        val docId = documentId
        val cfg = _aiConfig.value
        aiJob?.cancel()
        aiJob = viewModelScope.launch {
            _aiBusy.value = true
            _aiError.value = null
            _aiVisionNotice.value = null
            val ctxText = extractAiContextText(scope, fromPage, toPage)
            // Fallback automatico Vision per appunti scritti a mano/disegni se il modello supporta immagini
            val shouldCapture = cfg.supportsVision && (attachImage || ctxText.length < 40)
            val imgBytes = if (shouldCapture) captureAiVisionJpeg(scope) else null
            if (ctxText.isBlank() && imgBytes == null) {
                _aiBusy.value = false
                _aiError.value = if (!cfg.supportsVision) {
                    l10nText(
                        "Nessun testo trovato nell'ambito scelto e il modello corrente è solo testo (Vision non attiva).",
                        "No text found in the selected scope and the current model is text-only (Vision disabled).",
                    )
                } else {
                    l10nText(
                        "Nessun contenuto trovato nell'ambito scelto.",
                        "No content found in the selected scope.",
                    )
                }
                return@launch
            }
            val res = com.notebelle.core.data.ai.AiStudioClient.generateSummary(
                config = cfg,
                documentTitle = _uiState.value.documentTitle,
                contextText = ctxText,
                imageJpegBytes = imgBytes,
            )
            if (docId != documentId) return@launch
            _aiBusy.value = false
            res.onSuccess { out ->
                _aiVisionNotice.value = out.visionSkippedNotice
                persistAiNoteState(docId, _aiNoteState.value.copy(summary = out.text))
            }.onFailure { err ->
                _aiError.value = err.message ?: l10nText("Errore generazione riassunto", "Error generating summary")
            }
        }
    }

    fun runAiKeyPoints(scope: AiContextScope, fromPage: Int, toPage: Int, attachImage: Boolean) {
        val docId = documentId
        val cfg = _aiConfig.value
        aiJob?.cancel()
        aiJob = viewModelScope.launch {
            _aiBusy.value = true
            _aiError.value = null
            _aiVisionNotice.value = null
            val ctxText = extractAiContextText(scope, fromPage, toPage)
            val shouldCapture = cfg.supportsVision && (attachImage || ctxText.length < 40)
            val imgBytes = if (shouldCapture) captureAiVisionJpeg(scope) else null
            if (ctxText.isBlank() && imgBytes == null) {
                _aiBusy.value = false
                _aiError.value = l10nText("Nessun contenuto trovato nell'ambito scelto.", "No content found in the selected scope.")
                return@launch
            }
            val res = com.notebelle.core.data.ai.AiStudioClient.generateKeyPoints(
                config = cfg,
                documentTitle = _uiState.value.documentTitle,
                contextText = ctxText,
                imageJpegBytes = imgBytes,
            )
            if (docId != documentId) return@launch
            _aiBusy.value = false
            res.onSuccess { out ->
                _aiVisionNotice.value = out.visionSkippedNotice
                persistAiNoteState(docId, _aiNoteState.value.copy(keyPoints = out.text))
            }.onFailure { err ->
                _aiError.value = err.message ?: l10nText("Errore generazione schema", "Error generating outline")
            }
        }
    }

    fun runAiQuiz(scope: AiContextScope, fromPage: Int, toPage: Int, attachImage: Boolean, count: Int = 5) {
        val docId = documentId
        val cfg = _aiConfig.value
        aiJob?.cancel()
        aiJob = viewModelScope.launch {
            _aiBusy.value = true
            _aiError.value = null
            _aiVisionNotice.value = null
            val ctxText = extractAiContextText(scope, fromPage, toPage)
            val shouldCapture = cfg.supportsVision && (attachImage || ctxText.length < 40)
            val imgBytes = if (shouldCapture) captureAiVisionJpeg(scope) else null
            if (ctxText.isBlank() && imgBytes == null) {
                _aiBusy.value = false
                _aiError.value = l10nText("Nessun contenuto trovato nell'ambito scelto per generare il quiz.", "No content found in the selected scope to generate a quiz.")
                return@launch
            }
            val res = com.notebelle.core.data.ai.AiStudioClient.generateQuiz(
                config = cfg,
                documentTitle = _uiState.value.documentTitle,
                contextText = ctxText,
                questionCount = count,
                imageJpegBytes = imgBytes,
            )
            if (docId != documentId) return@launch
            _aiBusy.value = false
            res.onSuccess { (questions, notice) ->
                _aiVisionNotice.value = notice
                persistAiNoteState(docId, _aiNoteState.value.copy(quiz = questions))
            }.onFailure { err ->
                _aiError.value = err.message ?: l10nText("Errore generazione quiz", "Error generating quiz")
            }
        }
    }

    fun sendAiChat(
        scope: AiContextScope?,
        fromPage: Int,
        toPage: Int,
        attachImage: Boolean,
        question: String,
    ) {
        val cleanQ = question.trim()
        if (cleanQ.isEmpty()) return
        val docId = documentId
        val cfg = _aiConfig.value
        aiJob?.cancel()
        aiJob = viewModelScope.launch {
            _aiBusy.value = true
            _aiError.value = null
            _aiVisionNotice.value = null
            _aiStreamingText.value = ""

            val curState = _aiNoteState.value
            val existingSessions = curState.normalizedSessions().toMutableList()
            val activeSession = curState.activeSession() ?: com.notebelle.core.data.ai.AiChatSession(
                id = UUID.randomUUID().toString(),
                title = cleanQ.lineSequence().firstOrNull()?.trim()?.take(36).orEmpty().ifBlank { "Chat" },
                messages = emptyList(),
                updatedAtMs = System.currentTimeMillis(),
            ).also { existingSessions.add(0, it) }

            activeStreamingSessionId = activeSession.id
            val prevHistory = activeSession.messages
            val willSendImage = attachImage && cfg.supportsVision
            val userMsg = com.notebelle.core.data.ai.AiChatMessage(
                role = "user",
                content = cleanQ,
                hasImage = willSendImage,
            )
            val resolvedTitle = if (activeSession.messages.isEmpty() || activeSession.title == "Nuova chat" || activeSession.title == "New chat") {
                cleanQ.lineSequence().firstOrNull()?.trim()?.take(36).orEmpty().ifBlank { "Chat" }
            } else {
                activeSession.title
            }
            val updatedWithUser = activeSession.copy(
                title = resolvedTitle,
                messages = prevHistory + userMsg,
                updatedAtMs = System.currentTimeMillis(),
            )
            val listWithUser = listOf(updatedWithUser) + existingSessions.filterNot { it.id == activeSession.id }
            persistAiNoteState(
                docId,
                curState.copy(
                    chatMessages = emptyList(),
                    chatSessions = listWithUser,
                    activeChatSessionId = updatedWithUser.id,
                ),
            )

            val ctxText = if (scope != null) extractAiContextText(scope, fromPage, toPage) else ""
            val imgScope = scope ?: AiContextScope.CURRENT_PAGE
            val imgBytes = if (willSendImage) captureAiVisionJpeg(imgScope) else null
            val res = com.notebelle.core.data.ai.AiStudioClient.askChatStream(
                config = cfg,
                documentTitle = if (scope != null) _uiState.value.documentTitle else "",
                contextText = ctxText,
                history = prevHistory,
                userQuestion = cleanQ,
                imageJpegBytes = imgBytes,
                onDelta = { acc ->
                    if (docId == documentId) {
                        _aiStreamingText.value = acc
                    }
                },
            )
            if (docId != documentId) return@launch
            _aiStreamingText.value = ""
            activeStreamingSessionId = null
            _aiBusy.value = false
            res.onSuccess { out ->
                _aiVisionNotice.value = out.visionSkippedNotice
                val aiMsg = com.notebelle.core.data.ai.AiChatMessage(role = "assistant", content = out.text)
                val latest = _aiNoteState.value
                val latestSessions = latest.normalizedSessions()
                val target = latestSessions.firstOrNull { it.id == updatedWithUser.id } ?: updatedWithUser
                val finalSession = target.copy(
                    messages = target.messages + aiMsg,
                    updatedAtMs = System.currentTimeMillis(),
                )
                persistAiNoteState(
                    docId,
                    latest.copy(
                        chatMessages = emptyList(),
                        chatSessions = listOf(finalSession) + latestSessions.filterNot { it.id == finalSession.id },
                        activeChatSessionId = finalSession.id,
                    ),
                )
            }.onFailure { err ->
                if (err !is kotlinx.coroutines.CancellationException) {
                    _aiError.value = err.message ?: l10nText("Errore risposta AI", "AI response error")
                }
            }
        }
    }

    /** Inserisce l'output AI nella nota corrente come casella di testo editabile (con Undo completo). */
    fun insertAiTextIntoNote(header: String?, body: String) {
        val clean = body.trim()
        if (clean.isEmpty()) return
        val full = if (!header.isNullOrBlank()) "$header\n\n$clean" else clean
        val (cx, cy) = currentViewportWorldCenter()
        val fontSize = 16f
        val (boxW, rawH) = TextLayoutHelper.measure(full, fontSize, fixedWidth = 420f)
        val height = rawH.coerceAtLeast(48f)
        val current = session ?: return
        if (!isActiveLayerWritable()) return
        val baseZ = current.scene.value.objects.maxOfOrNull { it.z } ?: 0
        val obj = SceneObject(
            id = UUID.randomUUID().toString(),
            payload = ObjectPayload.TextPayload(
                text = full,
                fontSize = fontSize,
                colorArgb = _uiState.value.textColorArgb,
                width = boxW,
                height = height,
            ),
            transform = AffineTransform.translation(cx - boxW / 2f, cy - height / 2f),
            z = baseZ + 1,
            layerId = _uiState.value.activeLayerId,
        )
        current.add(listOf(obj))
        syncCaches()
        select(obj.id)
        _userMessage.tryEmit(l10nText("Testo AI inserito nella nota", "AI text inserted into note"))
    }

    override fun onCleared() {
        audioPlayer.release()
        onExit()
        ocrProvider.close()
        pdfWordCache.evictAll()
        pdfCache.clear(graceMs = 0L)
    }

    companion object {
        private const val VIEWPORT_MARGIN_PX = 512f
        private const val SELECTION_RADIUS_PX = 10f
        private const val TEXT_HIT_RADIUS_DP = 14f
        private const val DUPLICATE_OFFSET = 24f
        private const val PDF_PAGE_GAP = 24f
        private const val MIN_SCALE = 0.05f
        private const val MIN_SHAPE_DRAG = 4f
        private const val IMAGE_MAX_DISPLAY = 600f
        private const val TEXT_INDEX_DEBOUNCE_MS = 600L
        private const val HWR_INDEX_DEBOUNCE_MS = 5_500L
        const val RULER_HALF_WIDTH_DP = 28f
        const val RULER_SNAP_MARGIN_DP = 44f
    }
}