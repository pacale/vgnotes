package com.notebelle.feature.editor

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import android.widget.Toast
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import com.notebelle.core.designsystem.icons.NoteBelleIcons
import com.notebelle.core.designsystem.icons.VgLineIcons
import com.notebelle.core.designsystem.theme.VgTheme
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.LinkInfo
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.SceneObject
import com.notebelle.core.model.ShapeKind
import com.notebelle.core.model.Template
import com.notebelle.core.model.TextAlignment
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val PALETTE = listOf(
    0xFF000000.toInt(), 0xFFF5F5F7.toInt(), 0xFF434343.toInt(), 0xFF1B5FAA.toInt(), 0xFF0B8043.toInt(),
    0xFFD32F2F.toInt(), 0xFFE8A33D.toInt(), 0xFF7B1FA2.toInt(), 0xFF00ACC1.toInt(),
    0xFFFF7043.toInt(), 0xFF8D6E63.toInt(), 0xFFEC407A.toInt(), 0xFF9CCC65.toInt(),
)

private val TEXT_PALETTE = listOf(
    0xFF1A1A1A.toInt(), 0xFFF5F5F7.toInt(), 0xFF616161.toInt(), 0xFF1B5FAA.toInt(),
    0xFF2E7D32.toInt(), 0xFFD32F2F.toInt(), 0xFFE8A33D.toInt(), 0xFF7B1FA2.toInt(),
    0xFF00ACC1.toInt(), 0xFFFF7043.toInt(), 0xFF8D6E63.toInt(), 0xFFEC407A.toInt(),
)

private val TEXT_SIZE_STEPS = listOf(
    8f, 10f, 12f, 14f, 16f, 18f, 20f, 22f, 24f, 28f, 32f, 36f, 42f, 48f, 56f, 64f, 72f, 96f,
)

private fun stepFontSizeDown(current: Float): Float =
    TEXT_SIZE_STEPS.lastOrNull { it < current - 0.5f } ?: TEXT_SIZE_STEPS.first()

private fun stepFontSizeUp(current: Float): Float =
    TEXT_SIZE_STEPS.firstOrNull { it > current + 0.5f } ?: TEXT_SIZE_STEPS.last()

