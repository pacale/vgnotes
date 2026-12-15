package com.notebelle.feature.editor.audio

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.notebelle.core.designsystem.icons.VgLineIcons
import com.notebelle.core.designsystem.locale.l10n
import com.notebelle.core.designsystem.theme.VgTheme
import com.notebelle.core.model.AudioTrackMeta
import com.notebelle.core.model.AudioTranscript
import com.notebelle.core.model.AudioTranscriptSegment
import com.notebelle.core.model.TranscriptLanguage
import com.notebelle.core.model.WhisperModelOption
import com.notebelle.core.model.l10nText
import com.notebelle.engine.audio.WhisperModelManager
import com.notebelle.engine.audio.WhisperOfflineTranscriber
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Contenitore split stabile tramite `Layout` custom:
 * - Child 0 è SEMPRE `canvasContent` (mai distrutto/ricreato quando si apre, chiude o sposta lato!)
 * - Child 1 è il divisore trascinabile (30%–70%, doppio tap 50/50)
 * - Child 2 è `transcriptPanelContent` (mai ricreato quando si scambia sinistra ↔ destra!)
 */
@Composable
fun TranscriptSplitHost(
    panelOnLeft: Boolean,
    splitFraction: Float,
    onSplitFractionChange: (Float) -> Unit,
    panelTopClearance: Dp = 0.dp,
    matchSplitViewStyle: Boolean = false,
    modifier: Modifier = Modifier,
    canvasContent: @Composable () -> Unit,
    transcriptPanelContent: (@Composable () -> Unit)?,
) {
    val frac = splitFraction.coerceIn(0.30f, 0.70f)
    var liveFraction by remember { mutableFloatStateOf(frac) }
    LaunchedEffect(frac) {
        if (kotlin.math.abs(liveFraction - frac) > 0.005f) {
            liveFraction = frac
        }
    }
    var containerMainAxisPx by remember { mutableFloatStateOf(1f) }
    var isLandscapeLayout by remember { mutableStateOf(true) }
    val curPanelOnLeft by rememberUpdatedState(panelOnLeft)
    val curMainAxisPx by rememberUpdatedState(containerMainAxisPx)
    val curOnFractionChange by rememberUpdatedState(onSplitFractionChange)
    val showSplitFrame = matchSplitViewStyle && transcriptPanelContent != null
    val paneShape = RoundedCornerShape(10.dp)

    Layout(
        modifier = modifier.fillMaxSize(),
        content = {
            // Slot 0 (stabile): tela / editor principale (mai distrutta o ricreata!)
            Box(
                modifier = if (showSplitFrame) {
                    Modifier
                        .padding(top = panelTopClearance)
                        .padding(2.dp)
                        .clip(paneShape)
                        .border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f), paneShape)
                } else {
                    Modifier.clipToBounds()
                },
            ) {
                canvasContent()
            }
            if (transcriptPanelContent != null) {
                // Slot 1: divisore trascinabile (identico a SplitDividerHandle se matchSplitViewStyle = true)
                Box(modifier = Modifier.padding(top = panelTopClearance)) {
                    TranscriptSplitDivider(
                        vertical = isLandscapeLayout,
                        splitViewStyle = matchSplitViewStyle,
                        onDragDelta = { deltaPx ->
                            val avail = curMainAxisPx.coerceAtLeast(1f)
                            val signed = if (curPanelOnLeft) -deltaPx else deltaPx
                            val next = (liveFraction + signed / avail).coerceIn(0.30f, 0.70f)
                            liveFraction = next
                            curOnFractionChange(next)
                        },
                        onDragEnd = {
                            if (matchSplitViewStyle && kotlin.math.abs(liveFraction - 0.5f) <= 0.035f) {
                                liveFraction = 0.5f
                                curOnFractionChange(0.5f)
                            }
                        },
                        onDoubleTap = {
                            liveFraction = 0.5f
                            curOnFractionChange(0.5f)
                        },
                    )
                }
                // Slot 2: pannello affiancato (trascrizione o Chat AI)
                Box(
                    modifier = if (showSplitFrame) {
                        Modifier
                            .padding(top = panelTopClearance)
                            .padding(2.dp)
                            .clip(paneShape)
                            .border(1.dp, VgTheme.colors.border, paneShape)
                    } else {
                        Modifier
                            .padding(top = panelTopClearance)
                            .clipToBounds()
                    },
                ) {
                    transcriptPanelContent()
                }
            }
        },
    ) { measurables, constraints ->
        val maxW = constraints.maxWidth.coerceAtLeast(1)
        val maxH = constraints.maxHeight.coerceAtLeast(1)
        val landscape = if (matchSplitViewStyle) maxW >= 600.dp.roundToPx() else maxW >= maxH
        isLandscapeLayout = landscape

        if (measurables.size < 3) {
            val canvasPlaceable = measurables[0].measure(Constraints.fixed(maxW, maxH))
            layout(maxW, maxH) {
                canvasPlaceable.placeRelative(0, 0)
            }
        } else if (landscape) {
            val dividerW = (if (matchSplitViewStyle) 14.dp else 12.dp).roundToPx().coerceAtMost(maxW / 6)
            val availW = (maxW - dividerW).coerceAtLeast(2)
            containerMainAxisPx = availW.toFloat()
            val canvasW = (availW * liveFraction).roundToInt().coerceIn(1, availW - 1)
            val panelW = (availW - canvasW).coerceAtLeast(1)

            val canvasPlaceable = measurables[0].measure(Constraints.fixed(canvasW, maxH))
            val dividerPlaceable = measurables[1].measure(Constraints.fixed(dividerW, maxH))
            val panelPlaceable = measurables[2].measure(Constraints.fixed(panelW, maxH))

            layout(maxW, maxH) {
                if (panelOnLeft) {
                    panelPlaceable.placeRelative(0, 0)
                    dividerPlaceable.placeRelative(panelW, 0)
                    canvasPlaceable.placeRelative(panelW + dividerW, 0)
                } else {
                    canvasPlaceable.placeRelative(0, 0)
                    dividerPlaceable.placeRelative(canvasW, 0)
                    panelPlaceable.placeRelative(canvasW + dividerW, 0)
                }
            }
        } else {
            val dividerH = (if (matchSplitViewStyle) 14.dp else 12.dp).roundToPx().coerceAtMost(maxH / 6)
            val availH = (maxH - dividerH).coerceAtLeast(2)
            containerMainAxisPx = availH.toFloat()
            val canvasH = (availH * liveFraction).roundToInt().coerceIn(1, availH - 1)
            val panelH = (availH - canvasH).coerceAtLeast(1)

            val canvasPlaceable = measurables[0].measure(Constraints.fixed(maxW, canvasH))
            val dividerPlaceable = measurables[1].measure(Constraints.fixed(maxW, dividerH))
            val panelPlaceable = measurables[2].measure(Constraints.fixed(maxW, panelH))

            layout(maxW, maxH) {
                if (panelOnLeft) {
                    panelPlaceable.placeRelative(0, 0)
                    dividerPlaceable.placeRelative(0, panelH)
                    canvasPlaceable.placeRelative(0, panelH + dividerH)
                } else {
                    canvasPlaceable.placeRelative(0, 0)
                    dividerPlaceable.placeRelative(0, canvasH)
                    panelPlaceable.placeRelative(0, canvasH + dividerH)
                }
            }
        }
    }
}

