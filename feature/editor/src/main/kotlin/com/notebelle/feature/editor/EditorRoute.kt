package com.notebelle.feature.editor

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.view.DragEvent
import android.view.KeyEvent
import android.view.View
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.notebelle.feature.editor.audio.AudioMiniPlayerBar
import com.notebelle.feature.editor.audio.AudioRecordingService
import com.notebelle.feature.editor.audio.AudioTracksSideSheet
import kotlinx.coroutines.launch

@Composable
fun EditorRoute(
    documentId: String,
    onBack: () -> Unit,
    onOpenLink: (targetDocId: String, targetObjectId: String?, x: Float?, y: Float?) -> Unit = { _, _, _, _ -> },
    initialObjectId: String? = null,
    initialX: Float? = null,
    initialY: Float? = null,
    initialPdfUri: String? = null,
    initialTrackId: String? = null,
    initialAudioMs: Long? = null,
    initialTranscriptQuery: String? = null,
    initialSearchSource: String? = null,
    onOpenSettings: () -> Unit = {},
    onSplitDocumentChanged: (String?) -> Unit = {},
    viewModel: EditorViewModel = hiltViewModel(),
    secondaryViewModel: EditorViewModel? = null,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var primaryDocId by rememberSaveable(documentId) { mutableStateOf(documentId) }
    var splitDocId by rememberSaveable(documentId) { mutableStateOf<String?>(null) }
    var activePane by rememberSaveable(documentId) { mutableIntStateOf(0) }
    var swapped by rememberSaveable(documentId) { mutableStateOf(false) }
    var splitFraction by rememberSaveable(documentId) { mutableFloatStateOf(0.5f) }
    var splitPickerTargetPane by remember { mutableStateOf<Int?>(null) }

    // Stato UI Audio (5B)
    var audioTracksSheetOpen by remember { mutableStateOf(false) }

    LaunchedEffect(primaryDocId) {
        viewModel.open(primaryDocId)
        if (primaryDocId == documentId) {
            if (initialObjectId != null || (initialX != null && initialY != null)) {
                viewModel.requestInitialJump(initialObjectId, initialX, initialY)
            } else if (initialTrackId == null && !initialTranscriptQuery.isNullOrBlank()) {
                viewModel.requestInitialSearchJump(initialTranscriptQuery, initialSearchSource)
            }
        }
    }
    val primaryState by viewModel.uiState.collectAsStateWithLifecycle()

    // Il secondo EditorViewModel viene risolto solo quando la vista divisa è attiva:
    // nessun costo in memoria in vista singola e piena compatibilità coi test senza Hilt.
    val resolvedSecondaryVm: EditorViewModel? = if (splitDocId != null) {
        secondaryViewModel ?: hiltViewModel(key = "editor-split-secondary")
    } else {
        null
    }
    LaunchedEffect(splitDocId) {
        onSplitDocumentChanged(splitDocId)
    }
    DisposableEffect(Unit) {
        onDispose { onSplitDocumentChanged(null) }
    }
    LaunchedEffect(splitDocId, resolvedSecondaryVm) {
        val target = splitDocId
        if (target != null && resolvedSecondaryVm != null) {
            resolvedSecondaryVm.open(target)
            resolvedSecondaryVm.syncToolStyleFrom(viewModel.uiState.value)
        }
    }
    DisposableEffect(splitDocId != null, resolvedSecondaryVm) {
        onDispose {
            if (splitDocId == null) {
                resolvedSecondaryVm?.onExit()
            }
        }
    }

    val secondaryState = resolvedSecondaryVm?.uiState?.collectAsStateWithLifecycle()?.value

    val activeVm = if (splitDocId != null && resolvedSecondaryVm != null && activePane == 1) {
        resolvedSecondaryVm
    } else {
        viewModel
    }
    val activeState = if (splitDocId != null && secondaryState != null && activePane == 1) {
        secondaryState
    } else {
        primaryState
    }

    val audioTracks by activeVm.audioTracks.collectAsStateWithLifecycle()
    val audioTranscripts by activeVm.audioTranscripts.collectAsStateWithLifecycle()
    val preferredTranscriptLang by activeVm.audioTranscriptLanguage.collectAsStateWithLifecycle()
    val preferredWhisperModel by activeVm.audioWhisperModel.collectAsStateWithLifecycle()

    var transcriptTrackId by rememberSaveable(activeState.documentId) { mutableStateOf<String?>(null) }
    var transcriptPanelOnLeft by rememberSaveable { mutableStateOf(false) }
    var transcriptSplitFraction by rememberSaveable { mutableStateOf(0.52f) }
    var shareOptionsTrack by remember { mutableStateOf<com.notebelle.core.model.AudioTrackMeta?>(null) }
    var appliedInitialAudioJump by remember(documentId, initialTrackId, initialAudioMs) { mutableStateOf(false) }
    var openAiFromTranscriptNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(activeVm, transcriptTrackId) {
        activeVm.setTranscriptPanelOpen(transcriptTrackId != null)
    }

    // Fase 7C: deep-link da Ricerca Globale su una trascrizione -> apre il pannello al punto esatto pronto per l'ascolto
    LaunchedEffect(primaryState.sessionReady, audioTracks, initialTrackId, initialAudioMs, appliedInitialAudioJump) {
        val targetTrack = initialTrackId
        if (!appliedInitialAudioJump && !targetTrack.isNullOrBlank() && primaryState.sessionReady) {
            if (audioTracks.any { it.id == targetTrack }) {
                appliedInitialAudioJump = true
                transcriptTrackId = targetTrack
                viewModel.prepareAudioTrack(targetTrack, initialAudioMs ?: 0L)
            }
        }
    }

    val audioImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            activeVm.importAudioFile(uri)
        }
    }

    val shareTrackUniversal: (com.notebelle.core.model.AudioTrackMeta) -> Unit = { track ->
        shareOptionsTrack = track
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        val micGranted = results[Manifest.permission.RECORD_AUDIO] == true ||
            context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (micGranted) {
            activeVm.startAudioRecording()
        } else {
            Toast.makeText(context, "Permesso microfono necessario per registrare", Toast.LENGTH_SHORT).show()
        }
    }

    val requestStartRecording: () -> Unit = {
        val hasMic = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (hasMic) {
            activeVm.startAudioRecording()
        } else {
            val perms = buildList {
                add(Manifest.permission.RECORD_AUDIO)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    add(Manifest.permission.POST_NOTIFICATIONS)
                }
            }.toTypedArray()
            audioPermissionLauncher.launch(perms)
        }
    }

    val importedInitialPdf = remember(documentId, initialPdfUri) { mutableStateOf(false) }
    LaunchedEffect(primaryState.sessionReady, primaryState.documentId, initialPdfUri) {
        if (!importedInitialPdf.value && !initialPdfUri.isNullOrBlank() &&
            primaryState.sessionReady && primaryState.documentId == documentId
        ) {
            importedInitialPdf.value = true
            viewModel.importPdf(android.net.Uri.parse(initialPdfUri))
        }
    }
    DisposableEffect(documentId) {
        onDispose {
            viewModel.onExit()
            resolvedSecondaryVm?.onExit()
        }
    }

    // Drag-and-drop e pulsanti hardware stilo instradati sempre sul pannello attivo.
    DisposableEffect(activeVm) {
        val activity = context.findActivity()
        if (activity == null) {
            onDispose { }
        } else {
            val listener = View.OnDragListener { _, event ->
                when (event.action) {
                    DragEvent.ACTION_DRAG_STARTED ->
                        event.clipDescription?.hasMimeType("image/*") == true
                    DragEvent.ACTION_DROP -> {
                        val uri = event.clipData?.getItemAt(0)?.uri
                        if (uri != null) {
                            activity.requestDragAndDropPermissions(event)
                            activeVm.addImageAtCenter(uri)
                        }
                        true
                    }
                    else -> true
                }
            }
            activity.window.decorView.setOnDragListener(listener)
            val keyListener = View.OnUnhandledKeyEventListener { _, event ->
                if (activeVm.uiState.value.penAdvancedOpen) return@OnUnhandledKeyEventListener false
                when (event.action) {
                    KeyEvent.ACTION_DOWN -> activeVm.handleStylusKeyEvent(event.keyCode, isDown = true, repeatCount = event.repeatCount)
                    KeyEvent.ACTION_UP -> activeVm.handleStylusKeyEvent(event.keyCode, isDown = false, repeatCount = 0)
                    else -> false
                }
            }
            activity.window.decorView.addOnUnhandledKeyEventListener(keyListener)
            onDispose {
                activity.window.decorView.setOnDragListener(null)
                activity.window.decorView.removeOnUnhandledKeyEventListener(keyListener)
            }
        }
    }

    val splitConfig = if (splitDocId != null && resolvedSecondaryVm != null && secondaryState != null) {
        SplitViewConfig(
            primaryState = primaryState,
            primaryVm = viewModel,
            secondaryState = secondaryState,
            secondaryVm = resolvedSecondaryVm,
            activePane = activePane,
            swapped = swapped,
            splitFraction = splitFraction,
            onActivatePane = { nextPane ->
                if (nextPane != activePane) {
                    val prevState = if (activePane == 0) viewModel.uiState.value else resolvedSecondaryVm.uiState.value
                    val nextVm = if (nextPane == 0) viewModel else resolvedSecondaryVm
                    nextVm.syncToolStyleFrom(prevState)
                    activePane = nextPane
                }
            },
            onSplitFractionChange = { splitFraction = it.coerceIn(0.30f, 0.70f) },
            onSwapPanes = { swapped = !swapped },
            onChangePaneNote = { paneIdx -> splitPickerTargetPane = paneIdx },
            onCloseSplit = {
                resolvedSecondaryVm.onExit()
                splitDocId = null
                activePane = 0
                swapped = false
            },
        )
    } else {
        null
    }

    EditorScreen(
        state = activeState,
        vm = activeVm,
        onBack = onBack,
        onOpenLink = onOpenLink,
        onOpenSettings = onOpenSettings,
        splitViewConfig = splitConfig,
        onSplitViewClick = {
            splitPickerTargetPane = if (splitDocId == null) 1 else activePane
        },
        audioPanelOpen = activeState.audioPanelOpen,
        onAudioToggle = {
            // Il pulsante microfono accanto a Dividi schermo apre/chiude la pillola volante
            // (senza avviare automaticamente la registrazione: da lì decidi tu se premere REC).
            if (transcriptTrackId == null) {
                activeVm.setAudioPanelOpen(!activeState.audioPanelOpen)
            }
        },
        onOpenAudioTracksSheet = {
            activeVm.refreshAudioTracks()
            audioTracksSheetOpen = true
        },
        audioOverlayContent = if (activeState.audioPanelOpen && !activeState.focusMode && transcriptTrackId == null) {
            {
                // Isolato qui così i tick 120ms/60ms NON ricompongono EditorRoute/EditorScreen/InkCanvas!
                val recordingState by AudioRecordingService.state.collectAsStateWithLifecycle()
                val audioPlayback by activeVm.audioPlayback.collectAsStateWithLifecycle()
                val recordingActiveDoc = recordingState.isRecording && recordingState.documentId == activeState.documentId
                val topPad = if (activeState.toolbarPlacement == ToolbarPlacement.TOP) 72.dp else 14.dp
                AudioMiniPlayerBar(
                    recording = recordingState,
                    recordingThisDoc = recordingActiveDoc,
                    playback = audioPlayback,
                    onStartRecord = requestStartRecording,
                    onPauseResumeRecord = { activeVm.toggleAudioRecordingPause() },
                    onStopRecord = { activeVm.stopAudioRecording() },
                    onTogglePlayPause = { activeVm.toggleAudioPlayPause() },
                    onSeekTo = { ms -> activeVm.seekAudioTo(ms) },
                    onSeekBy = { delta -> activeVm.seekAudioBy(delta) },
                    onSpeedChange = { sp -> activeVm.setAudioSpeed(sp) },
                    onQuickAddMarker = { posMs, trackId ->
                        if (!trackId.isNullOrBlank()) {
                            activeVm.addQuickAudioMarker(trackId, posMs)
                        }
                    },
                    onOpenTranscript = if (audioTracks.isNotEmpty() && audioPlayback.trackId != null) {
                        {
                            val targetId = audioPlayback.trackId ?: audioTracks.firstOrNull()?.id
                            if (targetId != null) {
                                transcriptTrackId = if (transcriptTrackId == targetId) null else targetId
                            }
                        }
                    } else {
                        null
                    },
                    onClosePanel = { activeVm.setAudioPanelOpen(false) },
                    toolbarPlacement = activeState.toolbarPlacement,
                    initialTopPad = topPad,
                )
            }
        } else {
            null
        },
        transcriptSplitPanel = transcriptTrackId?.let { tid ->
            val track = audioTracks.firstOrNull { it.id == tid }
            if (track != null) {
                {
                    val recordingState by AudioRecordingService.state.collectAsStateWithLifecycle()
                    val audioPlayback by activeVm.audioPlayback.collectAsStateWithLifecycle()
                    val recordingActiveDoc = recordingState.isRecording && recordingState.documentId == activeState.documentId
                    com.notebelle.feature.editor.audio.TranscriptSplitPanel(
                        track = track,
                        allTracks = audioTracks,
                        transcript = audioTranscripts[tid],
                        recording = recordingState,
                        recordingThisDoc = recordingActiveDoc,
                        playback = audioPlayback,
                        strokeHighlightEnabled = activeState.audioStrokeHighlightEnabled,
                        preferredModel = preferredWhisperModel,
                        preferredLanguage = preferredTranscriptLang,
                        panelOnLeft = transcriptPanelOnLeft,
                        onSelectTrack = { next -> transcriptTrackId = next.id },
                        onRenameTrack = { newTitle -> activeVm.renameAudioTrack(track.id, newTitle) },
                        onSelectPreferredModel = { chosen -> activeVm.setAudioWhisperModel(chosen) },
                        onToggleStrokeHighlight = { activeVm.setAudioStrokeHighlightEnabled(it) },
                        onSwapSide = { transcriptPanelOnLeft = !transcriptPanelOnLeft },
                        onClose = { transcriptTrackId = null },
                        onStartRecord = requestStartRecording,
                        onPauseResumeRecord = { activeVm.toggleAudioRecordingPause() },
                        onStopRecord = { activeVm.stopAudioRecording() },
                        onQuickAddMarker = { posMs, markerTrackId ->
                            if (!markerTrackId.isNullOrBlank()) {
                                activeVm.addQuickAudioMarker(markerTrackId, posMs)
                            }
                        },
                        onOpenAllTracksSheet = {
                            activeVm.refreshAudioTracks()
                            audioTracksSheetOpen = true
                        },
                        onPlayFrom = { startMs -> activeVm.playAudioTrack(track.id, startMs) },
                        onTogglePlayPause = { activeVm.toggleAudioPlayPause() },
                        onSeekTo = { ms -> activeVm.seekAudioTo(ms) },
                        onSeekBy = { delta -> activeVm.seekAudioBy(delta) },
                        onSpeedChange = { sp -> activeVm.setAudioSpeed(sp) },
                        onRequestTranscribe = { model, lang -> activeVm.transcribeAudioTrack(track.id, model, lang) },
                        onCancelTranscribe = { activeVm.cancelAudioTranscription() },
                        onEditSegment = { segId, newText -> activeVm.updateTranscriptSegment(track.id, segId, newText) },
                        onReplaceAllInTranscript = { find, replaceWith, ignoreCase, onDone ->
                            activeVm.replaceInTranscript(track.id, find, replaceWith, ignoreCase, onDone)
                        },
                        onInsertTextIntoNote = { txt -> activeVm.insertTextAtViewportCenter(txt) },
                        onShareTrack = { shareTrackUniversal(track) },
                        onOpenAiStudio = { openAiFromTranscriptNonce++ },
                        initialJumpMs = if (track.id == initialTrackId) initialAudioMs else null,
                        initialSearchQuery = if (track.id == initialTrackId) initialTranscriptQuery else null,
                    )
                }
            } else {
                null
            }
        },
        transcriptPanelOnLeft = transcriptPanelOnLeft,
        transcriptSplitFraction = transcriptSplitFraction,
        onTranscriptSplitFractionChange = { transcriptSplitFraction = it.coerceIn(0.30f, 0.70f) },
        onCloseTranscriptPanel = { transcriptTrackId = null },
        sessionOwnerDocId = primaryDocId,
        openAiTranscriptNonce = openAiFromTranscriptNonce,
    )

    if (audioTracksSheetOpen) {
        val recordingState by AudioRecordingService.state.collectAsStateWithLifecycle()
        val audioPlayback by activeVm.audioPlayback.collectAsStateWithLifecycle()
        val recordingActiveDoc = recordingState.isRecording && recordingState.documentId == activeState.documentId
        AudioTracksSideSheet(
            tracks = audioTracks,
            transcriptsByTrackId = audioTranscripts,
            strokeHighlightEnabled = activeState.audioStrokeHighlightEnabled,
            onToggleStrokeHighlight = { activeVm.setAudioStrokeHighlightEnabled(it) },
            recordingThisDoc = recordingActiveDoc,
            playingTrackId = audioPlayback.trackId,
            isPlaying = audioPlayback.isPlaying,
            onDismiss = { audioTracksSheetOpen = false },
            onStartRecord = requestStartRecording,
            onImportAudio = { audioImportLauncher.launch(arrayOf("audio/*")) },
            onPlayTrack = { track, startMs ->
                activeVm.playAudioTrack(track.id, startMs)
            },
            onOpenTranscript = { track ->
                transcriptTrackId = track.id
            },
            onRenameTrack = { id, newTitle -> activeVm.renameAudioTrack(id, newTitle) },
            onDeleteTrack = { id ->
                if (transcriptTrackId == id) transcriptTrackId = null
                activeVm.deleteAudioTrack(id)
            },
            onShareTrack = shareTrackUniversal,
            onAddMarker = { id, posMs, label -> activeVm.addAudioMarker(id, posMs, label) },
            onRenameMarker = { id, markerId, newLabel -> activeVm.renameAudioMarker(id, markerId, newLabel) },
            onDeleteMarker = { id, markerId -> activeVm.deleteAudioMarker(id, markerId) },
            currentPositionForTrack = { id ->
                if (audioPlayback.trackId == id) audioPlayback.positionMs else 0L
            },
        )
    }

    shareOptionsTrack?.let { track ->
        val file = activeVm.audioTrackFile(track)
        val transcript = audioTranscripts[track.id]
        val hasTranscript = transcript != null && transcript.segments.isNotEmpty()
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { shareOptionsTrack = null },
            title = { androidx.compose.material3.Text("Condividi \"${track.title}\"") },
            text = {
                androidx.compose.foundation.layout.Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.Text(
                        "Formati universali apribili su qualsiasi telefono o PC senza VGnotes:",
                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                    )
                    androidx.compose.material3.Button(
                        onClick = {
                            shareOptionsTrack = null
                            val ok = com.notebelle.engine.audio.AudioShareHelper.shareSingle(
                                context,
                                com.notebelle.engine.audio.AudioShareEntry(track.title, file, transcript),
                                com.notebelle.engine.audio.AudioShareMode.AUDIO_ONLY,
                            )
                            if (!ok) Toast.makeText(context, "File audio non trovato", Toast.LENGTH_SHORT).show()
                        },
                        modifier = androidx.compose.ui.Modifier.fillMaxWidth(),
                    ) { androidx.compose.material3.Text("Condividi audio (.m4a)") }
                    if (hasTranscript) {
                        androidx.compose.material3.FilledTonalButton(
                            onClick = {
                                shareOptionsTrack = null
                                com.notebelle.engine.audio.AudioShareHelper.shareSingle(
                                    context,
                                    com.notebelle.engine.audio.AudioShareEntry(track.title, file, transcript),
                                    com.notebelle.engine.audio.AudioShareMode.TRANSCRIPT_ONLY,
                                )
                            },
                            modifier = androidx.compose.ui.Modifier.fillMaxWidth(),
                        ) { androidx.compose.material3.Text("Solo trascrizione (.txt)") }
                        androidx.compose.material3.FilledTonalButton(
                            onClick = {
                                shareOptionsTrack = null
                                com.notebelle.engine.audio.AudioShareHelper.shareSingle(
                                    context,
                                    com.notebelle.engine.audio.AudioShareEntry(track.title, file, transcript),
                                    com.notebelle.engine.audio.AudioShareMode.AUDIO_AND_TRANSCRIPT,
                                )
                            },
                            modifier = androidx.compose.ui.Modifier.fillMaxWidth(),
                        ) { androidx.compose.material3.Text("Audio (.m4a) + trascrizione (.txt)") }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { shareOptionsTrack = null }) {
                    androidx.compose.material3.Text("Annulla")
                }
            },
        )
    }

    val pickerPane = splitPickerTargetPane
    if (pickerPane != null) {
        val docsFlow = remember(viewModel) { viewModel.allDocumentsFlow() }
        val allDocsRaw by docsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
        val lockedIdsFlow = remember(viewModel) { viewModel.lockedDocumentIdsFlow() }
        val lockedIds by lockedIdsFlow.collectAsStateWithLifecycle(initialValue = emptySet())
        // Esclude note bloccate da biometria dal selettore Split View (eccetto quella già aperta/sbloccata)
        val allDocs = remember(allDocsRaw, lockedIds, primaryDocId, splitDocId) {
            allDocsRaw.filter { it.id == primaryDocId || it.id == splitDocId || it.id !in lockedIds }
        }
        val refDocId = if (pickerPane == 0) (splitDocId ?: primaryDocId) else primaryDocId
        val refTitle = if (refDocId == primaryDocId) primaryState.documentTitle else (secondaryState?.documentTitle ?: refDocId)
        SplitNotePickerSideSheet(
            currentDocumentId = refDocId,
            currentDocumentTitle = refTitle,
            allDocuments = allDocs,
            onDismiss = { splitPickerTargetPane = null },
            onSelectSameNote = {
                if (pickerPane == 0) {
                    primaryDocId = refDocId
                } else {
                    splitDocId = primaryDocId
                    activePane = 1
                }
                splitPickerTargetPane = null
            },
            onCreateBlankNote = {
                scope.launch {
                    val newId = viewModel.createBlankNoteForSplit()
                    if (pickerPane == 0) {
                        primaryDocId = newId
                    } else {
                        splitDocId = newId
                        activePane = 1
                    }
                    splitPickerTargetPane = null
                }
            },
            onSelectDocument = { chosenId ->
                if (pickerPane == 0) {
                    primaryDocId = chosenId
                } else {
                    splitDocId = chosenId
                    activePane = 1
                }
                splitPickerTargetPane = null
            },
        )
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