private data class EditingText(
    val worldX: Float,
    val worldY: Float,
    val editId: String?,
    val initial: String,
    val boxWidth: Float,
    val hasExplicitWidth: Boolean,
    val fontSize: Float,
    val colorArgb: Int,
    val bold: Boolean,
    val italic: Boolean,
    val underline: Boolean,
    val alignment: TextAlignment,
    val normalizeTransform: Boolean,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    state: EditorUiState,
    vm: EditorViewModel,
    onBack: () -> Unit,
    onOpenLink: (targetDocId: String, targetObjectId: String?, x: Float?, y: Float?) -> Unit = { _, _, _, _ -> },
    onOpenSettings: () -> Unit = {},
    splitViewConfig: SplitViewConfig? = null,
    onSplitViewClick: () -> Unit = {},
    audioPanelOpen: Boolean = false,
    onAudioToggle: () -> Unit = {},
    onOpenAudioTracksSheet: () -> Unit = {},
    audioOverlayContent: (@Composable androidx.compose.foundation.layout.BoxScope.() -> Unit)? = null,
    transcriptSplitPanel: (@Composable () -> Unit)? = null,
    transcriptPanelOnLeft: Boolean = false,
    transcriptSplitFraction: Float = 0.52f,
    onTranscriptSplitFractionChange: (Float) -> Unit = {},
    onCloseTranscriptPanel: () -> Unit = {},
    sessionOwnerDocId: String = state.documentId,
    openAiTranscriptNonce: Int = 0,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    var renameDialog by remember { mutableStateOf(false) }
    var backgroundDialog by remember { mutableStateOf(false) }
    var paperDialog by remember { mutableStateOf(false) }
    var savePresetDialog by remember { mutableStateOf(false) }
    var presetDialog by remember { mutableStateOf(false) }
    var layersDialog by remember { mutableStateOf(false) }
    var linksDialog by remember { mutableStateOf(false) }
    var versionsDialog by remember { mutableStateOf(false) }
    var bookmarksDialog by remember { mutableStateOf(false) }
    var exportDialog by remember { mutableStateOf(false) }
    var toolbarCustomizeDialog by remember { mutableStateOf(false) }
    var shapeMenuExpanded by remember { mutableStateOf(false) }
    var placementMenuExpanded by remember { mutableStateOf(false) }
    var editingText by remember { mutableStateOf<EditingText?>(null) }
    var imageTapWorld by remember { mutableStateOf(Offset.Zero) }
    var galleryPick by remember { mutableStateOf(false) }
    var linkSourceObjectId by remember { mutableStateOf<String?>(null) }
    var showPresentationExitDialog by remember { mutableStateOf(false) }
    var stickerPreview by remember { mutableStateOf<Pair<android.graphics.Bitmap, com.notebelle.core.model.Bounds>?>(null) }
    var showInsertFrameDialog by remember { mutableStateOf(false) }
    var showInsertTableDialog by remember { mutableStateOf(false) }
    var showInsertFormulaDialog by remember { mutableStateOf(false) }
    var showFramesNavDialog by remember { mutableStateOf(false) }
    var editingTableId by remember { mutableStateOf<String?>(null) }
    var renamingFrameId by remember { mutableStateOf<String?>(null) }
    var editingFormulaId by remember { mutableStateOf<String?>(null) }
    var aiSubToolbarOpen by remember { mutableStateOf(false) }
    var aiChatSessionActive by remember(sessionOwnerDocId) { mutableStateOf(false) }
    var aiChatVisible by remember(sessionOwnerDocId) { mutableStateOf(false) }
    var aiChatContextScope by remember { mutableStateOf<EditorViewModel.AiContextScope?>(EditorViewModel.AiContextScope.CURRENT_PAGE) }
    var aiAdvancedTool by remember { mutableStateOf<AiAdvancedTool?>(null) }
    var aiAdvancedScope by remember { mutableStateOf(EditorViewModel.AiContextScope.CURRENT_PAGE) }
    var aiPanelOnLeft by remember { mutableStateOf(false) }
    var aiCanvasSplitFraction by remember { androidx.compose.runtime.mutableFloatStateOf(0.50f) }
    val aiWebViewCache = remember(sessionOwnerDocId) { AiWebViewSessionCache() }
    val aiConfigForUi by vm.aiConfig.collectAsStateWithLifecycle()
    val audioTranscriptsForAi by vm.audioTranscripts.collectAsStateWithLifecycle()

    androidx.compose.runtime.DisposableEffect(sessionOwnerDocId) {
        onDispose { aiWebViewCache.destroyAll() }
    }
    // Chat AI e pannello Trascrizione sono mutuamente esclusivi (A3): aprire la Chat chiude la trascrizione
    LaunchedEffect(aiChatVisible) {
        if (aiChatVisible) {
            onCloseTranscriptPanel()
        }
    }
    // Se l'utente apre un'altra sub-toolbar strumento, il pannello Astucci o cambia strumento, chiude la sub-toolbar AI
    LaunchedEffect(state.subToolbarOpen, state.penBoxPanelOpen) {
        if (state.subToolbarOpen || state.penBoxPanelOpen) {
            aiSubToolbarOpen = false
        }
    }
    LaunchedEffect(state.tool) {
        aiSubToolbarOpen = false
    }
    LaunchedEffect(openAiTranscriptNonce) {
        if (openAiTranscriptNonce > 0) {
            aiAdvancedScope = EditorViewModel.AiContextScope.TRANSCRIPT_ONLY
            aiAdvancedTool = AiAdvancedTool.SUMMARY
        }
    }
    val uiScope = rememberCoroutineScope()
    val preview by vm.preview.collectAsStateWithLifecycle()
    val density = LocalDensity.current.density

    val requestExitPresentation: () -> Unit = {
        if (state.presentationTempStrokes.isNotEmpty()) {
            showPresentationExitDialog = true
        } else {
            vm.exitPresentationMode(saveTempAnnotations = false)
        }
    }

    // Modalità Presentazione (6C): schermo intero immersivo + schermo sempre acceso + intercetta Back
    androidx.activity.compose.BackHandler(enabled = state.presentationMode) {
        requestExitPresentation()
    }
    val hostViewForImmersive = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(state.presentationMode, hostViewForImmersive) {
        val window = run {
            var c: android.content.Context? = hostViewForImmersive.context
            var act: android.app.Activity? = null
            while (c is android.content.ContextWrapper) {
                if (c is android.app.Activity) { act = c; break }
                c = c.baseContext
            }
            act?.window
        }
        val controller = window?.let { androidx.core.view.WindowCompat.getInsetsController(it, hostViewForImmersive) }
        if (state.presentationMode && window != null && controller != null) {
            controller.systemBarsBehavior =
                androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            if (state.presentationMode && window != null && controller != null) {
                controller.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
                window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }

    // Photo Picker moderno di sistema (PickVisualMedia): su Android 13+ è il
    // componente nativo più veloce e asincrono, senza scansioni bloccanti del
    // MediaStore né l'apertura della galleria OEM. Il URI è letto subito da addImage.
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            if (galleryPick) vm.addImageAtCenter(uri) else vm.addImage(uri, imageTapWorld.x, imageTapWorld.y)
        }
        galleryPick = false
    }
    // Galleria one-shot: apre il picker e inserisce al centro, senza cambiare strumento.
    val openGallery: () -> Unit = {
        galleryPick = true
        imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }
    // M4a: import PDF (documento originale come asset) + indice/TOC navigabile.
    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importPdf(uri)
    }
    // Fase 3: SAF Export (PDF Vettoriale/Immagine, PNG, .nbdoc) + Scanner fotocamera → PDF.
    val screenContext = LocalContext.current
    var pendingPdfOptions by remember { mutableStateOf(com.notebelle.export.PdfExportOptions()) }
    var pendingPngIncludeBg by remember { mutableStateOf(true) }
    var pendingPngPages by remember { mutableStateOf<Set<Int>?>(null) }
    val stylusScreenPosRef = remember { arrayOfNulls<Offset>(1) }
    val exportPdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) vm.exportPdfToUri(uri, pendingPdfOptions)
    }
    val exportPngLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        if (uri != null) vm.exportPngToUri(uri, pendingPngIncludeBg, pendingPngPages)
    }
    val exportNbDocLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) vm.exportNbDocToUri(uri)
    }
    val importLibraryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importLibraryFromUri(uri)
    }
    val exportLibraryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) vm.exportLibraryToUri(uri)
    }
    var libraryDialog by remember { mutableStateOf(false) }
    var saveToLibraryDialog by remember { mutableStateOf(false) }
    var saveToLibraryPdfText by remember { mutableStateOf<String?>(null) }
    var pendingScanUri by remember { mutableStateOf<android.net.Uri?>(null) }
    val scanCameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { captured ->
        val uri = pendingScanUri
        pendingScanUri = null
        if (captured && uri != null) vm.importScannedImageUri(uri)
    }
    val launchDocumentScan: () -> Unit = {
        runCatching {
            val scanDir = java.io.File(screenContext.cacheDir, "scans").apply { mkdirs() }
            val scanFile = java.io.File(scanDir, "scan_${System.currentTimeMillis()}.jpg")
            val authority = "${screenContext.packageName}.fileprovider"
            val uri = androidx.core.content.FileProvider.getUriForFile(screenContext, authority, scanFile)
            pendingScanUri = uri
            scanCameraLauncher.launch(uri)
        }.onFailure {
            Toast.makeText(screenContext, R.string.export_error, Toast.LENGTH_SHORT).show()
        }
    }
    LaunchedEffect(vm) {
        vm.userMessage.collect { msg ->
            Toast.makeText(screenContext, msg, Toast.LENGTH_SHORT).show()
        }
    }
    var pdfTocExpanded by remember { mutableStateOf(false) }
    var pdfLinksExpanded by remember { mutableStateOf(false) }

    val navigateLink: (String, String?, Float?, Float?) -> Unit = { targetDocId, targetObjectId, targetX, targetY ->
        if (targetDocId == state.documentId) {
            vm.requestInitialJump(targetObjectId, targetX, targetY)
        } else {
            onOpenLink(targetDocId, targetObjectId, targetX, targetY)
        }
    }

    val openLinkFromObject: (String) -> Unit = { objectId ->
        val link = vm.linkForObject(objectId)
        if (link != null) navigateLink(link.targetDocId, link.targetObjectId, link.targetX, link.targetY)
    }

    Box(modifier = Modifier.fillMaxSize()) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        // La top bar (titolo + indietro + menu) è sempre visibile in ogni
        // posizionamento della barra strumenti: le impostazioni restano così
        // sempre raggiungibili (fix "pulsante Impostazioni che sparisce").
        topBar = {
            if (!state.focusMode && !state.presentationMode) {
                EditorTopBar(
                    state = state,
                    vm = vm,
                    onBack = onBack,
                    menuExpanded = menuExpanded,
                    onMenu = { menuExpanded = it },
                    onBookmarks = { bookmarksDialog = true },
                    splitViewActive = splitViewConfig != null,
                    onSplitView = onSplitViewClick,
                    onSplitSwap = { splitViewConfig?.onSwapPanes?.invoke() },
                    onSplitResetHalf = { splitViewConfig?.onSplitFractionChange?.invoke(0.5f) },
                    onSplitClose = { splitViewConfig?.onCloseSplit?.invoke() },
                    audioPanelOpen = audioPanelOpen,
                    onAudioToggle = onAudioToggle,
                )
            }
        },
    ) { innerPadding ->
        val layoutDirection = androidx.compose.ui.platform.LocalLayoutDirection.current
        // Canvas full-bleed fino al bordo inferiore (BUG 3 edge-to-edge: elimina
        // la fascia vuota sotto la barra gesture). Solo la toolbar ancorata in basso
        // applica navigationBarsPadding().
        val contentPadding = if (state.focusMode || state.presentationMode) {
            PaddingValues(0.dp)
        } else {
            PaddingValues(
                start = innerPadding.calculateLeftPadding(layoutDirection),
                top = innerPadding.calculateTopPadding(),
                end = innerPadding.calculateRightPadding(layoutDirection),
                bottom = 0.dp,
            )
        }
        val vertical = state.toolbarPlacement == ToolbarPlacement.LEFT ||
            state.toolbarPlacement == ToolbarPlacement.RIGHT
        val showBars = !state.focusMode && !state.presentationMode
        // La sub-toolbar unificata raccoglie le impostazioni di TUTTI gli strumenti
        // (disegno, gomma, testo, selezione, laser). È un pannello toggle: si apre con lo
        // strumento e si chiude su ri-tocco, selezione opzione o tocco sul canvas.
        val showSubToolbar = !state.presentationMode && (aiSubToolbarOpen || state.penBoxPanelOpen || (state.subToolbarOpen && (
            state.tool is EditorTool.Ink ||
                state.tool is EditorTool.Shape ||
                state.tool == EditorTool.Eraser || state.tool == EditorTool.Text ||
                state.tool == EditorTool.Select || state.tool == EditorTool.Laser ||
                state.tool == EditorTool.Tape
            )))
        // Le barre fluttuano SOPRA il canvas (draw order) e la loro area viene
        // mascherata nell'inchiostro wet (maskPath): così né i tratti dry né quelli
        // wet possono mai coprire toolbar/sub-toolbar/menu.
        var boxOrigin by remember { mutableStateOf(Offset.Zero) }
        var barBounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
        LaunchedEffect(showBars, showSubToolbar) {
            if (!showBars && !showSubToolbar) barBounds = null
        }
        val barMask = remember(boxOrigin, barBounds, showBars, showSubToolbar) {
            if (!showBars && !showSubToolbar) {
                null
            } else {
                barBounds?.let {
                    androidx.compose.ui.geometry.Rect(
                        it.left - boxOrigin.x, it.top - boxOrigin.y,
                        it.right - boxOrigin.x, it.bottom - boxOrigin.y,
                    )
                }
            }
        }
        // Insets viewport per il clamping delle pagine: la toolbar flottante copre
        // un lato del canvas; il bordo pagina deve restare raggiungibile anche sotto
        // di essa (fix "cima della prima pagina tagliata").
        LaunchedEffect(barBounds, state.toolbarPlacement, showBars) {
            val b = barBounds
            if (!showBars || b == null) {
                vm.setViewportInsets(0f, 0f, 0f, 0f)
            } else {
                when (state.toolbarPlacement) {
                    ToolbarPlacement.TOP -> vm.setViewportInsets(b.height, 0f, 0f, 0f)
                    ToolbarPlacement.BOTTOM -> vm.setViewportInsets(0f, b.height, 0f, 0f)
                    ToolbarPlacement.LEFT -> vm.setViewportInsets(0f, 0f, b.width, 0f)
                    ToolbarPlacement.RIGHT -> vm.setViewportInsets(0f, 0f, 0f, b.width)
                }
            }
        }
        val topOverlayDp = if ((showBars || showSubToolbar) && state.toolbarPlacement == ToolbarPlacement.TOP) {
            ((barBounds?.height ?: 0f) / density).dp
        } else {
            0.dp
        }
        val canvas: @Composable () -> Unit = {
            CanvasArea(
                state, vm, density, topOverlayDp, editingText, { editingText = it }, navigateLink, openLinkFromObject,
                onImageTap = { x, y ->
                    imageTapWorld = Offset(x, y)
                    imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onLinkObject = {
                    linkSourceObjectId = it
                    linksDialog = true
                },
                onSaveToLibrary = {
                    vm.refreshLibrary()
                    saveToLibraryPdfText = null
                    saveToLibraryDialog = true
                },
                onSavePdfTextToLibrary = { pdfText ->
                    vm.refreshLibrary()
                    saveToLibraryPdfText = pdfText
                    saveToLibraryDialog = true
                },
                onCropStickerRegion = { bounds, poly ->
                    uiScope.launch {
                        val bmp = vm.captureRegionAsStickerBitmap(bounds, poly)
                        if (bmp != null) {
                            vm.refreshLibrary()
                            stickerPreview = bmp to bounds
                        }
                    }
                },
                onEditTable = { editingTableId = it },
                onRenameFrame = { renamingFrameId = it },
                onEditFormula = { editingFormulaId = it },
                onAskAi = {
                    aiChatContextScope = EditorViewModel.AiContextScope.SELECTION
                    aiChatSessionActive = true
                    aiChatVisible = true
                    aiSubToolbarOpen = false
                },
                barMask = barMask,
                onStylusPosition = { localPos ->
                    stylusScreenPosRef[0] = localPos?.let { Offset(it.x + boxOrigin.x, it.y + boxOrigin.y) }
                },
            )
        }
        val bars: @Composable () -> Unit = {
            val onImportPdfAction: () -> Unit = { pdfPicker.launch(arrayOf("*/*")) }
            val toggleAiSubToolbar: () -> Unit = {
                val next = !aiSubToolbarOpen
                if (next) vm.closeSubToolbar()
                aiSubToolbarOpen = next
            }
            val aiSubBarSlot: (@Composable (Boolean) -> Unit)? = if (aiSubToolbarOpen) {
                { isVert ->
                    AiSubToolbarContent(
                        activeService = aiConfigForUi.webService,
                        hasCustomUrl = aiConfigForUi.customWebUrl.isNotBlank(),
                        chatVisible = aiChatVisible,
                        chatSessionActive = aiChatSessionActive,
                        vertical = isVert,
                        onToggleChat = {
                            if (aiChatVisible) {
                                aiChatVisible = false
                            } else {
                                aiChatSessionActive = true
                                aiChatVisible = true
                            }
                            aiSubToolbarOpen = false
                        },
                        onSelectChatService = { svc ->
                            vm.selectAiChatService(svc)
                            aiChatSessionActive = true
                            aiChatVisible = true
                            aiSubToolbarOpen = false
                        },
                        onOpenAdvancedTool = { tool ->
                            aiAdvancedScope = if (state.selection.isNotEmpty() || state.pdfTextSelection != null) {
                                EditorViewModel.AiContextScope.SELECTION
                            } else {
                                EditorViewModel.AiContextScope.CURRENT_PAGE
                            }
                            aiAdvancedTool = tool
                            aiSubToolbarOpen = false
                        },
                        onOpenSettings = {
                            aiSubToolbarOpen = false
                            onOpenSettings()
                        },
                    )
                }
            } else null

            if (vertical) {
                Row(modifier = Modifier.fillMaxHeight()) {
                    if (showBars) EditorToolbar(
                        state, vm, shapeMenuExpanded, { shapeMenuExpanded = it },
                        vertical = true, onGallery = openGallery, onImportPdf = onImportPdfAction,
                        onOpenAiStudio = toggleAiSubToolbar,
                    )
                    if (showSubToolbar) ToolSubToolbar(
                        state, vm, vertical = true,
                        onInsertFormula = { showInsertFormulaDialog = true },
                        aiSubToolbar = aiSubBarSlot,
                    )
                }
            } else {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (showBars) EditorToolbar(
                        state, vm, shapeMenuExpanded, { shapeMenuExpanded = it },
                        vertical = false, onGallery = openGallery, onImportPdf = onImportPdfAction,
                        onOpenAiStudio = toggleAiSubToolbar,
                    )
                    if (showSubToolbar) ToolSubToolbar(
                        state, vm, vertical = false,
                        onInsertFormula = { showInsertFormulaDialog = true },
                        aiSubToolbar = aiSubBarSlot,
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .padding(contentPadding)
                .fillMaxSize()
                .onGloballyPositioned { boxOrigin = it.positionInWindow() },
        ) {
            val sidePanelActive = aiChatVisible || transcriptSplitPanel != null
            val mainCanvasArea: @Composable () -> Unit = {
                if (splitViewConfig != null) {
                    val splitTopClearance = if (!sidePanelActive && (showBars || showSubToolbar) && state.toolbarPlacement == ToolbarPlacement.TOP) {
                        topOverlayDp
                    } else {
                        0.dp
                    }
                    SplitCanvasContainer(
                        config = splitViewConfig,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = splitTopClearance),
                    ) { paneIndex, paneState, paneVm ->
                        val isPaneActive = splitViewConfig.activePane == paneIndex
                        CanvasArea(
                            state = paneState,
                            vm = paneVm,
                            density = density,
                            topOverlayDp = 0.dp,
                            editingText = if (isPaneActive) editingText else null,
                            onEditingText = { next ->
                                if (isPaneActive) editingText = next
                            },
                            onOpenLink = navigateLink,
                            openLinkFromObject = openLinkFromObject,
                            onImageTap = { x, y ->
                                splitViewConfig.onActivatePane(paneIndex)
                                imageTapWorld = Offset(x, y)
                                imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            onLinkObject = {
                                splitViewConfig.onActivatePane(paneIndex)
                                linkSourceObjectId = it
                                linksDialog = true
                            },
                            onSaveToLibrary = {
                                splitViewConfig.onActivatePane(paneIndex)
                                paneVm.refreshLibrary()
                                saveToLibraryPdfText = null
                                saveToLibraryDialog = true
                            },
                            onSavePdfTextToLibrary = { pdfText ->
                                splitViewConfig.onActivatePane(paneIndex)
                                paneVm.refreshLibrary()
                                saveToLibraryPdfText = pdfText
                                saveToLibraryDialog = true
                            },
                            onCropStickerRegion = { bounds, poly ->
                                splitViewConfig.onActivatePane(paneIndex)
                                uiScope.launch {
                                    val bmp = paneVm.captureRegionAsStickerBitmap(bounds, poly)
                                    if (bmp != null) {
                                        paneVm.refreshLibrary()
                                        stickerPreview = bmp to bounds
                                    }
                                }
                            },
                            onEditTable = {
                                splitViewConfig.onActivatePane(paneIndex)
                                editingTableId = it
                            },
                            onRenameFrame = {
                                splitViewConfig.onActivatePane(paneIndex)
                                renamingFrameId = it
                            },
                            onEditFormula = {
                                splitViewConfig.onActivatePane(paneIndex)
                                editingFormulaId = it
                            },
                            onAskAi = {
                                splitViewConfig.onActivatePane(paneIndex)
                                aiChatContextScope = EditorViewModel.AiContextScope.SELECTION
                                aiChatSessionActive = true
                                aiChatVisible = true
                                aiSubToolbarOpen = false
                            },
                            barMask = if (isPaneActive) barMask else null,
                            onStylusPosition = { localPos ->
                                if (isPaneActive) {
                                    stylusScreenPosRef[0] = localPos?.let { Offset(it.x + boxOrigin.x, it.y + boxOrigin.y) }
                                }
                            },
                        )
                    }
                } else {
                    canvas()
                }
            }
            val transcriptTopClearance = if ((showBars || showSubToolbar) && state.toolbarPlacement == ToolbarPlacement.TOP) {
                topOverlayDp
            } else {
                0.dp
            }
            // Host sempre montato attorno a mainCanvasArea: aprire, chiudere o ridurre la Chat AI
            // o il pannello trascrizione NON distrugge né ricrea mai InkCanvas / SurfaceView!
            val activeSidePanel: (@Composable () -> Unit)? = if (aiChatVisible) {
                {
                    AiChatSplitPane(
                        vm = vm,
                        webViewCache = aiWebViewCache,
                        initialContextScope = aiChatContextScope,
                        hasSelection = state.selection.isNotEmpty() || state.pdfTextSelection != null,
                        hasTranscript = audioTranscriptsForAi.isNotEmpty(),
                        onSwapSide = { aiPanelOnLeft = !aiPanelOnLeft },
                        onMinimize = { aiChatVisible = false },
                        onCloseSession = {
                            aiChatVisible = false
                            aiChatSessionActive = false
                            aiWebViewCache.destroyAll()
                        },
                        onOpenSettings = onOpenSettings,
                    )
                }
            } else {
                transcriptSplitPanel
            }
            com.notebelle.feature.editor.audio.TranscriptSplitHost(
                panelOnLeft = if (aiChatVisible) aiPanelOnLeft else transcriptPanelOnLeft,
                splitFraction = if (aiChatVisible) aiCanvasSplitFraction else transcriptSplitFraction,
                onSplitFractionChange = if (aiChatVisible) {
                    { aiCanvasSplitFraction = it }
                } else {
                    onTranscriptSplitFractionChange
                },
                panelTopClearance = transcriptTopClearance,
                matchSplitViewStyle = aiChatVisible,
                modifier = Modifier.fillMaxSize(),
                canvasContent = mainCanvasArea,
                transcriptPanelContent = activeSidePanel,
            )
            // Linguetta discreta sul bordo quando una sessione Chat è ridotta: 1 tap la riapre in 0ms!
            if (aiChatSessionActive && !aiChatVisible && !state.presentationMode) {
                AiMinimizedChatEdgePill(
                    serviceLabel = when (aiConfigForUi.webService) {
                        com.notebelle.core.data.ai.AiWebServicePref.API_CHAT -> "AI"
                        else -> aiConfigForUi.webService.label
                    },
                    onLeft = aiPanelOnLeft,
                    onExpand = { aiChatVisible = true },
                    modifier = Modifier.align(if (aiPanelOnLeft) Alignment.CenterStart else Alignment.CenterEnd),
                )
            }
            // La sub-toolbar è un pannello toggle indipendente dal focus mode: in
            // focus mode la barra principale resta nascosta ma la sub-toolbar (con
            // lo switcher Astucci) deve potersi aprire e restare visibile.
            if (showBars || showSubToolbar) {
                val alignment = when (state.toolbarPlacement) {
                    ToolbarPlacement.TOP -> Alignment.TopCenter
                    ToolbarPlacement.BOTTOM -> Alignment.BottomCenter
                    ToolbarPlacement.LEFT -> Alignment.CenterStart
                    ToolbarPlacement.RIGHT -> Alignment.CenterEnd
                }
                Box(
                    modifier = Modifier
                        .align(alignment)
                        .then(
                            if (state.toolbarPlacement == ToolbarPlacement.BOTTOM) {
                                Modifier.navigationBarsPadding()
                            } else {
                                Modifier
                            },
                        )
                        .onGloballyPositioned { barBounds = it.boundsInWindow() },
                ) { bars() }
            }
            // Mini-player audio compatto flottante in alto (5B)
            if (!state.presentationMode) {
                audioOverlayContent?.invoke(this)
            }
            // Pen Box flottante compatta VGnotes (punte Figma, niente testi né X chiusura).
            val showPenBox = state.penBoxVisible ||
                com.notebelle.core.designsystem.onboarding.EditorTourAnchors.forceShowPenBoxPreview
            if (showPenBox && !state.presentationMode) {
                CompactPenBox(
                    state = state,
                    vm = vm,
                    toolbarBounds = (if (showBars || showSubToolbar) barBounds else null)
                        ?: androidx.compose.ui.geometry.Rect.Zero,
                    onSaveCurrent = { vm.addCurrentToPenBox() },
                )
            }
            // Barra flottante Modalità Presentazione (6C)
            if (state.presentationMode) {
                PresentationFloatingBar(
                    state = state,
                    vm = vm,
                    onRequestExit = requestExitPresentation,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    }

    if (showPresentationExitDialog) {
        PresentationExitConfirmDialog(
            tempStrokeCount = state.presentationTempStrokes.size,
            onSave = {
                showPresentationExitDialog = false
                vm.exitPresentationMode(saveTempAnnotations = true)
            },
            onDiscard = {
                showPresentationExitDialog = false
                vm.exitPresentationMode(saveTempAnnotations = false)
            },
            onStay = { showPresentationExitDialog = false },
        )
    }

    stickerPreview?.let { (bmp, bounds) ->
        val libItems by vm.libraryItems.collectAsStateWithLifecycle()
        val categories = remember(libItems) { libItems.map { it.category }.distinct() }
        StickerCropPreviewDialog(
            bitmap = bmp,
            bounds = bounds,
            existingCategories = categories,
            onPasteInNote = {
                vm.pasteStickerBitmap(bmp, bounds)
                stickerPreview = null
            },
            onSaveToLibrary = { name, category ->
                vm.saveStickerBitmapToLibrary(bmp, bounds, name, category)
                stickerPreview = null
            },
            onDismiss = { stickerPreview = null },
        )
    }

    if (showInsertFrameDialog) {
        InsertFrameDialog(
            onInsert = { title, color, w, h ->
                showInsertFrameDialog = false
                vm.addFrameAtCenter(title, color, w, h)
            },
            onDismiss = { showInsertFrameDialog = false },
        )
    }

    if (showInsertTableDialog) {
        InsertTableDialog(
            onInsert = { rows, cols ->
                showInsertTableDialog = false
                vm.addTableAtCenter(rows, cols)
            },
            onDismiss = { showInsertTableDialog = false },
        )
    }

    if (showInsertFormulaDialog) {
        FormulaEditorDialog(
            initialLatex = "",
            initialFontSize = 28f,
            initialColorArgb = state.textColorArgb,
            isEditing = false,
            onDismiss = { showInsertFormulaDialog = false },
            onConfirm = { latex, fontSize, colorArgb ->
                showInsertFormulaDialog = false
                vm.addFormulaAtCenter(latex, fontSize, colorArgb)
            },
        )
    }

    editingFormulaId?.let { fId ->
        val formulaObj = remember(fId, state.sceneSeq) { vm.formulaObjectOf(fId) }
        val payload = formulaObj?.payload as? ObjectPayload.FormulaPayload
        if (payload != null) {
            FormulaEditorDialog(
                initialLatex = payload.latex,
                initialFontSize = payload.fontSize,
                initialColorArgb = payload.colorArgb,
                isEditing = true,
                onDismiss = { editingFormulaId = null },
                onConfirm = { latex, fontSize, colorArgb ->
                    editingFormulaId = null
                    vm.updateFormula(fId, latex, fontSize, colorArgb)
                },
            )
        } else {
            editingFormulaId = null
        }
    }

    if (showFramesNavDialog) {
        val frames = remember(state.sceneSeq) { vm.listFrames() }
        FramesNavigatorDialog(
            frames = frames,
            onJump = { id ->
                showFramesNavDialog = false
                vm.jumpToFrame(id)
            },
            onNewFrame = {
                showFramesNavDialog = false
                showInsertFrameDialog = true
            },
            onDismiss = { showFramesNavDialog = false },
        )
    }

    editingTableId?.let { tid ->
        val tableObj = remember(tid, state.sceneSeq) { vm.tableObjectOf(tid) }
        if (tableObj != null) {
            TableEditorDialog(
                tableObj = tableObj,
                onUpdateCell = { r, c, text -> vm.updateTableCell(tid, r, c, text) },
                onAddRow = { vm.addTableRow(tid) },
                onRemoveRow = { vm.removeTableRow(tid) },
                onAddCol = { vm.addTableColumn(tid) },
                onRemoveCol = { vm.removeTableColumn(tid) },
                onDismiss = { editingTableId = null },
            )
        } else {
            editingTableId = null
        }
    }

    renamingFrameId?.let { fid ->
        val frameObj = remember(fid, state.sceneSeq) { vm.frameObjectOf(fid) }
        val payload = frameObj?.payload as? ObjectPayload.FramePayload
        if (payload != null) {
            RenameFrameDialog(
                initialTitle = payload.title,
                onConfirm = { newTitle ->
                    vm.renameFrame(fid, newTitle)
                    renamingFrameId = null
                },
                onDismiss = { renamingFrameId = null },
            )
        } else {
            renamingFrameId = null
        }
    }

    // Side Sheets destri non-bloccanti stile VGnotes (lasciano il canvas visibile a sinistra).
    if (menuExpanded) {
        DocumentMenuSideSheet(
            state = state,
            vm = vm,
            onDismiss = { menuExpanded = false },
            onRename = { renameDialog = true },
            onBackground = { backgroundDialog = true },
            onPaper = { paperDialog = true },
            onPreset = { presetDialog = true },
            onLayers = { layersDialog = true },
            onLinks = {
                linkSourceObjectId = state.selection.singleOrNull()
                linksDialog = true
            },
            onVersions = { versionsDialog = true },
            onDelete = { vm.deleteDocument(); onBack() },
            onCustomizeToolbar = { toolbarCustomizeDialog = true },
            onOpenSettings = { menuExpanded = false; onOpenSettings() },
            onImportPdf = { pdfPicker.launch(arrayOf("*/*")) },
            onPdfToc = { pdfTocExpanded = true },
            onPdfLinks = { pdfLinksExpanded = true },
            onBookmarks = { bookmarksDialog = true },
            onArcMenu = { vm.toggleArcMenu() },
            onExport = { exportDialog = true },
            onScanDocument = launchDocumentScan,
            onRunOcr = { vm.runOcrOnDocument() },
            onLibraries = {
                vm.refreshLibrary()
                libraryDialog = true
            },
            onSplitView = onSplitViewClick,
            onAudioPanel = onOpenAudioTracksSheet,
            onInsertFrame = { showInsertFrameDialog = true },
            onInsertTable = { showInsertTableDialog = true },
            onInsertFormula = { showInsertFormulaDialog = true },
            onAiStudio = {
                vm.closeSubToolbar()
                aiSubToolbarOpen = true
            },
            onFramesNavigator = { showFramesNavDialog = true },
        )
    }

    aiAdvancedTool?.let { tool ->
        AiAdvancedToolDialog(
            vm = vm,
            initialTool = tool,
            initialScope = aiAdvancedScope,
            hasSelection = state.selection.isNotEmpty() || state.pdfTextSelection != null,
            hasTranscript = audioTranscriptsForAi.isNotEmpty(),
            onOpenSettings = onOpenSettings,
            onDismiss = { aiAdvancedTool = null },
        )
    }

    if (libraryDialog) {
        val libItems by vm.libraryItems.collectAsStateWithLifecycle()
        VgRightSideSheet(
            title = stringResource(R.string.editor_libraries),
            onDismiss = { libraryDialog = false },
        ) {
            com.notebelle.feature.library.LibraryBrowserContent(
                items = libItems,
                onInsertItem = { item ->
                    vm.insertLibraryItem(item)
                    libraryDialog = false
                },
                onDeleteItem = { item -> vm.deleteLibraryItem(item) },
                onDeleteCategory = { cat -> vm.deleteLibraryCategory(cat) },
                onImportClick = { importLibraryLauncher.launch(arrayOf("*/*")) },
                onExportClick = { exportLibraryLauncher.launch("VGnotes_Libreria.vglib") },
            )
        }
    }

    if (saveToLibraryDialog) {
        val libItems by vm.libraryItems.collectAsStateWithLifecycle()
        val existingCategories = remember(libItems) {
            (listOf("Personali") + libItems.map { it.category }).distinct()
        }
        val suggestedName = remember(saveToLibraryDialog, saveToLibraryPdfText, state.selection, state.sceneSeq) {
            val raw = saveToLibraryPdfText ?: vm.selectedSingleText()?.text.orEmpty()
            raw.lineSequence().firstOrNull { it.isNotBlank() }?.trim()?.take(28).orEmpty()
        }
        SaveToLibraryDialog(
            existingCategories = existingCategories,
            suggestedName = suggestedName,
            onDismiss = {
                saveToLibraryDialog = false
                saveToLibraryPdfText = null
            },
            onSave = { name, category ->
                val pdfText = saveToLibraryPdfText
                if (pdfText != null) {
                    vm.savePdfTextToLibrary(
                        name = name,
                        category = category,
                        textCustomization = EditorViewModel.LibraryTextCustomization(
                            text = pdfText,
                            fontSize = state.textFontSize,
                            colorArgb = state.textColorArgb,
                            bold = state.textBold,
                            italic = state.textItalic,
                            underline = state.textUnderline,
                            alignment = state.textAlignment,
                        ),
                    )
                } else {
                    vm.saveSelectionToLibrary(name = name, category = category)
                }
                saveToLibraryDialog = false
                saveToLibraryPdfText = null
            },
        )
    }

    if (exportDialog) {
        val baseFileName = state.documentTitle.ifBlank { "VGnotes" }
        val totalPages = remember(state.sceneSeq, state.pageCount, state.canvasType) { vm.exportPageCount() }
        val curPage = remember(state.panX, state.panY, state.zoom, state.canvasType) { vm.currentExportPageIndex() }
        ExportSideSheet(
            busy = state.exportBusy,
            initialFileName = baseFileName,
            isInfiniteCanvas = state.canvasType == CanvasType.INFINITE,
            totalPages = totalPages,
            currentPageIndex = curPage,
            onDismiss = { exportDialog = false },
            onSavePdf = { name, options ->
                pendingPdfOptions = options
                exportPdfLauncher.launch("$name.pdf")
            },
            onSavePng = { name, includeBg, pages ->
                pendingPngIncludeBg = includeBg
                pendingPngPages = pages
                exportPngLauncher.launch("$name.png")
            },
            onSaveNbDoc = { name ->
                exportNbDocLauncher.launch("$name.vgdoc")
            },
            onShare = { fmt, name, options ->
                vm.shareExport(screenContext, fmt, name, options)
            },
            onPrint = { vm.printCurrentDocument(screenContext) },
        )
    }

    if (bookmarksDialog) {
        BookmarksSideSheet(
            vm = vm,
            currentDocId = state.documentId,
            onDismiss = { bookmarksDialog = false },
            onJumpCrossNote = { docId, x, y ->
                bookmarksDialog = false
                navigateLink(docId, null, x, y)
            },
        )
    }

    if (pdfTocExpanded) {
        PdfTocSideSheet(vm = vm, onDismiss = { pdfTocExpanded = false })
    }

    if (pdfLinksExpanded) {
        PdfLinksSideSheet(vm = vm, onDismiss = { pdfLinksExpanded = false })
    }

    if (toolbarCustomizeDialog) {
        ToolbarCustomizeSideSheet(
            state = state,
            vm = vm,
            onDismiss = { toolbarCustomizeDialog = false },
        )
    }

    if (paperDialog) {
        PageSettingsSideSheet(
            state = state,
            vm = vm,
            onDismiss = { paperDialog = false },
        )
    }

    if (layersDialog) {
        LayersSideSheet(vm = vm, state = state, onDismiss = { layersDialog = false })
    }

    if (linksDialog) {
        LinksSideSheet(vm, state.documentId, linkSourceObjectId, { linksDialog = false; linkSourceObjectId = null }) { link ->
            linksDialog = false
            linkSourceObjectId = null
            navigateLink(link.targetDocId, link.targetObjectId, link.targetX, link.targetY)
        }
    }

    if (state.penAdvancedOpen) {
        PenAdvancedSideSheet(state = state, vm = vm, onDismiss = { vm.setPenAdvancedOpen(false) })
    }

    if (versionsDialog) {
        VersionsSideSheet(vm = vm, onDismiss = { versionsDialog = false })
    }

    ArcMenuOverlay(
        visible = state.arcMenuOpen,
        actions = state.arcMenuActions,
        state = state,
        anchorPx = if (state.arcMenuOpen) stylusScreenPosRef[0] else null,
        onAction = { action ->
            when (action) {
                com.notebelle.core.model.ArcMenuAction.PEN -> vm.setTool(EditorTool.Ink(com.notebelle.core.model.BrushType.PEN))
                com.notebelle.core.model.ArcMenuAction.PENCIL -> vm.setTool(EditorTool.Ink(com.notebelle.core.model.BrushType.PENCIL))
                com.notebelle.core.model.ArcMenuAction.HIGHLIGHTER -> vm.setTool(EditorTool.Ink(com.notebelle.core.model.BrushType.HIGHLIGHTER))
                com.notebelle.core.model.ArcMenuAction.ERASER -> vm.setTool(EditorTool.Eraser)
                com.notebelle.core.model.ArcMenuAction.SELECT -> vm.setTool(EditorTool.Select)
                com.notebelle.core.model.ArcMenuAction.TEXT -> vm.setTool(EditorTool.Text)
                com.notebelle.core.model.ArcMenuAction.UNDO -> vm.undo()
                com.notebelle.core.model.ArcMenuAction.REDO -> vm.redo()
                com.notebelle.core.model.ArcMenuAction.BOOKMARKS -> bookmarksDialog = true
                com.notebelle.core.model.ArcMenuAction.RULER -> vm.toggleRuler()
                com.notebelle.core.model.ArcMenuAction.PEN_BOX -> vm.setPenBoxVisible(!state.penBoxVisible)
                com.notebelle.core.model.ArcMenuAction.FOCUS_MODE -> vm.toggleFocusMode()
            }
        },
        onDismiss = { vm.closeArcMenu() },
    )
    } // end root Box

    if (renameDialog) {
        TextInputDialog(stringResource(R.string.editor_rename), state.documentTitle, { renameDialog = false }) {
            vm.rename(it); renameDialog = false
        }
    }
    if (backgroundDialog) {
        ChoiceDialog(stringResource(R.string.editor_background), Template.BACKGROUNDS, state.template, { backgroundDialog = false }) {
            vm.applyBackground(it); backgroundDialog = false
        }
    }
    if (presetDialog) {
        ChoiceDialog(stringResource(R.string.editor_elements), Template.PRESETS, null, { presetDialog = false }) {
            vm.insertPreset(it); presetDialog = false
        }
    }
    if (savePresetDialog) {
        TextInputDialog(stringResource(R.string.pen_box_save_title), "", { savePresetDialog = false }) { name ->
            vm.saveCurrentAsPenPreset(name); savePresetDialog = false
        }
    }
    preview?.let { current ->
        VersionPreviewDialog(current, { vm.dismissPreview() }) { vm.restoreVersion(current.version.id) }
    }
}

@Composable
private fun CanvasArea(
    state: EditorUiState,
    vm: EditorViewModel,
    density: Float,
    topOverlayDp: Dp,
    editingText: EditingText?,
    onEditingText: (EditingText?) -> Unit,
    onOpenLink: (String, String?, Float?, Float?) -> Unit,
    openLinkFromObject: (String) -> Unit,
    onImageTap: (Float, Float) -> Unit,
    onLinkObject: (String) -> Unit,
    onSaveToLibrary: () -> Unit = {},
    onSavePdfTextToLibrary: (String) -> Unit = {},
    onCropStickerRegion: (com.notebelle.core.model.Bounds, List<Pair<Float, Float>>?) -> Unit = { _, _ -> },
    onEditTable: (String) -> Unit = {},
    onRenameFrame: (String) -> Unit = {},
    onEditFormula: (String) -> Unit = {},
    onAskAi: () -> Unit = {},
    barMask: androidx.compose.ui.geometry.Rect?,
    onStylusPosition: (Offset?) -> Unit = {},
) {
    val openTextEditorForId: (String) -> Unit = { id ->
        val obj = vm.textObjectOf(id)
        val p = obj?.payload as? ObjectPayload.TextPayload
        if (obj != null && p != null) {
            val sx = kotlin.math.hypot(obj.transform.a, obj.transform.b)
            val sy = kotlin.math.hypot(obj.transform.c, obj.transform.d)
            val scaleX = if (sx > 1e-4f) sx else 1f
            val scaleY = if (sy > 1e-4f) sy else 1f
            val effScale = (scaleX + scaleY) / 2f
            val effFontSize = (p.fontSize * effScale).coerceIn(
                TextLayoutHelper.MIN_FONT_SIZE,
                TextLayoutHelper.MAX_FONT_SIZE,
            )
            val effWidth = (p.width * scaleX).coerceAtLeast(
                maxOf(TextLayoutHelper.MIN_TEXT_WIDTH, effFontSize * 1.5f),
            )
            val needsNormalize = kotlin.math.abs(scaleX - 1f) > 0.01f || kotlin.math.abs(scaleY - 1f) > 0.01f
            vm.closeSubToolbar()
            onEditingText(
                EditingText(
                    worldX = obj.transform.tx,
                    worldY = obj.transform.ty,
                    editId = id,
                    initial = p.text,
                    boxWidth = effWidth,
                    hasExplicitWidth = true,
                    fontSize = effFontSize,
                    colorArgb = p.colorArgb,
                    bold = p.bold,
                    italic = p.italic,
                    underline = p.underline,
                    alignment = p.alignment,
                    normalizeTransform = needsNormalize,
                ),
            )
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        InkCanvas(
            state = state,
            vm = vm,
            barMask = barMask,
            onStylusPosition = onStylusPosition,
            onTextTap = { x, y ->
                val cur = vm.uiState.value
                val initialWidth = if (cur.canvasType == CanvasType.PAGED) {
                    val setup = cur.pageSetup ?: com.notebelle.core.model.PageSetup()
                    val columns = vm.gridColumns()
                    val pageIdx = com.notebelle.engine.document.PageLayout.pageIndexAt(
                        cur.pageLayoutMode, setup, x, y, columns,
                    )
                    val pageRect = com.notebelle.engine.document.PageLayout.pageRect(
                        cur.pageLayoutMode, setup, pageIdx, columns,
                    )
                    val remaining = (pageRect.maxX - x - 24f).coerceAtLeast(140f)
                    minOf(TextLayoutHelper.DEFAULT_TEXT_BOX_WIDTH, remaining)
                } else {
                    TextLayoutHelper.DEFAULT_TEXT_BOX_WIDTH
                }
                vm.closeSubToolbar()
                onEditingText(
                    EditingText(
                        worldX = x,
                        worldY = y,
                        editId = null,
                        initial = "",
                        boxWidth = initialWidth,
                        hasExplicitWidth = false,
                        fontSize = cur.textFontSize,
                        colorArgb = cur.textColorArgb,
                        bold = cur.textBold,
                        italic = cur.textItalic,
                        underline = cur.textUnderline,
                        alignment = cur.textAlignment,
                        normalizeTransform = false,
                    ),
                )
            },
            onImageTap = onImageTap,
            onEditText = openTextEditorForId,
            onCropStickerRegion = onCropStickerRegion,
        )
        // Bandierine segnalibro minimaliste sul foglio + linguette post-it compatte espandibili sul bordo destro
        val docBookmarks by vm.bookmarks.collectAsStateWithLifecycle()
        var editingBookmarkQuick by remember { mutableStateOf<com.notebelle.core.model.Bookmark?>(null) }
        var editingArrowId by remember { mutableStateOf<String?>(null) }
        val activeBookmarkId = remember(docBookmarks, state.panX, state.panY, state.zoom, state.viewportWidthPx, state.viewportHeightPx, state.pageSetup) {
            if (docBookmarks.isEmpty() || state.viewportWidthPx <= 0) null
            else {
                val k = (state.zoom * density).coerceAtLeast(1e-3f)
                val cx = (state.viewportWidthPx / 2f - state.panX) / k
                val cy = (state.viewportHeightPx / 2f - state.panY) / k
                val setup = state.pageSetup
                if (state.canvasType == CanvasType.PAGED && setup != null) {
                    val step = setup.height + setup.gap
                    val curPage = if (step > 0f && cy >= 0f) (cy / step).toInt() else 0
                    docBookmarks.firstOrNull { it.pageIndex == curPage }?.id
                } else {
                    docBookmarks.minByOrNull { bm ->
                        kotlin.math.hypot((bm.worldX - cx).toDouble(), (bm.worldY - cy).toDouble())
                    }?.takeIf { bm ->
                        kotlin.math.hypot((bm.worldX - cx).toDouble(), (bm.worldY - cy).toDouble()) < 650.0
                    }?.id
                }
            }
        }
        if (!state.presentationMode) {
            if (state.visualBookmarksVisible) {
                BookmarkPinsOverlay(
                    state = state,
                    vm = vm,
                    density = density,
                    bookmarksById = remember(docBookmarks) { docBookmarks.associateBy { it.id } },
                    onJumpCrossNote = { targetDocId, wx, wy -> onOpenLink(targetDocId, null, wx, wy) },
                    onLongPressPin = { bm -> editingBookmarkQuick = bm },
                )
                if (docBookmarks.isNotEmpty() && !state.focusMode) {
                    ClickableBookmarkRail(
                        bookmarks = docBookmarks,
                        activeBookmarkId = activeBookmarkId,
                        onJumpToBookmark = { bm -> vm.jumpToBookmark(bm) },
                        onLongPressBookmark = { bm -> editingBookmarkQuick = bm },
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(top = topOverlayDp),
                    )
                }
            }
            if (state.searchHits.isNotEmpty() || state.searchScanning) {
                EditorSearchNavBar(
                    query = state.activeSearchQuery,
                    hits = state.searchHits,
                    currentIndex = state.searchHitIndex,
                    scanning = state.searchScanning,
                    onPrev = { vm.stepSearchHit(-1) },
                    onNext = { vm.stepSearchHit(+1) },
                    onClose = { vm.clearSearchOverlay() },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = topOverlayDp + 8.dp),
                )
            }
        }
        editingBookmarkQuick?.let { bm ->
            EditBookmarkQuickDialog(
                bookmark = bm,
                onDismiss = { editingBookmarkQuick = null },
                onSave = { newTitle, newColor ->
                    vm.renameBookmark(bm.id, newTitle, newColor)
                    editingBookmarkQuick = null
                },
                onDelete = {
                    vm.deleteBookmark(bm.id)
                    editingBookmarkQuick = null
                },
            )
        }
        // Banner discreto quando la modalità "Ritaglia area Sticker" è attiva
        if (state.cropStickerMode && !state.presentationMode) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = topOverlayDp + 10.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = com.notebelle.core.designsystem.locale.l10n(
                            "Trascina per ritagliare lo Sticker",
                            "Drag to crop Sticker",
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    TextButton(onClick = { vm.setCropStickerMode(false) }) {
                        Text(com.notebelle.core.designsystem.locale.l10n("Annulla", "Cancel"))
                    }
                }
            }
        }
        // Testo inline sul canvas (niente dialog): campo editabile posizionato
        // esattamente dove si è toccato, con maniglie live e barra formattazione.
        editingText?.let { ed ->
            InlineTextEditor(ed, state, density, topOverlayDp, vm, onEditingText)
        }
        if (!state.focusMode && !state.presentationMode) {
            val pageDisplay = remember(
                state.canvasType,
                state.pageCount,
                state.panX,
                state.panY,
                state.zoom,
                state.viewportWidthPx,
                state.viewportHeightPx,
                state.pageLayoutMode,
                state.gridColumns,
                state.renderObjects,
            ) {
                vm.currentPageDisplay()
            }
            val zoomPct = (state.zoom * 100).toInt()
            val statusLabel = if (pageDisplay != null) {
                val (curPage, totalPages) = pageDisplay
                com.notebelle.core.designsystem.locale.l10n(
                    "Pag. $curPage / $totalPages · $zoomPct%",
                    "Page $curPage / $totalPages · $zoomPct%",
                )
            } else {
                "$zoomPct%"
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                border = androidx.compose.foundation.BorderStroke(1.dp, com.notebelle.core.designsystem.theme.VgTheme.colors.border),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = topOverlayDp + 10.dp, end = 12.dp),
            ) {
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                        .testTag("editor-status"),
                )
            }
        }
        if (state.focusMode && !state.presentationMode) {
            TextButton(onClick = { vm.toggleFocusMode() }, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                Text(stringResource(R.string.editor_exit_focus))
            }
        }
        // Tele a pagine: pulsante manuale '+' per aggiungere una pagina in coda.
        // È l'unico trigger quando "aggiunta automatica pagina" è OFF (default);
        // il pull-to-add (overscroll) è attivo solo se l'opzione è ON.
        if (state.canvasType != CanvasType.INFINITE && !state.presentationMode) {
            androidx.compose.material3.SmallFloatingActionButton(
                onClick = { vm.addPage() },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).testTag("add-page"),
            ) {
                Text("+", style = MaterialTheme.typography.headlineSmall)
            }
        }
        if (state.selection.isNotEmpty() && !state.focusMode && !state.presentationMode && editingText == null) {
            SelectionBar(
                state = state,
                vm = vm,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = topOverlayDp + 8.dp, start = 12.dp, end = 12.dp),
                onEditText = openTextEditorForId,
                onLink = { objectId -> onLinkObject(objectId) },
                onOpenLink = openLinkFromObject,
                onSaveToLibrary = onSaveToLibrary,
                onCropSticker = {
                    val b = state.selectionBounds
                    if (b != null && !vm.selectionHasLocked()) {
                        onCropStickerRegion(b, null)
                    } else {
                        vm.setCropStickerMode(true)
                    }
                },
                onEditTable = onEditTable,
                onRenameFrame = onRenameFrame,
                onEditArrow = { editingArrowId = it },
                onEditFormula = onEditFormula,
                onAskAi = onAskAi,
                colorPickerContent = { initialColor, onPick ->
                    ColorPickerPanel(selectedColor = initialColor, onPick = onPick)
                },
            )
        }
        editingArrowId?.let { arrowId ->
            val connObj = vm.connectorObjectOf(arrowId)
            val shapeObj = if (connObj == null) vm.arrowOrLineShapeOf(arrowId) else null
            val connPayload = connObj?.payload as? ObjectPayload.ConnectorPayload
            val shapePayload = shapeObj?.payload as? ObjectPayload.ShapePayload
            if (connPayload != null) {
                EditArrowDialog(
                    isConnector = true,
                    initialColorArgb = connPayload.colorArgb,
                    initialStrokeWidth = connPayload.strokeWidth,
                    initialDashed = connPayload.dashed,
                    initialBidirectional = connPayload.bidirectional,
                    initialShowArrowHead = connPayload.showArrowHead,
                    onDismiss = { editingArrowId = null },
                    onApply = { col, sw, dash, bi, showHead, rev ->
                        vm.updateConnectorStyle(arrowId, col, sw, dash, bi, showHead, rev)
                        editingArrowId = null
                    },
                )
            } else if (shapePayload != null) {
                EditArrowDialog(
                    isConnector = false,
                    initialColorArgb = shapePayload.strokeColorArgb,
                    initialStrokeWidth = shapePayload.strokeWidth,
                    initialDashed = shapePayload.dashed,
                    initialBidirectional = false,
                    initialShowArrowHead = shapePayload.kind == ShapeKind.ARROW,
                    onDismiss = { editingArrowId = null },
                    onApply = { col, sw, dash, _, showHead, rev ->
                        vm.updateArrowShapeStyle(arrowId, col, sw, dash, showHead, rev)
                        editingArrowId = null
                    },
                )
            } else {
                editingArrowId = null
            }
        }
        state.pdfTextSelection?.let { pdfSel ->
            if (!state.focusMode && !state.presentationMode && editingText == null) {
                PdfTextSelectionBar(
                    selection = pdfSel,
                    vm = vm,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = topOverlayDp + 8.dp, start = 12.dp, end = 12.dp),
                    onSaveToLibrary = onSavePdfTextToLibrary,
                    onAskAi = onAskAi,
                )
            }
        }
    }
}