@Composable
private fun TranscriptSplitDivider(
    vertical: Boolean,
    splitViewStyle: Boolean,
    onDragDelta: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onDoubleTap: () -> Unit,
) {
    val curOnDrag by rememberUpdatedState(onDragDelta)
    val curOnDragEnd by rememberUpdatedState(onDragEnd)
    val curOnDoubleTap by rememberUpdatedState(onDoubleTap)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(if (splitViewStyle) Modifier else Modifier.background(VgTheme.colors.tonal))
            .pointerInput(vertical) {
                detectDragGestures(
                    onDragEnd = { curOnDragEnd() },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        curOnDrag(if (vertical) dragAmount.x else dragAmount.y)
                    },
                )
            }
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { curOnDoubleTap() })
            }
            .testTag("transcript-split-divider"),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .then(
                    if (splitViewStyle) {
                        if (vertical) Modifier.width(4.dp).height(44.dp) else Modifier.height(4.dp).width(44.dp)
                    } else {
                        if (vertical) Modifier.width(3.dp).height(40.dp) else Modifier.height(3.dp).width(40.dp)
                    },
                )
                .clip(RoundedCornerShape(if (splitViewStyle) 4.dp else 2.dp))
                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (splitViewStyle) 0.42f else 0.38f)),
        )
    }
}

/**
 * Scheda Trascrizione + Controlli Audio unificati a metà schermo (stile Notability / Apple Notes):
 * - Sostituisce completamente la pillola flottante audio quando è aperta
 * - Incorpora registrazione (REC / Pausa / Stop / Timer), segnalibri rapidi, scrubber, velocità e ricerca
 * - Spostabile istantaneamente sinistra ↔ destra senza mai distruggere la tela né perdere stato
 */
@Composable
fun TranscriptSplitPanel(
    track: AudioTrackMeta,
    allTracks: List<AudioTrackMeta> = listOf(track),
    transcript: AudioTranscript?,
    recording: RecordingSessionState = RecordingSessionState(),
    recordingThisDoc: Boolean = false,
    playback: AudioPlaybackState,
    strokeHighlightEnabled: Boolean,
    preferredModel: WhisperModelOption,
    preferredLanguage: TranscriptLanguage,
    panelOnLeft: Boolean,
    onSelectTrack: (AudioTrackMeta) -> Unit = {},
    onRenameTrack: (String) -> Unit = {},
    onSelectPreferredModel: (WhisperModelOption) -> Unit = {},
    onToggleStrokeHighlight: (Boolean) -> Unit,
    onSwapSide: () -> Unit,
    onClose: () -> Unit,
    onStartRecord: () -> Unit = {},
    onPauseResumeRecord: () -> Unit = {},
    onStopRecord: () -> Unit = {},
    onQuickAddMarker: (positionMs: Long, trackId: String?) -> Unit = { _, _ -> },
    onOpenAllTracksSheet: () -> Unit = {},
    onPlayFrom: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekBy: (Long) -> Unit,
    onSpeedChange: (Float) -> Unit,
    onRequestTranscribe: (WhisperModelOption, TranscriptLanguage) -> Unit,
    onCancelTranscribe: () -> Unit,
    onEditSegment: (segmentId: String, newText: String) -> Unit,
    onReplaceAllInTranscript: (find: String, replaceWith: String, ignoreCase: Boolean, onDone: (Int) -> Unit) -> Unit = { _, _, _, cb -> cb(0) },
    onInsertTextIntoNote: (String) -> Unit,
    onShareTrack: () -> Unit,
    onOpenAiStudio: () -> Unit = {},
    initialJumpMs: Long? = null,
    initialSearchQuery: String? = null,
) {
    val context = LocalContext.current
    val downloadState by WhisperModelManager.state.collectAsStateWithLifecycle()
    val jobState by WhisperOfflineTranscriber.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        WhisperModelManager.refreshInstalled(context)
    }

    val isTranscribingThis = jobState.isRunning && jobState.trackId == track.id
    val displaySegments = when {
        isTranscribingThis && jobState.partialSegments.isNotEmpty() -> jobState.partialSegments
        transcript != null -> transcript.segments
        else -> emptyList()
    }

    var trackMenuOpen by remember { mutableStateOf(false) }
    var moreMenuOpen by remember { mutableStateOf(false) }
    var searchQuery by remember(track.id, initialSearchQuery) { mutableStateOf(initialSearchQuery.orEmpty()) }
    var searchOpen by remember(track.id, initialSearchQuery) { mutableStateOf(!initialSearchQuery.isNullOrBlank()) }
    var currentSearchMatchIdx by remember(track.id) { mutableIntStateOf(0) }
    var searchJumpNonce by remember(track.id) { mutableIntStateOf(0) }
    var followAudio by remember(track.id) { mutableStateOf(initialJumpMs == null) }
    var initialJumpApplied by remember(track.id, initialJumpMs) { mutableStateOf(false) }
    var followSnapNonce by remember(track.id) { mutableIntStateOf(0) }
    var expandedActionsSegId by remember(track.id) { mutableStateOf<String?>(null) }
    var selectionMode by remember(track.id) { mutableStateOf(false) }
    var selectedSegmentIds by remember(track.id) { mutableStateOf<Set<String>>(emptySet()) }
    var selectedLang by remember(preferredLanguage) { mutableStateOf(preferredLanguage) }
    var editingSegment by remember { mutableStateOf<AudioTranscriptSegment?>(null) }
    var renameTrackDialogOpen by remember { mutableStateOf(false) }
    var findReplaceDialogOpen by remember { mutableStateOf(false) }
    var modelPickerDialogOpen by remember { mutableStateOf(false) }
    var pendingTranscribeAfterDownload by remember { mutableStateOf<Pair<WhisperModelOption, TranscriptLanguage>?>(null) }

    // Ricerca IN CONTESTO: mantiene tutta la trascrizione visibile e naviga tra le occorrenze con ↑ / ↓
    val searchMatchSegmentIndices = remember(displaySegments, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) emptyList()
        else displaySegments.mapIndexedNotNull { idx, seg ->
            if (seg.text.contains(q, ignoreCase = true)) idx else null
        }
    }
    val focusedSearchSegmentIndex = if (searchMatchSegmentIndices.isNotEmpty()) {
        searchMatchSegmentIndices[currentSearchMatchIdx.coerceIn(0, searchMatchSegmentIndices.lastIndex)]
    } else {
        -1
    }

    val isPlayingThisTrack = playback.trackId == track.id
    val activeSegmentIndex = remember(displaySegments, playback.positionMs, isPlayingThisTrack) {
        if (!isPlayingThisTrack || displaySegments.isEmpty()) -1
        else {
            val pos = playback.positionMs
            val exact = displaySegments.indexOfFirst { pos in it.startMs..it.endMs }
            if (exact >= 0) exact
            else displaySegments.indexOfLast { it.startMs <= pos }
        }
    }

    val listState = rememberLazyListState()

    // Disattiva "Segui audio" SOLO quando l'utente trascina manualmente la lista con il dito
    // (mai durante il nostro animateScrollToItem, che prima impostava isScrollInProgress = true!).
    LaunchedEffect(listState, track.id) {
        listState.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) {
                followAudio = false
            }
        }
    }

    LaunchedEffect(activeSegmentIndex, followAudio, followSnapNonce, playback.isPlaying) {
        if (followAudio && activeSegmentIndex in displaySegments.indices && (playback.isPlaying || followSnapNonce > 0)) {
            runCatching {
                listState.animateScrollToItem(index = (activeSegmentIndex - 1).coerceAtLeast(0))
            }
        }
    }

    LaunchedEffect(searchQuery) {
        currentSearchMatchIdx = 0
        if (searchQuery.isNotBlank()) {
            searchJumpNonce++
        }
    }

    LaunchedEffect(focusedSearchSegmentIndex, searchJumpNonce) {
        if (searchQuery.isNotBlank() && focusedSearchSegmentIndex in displaySegments.indices) {
            followAudio = false
            runCatching {
                listState.animateScrollToItem(index = (focusedSearchSegmentIndex - 1).coerceAtLeast(0))
            }
        }
    }

    // Fase 7C: salto automatico al timestamp esatto quando aperto dalla Ricerca Globale
    LaunchedEffect(displaySegments, initialJumpMs, initialJumpApplied) {
        val targetMs = initialJumpMs
        if (!initialJumpApplied && targetMs != null && displaySegments.isNotEmpty()) {
            initialJumpApplied = true
            val idx = displaySegments.indexOfFirst { targetMs in it.startMs..it.endMs }
                .takeIf { it >= 0 }
                ?: displaySegments.indexOfLast { it.startMs <= targetMs }.coerceAtLeast(0)
            followAudio = false
            runCatching {
                listState.animateScrollToItem(index = (idx - 1).coerceAtLeast(0))
            }
        }
    }

    LaunchedEffect(downloadState.downloadingModelId, downloadState.installedSizesById) {
        val pending = pendingTranscribeAfterDownload
        if (pending != null && downloadState.downloadingModelId == null) {
            if (downloadState.installedSizesById.containsKey(pending.first.id)) {
                pendingTranscribeAfterDownload = null
                onRequestTranscribe(pending.first, pending.second)
            } else if (downloadState.error != null) {
                pendingTranscribeAfterDownload = null
            }
        }
    }

    fun triggerTranscribeQuick() {
        val installed = WhisperModelManager.firstInstalledModel(context, preferredModel)
        if (installed != null) {
            onRequestTranscribe(installed, selectedLang)
        } else {
            modelPickerDialogOpen = true
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxSize()
            .testTag("transcript-split-panel"),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 1) Intestazione compatta con selettore traccia, modello attivo, swap lato 1-tap e azioni
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = allTracks.size > 1) { trackMenuOpen = true }
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f, fill = false)) {
                            Text(
                                text = track.title.ifBlank { l10n(it = "Trascrizione", en = "Transcript") },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = when {
                                    isTranscribingThis -> jobState.statusText.ifBlank { l10n(it = "Trascrizione…", en = "Transcribing…") }
                                    transcript != null -> l10n(
                                        it = "${WhisperModelOption.labelForStoredId(transcript.modelId)} · ${transcript.segments.size} frasi",
                                        en = "${WhisperModelOption.labelForStoredId(transcript.modelId)} · ${transcript.segments.size} segments",
                                    )
                                    else -> "Audio · ${formatAudioClock(track.durationMs)}"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (allTracks.size > 1) {
                            Icon(
                                Icons.Default.KeyboardArrowDown,
                                contentDescription = l10n(it = "Cambia registrazione", en = "Switch recording"),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    DropdownMenu(expanded = trackMenuOpen, onDismissRequest = { trackMenuOpen = false }) {
                        allTracks.forEach { t ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "${t.title} (${formatAudioClock(t.durationMs)})",
                                        fontWeight = if (t.id == track.id) FontWeight.SemiBold else FontWeight.Normal,
                                    )
                                },
                                onClick = {
                                    trackMenuOpen = false
                                    onSelectTrack(t)
                                },
                            )
                        }
                    }
                }

                // Toggle compatto evidenziazione tratti coordinati (#5A)
                Surface(
                    onClick = { onToggleStrokeHighlight(!strokeHighlightEnabled) },
                    shape = RoundedCornerShape(14.dp),
                    color = if (strokeHighlightEnabled) VgTheme.colors.warningBg else Color.Transparent,
                    border = BorderStroke(
                        1.dp,
                        if (strokeHighlightEnabled) VgTheme.colors.warningFg.copy(alpha = 0.55f) else VgTheme.colors.border,
                    ),
                    modifier = Modifier.testTag("transcript-toggle-stroke-highlight"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (strokeHighlightEnabled) VgTheme.colors.warningFg else MaterialTheme.colorScheme.outline),
                        )
                        Text(
                            text = l10n(it = "Tratti", en = "Strokes"),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = if (strokeHighlightEnabled) VgTheme.colors.warningFg else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (displaySegments.isNotEmpty()) {
                    Surface(
                        onClick = onOpenAiStudio,
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        modifier = Modifier.testTag("transcript-open-ai"),
                    ) {
                        Text(
                            text = "✦ AI",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                    IconButton(
                        onClick = {
                            searchOpen = !searchOpen
                            if (!searchOpen) searchQuery = ""
                        },
                        modifier = Modifier.size(30.dp).testTag("transcript-search-toggle"),
                    ) {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = l10n(it = "Cerca", en = "Search"),
                            tint = if (searchOpen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                // Tasto rapido 1-tap per spostare subito il pannello sinistra ↔ destra
                IconButton(
                    onClick = onSwapSide,
                    modifier = Modifier.size(30.dp).testTag("transcript-swap-side-btn"),
                ) {
                    SwapSideGlyph(color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                IconButton(
                    onClick = onShareTrack,
                    modifier = Modifier.size(30.dp).testTag("transcript-share"),
                ) {
                    Icon(
                        Icons.Default.Share,
                        contentDescription = l10n(it = "Condividi", en = "Share"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp),
                    )
                }

                // Menu overflow: Sposta lato, Cambia modello / Ritrascrivi, Copia tutto, Gestisci tracce
                Box {
                    IconButton(
                        onClick = { moreMenuOpen = true },
                        modifier = Modifier.size(30.dp),
                    ) {
                        Icon(
                            Icons.Default.MoreVert,
                            contentDescription = l10n(it = "Altre opzioni", en = "More options"),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    DropdownMenu(expanded = moreMenuOpen, onDismissRequest = { moreMenuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(l10n(it = "Rinomina registrazione…", en = "Rename recording…")) },
                            leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            onClick = {
                                moreMenuOpen = false
                                renameTrackDialogOpen = true
                            },
                            modifier = Modifier.testTag("transcript-rename-track"),
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (displaySegments.isNotEmpty()) l10n(it = "Cambia modello / Ritrascrivi…", en = "Change model / Re-transcribe…")
                                    else l10n(it = "Scegli modello e trascrivi…", en = "Choose model & transcribe…"),
                                )
                            },
                            enabled = !isTranscribingThis,
                            leadingIcon = { Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            onClick = {
                                moreMenuOpen = false
                                modelPickerDialogOpen = true
                            },
                        )
                        if (displaySegments.isNotEmpty()) {
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text(l10n(it = "Trova e sostituisci…", en = "Find and replace…")) },
                                onClick = {
                                    moreMenuOpen = false
                                    findReplaceDialogOpen = true
                                },
                                modifier = Modifier.testTag("transcript-find-replace"),
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (selectionMode) l10n(it = "Esci da selezione frasi", en = "Exit segment selection")
                                        else l10n(it = "Seleziona più frasi…", en = "Select multiple segments…"),
                                    )
                                },
                                onClick = {
                                    moreMenuOpen = false
                                    selectionMode = !selectionMode
                                    selectedSegmentIds = emptySet()
                                    expandedActionsSegId = null
                                },
                                modifier = Modifier.testTag("transcript-multiselect-toggle"),
                            )
                            DropdownMenuItem(
                                text = { Text(l10n(it = "Inserisci tutta la trascrizione nella nota", en = "Insert full transcript into note")) },
                                leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                onClick = {
                                    moreMenuOpen = false
                                    val full = displaySegments.joinToString("\n\n") { it.text.trim() }
                                    if (full.isNotBlank()) {
                                        onInsertTextIntoNote(full)
                                        Toast.makeText(context, l10nText(it = "Trascrizione inserita nella nota", en = "Transcript inserted into note"), Toast.LENGTH_SHORT).show()
                                    }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(l10n(it = "Copia intera trascrizione", en = "Copy full transcript")) },
                                onClick = {
                                    moreMenuOpen = false
                                    val full = transcript?.toPlainText(track.title)
                                        ?: displaySegments.joinToString("\n") { it.text }
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText(track.title, full))
                                    Toast.makeText(context, l10nText(it = "Trascrizione copiata", en = "Transcript copied"), Toast.LENGTH_SHORT).show()
                                },
                            )
                        }
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text(l10n(it = "Gestisci registrazioni e segnalibri…", en = "Manage recordings & bookmarks…")) },
                            onClick = {
                                moreMenuOpen = false
                                onOpenAllTracksSheet()
                            },
                        )
                    }
                }

                IconButton(
                    onClick = onClose,
                    modifier = Modifier.size(30.dp).testTag("transcript-close"),
                ) {
                    Icon(Icons.Default.Close, contentDescription = l10n(it = "Chiudi", en = "Close"), modifier = Modifier.size(18.dp))
                }
            }
            HorizontalDivider(color = VgTheme.colors.border.copy(alpha = 0.7f))

            // 2) Striscia REC live integrata (sostituisce la pillola flottante durante la registrazione!)
            if (recordingThisDoc) {
                val recAccent = if (recording.isPaused) Color(0xFFE8A33D) else Color(0xFFD32F2F)
                Surface(
                    color = recAccent.copy(alpha = 0.11f),
                    modifier = Modifier.fillMaxWidth().testTag("transcript-live-rec-bar"),
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(recAccent),
                            )
                            Text(
                                text = if (recording.isPaused) l10n(it = "IN PAUSA", en = "PAUSED") else "REC",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = recAccent,
                            )
                            Text(
                                text = formatAudioClock(recording.elapsedMs),
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.weight(1f))
                            // Pausa / Riprendi registrazione
                            Surface(
                                onClick = onPauseResumeRecord,
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, VgTheme.colors.border),
                                modifier = Modifier.size(30.dp).testTag("transcript-rec-pause"),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (recording.isPaused) {
                                        Icon(
                                            Icons.Default.PlayArrow,
                                            contentDescription = l10n(it = "Riprendi registrazione", en = "Resume recording"),
                                            tint = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.size(17.dp),
                                        )
                                    } else {
                                        Row(horizontalArrangement = Arrangement.spacedBy(2.5.dp)) {
                                            Box(Modifier.size(width = 3.dp, height = 11.dp).clip(RoundedCornerShape(1.dp)).background(MaterialTheme.colorScheme.onSurface))
                                            Box(Modifier.size(width = 3.dp, height = 11.dp).clip(RoundedCornerShape(1.dp)).background(MaterialTheme.colorScheme.onSurface))
                                        }
                                    }
                                }
                            }
                            // Segnalibro rapido durante REC
                            Surface(
                                onClick = { onQuickAddMarker(recording.elapsedMs, recording.trackId) },
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, VgTheme.colors.border),
                                modifier = Modifier.size(30.dp).testTag("transcript-rec-marker"),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        VgLineIcons.Bookmark,
                                        contentDescription = l10n(it = "Segnalibro rapido", en = "Quick bookmark"),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(15.dp),
                                    )
                                }
                            }
                            // Stop registrazione
                            Surface(
                                onClick = onStopRecord,
                                shape = CircleShape,
                                color = Color(0xFFD32F2F),
                                modifier = Modifier.size(30.dp).testTag("transcript-rec-stop"),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(Color.White),
                                    )
                                }
                            }
                        }
                        HorizontalDivider(color = recAccent.copy(alpha = 0.28f))
                    }
                }
            }

            // Barra ricerca IN CONTESTO con contatore X/N, frecce ↑ ↓ e tasto rapido Sostituisci
            AnimatedVisibility(visible = searchOpen) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text(l10n(it = "Cerca nella trascrizione…", en = "Search transcript…"), style = MaterialTheme.typography.bodySmall) },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("transcript-search-input"),
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }, modifier = Modifier.size(28.dp)) {
                                        Icon(Icons.Default.Close, contentDescription = l10n(it = "Pulisci", en = "Clear"), modifier = Modifier.size(16.dp))
                                    }
                                }
                            },
                        )
                        if (searchQuery.isNotBlank()) {
                            val totalM = searchMatchSegmentIndices.size
                            Text(
                                text = if (totalM > 0) "${(currentSearchMatchIdx.coerceIn(0, totalM - 1)) + 1}/$totalM" else "0/0",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (totalM > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                            IconButton(
                                onClick = {
                                    if (totalM > 0) {
                                        currentSearchMatchIdx = (currentSearchMatchIdx - 1 + totalM) % totalM
                                        searchJumpNonce++
                                    }
                                },
                                enabled = totalM > 0,
                                modifier = Modifier.size(28.dp).testTag("transcript-search-prev"),
                            ) {
                                Icon(Icons.Default.KeyboardArrowUp, contentDescription = l10n(it = "Precedente", en = "Previous"), modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = {
                                    if (totalM > 0) {
                                        currentSearchMatchIdx = (currentSearchMatchIdx + 1) % totalM
                                        searchJumpNonce++
                                    }
                                },
                                enabled = totalM > 0,
                                modifier = Modifier.size(28.dp).testTag("transcript-search-next"),
                            ) {
                                Icon(Icons.Default.KeyboardArrowDown, contentDescription = l10n(it = "Successivo", en = "Next"), modifier = Modifier.size(18.dp))
                            }
                            Surface(
                                onClick = { findReplaceDialogOpen = true },
                                shape = RoundedCornerShape(10.dp),
                                color = VgTheme.colors.tonal,
                                border = BorderStroke(1.dp, VgTheme.colors.border),
                            ) {
                                Text(
                                    text = l10n(it = "Sost.", en = "Repl."),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = VgTheme.colors.border.copy(alpha = 0.6f))
                }
            }

            // Progress bar discreta durante download modello o trascrizione (continua anche a schermo spento!)
            if (downloadState.downloadingModelId != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${downloadState.currentFileLabel} · ${(downloadState.progress * 100).toInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                        )
                        TextButton(
                            onClick = {
                                pendingTranscribeAfterDownload = null
                                WhisperModelManager.cancelDownload()
                            },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        ) { Text(l10n(it = "Annulla", en = "Cancel"), style = MaterialTheme.typography.labelSmall) }
                    }
                    LinearProgressIndicator(progress = { downloadState.progress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                }
            } else if (isTranscribingThis) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val etaLabel = formatEtaLabel(jobState.etaMs)
                        val etaSuffix = if (etaLabel != null) l10n(it = " · ~$etaLabel rimanenti", en = " · ~$etaLabel left") else ""
                        Text(
                            text = "${jobState.statusText} · ${(jobState.progress * 100).toInt()}%$etaSuffix",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        TextButton(
                            onClick = onCancelTranscribe,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        ) { Text(l10n(it = "Annulla", en = "Cancel"), style = MaterialTheme.typography.labelSmall) }
                    }
                    LinearProgressIndicator(progress = { jobState.progress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                }
            }

            if (jobState.trackId == track.id && !jobState.error.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = jobState.error.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }

            // 3) Corpo centrale: lettura fluida editoriale
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (displaySegments.isEmpty() && !isTranscribingThis) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp, vertical = 20.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = l10n(it = "Trascrizione offline", en = "Offline transcription"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = l10n(
                                it = "Trasforma questa registrazione in testo sincronizzato all'audio, 100% sul tablet (continua anche a schermo spento).",
                                en = "Turn this recording into audio-synced text, 100% on-device (keeps running even with the screen off).",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(16.dp))
                        // Selettore lingua pulito
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TranscriptLanguage.entries.forEach { lang ->
                                val active = selectedLang == lang
                                Surface(
                                    onClick = { selectedLang = lang },
                                    shape = RoundedCornerShape(16.dp),
                                    color = if (active) MaterialTheme.colorScheme.primaryContainer else VgTheme.colors.tonal,
                                    border = BorderStroke(
                                        1.dp,
                                        if (active) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    ),
                                ) {
                                    Text(
                                        text = lang.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        val installedModel = WhisperModelManager.firstInstalledModel(context, preferredModel)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { triggerTranscribeQuick() },
                                enabled = downloadState.downloadingModelId == null,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.testTag("transcript-start-btn"),
                            ) {
                                Text(
                                    if (installedModel != null) l10n(it = "Trascrivi (${installedModel.badge})", en = "Transcribe (${installedModel.badge})")
                                    else l10n(it = "Scegli modello e trascrivi", en = "Choose model & transcribe"),
                                )
                            }
                            if (installedModel != null) {
                                OutlinedButton(
                                    onClick = { modelPickerDialogOpen = true },
                                    enabled = downloadState.downloadingModelId == null,
                                    shape = RoundedCornerShape(14.dp),
                                ) {
                                    Text(l10n(it = "Modello", en = "Model"))
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = if (installedModel != null) {
                                l10n(it = "Modello attivo: ${installedModel.displayName}", en = "Active model: ${installedModel.displayName}")
                            } else {
                                "FastConformer EU (~102 MB) · Parakeet Ultra (~465 MB) · Whisper Small (~358 MB)"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(
                            start = 12.dp,
                            end = 12.dp,
                            top = 12.dp,
                            bottom = if (selectionMode) 64.dp else 12.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.fillMaxSize().testTag("transcript-segments-list"),
                    ) {
                        itemsIndexed(displaySegments, key = { _, seg -> seg.id }) { idx, seg ->
                            val isActive = idx == activeSegmentIndex
                            val isFocusedSearchMatch = searchQuery.isNotBlank() && idx == focusedSearchSegmentIndex
                            val actionsExpanded = !selectionMode && expandedActionsSegId == seg.id
                            val isSelected = seg.id in selectedSegmentIds
                            EditorialTranscriptParagraph(
                                segment = seg,
                                isActive = isActive,
                                isFocusedSearchMatch = isFocusedSearchMatch,
                                selectionMode = selectionMode,
                                isSelected = isSelected,
                                actionsExpanded = actionsExpanded,
                                highlightQuery = searchQuery.trim(),
                                onTapSeek = {
                                    if (selectionMode) {
                                        selectedSegmentIds = if (isSelected) selectedSegmentIds - seg.id else selectedSegmentIds + seg.id
                                    } else {
                                        followAudio = true
                                        onPlayFrom(seg.startMs)
                                    }
                                },
                                onToggleActions = {
                                    expandedActionsSegId = if (actionsExpanded) null else seg.id
                                },
                                onEdit = {
                                    expandedActionsSegId = null
                                    editingSegment = seg
                                },
                                onInsertIntoNote = {
                                    expandedActionsSegId = null
                                    onInsertTextIntoNote(seg.text)
                                },
                                onCopy = {
                                    expandedActionsSegId = null
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText(l10nText(it = "Trascrizione", en = "Transcript"), seg.text))
                                    Toast.makeText(context, l10nText(it = "Frase copiata", en = "Segment copied"), Toast.LENGTH_SHORT).show()
                                },
                            )
                        }
                    }

                    // Barra azioni multi-selezione frasi
                    if (selectionMode) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                            shadowElevation = 6.dp,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = l10n(it = "${selectedSegmentIds.size} frasi", en = "${selectedSegmentIds.size} segments"),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Button(
                                    onClick = {
                                        val picked = displaySegments.filter { it.id in selectedSegmentIds }
                                        val joined = picked.joinToString("\n\n") { it.text.trim() }
                                        if (joined.isNotBlank()) {
                                            onInsertTextIntoNote(joined)
                                            Toast.makeText(
                                                context,
                                                l10nText(it = "${picked.size} frasi inserite nella nota", en = "${picked.size} segments inserted into note"),
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        }
                                        selectionMode = false
                                        selectedSegmentIds = emptySet()
                                    },
                                    enabled = selectedSegmentIds.isNotEmpty(),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                ) {
                                    Text(l10n(it = "Inserisci", en = "Insert"), style = MaterialTheme.typography.labelSmall)
                                }
                                OutlinedButton(
                                    onClick = {
                                        val picked = displaySegments.filter { it.id in selectedSegmentIds }
                                        val joined = picked.joinToString("\n") { it.text.trim() }
                                        if (joined.isNotBlank()) {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                            cm?.setPrimaryClip(ClipData.newPlainText(track.title, joined))
                                            Toast.makeText(
                                                context,
                                                l10nText(it = "${picked.size} frasi copiate", en = "${picked.size} segments copied"),
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        }
                                        selectionMode = false
                                        selectedSegmentIds = emptySet()
                                    },
                                    enabled = selectedSegmentIds.isNotEmpty(),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                ) {
                                    Text(l10n(it = "Copia", en = "Copy"), style = MaterialTheme.typography.labelSmall)
                                }
                                IconButton(
                                    onClick = {
                                        selectionMode = false
                                        selectedSegmentIds = emptySet()
                                    },
                                    modifier = Modifier.size(28.dp),
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = l10n(it = "Annulla selezione", en = "Clear selection"), modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    } else if (!followAudio && isPlayingThisTrack && activeSegmentIndex >= 0) {
                        Surface(
                            onClick = {
                                followAudio = true
                                followSnapNonce++
                            },
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.primary,
                            shadowElevation = 4.dp,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 12.dp)
                                .testTag("transcript-follow-audio"),
                        ) {
                            Text(
                                text = l10n(it = "Segui audio", en = "Follow audio"),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                            )
                        }
                    }
                }
            }

            // 4) Striscia rapida segnalibri della traccia (se presenti)
            if (track.markers.isNotEmpty()) {
                HorizontalDivider(color = VgTheme.colors.border.copy(alpha = 0.6f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        VgLineIcons.Bookmark,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                    track.markers.forEach { marker ->
                        Surface(
                            onClick = {
                                followAudio = true
                                onPlayFrom(marker.positionMs)
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = VgTheme.colors.tonal,
                            border = BorderStroke(1.dp, VgTheme.colors.border),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Text(
                                    text = formatAudioClock(marker.positionMs),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = marker.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            // 5) Dock audio unificato in basso (Scrubber + Play/Pausa + ±10s + Velocità + REC + Segnalibro)
            val durationMs = if (isPlayingThisTrack && playback.durationMs > 0L) {
                playback.durationMs
            } else {
                track.durationMs.coerceAtLeast(1L)
            }
            val posMs = if (isPlayingThisTrack) playback.positionMs else 0L
            Surface(
                color = VgTheme.colors.tonal,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(color = VgTheme.colors.border)
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Slider(
                            value = (posMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f),
                            onValueChange = { frac ->
                                val target = (frac * durationMs).toLong()
                                if (isPlayingThisTrack) onSeekTo(target) else onPlayFrom(target)
                            },
                            modifier = Modifier.fillMaxWidth().height(22.dp),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = formatAudioClock(posMs),
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = formatAudioClock(durationMs),
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            // Sinistra: Nuova registrazione + Segnalibro rapido 1-tap
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                val recContentDesc = if (recordingThisDoc) l10n(it = "Ferma registrazione", en = "Stop recording") else l10n(it = "Nuova registrazione", en = "New recording")
                                Surface(
                                    onClick = {
                                        if (recordingThisDoc) onStopRecord() else onStartRecord()
                                    },
                                    shape = CircleShape,
                                    color = if (recordingThisDoc) Color(0xFFD32F2F) else Color(0x1FD32F2F),
                                    modifier = Modifier
                                        .size(32.dp)
                                        .semantics { contentDescription = recContentDesc }
                                        .testTag("transcript-dock-rec"),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        if (recordingThisDoc) {
                                            Box(Modifier.size(10.dp).clip(RoundedCornerShape(2.dp)).background(Color.White))
                                        } else {
                                            DockRecGlyph(color = Color(0xFFD32F2F))
                                        }
                                    }
                                }
                                Surface(
                                    onClick = {
                                        val targetTrackId = if (recordingThisDoc) recording.trackId else track.id
                                        val targetPosMs = if (recordingThisDoc) recording.elapsedMs else posMs
                                        onQuickAddMarker(targetPosMs, targetTrackId)
                                    },
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, VgTheme.colors.border),
                                    modifier = Modifier.size(32.dp).testTag("transcript-dock-marker"),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            VgLineIcons.Bookmark,
                                            contentDescription = l10n(it = "Aggiungi segnalibro", en = "Add bookmark"),
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }

                            // Centro: -10s · Play/Pausa · +10s
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                TextButton(
                                    onClick = { if (isPlayingThisTrack) onSeekBy(-10_000L) else onPlayFrom(0L) },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                ) { Text("-10s", style = MaterialTheme.typography.labelMedium) }
                                Surface(
                                    onClick = {
                                        if (isPlayingThisTrack) onTogglePlayPause() else onPlayFrom(0L)
                                    },
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(38.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        if (isPlayingThisTrack && playback.isPlaying) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                                Box(Modifier.size(width = 3.5.dp, height = 13.dp).clip(RoundedCornerShape(1.dp)).background(MaterialTheme.colorScheme.onPrimary))
                                                Box(Modifier.size(width = 3.5.dp, height = 13.dp).clip(RoundedCornerShape(1.dp)).background(MaterialTheme.colorScheme.onPrimary))
                                            }
                                        } else {
                                            Icon(
                                                Icons.Default.PlayArrow,
                                                contentDescription = l10n(it = "Riproduci", en = "Play"),
                                                tint = MaterialTheme.colorScheme.onPrimary,
                                                modifier = Modifier.size(22.dp),
                                            )
                                        }
                                    }
                                }
                                TextButton(
                                    onClick = { if (isPlayingThisTrack) onSeekBy(10_000L) else onPlayFrom(10_000L.coerceAtMost(durationMs)) },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                ) { Text("+10s", style = MaterialTheme.typography.labelMedium) }
                            }

                            // Destra: Velocità riproduzione
                            Surface(
                                onClick = {
                                    val steps = DocumentAudioPlayer.SPEED_STEPS
                                    val curIdx = steps.indexOfFirst { kotlin.math.abs(it - playback.speed) < 0.05f }
                                    onSpeedChange(steps[(curIdx + 1) % steps.size])
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, VgTheme.colors.border),
                            ) {
                                val spLabel = if (playback.speed == 1.0f) "1x"
                                else String.format(Locale.US, "%.2gx", playback.speed)
                                Text(
                                    text = spLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Dialog rinomina registrazione direttamente dal pannello trascrizione
    if (renameTrackDialogOpen) {
        var titleDraft by remember(track.id, track.title) { mutableStateOf(track.title) }
        AlertDialog(
            onDismissRequest = { renameTrackDialogOpen = false },
            title = { Text(l10n(it = "Rinomina registrazione", en = "Rename recording")) },
            text = {
                OutlinedTextField(
                    value = titleDraft,
                    onValueChange = { titleDraft = it },
                    label = { Text(l10n(it = "Titolo", en = "Title")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("transcript-rename-input"),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val clean = titleDraft.trim()
                        if (clean.isNotEmpty()) {
                            onRenameTrack(clean)
                        }
                        renameTrackDialogOpen = false
                    },
                    enabled = titleDraft.isNotBlank(),
                ) { Text(l10n(it = "Salva", en = "Save")) }
            },
            dismissButton = {
                TextButton(onClick = { renameTrackDialogOpen = false }) { Text(l10n(it = "Annulla", en = "Cancel")) }
            },
        )
    }

    // Dialog Trova e sostituisci globale su tutta la trascrizione
    if (findReplaceDialogOpen) {
        var findText by remember { mutableStateOf(searchQuery.trim()) }
        var replaceText by remember { mutableStateOf("") }
        var caseSensitive by remember { mutableStateOf(false) }
        val matchStats = remember(displaySegments, findText, caseSensitive) {
            if (findText.isEmpty()) 0 to 0
            else {
                val regex = Regex(
                    Regex.escape(findText),
                    if (caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE),
                )
                var occ = 0
                var segs = 0
                displaySegments.forEach { s ->
                    val c = regex.findAll(s.text).count()
                    if (c > 0) {
                        occ += c
                        segs++
                    }
                }
                occ to segs
            }
        }
        AlertDialog(
            onDismissRequest = { findReplaceDialogOpen = false },
            title = { Text(l10n(it = "Trova e sostituisci", en = "Find and replace")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = findText,
                        onValueChange = { findText = it },
                        label = { Text(l10n(it = "Trova (es. multi-tracking)", en = "Find (e.g. multi-tracking)")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = replaceText,
                        onValueChange = { replaceText = it },
                        label = { Text(l10n(it = "Sostituisci con (es. multithreading)", en = "Replace with (e.g. multithreading)")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Checkbox(checked = caseSensitive, onCheckedChange = { caseSensitive = it })
                        Text(l10n(it = "Distingui maiuscole/minuscole", en = "Match case"), style = MaterialTheme.typography.bodySmall)
                    }
                    if (findText.isNotEmpty()) {
                        Text(
                            text = if (matchStats.first > 0) {
                                l10n(
                                    it = "Trovate ${matchStats.first} occorrenze in ${matchStats.second} frasi",
                                    en = "Found ${matchStats.first} matches in ${matchStats.second} segments",
                                )
                            } else {
                                l10n(it = "Nessuna occorrenza trovata", en = "No matches found")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (matchStats.first > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val needle = findText
                        val repl = replaceText
                        val ignCase = !caseSensitive
                        findReplaceDialogOpen = false
                        onReplaceAllInTranscript(needle, repl, ignCase) { count ->
                            Toast.makeText(
                                context,
                                if (count > 0) l10nText(it = "Sostituite $count occorrenze", en = "Replaced $count matches")
                                else l10nText(it = "Nessuna occorrenza sostituita", en = "No matches replaced"),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    },
                    enabled = findText.isNotEmpty() && matchStats.first > 0,
                ) { Text(l10n(it = "Sostituisci tutto (${matchStats.first})", en = "Replace all (${matchStats.first})")) }
            },
            dismissButton = {
                TextButton(onClick = { findReplaceDialogOpen = false }) { Text(l10n(it = "Annulla", en = "Cancel")) }
            },
        )
    }

    // Dialog modifica manuale di una frase
    editingSegment?.let { seg ->
        var draft by remember(seg.id) { mutableStateOf(seg.text) }
        AlertDialog(
            onDismissRequest = { editingSegment = null },
            title = { Text(l10n(it = "Modifica frase (${formatAudioClock(seg.startMs)})", en = "Edit segment (${formatAudioClock(seg.startMs)})")) },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    minLines = 3,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onEditSegment(seg.id, draft)
                        editingSegment = null
                    },
                ) { Text(l10n(it = "Salva", en = "Save")) }
            },
            dismissButton = {
                TextButton(onClick = { editingSegment = null }) { Text(l10n(it = "Annulla", en = "Cancel")) }
            },
        )
    }

    // Dialog scelta modello + lingua per trascrivere o ritrascrivere (3 modelli: FastConformer, Parakeet Ultra, Whisper Small)
    if (modelPickerDialogOpen) {
        var chosen by remember { mutableStateOf(preferredModel) }
        val chosenInstalled = (downloadState.installedSizesById[chosen.id] ?: 0L) > 0L
        AlertDialog(
            onDismissRequest = { modelPickerDialogOpen = false },
            title = { Text(l10n(it = "Modello trascrizione offline", en = "Offline transcription model")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = l10n(
                            it = "Scegli il modello e la lingua. La trascrizione continua in background anche a schermo spento.",
                            en = "Choose model and language. Transcription continues in the background even with the screen off.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TranscriptLanguage.entries.forEach { lang ->
                            val active = selectedLang == lang
                            Surface(
                                onClick = { selectedLang = lang },
                                shape = RoundedCornerShape(14.dp),
                                color = if (active) MaterialTheme.colorScheme.primaryContainer else VgTheme.colors.tonal,
                                border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else Color.Transparent),
                            ) {
                                Text(
                                    text = lang.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }
                    WhisperModelOption.entries.forEach { m ->
                        val selected = chosen == m
                        val installedBytes = downloadState.installedSizesById[m.id] ?: 0L
                        val isReady = installedBytes > 0L
                        Surface(
                            onClick = { chosen = m },
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else VgTheme.colors.tonal,
                            border = BorderStroke(
                                if (selected) 1.5.dp else 1.dp,
                                if (selected) MaterialTheme.colorScheme.primary else VgTheme.colors.border,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(m.displayName, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                    Text(m.subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (isReady) l10n(it = "Pronto", en = "Ready") else "~${m.approxSizeMb} MB",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isReady) Color(0xFF2E7D32) else MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        modelPickerDialogOpen = false
                        onSelectPreferredModel(chosen)
                        if (chosenInstalled) {
                            onRequestTranscribe(chosen, selectedLang)
                        } else {
                            pendingTranscribeAfterDownload = chosen to selectedLang
                            WhisperModelManager.downloadModel(context, chosen)
                        }
                    },
                ) {
                    Text(
                        if (chosenInstalled) l10n(it = "Trascrivi ora", en = "Transcribe now")
                        else l10n(it = "Scarica (~${chosen.approxSizeMb} MB)", en = "Download (~${chosen.approxSizeMb} MB)"),
                    )
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { modelPickerDialogOpen = false }) { Text(l10n(it = "Annulla", en = "Cancel")) }
            },
        )
    }
}

@Composable
private fun SwapSideGlyph(color: Color) {
    Canvas(modifier = Modifier.size(17.dp)) {
        val sw = 1.6.dp.toPx()
        // Freccia superiore verso destra
        val y1 = size.height * 0.32f
        drawLine(color, Offset(size.width * 0.16f, y1), Offset(size.width * 0.84f, y1), sw, StrokeCap.Round)
        val p1 = Path().apply {
            moveTo(size.width * 0.64f, y1 - size.height * 0.16f)
            lineTo(size.width * 0.84f, y1)
            lineTo(size.width * 0.64f, y1 + size.height * 0.16f)
        }
        drawPath(p1, color, style = Stroke(width = sw, cap = StrokeCap.Round))
        // Freccia inferiore verso sinistra
        val y2 = size.height * 0.68f
        drawLine(color, Offset(size.width * 0.84f, y2), Offset(size.width * 0.16f, y2), sw, StrokeCap.Round)
        val p2 = Path().apply {
            moveTo(size.width * 0.36f, y2 - size.height * 0.16f)
            lineTo(size.width * 0.16f, y2)
            lineTo(size.width * 0.36f, y2 + size.height * 0.16f)
        }
        drawPath(p2, color, style = Stroke(width = sw, cap = StrokeCap.Round))
    }
}

@Composable
private fun DockRecGlyph(color: Color) {
    Canvas(modifier = Modifier.size(16.dp)) {
        val sw = 1.6.dp.toPx()
        drawCircle(color = color, radius = size.minDimension * 0.44f, style = Stroke(width = sw))
        drawCircle(color = color, radius = size.minDimension * 0.25f)
    }
}

@Composable
private fun EditorialTranscriptParagraph(
    segment: AudioTranscriptSegment,
    isActive: Boolean,
    isFocusedSearchMatch: Boolean = false,
    selectionMode: Boolean = false,
    isSelected: Boolean = false,
    actionsExpanded: Boolean,
    highlightQuery: String,
    onTapSeek: () -> Unit,
    onToggleActions: () -> Unit,
    onEdit: () -> Unit,
    onInsertIntoNote: () -> Unit,
    onCopy: () -> Unit,
) {
    val bg = when {
        isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        isFocusedSearchMatch -> Color(0x33FF8F00)
        isActive -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
        actionsExpanded -> VgTheme.colors.tonal.copy(alpha = 0.85f)
        else -> Color.Transparent
    }
    val annotated = remember(segment.text, highlightQuery, isFocusedSearchMatch) {
        if (highlightQuery.isBlank()) {
            buildAnnotatedString { append(segment.text) }
        } else {
            val matchBg = if (isFocusedSearchMatch) Color(0x99FF8F00) else Color(0x55FFB300)
            buildAnnotatedString {
                val lower = segment.text.lowercase(Locale.ROOT)
                val qLower = highlightQuery.lowercase(Locale.ROOT)
                var pos = 0
                while (pos < segment.text.length) {
                    val idx = lower.indexOf(qLower, pos)
                    if (idx < 0) {
                        append(segment.text.substring(pos))
                        break
                    }
                    append(segment.text.substring(pos, idx))
                    withStyle(SpanStyle(background = matchBg, fontWeight = FontWeight.Bold)) {
                        append(segment.text.substring(idx, idx + highlightQuery.length))
                    }
                    pos = idx + highlightQuery.length
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .clickable(onClick = onTapSeek)
            .padding(horizontal = 8.dp, vertical = 9.dp)
            .testTag("transcript-seg-${segment.id}"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (selectionMode) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onTapSeek() },
                    modifier = Modifier.size(22.dp).padding(top = 2.dp),
                )
            } else {
                // Barra verticale discreta sul paragrafo attivo (stile Apple Notes / Notability)
                Box(
                    modifier = Modifier
                        .padding(top = 3.dp)
                        .width(3.dp)
                        .height(20.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (isActive) MaterialTheme.colorScheme.primary else Color.Transparent),
                )
            }
            Text(
                text = formatAudioClock(segment.startMs),
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                modifier = Modifier.padding(top = 3.dp).width(42.dp),
            )
            Text(
                text = annotated,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                ),
                fontWeight = if (isActive) FontWeight.Medium else FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (!selectionMode) {
                IconButton(
                    onClick = onToggleActions,
                    modifier = Modifier.size(26.dp),
                ) {
                    Icon(
                        Icons.Default.MoreVert,
                        contentDescription = l10n(it = "Azioni frase", en = "Segment actions"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (actionsExpanded) 1f else 0.55f),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }

        // Azioni contestuali pulite visibili solo sulla frase scelta
        AnimatedVisibility(visible = actionsExpanded) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 55.dp, top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    onClick = onInsertIntoNote,
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text(l10n(it = "Inserisci nella nota", en = "Insert into note"), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
                Surface(
                    onClick = onEdit,
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, VgTheme.colors.border),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(l10n(it = "Modifica", en = "Edit"), style = MaterialTheme.typography.labelSmall)
                    }
                }
                Surface(
                    onClick = onCopy,
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, VgTheme.colors.border),
                ) {
                    Text(
                        text = l10n(it = "Copia", en = "Copy"),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }
        }
    }
}

private fun formatEtaLabel(etaMs: Long): String? {
    if (etaMs < 1_000L) return null
    val sec = (etaMs / 1000L).toInt()
    val m = sec / 60
    val s = sec % 60
    return if (m > 0) "${m}m ${s}s" else "${s}s"
}

private fun formatAudioClock(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L).toInt()
    val hours = totalSec / 3600
    val mins = (totalSec % 3600) / 60
    val secs = totalSec % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}