@Composable
private fun InlineTextEditor(
    ed: EditingText,
    state: EditorUiState,
    density: Float,
    topOverlayDp: Dp,
    vm: EditorViewModel,
    onDone: (EditingText?) -> Unit,
) {
    DisposableEffect(ed.editId) {
        vm.setEditingTextId(ed.editId)
        onDispose { vm.setEditingTextId(null) }
    }
    var tfv by remember(ed) {
        mutableStateOf(TextFieldValue(text = ed.initial, selection = TextRange(ed.initial.length)))
    }
    var worldX by remember(ed) { mutableStateOf(ed.worldX) }
    var boxWidth by remember(ed) { mutableStateOf(ed.boxWidth) }
    var hasExplicitWidth by remember(ed) { mutableStateOf(ed.hasExplicitWidth) }
    var fontSize by remember(ed) { mutableStateOf(ed.fontSize) }
    var colorArgb by remember(ed) { mutableStateOf(ed.colorArgb) }
    var bold by remember(ed) { mutableStateOf(ed.bold) }
    var italic by remember(ed) { mutableStateOf(ed.italic) }
    var underline by remember(ed) { mutableStateOf(ed.underline) }
    var alignment by remember(ed) { mutableStateOf(ed.alignment) }
    var showColors by remember(ed) { mutableStateOf(false) }

    val focusRequester = remember { FocusRequester() }
    var attached by remember(ed) { mutableStateOf(false) }
    LaunchedEffect(ed, attached) {
        if (attached) runCatching { focusRequester.requestFocus() }
    }

    val k = state.zoom * density
    val kState by rememberUpdatedState(k)
    val clampedWidth = boxWidth.coerceIn(
        maxOf(TextLayoutHelper.MIN_TEXT_WIDTH, fontSize * 1.5f),
        TextLayoutHelper.MAX_TEXT_BOX_WIDTH,
    )
    val textWidthDp = (clampedWidth * state.zoom).dp
    val handleGutterDp = 12.dp
    val handleGutterPx = 12f * density
    val padDp = 8.dp
    val padPx = 8f * density
    val offsetX = (worldX * k + state.panX - padPx - handleGutterPx).roundToInt()
    val offsetY = (ed.worldY * k + state.panY - padPx).roundToInt()

    val composeDensity = LocalDensity.current
    val textSizeSp = with(composeDensity) { (fontSize * k).toSp() }
    val lineHeightSp = with(composeDensity) { (fontSize * TextLayoutHelper.LINE_SPACING_MULT * k).toSp() }
    val composeAlign = when (alignment) {
        TextAlignment.LEFT -> TextAlign.Start
        TextAlignment.CENTER -> TextAlign.Center
        TextAlignment.RIGHT -> TextAlign.End
    }

    fun commit() {
        vm.syncTextDefaults(
            fontSize = fontSize,
            colorArgb = colorArgb,
            bold = bold,
            italic = italic,
            underline = underline,
            alignment = alignment,
            markColorPicked = colorArgb != ed.colorArgb,
        )
        val raw = tfv.text
        if (raw.isBlank()) {
            if (ed.editId != null) vm.deleteObject(ed.editId)
        } else {
            val explicitWidth = if (hasExplicitWidth || alignment != TextAlignment.LEFT) boxWidth else null
            if (ed.editId != null) {
                vm.updateText(
                    id = ed.editId,
                    newText = raw,
                    fontSize = fontSize,
                    colorArgb = colorArgb,
                    bold = bold,
                    italic = italic,
                    underline = underline,
                    alignment = alignment,
                    boxWidth = explicitWidth ?: boxWidth,
                    worldX = worldX,
                    worldY = ed.worldY,
                    normalizeTransform = ed.normalizeTransform,
                )
            } else {
                vm.addTextAt(
                    worldX = worldX,
                    worldY = ed.worldY,
                    text = raw,
                    fontSize = fontSize,
                    colorArgb = colorArgb,
                    bold = bold,
                    italic = italic,
                    underline = underline,
                    alignment = alignment,
                    boxWidth = explicitWidth,
                )
            }
        }
        onDone(null)
    }

    val backdropInteraction = remember { MutableInteractionSource() }
    val consumeInteraction = remember { MutableInteractionSource() }
    // Tocco fuori dal riquadro / barra = salva e chiude (niente perdita di dati).
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(interactionSource = backdropInteraction, indication = null) { commit() },
    ) {
        // Casella di testo posizionata al pixel sulla vista + maniglie laterali live per il reflow.
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset { IntOffset(offsetX, offsetY) },
        ) {
            Box(
                modifier = Modifier
                    .padding(horizontal = handleGutterDp)
                    .drawBehind {
                        val accent = Color(0xFF1B5FAA)
                        drawRoundRect(
                            color = accent,
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f, 6f),
                            style = Stroke(
                                width = 2f,
                                pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 6f), 0f),
                            ),
                        )
                    }
                    .background(Color(0x0A000000), RoundedCornerShape(6.dp))
                    .clickable(interactionSource = consumeInteraction, indication = null) {
                        runCatching { focusRequester.requestFocus() }
                    }
                    .padding(padDp)
                    .onGloballyPositioned { attached = true },
            ) {
                BasicTextField(
                    value = tfv,
                    onValueChange = { tfv = it },
                    modifier = Modifier
                        .focusRequester(focusRequester)
                        .width(textWidthDp)
                        .testTag("inline-text-field"),
                    singleLine = false,
                    textStyle = TextStyle(
                        color = Color(colorArgb),
                        fontSize = textSizeSp,
                        lineHeight = lineHeightSp,
                        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
                        fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
                        textDecoration = if (underline) TextDecoration.Underline else TextDecoration.None,
                        textAlign = composeAlign,
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                    cursorBrush = SolidColor(Color(colorArgb)),
                    decorationBox = { innerTextField ->
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            propagateMinConstraints = true,
                        ) {
                            if (tfv.text.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.text_placeholder),
                                    style = TextStyle(
                                        color = Color(colorArgb).copy(alpha = 0.42f),
                                        fontSize = textSizeSp,
                                        lineHeight = lineHeightSp,
                                        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
                                        fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
                                        textAlign = composeAlign,
                                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            innerTextField()
                        }
                    },
                )
            }
            // Maniglia sinistra: allarga/stringe il riquadro verso sinistra (reflow).
            InlineWidthPillHandle(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .testTag("inline-text-handle-left")
                    .pointerInput(ed) {
                        detectHorizontalDragGestures { change, dragAmount ->
                            change.consume()
                            val curK = kState.coerceAtLeast(0.1f)
                            val dxWorld = dragAmount / curK
                            val minW = maxOf(TextLayoutHelper.MIN_TEXT_WIDTH, fontSize * 1.5f)
                            val nextW = (boxWidth - dxWorld).coerceIn(minW, TextLayoutHelper.MAX_TEXT_BOX_WIDTH)
                            val actualDelta = boxWidth - nextW
                            boxWidth = nextW
                            worldX += actualDelta
                            hasExplicitWidth = true
                        }
                    },
            )
            // Maniglia destra: allarga/stringe il riquadro verso destra (reflow).
            InlineWidthPillHandle(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .testTag("inline-text-handle-right")
                    .pointerInput(ed) {
                        detectHorizontalDragGestures { change, dragAmount ->
                            change.consume()
                            val curK = kState.coerceAtLeast(0.1f)
                            val dxWorld = dragAmount / curK
                            val minW = maxOf(TextLayoutHelper.MIN_TEXT_WIDTH, fontSize * 1.5f)
                            boxWidth = (boxWidth + dxWorld).coerceIn(minW, TextLayoutHelper.MAX_TEXT_BOX_WIDTH)
                            hasExplicitWidth = true
                        }
                    },
            )
        }

        // Barra compatta di formattazione testo flottante stile VGnotes.
        Surface(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = topOverlayDp + 8.dp, start = 12.dp, end = 12.dp)
                .clickable(interactionSource = consumeInteraction, indication = null) { },
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = androidx.compose.foundation.BorderStroke(1.dp, VgTheme.colors.border),
            tonalElevation = 0.dp,
            shadowElevation = 8.dp,
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    TextFormatButtons(
                        fontSize = fontSize,
                        bold = bold,
                        italic = italic,
                        underline = underline,
                        alignment = alignment,
                        onFontSizeChange = { fontSize = it },
                        onToggleBold = { bold = !bold },
                        onToggleItalic = { italic = !italic },
                        onToggleUnderline = { underline = !underline },
                        onAlignmentChange = { alignment = it },
                    )
                    Spacer(Modifier.width(4.dp))
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(Color(colorArgb))
                            .border(2.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f), CircleShape)
                            .clickable { showColors = !showColors },
                    )
                    if (ed.editId != null) {
                        IconButton(
                            onClick = {
                                vm.deleteObject(ed.editId)
                                onDone(null)
                            },
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                VgLineIcons.Trash,
                                contentDescription = stringResource(R.string.text_delete),
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Surface(
                        onClick = { commit() },
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Default.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                stringResource(R.string.text_done),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                }
                if (showColors) {
                    Row(
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(top = 6.dp, bottom = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextColorSwatches(selectedColor = colorArgb) { picked ->
                            colorArgb = picked
                            showColors = false
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InlineWidthPillHandle(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.size(width = 24.dp, height = 40.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(width = 8.dp, height = 24.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color.White)
                .border(1.5.dp, Color(0xFF1B5FAA), RoundedCornerShape(4.dp)),
        )
    }
}

@Composable
private fun TextFormatButtons(
    fontSize: Float,
    bold: Boolean,
    italic: Boolean,
    underline: Boolean,
    alignment: TextAlignment,
    onFontSizeChange: (Float) -> Unit,
    onToggleBold: () -> Unit,
    onToggleItalic: () -> Unit,
    onToggleUnderline: () -> Unit,
    onAlignmentChange: (TextAlignment) -> Unit,
) {
    TextButton(
        onClick = { onFontSizeChange(stepFontSizeDown(fontSize)) },
        enabled = fontSize > TextLayoutHelper.MIN_FONT_SIZE + 0.5f,
        modifier = Modifier.defaultMinSize(minWidth = 36.dp, minHeight = 34.dp),
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
    ) { Text("A−") }
    Text(
        text = "${fontSize.roundToInt()}",
        style = MaterialTheme.typography.labelMedium,
        modifier = Modifier.padding(horizontal = 2.dp),
    )
    TextButton(
        onClick = { onFontSizeChange(stepFontSizeUp(fontSize)) },
        enabled = fontSize < TextLayoutHelper.MAX_FONT_SIZE - 0.5f,
        modifier = Modifier.defaultMinSize(minWidth = 36.dp, minHeight = 34.dp),
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
    ) { Text("A+") }
    FormatToggleIcon(NoteBelleIcons.FormatBold, stringResource(R.string.text_bold), bold, onToggleBold)
    FormatToggleIcon(NoteBelleIcons.FormatItalic, stringResource(R.string.text_italic), italic, onToggleItalic)
    FormatToggleIcon(NoteBelleIcons.FormatUnderlined, stringResource(R.string.text_underline), underline, onToggleUnderline)
    FormatToggleIcon(
        NoteBelleIcons.FormatAlignLeft,
        stringResource(R.string.text_align_left),
        alignment == TextAlignment.LEFT,
    ) { onAlignmentChange(TextAlignment.LEFT) }
    FormatToggleIcon(
        NoteBelleIcons.FormatAlignCenter,
        stringResource(R.string.text_align_center),
        alignment == TextAlignment.CENTER,
    ) { onAlignmentChange(TextAlignment.CENTER) }
    FormatToggleIcon(
        NoteBelleIcons.FormatAlignRight,
        stringResource(R.string.text_align_right),
        alignment == TextAlignment.RIGHT,
    ) { onAlignmentChange(TextAlignment.RIGHT) }
}

@Composable
private fun FormatToggleIcon(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color.Transparent),
    ) {
        Icon(
            icon,
            contentDescription = label,
            modifier = Modifier.size(18.dp),
            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun TextColorSwatches(selectedColor: Int, onSelectColor: (Int) -> Unit) {
    TEXT_PALETTE.forEach { argb ->
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(Color(argb))
                .border(
                    width = if (selectedColor == argb) 2.5.dp else 1.dp,
                    color = if (selectedColor == argb) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                    shape = CircleShape,
                )
                .clickable { onSelectColor(argb) },
        )
    }
}

// Selettore colori condiviso (sub-toolbar, personalizzazione slot e ricolor della selezione):
// quadrato HSV con tap/drag e mirino, slider hue, input hex sincronizzato con anteprima.
// Niente griglia duplicata dei colori già presenti nella barra.
@Composable
private fun ColorPickerPanel(selectedColor: Int, onPick: (Int) -> Unit) {
    var hsv by remember(selectedColor) {
        mutableStateOf(FloatArray(3).also { android.graphics.Color.colorToHSV(selectedColor, it) })
    }
    fun hsvToHex(h: FloatArray): String {
        val c = android.graphics.Color.HSVToColor(h)
        return String.format("%06X", 0xFFFFFF and c)
    }
    var hexText by remember(selectedColor) { mutableStateOf(hsvToHex(hsv)) }
    fun setHsv(h: Float, s: Float, v: Float) {
        val next = floatArrayOf(h, s, v)
        hsv = next
        hexText = hsvToHex(next)
    }
    val previewColor = Color(android.graphics.Color.HSVToColor(hsv))
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val currentHue by rememberUpdatedState(hsv[0])
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(152.dp)
                .clip(RoundedCornerShape(12.dp))
                .border(1.dp, VgTheme.colors.border, RoundedCornerShape(12.dp))
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        fun updateFrom(pos: Offset) {
                            val s = (pos.x / size.width).coerceIn(0f, 1f)
                            val v = 1f - (pos.y / size.height).coerceIn(0f, 1f)
                            setHsv(currentHue, s, v)
                        }
                        updateFrom(down.position)
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed) break
                            change.consume()
                            updateFrom(change.position)
                        }
                    }
                },
        ) {
            val hueColor = Color(android.graphics.Color.HSVToColor(floatArrayOf(hsv[0], 1f, 1f)))
            drawRect(brush = Brush.horizontalGradient(listOf(Color.White, hueColor)))
            drawRect(brush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
            val cx = hsv[1].coerceIn(0f, 1f) * size.width
            val cy = (1f - hsv[2].coerceIn(0f, 1f)) * size.height
            drawCircle(
                color = Color.Black.copy(alpha = 0.7f),
                radius = 8.dp.toPx(),
                center = Offset(cx, cy),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3.dp.toPx()),
            )
            drawCircle(
                color = Color.White,
                radius = 8.dp.toPx(),
                center = Offset(cx, cy),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.8.dp.toPx()),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                Color(0xFFFF0000),
                                Color(0xFFFFFF00),
                                Color(0xFF00FF00),
                                Color(0xFF00FFFF),
                                Color(0xFF0000FF),
                                Color(0xFFFF00FF),
                                Color(0xFFFF0000),
                            ),
                        ),
                    ),
            )
            Slider(
                value = hsv[0],
                onValueChange = { setHsv(it, hsv[1], hsv[2]) },
                valueRange = 0f..360f,
                modifier = Modifier.fillMaxWidth().testTag("color-hue"),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .border(1.dp, VgTheme.colors.border, RoundedCornerShape(10.dp)),
            ) {
                Box(Modifier.size(width = 22.dp, height = 36.dp).background(Color(selectedColor)))
                Box(Modifier.size(width = 22.dp, height = 36.dp).background(previewColor))
            }
            OutlinedTextField(
                value = hexText,
                onValueChange = { raw ->
                    val cleaned = raw.uppercase().filter { c -> c in "0123456789ABCDEF" }.take(6)
                    hexText = cleaned
                    if (cleaned.length == 6) {
                        cleaned.toIntOrNull(16)?.let { rgb ->
                            val parsed = FloatArray(3)
                            android.graphics.Color.colorToHSV(0xFF000000.toInt() or rgb, parsed)
                            hsv = parsed
                        }
                    }
                },
                label = { Text(stringResource(R.string.color_hex)) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).testTag("color-hex"),
            )
            androidx.compose.material3.FilledTonalButton(
                onClick = { hexText.toIntOrNull(16)?.let { onPick(0xFF000000.toInt() or it) } },
                enabled = hexText.length == 6,
                shape = RoundedCornerShape(12.dp),
            ) { Text(stringResource(R.string.color_apply), fontWeight = FontWeight.SemiBold) }
        }
    }
}

// Sub-toolbar unificata ancorata alla barra principale: raccoglie le impostazioni
// di TUTTI gli strumenti (disegno, gomma, testo, selezione).
@Composable
private fun ToolSubToolbar(
    state: EditorUiState,
    vm: EditorViewModel,
    vertical: Boolean,
    onInsertFormula: () -> Unit = {},
    aiSubToolbar: (@Composable (Boolean) -> Unit)? = null,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, com.notebelle.core.designsystem.theme.VgTheme.colors.border),
        tonalElevation = 0.dp,
        shadowElevation = 6.dp,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .padding(horizontal = 6.dp, vertical = 2.dp)
            .animateContentSize(),
    ) {
        if (vertical) {
            Column(
                modifier = Modifier
                    .width(180.dp)
                    .verticalScroll(androidx.compose.foundation.rememberScrollState())
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) { SubToolbarContent(state, vm, vertical = true, onInsertFormula = onInsertFormula, aiSubToolbar = aiSubToolbar) }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(androidx.compose.foundation.rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) { SubToolbarContent(state, vm, vertical = false, onInsertFormula = onInsertFormula, aiSubToolbar = aiSubToolbar) }
        }
    }
}

@Composable
private fun SubToolbarContent(
    state: EditorUiState,
    vm: EditorViewModel,
    vertical: Boolean,
    onInsertFormula: () -> Unit = {},
    aiSubToolbar: (@Composable (Boolean) -> Unit)? = null,
) {
    // Sub-toolbar dedicata AI (Chat + menu a cascata servizio + AI Avanzata)
    if (aiSubToolbar != null) {
        aiSubToolbar(vertical)
        return
    }
    // Pannello dedicato Pen Box: solo gestione astucci + visibilità, niente parametri penna.
    if (state.penBoxPanelOpen) {
        PenBoxSubContent(state, vm, vertical)
        return
    }
    when (state.tool) {
        is EditorTool.Ink -> InkSubContent(state, vm, vertical)
        is EditorTool.Shape -> ShapeSubContent(state, vm, vertical)
        EditorTool.Eraser -> EraserSubContent(state, vm, vertical)
        EditorTool.Text -> TextSubContent(state, vm, vertical, onInsertFormula = onInsertFormula)
        EditorTool.Select -> SelectSubContent(state, vm, vertical)
        EditorTool.Laser -> LaserSubContent(state, vm, vertical)
        EditorTool.Tape -> TapeSubContent(state, vm, vertical)
        else -> Unit
    }
}

/**
 * Sub-toolbar dedicata allo strumento Forme: selettore tipo di forma (con anteprima vettoriale),
 * colore, spessore, Secchiello Riempimento e Bordo tratteggiato.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ShapeSubContent(state: EditorUiState, vm: EditorViewModel, vertical: Boolean) {
    val activeKind = (state.tool as? EditorTool.Shape)?.kind ?: ShapeKind.RECT
    var showColorPicker by remember { mutableStateOf(false) }
    var shapeKindMenuOpen by remember { mutableStateOf(false) }

    @Composable
    fun shapeKindText(kind: ShapeKind): String = when (kind) {
        ShapeKind.RECT -> stringResource(R.string.shape_rect)
        ShapeKind.ELLIPSE -> stringResource(R.string.shape_ellipse)
        ShapeKind.LINE -> stringResource(R.string.shape_line)
        ShapeKind.ARROW -> stringResource(R.string.shape_arrow)
        ShapeKind.TRIANGLE -> stringResource(R.string.shape_triangle)
        ShapeKind.DIAMOND -> stringResource(R.string.shape_diamond)
        ShapeKind.POLYLINE -> stringResource(R.string.shape_polyline)
    }

    @Composable
    fun ShapeKindGlyph(kind: ShapeKind, tint: Color, sizeDp: Dp = 18.dp) {
        Canvas(modifier = Modifier.size(sizeDp)) {
            val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx())
            val pad = 2.dp.toPx()
            val w = size.width - pad * 2
            val h = size.height - pad * 2
            when (kind) {
                ShapeKind.RECT -> drawRect(tint, topLeft = Offset(pad, pad), size = androidx.compose.ui.geometry.Size(w, h), style = stroke)
                ShapeKind.ELLIPSE -> drawOval(tint, topLeft = Offset(pad, pad), size = androidx.compose.ui.geometry.Size(w, h), style = stroke)
                ShapeKind.LINE -> drawLine(tint, Offset(pad, size.height - pad), Offset(size.width - pad, pad), strokeWidth = 2.dp.toPx())
                ShapeKind.ARROW -> {
                    val end = Offset(size.width - pad, pad)
                    drawLine(tint, Offset(pad, size.height - pad), end, strokeWidth = 2.dp.toPx())
                    drawLine(tint, Offset(end.x - 5.dp.toPx(), end.y), end, strokeWidth = 2.dp.toPx())
                    drawLine(tint, Offset(end.x, end.y + 5.dp.toPx()), end, strokeWidth = 2.dp.toPx())
                }
                ShapeKind.TRIANGLE -> {
                    val p = androidx.compose.ui.graphics.Path().apply {
                        moveTo(size.width / 2f, pad)
                        lineTo(size.width - pad, size.height - pad)
                        lineTo(pad, size.height - pad)
                        close()
                    }
                    drawPath(p, tint, style = stroke)
                }
                ShapeKind.DIAMOND -> {
                    val p = androidx.compose.ui.graphics.Path().apply {
                        moveTo(size.width / 2f, pad)
                        lineTo(size.width - pad, size.height / 2f)
                        lineTo(size.width / 2f, size.height - pad)
                        lineTo(pad, size.height / 2f)
                        close()
                    }
                    drawPath(p, tint, style = stroke)
                }
                ShapeKind.POLYLINE -> {
                    val p = androidx.compose.ui.graphics.Path().apply {
                        moveTo(pad + w * 0.25f, pad)
                        lineTo(pad + w * 0.75f, pad)
                        lineTo(pad + w, pad + h * 0.5f)
                        lineTo(pad + w * 0.75f, pad + h)
                        lineTo(pad + w * 0.25f, pad + h)
                        lineTo(pad, pad + h * 0.5f)
                        close()
                    }
                    drawPath(p, tint, style = stroke)
                }
            }
        }
    }

    // Menu a cascata coerente con gli altri strumenti: mostra la forma attiva e apre l'elenco completo
    val shapeKindDropdown: @Composable () -> Unit = {
        Box {
            Surface(
                onClick = { shapeKindMenuOpen = true },
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                modifier = Modifier.testTag("shape-kind-dropdown"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ShapeKindGlyph(activeKind, MaterialTheme.colorScheme.primary, sizeDp = 17.dp)
                    Text(
                        text = shapeKindText(activeKind),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        text = "▾",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
            DropdownMenu(
                expanded = shapeKindMenuOpen,
                onDismissRequest = { shapeKindMenuOpen = false },
            ) {
                ShapeKind.entries.forEach { kind ->
                    val selected = activeKind == kind
                    DropdownMenuItem(
                        leadingIcon = {
                            ShapeKindGlyph(
                                kind = kind,
                                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                sizeDp = 18.dp,
                            )
                        },
                        text = {
                            Text(
                                text = shapeKindText(kind),
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                        },
                        onClick = {
                            shapeKindMenuOpen = false
                            vm.setTool(EditorTool.Shape(kind), openSubToolbar = true)
                        },
                        modifier = Modifier.testTag("shape-kind-${kind.name.lowercase()}"),
                    )
                }
            }
        }
    }

    val colors: @Composable () -> Unit = {
        state.toolbarColors.forEachIndexed { _, argb ->
            val isSelected = state.colorArgb == argb
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(Color(argb))
                    .border(
                        width = if (isSelected) 2.5.dp else 1.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                        shape = CircleShape,
                    )
                    .clickable { vm.setColor(argb) },
            )
        }
        IconButton(
            onClick = { showColorPicker = true },
            modifier = Modifier.size(30.dp),
        ) {
            Icon(
                VgLineIcons.Palette,
                contentDescription = stringResource(R.string.color_picker_title),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }

    // Slider spessore continuo coerente con Penna / Matita / Evidenziatore
    val thicknessSlider: @Composable () -> Unit = {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Slider(
                value = state.brushSize.coerceIn(1f, 20f),
                onValueChange = { vm.setBrushSize(it) },
                valueRange = 1f..20f,
                modifier = Modifier.width(if (vertical) 108.dp else 120.dp),
            )
            Text(
                text = "${state.brushSize.toInt()}pt",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    var shapeBrushMenuOpen by remember { mutableStateOf(false) }
    val shapeBrushDropdown: @Composable () -> Unit = {
        val brushOptions = listOf(
            com.notebelle.core.model.BrushType.PEN to (com.notebelle.core.designsystem.icons.VgPenTipStyle.PEN to stringResource(R.string.tool_pen)),
            com.notebelle.core.model.BrushType.PENCIL to (com.notebelle.core.designsystem.icons.VgPenTipStyle.PENCIL to stringResource(R.string.tool_pencil)),
            com.notebelle.core.model.BrushType.HIGHLIGHTER to (com.notebelle.core.designsystem.icons.VgPenTipStyle.HIGHLIGHTER to stringResource(R.string.tool_highlighter)),
        )
        val activeEntry = brushOptions.firstOrNull { it.first == state.shapeBrushType } ?: brushOptions.first()
        Box {
            Surface(
                onClick = { shapeBrushMenuOpen = true },
                shape = RoundedCornerShape(10.dp),
                color = VgTheme.colors.tonal,
                border = androidx.compose.foundation.BorderStroke(1.dp, VgTheme.colors.border),
                modifier = Modifier.testTag("shape-brush-dropdown"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    com.notebelle.core.designsystem.icons.VgPenTipIcon(
                        style = activeEntry.second.first,
                        color = Color(state.colorArgb),
                        size = 16.dp,
                    )
                    Text(
                        text = activeEntry.second.second,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "▾",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            DropdownMenu(
                expanded = shapeBrushMenuOpen,
                onDismissRequest = { shapeBrushMenuOpen = false },
            ) {
                brushOptions.forEach { (bt, pair) ->
                    val (tipStyle, labelText) = pair
                    val selected = state.shapeBrushType == bt
                    DropdownMenuItem(
                        leadingIcon = {
                            com.notebelle.core.designsystem.icons.VgPenTipIcon(
                                style = tipStyle,
                                color = if (selected) MaterialTheme.colorScheme.primary else Color(state.colorArgb),
                                size = 18.dp,
                            )
                        },
                        text = {
                            Text(
                                text = labelText,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                        },
                        onClick = {
                            shapeBrushMenuOpen = false
                            vm.setShapeBrushType(bt)
                        },
                    )
                }
            }
        }
    }

    val styleToggles: @Composable () -> Unit = {
        val canFill = activeKind != ShapeKind.LINE && activeKind != ShapeKind.ARROW
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            shapeBrushDropdown()
            if (canFill) {
                FilterChip(
                    selected = state.shapeFillEnabled,
                    onClick = { vm.toggleShapeFill() },
                    label = { Text(stringResource(R.string.shape_fill_toggle)) },
                    modifier = Modifier.testTag("shape-fill-toggle"),
                )
            }
            FilterChip(
                selected = state.shapeDashed,
                onClick = { vm.toggleShapeDashed() },
                label = { Text(stringResource(R.string.shape_dashed_toggle)) },
                modifier = Modifier.testTag("shape-dashed-toggle"),
            )
        }
    }

    if (vertical) {
        shapeKindDropdown()
        thicknessSlider()
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { colors() }
        styleToggles()
    } else {
        shapeKindDropdown()
        thicknessSlider()
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) { colors() }
        styleToggles()
    }

    if (showColorPicker) {
        AlertDialog(
            onDismissRequest = { showColorPicker = false },
            title = { Text(stringResource(R.string.color_picker_title)) },
            text = {
                ColorPickerPanel(selectedColor = state.colorArgb) { picked ->
                    vm.setColor(picked)
                    showColorPicker = false
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showColorPicker = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

// Sub-toolbar DEDICATA alla Pen Box: toggle visibilità dell'astuccio flottante +
// gestione astucci (switch/crea/rinomina/elimina). NIENTE colore/spessore/opacità:
// quelli restano nelle sub-toolbar di Penna/Matita/Evidenziatore e nello slot.
@Composable
private fun PenBoxSubContent(state: EditorUiState, vm: EditorViewModel, vertical: Boolean) {
    val visibility: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(if (state.penBoxVisible) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color.Transparent)
                .clickable { vm.setPenBoxVisible(!state.penBoxVisible) }
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                VgLineIcons.PenCase,
                contentDescription = stringResource(R.string.pen_box_show),
                modifier = Modifier.size(18.dp),
                tint = if (state.penBoxVisible) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                stringResource(if (state.penBoxVisible) R.string.pen_box_show_on else R.string.pen_box_show_off),
                style = MaterialTheme.typography.labelMedium,
                color = if (state.penBoxVisible) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
    if (vertical) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            visibility()
            PenBoxSwitcher(state, vm, vertical = true)
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            visibility()
            PenBoxSwitcher(state, vm, vertical = false)
        }
    }
}

// Sotto-barra dello strumento Selezione: scelta esplicita tra lazo a mano
// libera e freccia (tap su oggetto per selezionare/spostare/ridimensionare).
@Composable
private fun SelectSubContent(state: EditorUiState, vm: EditorViewModel, vertical: Boolean) {
    val modes: @Composable () -> Unit = {
        SelectMode.entries.forEach { mode ->
            val selected = state.selectMode == mode
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color.Transparent)
                    .clickable { vm.setSelectMode(mode); vm.closeSubToolbar() }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = if (mode == SelectMode.LASSO) LassoIcon else CursorArrowIcon,
                    contentDescription = selectModeLabel(mode),
                    modifier = Modifier.size(18.dp),
                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    selectModeLabel(mode),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        // Ritaglio libero → Sticker (funziona anche direttamente sopra pagine PDF bloccate!)
        Surface(
            onClick = { vm.setCropStickerMode(!state.cropStickerMode) },
            shape = RoundedCornerShape(8.dp),
            color = if (state.cropStickerMode) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
            modifier = Modifier.testTag("subbar-crop-sticker"),
        ) {
            Text(
                text = "Ritaglia Sticker",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = if (state.cropStickerMode) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
    if (vertical) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { modes() }
        Text(stringResource(R.string.subbar_select_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) { modes() }
        Text(stringResource(R.string.subbar_select_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun selectModeLabel(mode: SelectMode): String = when (mode) {
    SelectMode.LASSO -> stringResource(R.string.select_lasso)
    SelectMode.ARROW -> stringResource(R.string.select_arrow)
}

@Composable
private fun InkSubContent(state: EditorUiState, vm: EditorViewModel, vertical: Boolean) {
    val context = LocalContext.current
    val thicknessPresets = listOf(2f, 4f, 8f, 14f)
    // In modifica preset (editingPresetId) le variazioni si applicano subito e la
    // sub-toolbar resta aperta; altrimenti si chiude alla selezione (comportamento storico).
    val keepOpen = state.editingPresetId != null
    var showColorPicker by remember { mutableStateOf(false) }
    var editingColorSlotIndex by remember { mutableStateOf<Int?>(null) }
    val colors: @Composable () -> Unit = {
        state.toolbarColors.forEachIndexed { index, argb ->
            val isSelected = state.colorArgb == argb
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(Color(argb))
                    .border(
                        width = if (isSelected) 2.5.dp else 1.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                        shape = CircleShape,
                    )
                    .testTag("toolbar-color-slot-$index")
                    .combinedClickable(
                        onClick = { vm.setColor(argb); if (!keepOpen) vm.closeSubToolbar() },
                        onLongClick = {
                            editingColorSlotIndex = index
                            showColorPicker = true
                        },
                    ),
            )
        }
    }
    // Apre il selettore per un colore personalizzato senza modificare gli slot della barra.
    val customColorButton: @Composable () -> Unit = {
        IconButton(
            onClick = {
                editingColorSlotIndex = null
                showColorPicker = true
            },
            modifier = Modifier.size(34.dp).testTag("color-picker-open"),
        ) {
            Icon(
                VgLineIcons.Palette,
                contentDescription = stringResource(R.string.color_picker_title),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
    val thickness: @Composable () -> Unit = {
        val activeColor = Color(state.colorArgb)
        thicknessPresets.forEach { t ->
            val selected = kotlin.math.abs(state.brushSize - t) < 0.6f
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                    .then(
                        if (selected) Modifier.border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), RoundedCornerShape(9.dp))
                        else Modifier,
                    )
                    .clickable { vm.setBrushSize(t); if (!keepOpen) vm.closeSubToolbar() },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size((t * 1.25f + 2f).dp.coerceAtMost(18.dp))
                        .clip(CircleShape)
                        .background(activeColor)
                        .border(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), CircleShape),
                )
            }
        }
    }
    // Selettore stile tratto compatto a cascata (B.4) con anteprima disegnata del tratto.
    val activeBrush = (state.tool as? EditorTool.Ink)?.brush
    var patternMenuOpen by remember { mutableStateOf(false) }
    val strokePatterns: @Composable () -> Unit = {
        if (activeBrush == com.notebelle.core.model.BrushType.PEN || activeBrush == com.notebelle.core.model.BrushType.PENCIL) {
            Box {
                Surface(
                    onClick = { patternMenuOpen = true },
                    shape = RoundedCornerShape(10.dp),
                    color = VgTheme.colors.tonal,
                    border = androidx.compose.foundation.BorderStroke(1.dp, VgTheme.colors.border),
                    modifier = Modifier.testTag("stroke-pattern-dropdown"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        StrokePatternPreviewCanvas(
                            pattern = state.strokePattern,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(width = 38.dp, height = 16.dp),
                        )
                        Text(
                            text = "▾",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                DropdownMenu(
                    expanded = patternMenuOpen,
                    onDismissRequest = { patternMenuOpen = false },
                ) {
                    com.notebelle.core.model.StrokePattern.entries.forEach { pat ->
                        val selected = state.strokePattern == pat
                        val labelRes = when (pat) {
                            com.notebelle.core.model.StrokePattern.SOLID -> R.string.pattern_solid
                            com.notebelle.core.model.StrokePattern.FOUNTAIN -> R.string.pattern_fountain
                            com.notebelle.core.model.StrokePattern.DASHED -> R.string.pattern_dashed
                            com.notebelle.core.model.StrokePattern.DOTTED -> R.string.pattern_dotted
                        }
                        DropdownMenuItem(
                            modifier = Modifier.testTag("stroke-pattern-${pat.name}"),
                            leadingIcon = {
                                StrokePatternPreviewCanvas(
                                    pattern = pat,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(width = 48.dp, height = 18.dp),
                                )
                            },
                            text = {
                                Text(
                                    text = stringResource(labelRes),
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                )
                            },
                            trailingIcon = if (selected) {
                                { Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp)) }
                            } else null,
                            onClick = {
                                vm.setStrokePattern(pat)
                                patternMenuOpen = false
                            },
                        )
                    }
                }
            }
        }
    }
    // Toggle "linea dritta automatica" visibile solo per l'evidenziatore.
    val straightToggle: @Composable () -> Unit = {
        if ((state.tool as? EditorTool.Ink)?.brush == com.notebelle.core.model.BrushType.HIGHLIGHTER) {
            val on = state.highlighterStraightLine
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (on) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color.Transparent)
                    .clickable { vm.toggleHighlighterStraightLine() }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text(
                    stringResource(R.string.highlighter_straight_line),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
    // Selettore strumento live in modifica preset: cambia il tipo senza conferma.
    val editTools: @Composable () -> Unit = {
        if (state.editingPresetId != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(com.notebelle.core.model.BrushType.PEN, com.notebelle.core.model.BrushType.PENCIL, com.notebelle.core.model.BrushType.HIGHLIGHTER).forEach { bt ->
                    val sel = (state.tool as? EditorTool.Ink)?.brush == bt
                    FilterChip(selected = sel, onClick = { vm.setEditingPresetBrush(bt) }, label = { Text(penBoxBrushLabel(bt)) })
                }
            }
        }
    }
    // Azioni Pen Box 1-tap. In modifica preset le variazioni sono già salvate
    // istantaneamente (niente pulsante "Aggiorna"/conferma): resta solo Rimuovi.
    val penBoxActions: @Composable () -> Unit = {
        val editing = state.editingPresetId != null
        // In modifica live niente pulsanti: le variazioni si applicano subito e
        // l'eliminazione avviene dalla x sullo slot (modalità gestione).
        if (!editing) {
            val match = vm.matchingPreset()
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (match != null) {
                    PenBoxActionChip(stringResource(R.string.pen_box_remove_matching), Icons.Default.Delete) { vm.removeMatchingPreset() }
                } else {
                    PenBoxActionChip(stringResource(R.string.pen_box_add_short), Icons.Default.Add) {
                        if (!vm.addCurrentToPenBox()) {
                            Toast.makeText(context, R.string.pen_box_limit_pens, Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }
    }
    // WP4: "Penna avanzate" apribile dalla sub-toolbar (sheet condiviso con Settings).
    val penAdvancedButton: @Composable () -> Unit = {
        IconButton(onClick = { vm.setPenAdvancedOpen(true) }, modifier = Modifier.size(34.dp)) {
            Icon(
                VgLineIcons.Sliders,
                contentDescription = stringResource(R.string.pen_advanced_title),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
    if (vertical) {
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { colors(); customColorButton() }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { thickness() }
        SliderWithLabel(NoteBelleIcons.LineWeight, stringResource(R.string.label_thickness), state.brushSize, 1f..30f, "${state.brushSize.roundToInt()} px") { vm.setBrushSize(it) }
        SliderWithLabel(NoteBelleIcons.Opacity, stringResource(R.string.label_opacity), state.brushOpacity, 0.05f..1f, "${(state.brushOpacity * 100).roundToInt()}%") { vm.setBrushOpacity(it) }
        strokePatterns()
        straightToggle()
        editTools()
        penBoxActions()
        penAdvancedButton()
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) { colors(); customColorButton() }
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) { thickness() }
        SliderWithLabel(NoteBelleIcons.LineWeight, stringResource(R.string.label_thickness), state.brushSize, 1f..30f, "${state.brushSize.roundToInt()} px", Modifier.width(96.dp)) { vm.setBrushSize(it) }
        SliderWithLabel(NoteBelleIcons.Opacity, stringResource(R.string.label_opacity), state.brushOpacity, 0.05f..1f, "${(state.brushOpacity * 100).roundToInt()}%", Modifier.width(86.dp)) { vm.setBrushOpacity(it) }
        strokePatterns()
        straightToggle()
        editTools()
        penBoxActions()
        penAdvancedButton()
    }
    if (showColorPicker) {
        val slotIdx = editingColorSlotIndex
        val initialColor = if (slotIdx != null && slotIdx in state.toolbarColors.indices) {
            state.toolbarColors[slotIdx]
        } else {
            state.colorArgb
        }
        AlertDialog(
            onDismissRequest = { showColorPicker = false; editingColorSlotIndex = null },
            shape = RoundedCornerShape(20.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(
                    stringResource(
                        if (slotIdx != null) R.string.color_slot_edit_title else R.string.color_picker_title,
                    ),
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                ColorPickerPanel(selectedColor = initialColor) { picked ->
                    if (slotIdx != null) {
                        vm.setToolbarColorSlot(slotIdx, picked)
                    } else {
                        vm.setColor(picked)
                    }
                    showColorPicker = false
                    editingColorSlotIndex = null
                    if (!keepOpen) vm.closeSubToolbar()
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showColorPicker = false; editingColorSlotIndex = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

// Switcher multi-astuccio (Fase 2): TUTTO nella sub-toolbar. Lista astucci con
// anteprima dei colori delle penne, tap = commuta, '+' = crea (disabilitato a 8),
// rinomina inline ed elimina con conferma sull'astuccio attivo. Niente popup.
@Composable
private fun PenBoxSwitcher(state: EditorUiState, vm: EditorViewModel, vertical: Boolean) {
    val context = LocalContext.current
    val boxes = state.penBoxes
    if (boxes.isEmpty()) return
    var renamingId by remember { mutableStateOf<String?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleteId by remember { mutableStateOf<String?>(null) }
    val full = boxes.size >= com.notebelle.core.model.PenBoxCodec.MAX_BOXES

    val chips: @Composable () -> Unit = {
        boxes.forEach { box ->
            val active = box.id == state.activePenBoxId
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color.Transparent)
                    .clickable { vm.setActivePenBox(box.id) }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    box.presets.take(4).forEach { p ->
                        Box(Modifier.size(8.dp).clip(CircleShape).background(Color(p.colorArgb)))
                    }
                }
                Text(
                    box.name,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
                if (active) {
                    Icon(
                        Icons.Default.Create,
                        contentDescription = stringResource(R.string.pen_box_rename),
                        modifier = Modifier
                            .size(14.dp)
                            .clickable { renamingId = box.id; renameText = box.name },
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (boxes.size > 1) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = stringResource(R.string.pen_box_menu_delete),
                            modifier = Modifier
                                .size(14.dp)
                                .clickable { deleteId = box.id },
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
        Icon(
            Icons.Default.Add,
            contentDescription = stringResource(R.string.pen_box_new),
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .clickable(enabled = !full) {
                    if (!vm.createPenBox("")) {
                        Toast.makeText(context, R.string.pen_box_limit_boxes, Toast.LENGTH_SHORT).show()
                    }
                }
                .padding(2.dp),
            tint = if (full) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f) else MaterialTheme.colorScheme.primary,
        )
    }
    val renameField: @Composable () -> Unit = {
        if (renamingId != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it.take(com.notebelle.core.model.PenBoxCodec.MAX_NAME_LEN) },
                    singleLine = true,
                    modifier = Modifier.widthIn(max = 150.dp),
                    textStyle = MaterialTheme.typography.labelMedium,
                )
                TextButton(onClick = { vm.renamePenBox(renamingId!!, renameText); renamingId = null }) {
                    Text(stringResource(R.string.pen_box_action_save))
                }
            }
        }
    }
    if (vertical) {
        Text(stringResource(R.string.pen_boxes_title), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { chips() }
        renameField()
    } else {
        Text(stringResource(R.string.pen_boxes_title), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) { chips() }
        renameField()
    }
    if (deleteId != null) {
        AlertDialog(
            onDismissRequest = { deleteId = null },
            title = { Text(stringResource(R.string.pen_box_delete_title)) },
            text = { Text(stringResource(R.string.pen_box_delete_msg)) },
            confirmButton = {
                TextButton(onClick = { vm.deletePenBox(deleteId!!); deleteId = null }) {
                    Text(stringResource(R.string.pen_box_menu_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteId = null }) { Text(stringResource(R.string.pen_box_action_cancel)) }
            },
        )
    }
}

// Chip azione Pen Box nella sub-toolbar (1-tap, senza dialog).
@Composable
private fun PenBoxActionChip(label: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun EraserSubContent(state: EditorUiState, vm: EditorViewModel, vertical: Boolean) {
    val modes: @Composable () -> Unit = {
        EraserMode.entries.forEach { mode ->
            val selected = state.eraserMode == mode
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color.Transparent)
                    .clickable { vm.setEraserMode(mode); vm.closeSubToolbar() }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text(
                    eraserModeLabel(mode),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
    if (vertical) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { modes() }
        SliderWithLabel(NoteBelleIcons.RadioButtonUnchecked, stringResource(R.string.label_eraser_size), state.eraserSize, 8f..80f, "${state.eraserSize.roundToInt()} px") { vm.setEraserSize(it) }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) { modes() }
        SliderWithLabel(NoteBelleIcons.RadioButtonUnchecked, stringResource(R.string.label_eraser_size), state.eraserSize, 8f..80f, "${state.eraserSize.roundToInt()} px", Modifier.width(134.dp)) { vm.setEraserSize(it) }
    }
}

@Composable
private fun TextSubContent(
    state: EditorUiState,
    vm: EditorViewModel,
    vertical: Boolean,
    onInsertFormula: () -> Unit = {},
) {
    val formatRow: @Composable () -> Unit = {
        TextFormatButtons(
            fontSize = state.textFontSize,
            bold = state.textBold,
            italic = state.textItalic,
            underline = state.textUnderline,
            alignment = state.textAlignment,
            onFontSizeChange = { vm.setTextFontSize(it) },
            onToggleBold = { vm.toggleTextBold() },
            onToggleItalic = { vm.toggleTextItalic() },
            onToggleUnderline = { vm.toggleTextUnderline() },
            onAlignmentChange = { vm.setTextAlignment(it) },
        )
    }
    val formulaButton: @Composable () -> Unit = {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .testTag("text-sub-insert-formula")
                .clickable {
                    vm.closeSubToolbar()
                    onInsertFormula()
                },
        ) {
            Text(
                text = "∑ Formula",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
    val colors: @Composable () -> Unit = {
        TextColorSwatches(selectedColor = state.textColorArgb) { argb ->
            vm.setTextColor(argb)
        }
    }
    if (vertical) {
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) { colors() }
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) { formatRow() }
        formulaButton()
    } else {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) { colors() }
        Box(
            modifier = Modifier
                .width(1.dp)
                .height(22.dp)
                .background(MaterialTheme.colorScheme.outlineVariant),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) { formatRow() }
        Box(
            modifier = Modifier
                .width(1.dp)
                .height(22.dp)
                .background(MaterialTheme.colorScheme.outlineVariant),
        )
        formulaButton()
    }
}

// Slider con etichetta + valore numerico live in pillola compatta VGnotes.
@Composable
private fun SliderWithLabel(
    icon: ImageVector,
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueText: String = "${value.roundToInt()}",
    modifier: Modifier = Modifier,
    onValueChange: (Float) -> Unit,
) {
    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Slider(value = value, onValueChange = onValueChange, valueRange = range)
    }
}

// ---- Dialoghi essenziali ----------------------------------------------------

@Composable
private fun TextInputDialog(title: String, initial: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().testTag("dialog-input"),
            )
        },
        confirmButton = {
            TextButton(onClick = { if (value.isNotBlank()) onConfirm(value) }, enabled = value.isNotBlank()) {
                Text(stringResource(R.string.action_save), fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun ChoiceDialog(title: String, options: List<Template>, current: Template?, onDismiss: () -> Unit, onConfirm: (Template) -> Unit) {
    var selected by remember { mutableStateOf(current ?: options.first()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                options.forEach { t ->
                    Surface(
                        onClick = { selected = t },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected == t) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else Color.Transparent,
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = selected == t, onClick = { selected = t })
                            Text(templateLabel(t), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(selected) }) {
                Text(stringResource(R.string.action_save), fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun VersionPreviewDialog(preview: VersionPreview, onDismiss: () -> Unit, onRestore: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(preview.version.label ?: formatVersionDate(preview.version.createdAt)) },
        text = {
            Column {
                val bitmap = preview.bitmap
                if (bitmap != null) {
                    androidx.compose.foundation.Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = stringResource(R.string.editor_preview),
                        modifier = Modifier.fillMaxWidth().height(240.dp),
                        contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                    )
                } else {
                    Text(stringResource(R.string.editor_version_empty_scene))
                }
            }
        },
        confirmButton = { TextButton(onClick = onRestore) { Text(stringResource(R.string.action_restore)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
    )
}

// ---- Etichette ---------------------------------------------------------------

@Composable
private fun templateLabel(template: Template): String = when (template) {
    Template.BLANK -> stringResource(R.string.template_blank)
    Template.RULED -> stringResource(R.string.template_ruled)
    Template.GRID -> stringResource(R.string.template_grid)
    Template.DOTS -> stringResource(R.string.template_dots)
    Template.CORNELL -> stringResource(R.string.template_cornell)
    Template.TIMELINE -> stringResource(R.string.template_timeline)
    Template.MINDMAP -> stringResource(R.string.template_mindmap)
    Template.TABLE -> stringResource(R.string.template_table)
    Template.WIDE_SHEET -> stringResource(R.string.template_wide_sheet)
    Template.ISOMETRIC -> stringResource(R.string.template_isometric)
    Template.STAFF -> stringResource(R.string.template_staff)
    Template.PLANNER_DAILY -> stringResource(R.string.template_planner_daily)
    Template.PLANNER_WEEKLY -> stringResource(R.string.template_planner_weekly)
    Template.PLANNER_MONTHLY -> stringResource(R.string.template_planner_monthly)
}

@Composable
private fun eraserModeLabel(mode: EraserMode): String = when (mode) {
    EraserMode.STROKE -> stringResource(R.string.eraser_stroke)
    EraserMode.FRAGMENT -> stringResource(R.string.eraser_fragment)
    EraserMode.LASSO -> stringResource(R.string.eraser_lasso)
}

private fun penBoxBrushLabel(type: com.notebelle.core.model.BrushType): String = when (type) {
    com.notebelle.core.model.BrushType.PEN -> com.notebelle.core.model.l10nText("Penna", "Pen")
    com.notebelle.core.model.BrushType.PENCIL -> com.notebelle.core.model.l10nText("Matita", "Pencil")
    com.notebelle.core.model.BrushType.HIGHLIGHTER -> com.notebelle.core.model.l10nText("Evidenziatore", "Highlighter")
    com.notebelle.core.model.BrushType.ERASER -> com.notebelle.core.model.l10nText("Gomma", "Eraser")
}

private fun formatVersionDate(millis: Long): String =
    java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.getDefault()).format(java.util.Date(millis))

/**
 * Anteprima grafica disegnata dello stile di tratto per il menu a cascata (B.4).
 */
@Composable
private fun StrokePatternPreviewCanvas(
    pattern: com.notebelle.core.model.StrokePattern,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cy = h * 0.5f
        val strokePx = 2.6.dp.toPx()
        when (pattern) {
            com.notebelle.core.model.StrokePattern.SOLID -> {
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(2f, cy + h * 0.12f)
                    cubicTo(w * 0.32f, cy - h * 0.35f, w * 0.68f, cy + h * 0.35f, w - 2f, cy - h * 0.12f)
                }
                drawPath(path, color = color, style = Stroke(width = strokePx, cap = androidx.compose.ui.graphics.StrokeCap.Round))
            }
            com.notebelle.core.model.StrokePattern.DASHED -> {
                drawLine(
                    color = color,
                    start = Offset(2f, cy),
                    end = Offset(w - 2f, cy),
                    strokeWidth = strokePx,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round,
                    pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(strokePx * 2.8f, strokePx * 2.0f), 0f),
                )
            }
            com.notebelle.core.model.StrokePattern.DOTTED -> {
                drawLine(
                    color = color,
                    start = Offset(3f, cy),
                    end = Offset(w - 3f, cy),
                    strokeWidth = strokePx,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round,
                    pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(0.5f, strokePx * 2.2f), 0f),
                )
            }
            com.notebelle.core.model.StrokePattern.FOUNTAIN -> {
                // Onda calligrafica con spessore modulato dall'angolo rispetto al pennino a 45°
                val steps = 18
                var prevX = 2f
                var prevY = cy + h * 0.18f
                for (i in 1..steps) {
                    val t = i.toFloat() / steps
                    val x = 2f + (w - 4f) * t
                    val y = cy + kotlin.math.sin(t * kotlin.math.PI * 2.0).toFloat() * (h * 0.28f)
                    val angle = kotlin.math.atan2((y - prevY).toDouble(), (x - prevX).toDouble())
                    val factor = 0.35f + 1.15f * kotlin.math.abs(kotlin.math.sin(angle - kotlin.math.PI / 4.0)).toFloat()
                    drawLine(
                        color = color,
                        start = Offset(prevX, prevY),
                        end = Offset(x, y),
                        strokeWidth = strokePx * factor,
                        cap = androidx.compose.ui.graphics.StrokeCap.Round,
                    )
                    prevX = x
                    prevY = y
                }
            }
        }
    }
}

/**
 * Bandierine segnalibro visive posizionate sul foglio (B.1):
 * 1 tap salta al segnalibro collegato (nella stessa nota o in un'altra nota),
 * drag per riposizionare liberamente sul foglio, pulsante X per rimuovere.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun BookmarkPinsOverlay(
    state: EditorUiState,
    vm: EditorViewModel,
    density: Float,
    bookmarksById: Map<String, com.notebelle.core.model.Bookmark>,
    onJumpCrossNote: (targetDocId: String, worldX: Float, worldY: Float) -> Unit,
    onLongPressPin: (com.notebelle.core.model.Bookmark) -> Unit,
) {
    val pins by vm.bookmarkPins.collectAsStateWithLifecycle()
    if (pins.isEmpty()) return
    val k = (state.zoom * density).coerceAtLeast(1e-3f)
    val kState by rememberUpdatedState(k)

    Box(modifier = Modifier.fillMaxSize()) {
        pins.forEach { pin ->
            var dragDx by remember(pin.id) { mutableStateOf(0f) }
            var dragDy by remember(pin.id) { mutableStateOf(0f) }
            val sx = (pin.worldX * k + state.panX + dragDx).roundToInt()
            val sy = (pin.worldY * k + state.panY + dragDy).roundToInt()
            val linkedBookmark = bookmarksById[pin.targetBookmarkId]
            val ribbonColor = Color(linkedBookmark?.colorArgb ?: pin.colorArgb)
            val displayTitle = linkedBookmark?.title ?: pin.title
            // Bandierina minimalista (3A/4A): compatta, senza 'X' esposta,
            // tap per saltare, drag per riposizionare, long-press per Rinomina/Colore/Elimina.
            Surface(
                shape = RoundedCornerShape(topStart = 4.dp, topEnd = 10.dp, bottomEnd = 10.dp, bottomStart = 4.dp),
                color = ribbonColor.copy(alpha = 0.16f),
                border = androidx.compose.foundation.BorderStroke(1.2.dp, ribbonColor.copy(alpha = 0.85f)),
                shadowElevation = 2.dp,
                modifier = Modifier
                    .offset { IntOffset(sx, sy) }
                    .testTag("bookmark-pin-${pin.id}")
                    .pointerInput(pin.id, pin.worldX, pin.worldY) {
                        detectDragGestures(
                            onDragEnd = {
                                val nextX = pin.worldX + dragDx / kState
                                val nextY = pin.worldY + dragDy / kState
                                dragDx = 0f
                                dragDy = 0f
                                vm.moveBookmarkPin(pin.id, nextX, nextY)
                            },
                            onDragCancel = {
                                dragDx = 0f
                                dragDy = 0f
                            },
                            onDrag = { change, amount ->
                                change.consume()
                                dragDx += amount.x
                                dragDy += amount.y
                            },
                        )
                    }
                    .combinedClickable(
                        onClick = {
                            if (pin.targetDocId == state.documentId) {
                                vm.jumpToWorld(pin.targetWorldX, pin.targetWorldY, pin.targetZoom)
                            } else {
                                onJumpCrossNote(pin.targetDocId, pin.targetWorldX, pin.targetWorldY)
                            }
                        },
                        onLongClick = {
                            if (linkedBookmark != null) {
                                onLongPressPin(linkedBookmark)
                            } else {
                                vm.deleteBookmarkPin(pin.id)
                            }
                        },
                    ),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 4.dp, end = 6.dp, top = 3.dp, bottom = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 3.dp, height = 14.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(ribbonColor),
                    )
                    Icon(
                        VgLineIcons.Bookmark,
                        contentDescription = displayTitle,
                        tint = ribbonColor,
                        modifier = Modifier.size(13.dp),
                    )
                    if (state.canvasType == CanvasType.INFINITE || pin.targetDocId != state.documentId) {
                        Text(
                            text = displayTitle,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 96.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SaveToLibraryDialog(
    existingCategories: List<String>,
    suggestedName: String,
    onDismiss: () -> Unit,
    onSave: (name: String, category: String) -> Unit,
) {
    var libName by remember { mutableStateOf(suggestedName) }
    var selectedCategory by remember { mutableStateOf(existingCategories.firstOrNull() ?: "Personali") }
    var customCategoryMode by remember { mutableStateOf(false) }
    var customCategoryName by remember { mutableStateOf("") }
    var categoryMenuOpen by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        title = { Text(stringResource(R.string.library_save_title)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = libName,
                    onValueChange = { libName = it },
                    label = { Text(stringResource(R.string.library_item_name)) },
                    placeholder = { Text("Elemento") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                // Menu a cascata Pacchetto / Categoria
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.library_item_category),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Box {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            border = androidx.compose.foundation.BorderStroke(1.dp, VgTheme.colors.border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { categoryMenuOpen = true },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = if (customCategoryMode) {
                                        com.notebelle.core.designsystem.locale.l10n("+ Nuovo pacchetto…", "+ New pack…")
                                    } else {
                                        selectedCategory
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text("▾", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        DropdownMenu(
                            expanded = categoryMenuOpen,
                            onDismissRequest = { categoryMenuOpen = false },
                        ) {
                            existingCategories.forEach { cat ->
                                DropdownMenuItem(
                                    text = { Text(cat) },
                                    trailingIcon = {
                                        if (!customCategoryMode && selectedCategory == cat) {
                                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                        }
                                    },
                                    onClick = {
                                        selectedCategory = cat
                                        customCategoryMode = false
                                        categoryMenuOpen = false
                                    },
                                )
                            }
                            androidx.compose.material3.HorizontalDivider()
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "+ Crea nuovo pacchetto...",
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                },
                                onClick = {
                                    customCategoryMode = true
                                    categoryMenuOpen = false
                                },
                            )
                        }
                    }
                    if (customCategoryMode) {
                        OutlinedTextField(
                            value = customCategoryName,
                            onValueChange = { customCategoryName = it },
                            label = { Text("Nome nuovo pacchetto") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val finalCategory = if (customCategoryMode) {
                        customCategoryName.trim().ifBlank { "Personali" }
                    } else {
                        selectedCategory.trim().ifBlank { "Personali" }
                    }
                    val finalName = libName.trim().ifBlank { "Elemento" }
                    onSave(finalName, finalCategory)
                },
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}
