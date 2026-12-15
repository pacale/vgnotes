package com.notebelle.feature.editor.audio

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.notebelle.core.designsystem.icons.NoteBelleIcons
import com.notebelle.core.designsystem.icons.VgLineIcons
import com.notebelle.core.designsystem.locale.l10n
import com.notebelle.core.designsystem.theme.VgTheme
import com.notebelle.core.model.AudioMarker
import com.notebelle.core.model.AudioTrackMeta
import com.notebelle.core.model.l10nText
import com.notebelle.feature.editor.ToolbarPlacement
import com.notebelle.feature.editor.VgRightSideSheet
import com.notebelle.feature.editor.formatAudioClock
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Memoria in-sessione di posizione/minimizzazione del microfono flottante (come Pen Box). */
private object AudioDockMemory {
    var boxX: Float = Float.NaN
    var boxY: Float = Float.NaN
    var minimized: Boolean = false
    var vertical: Boolean = false
}

/**
 * Barra audio flottante gemella della Pen Box (stessa grafica e stessa UX):
 * - Stessa cornice (RoundedCornerShape 16dp / 15dp ridotta), pulsanti quadrati arrotondati 38dp, nessuna X.
 * - Maniglia a 3 puntini: drag libero ovunque (non copre mai la barra), rotazione automatica
 *   orizzontale ↔ verticale avvicinandosi ai bordi laterali, pressione prolungata sui 3 puntini
 *   per ridurre a icona microfono compatta (1 tap per riaprire, drag per spostarla anche da ridotta).
 */
@Composable
internal fun AudioMiniPlayerBar(
    recording: RecordingSessionState,
    recordingThisDoc: Boolean,
    playback: AudioPlaybackState,
    onStartRecord: () -> Unit,
    onPauseResumeRecord: () -> Unit,
    onStopRecord: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekBy: (Long) -> Unit,
    onSpeedChange: (Float) -> Unit,
    onQuickAddMarker: (positionMs: Long, trackId: String?) -> Unit,
    onOpenTranscript: (() -> Unit)? = null,
    @Suppress("UNUSED_PARAMETER") onClosePanel: () -> Unit,
    toolbarPlacement: ToolbarPlacement = ToolbarPlacement.TOP,
    initialTopPad: Dp = 72.dp,
    modifier: Modifier = Modifier,
) {
    val densityObj = LocalDensity.current
    val density = densityObj.density
    val navBottomPx = WindowInsets.navigationBars.getBottom(densityObj).toFloat()
    val dragScope = rememberCoroutineScope()

    var minimized by remember { mutableStateOf(AudioDockMemory.minimized) }
    var wasRecording by remember { mutableStateOf(recordingThisDoc) }
    var vertical by remember { mutableStateOf(AudioDockMemory.vertical) }
    var orientationResolved by remember { mutableStateOf(false) }
    var pendingCenter by remember { mutableStateOf<Offset?>(null) }
    var widgetSize by remember { mutableStateOf(IntSize.Zero) }
    var boxX by remember { mutableFloatStateOf(AudioDockMemory.boxX) }
    var boxY by remember { mutableFloatStateOf(AudioDockMemory.boxY) }
    var dragging by remember { mutableStateOf(false) }
    var handleRoot by remember { mutableStateOf(Offset.Zero) }
    var pillRoot by remember { mutableStateOf(Offset.Zero) }
    var speedMenuOpen by remember { mutableStateOf(false) }

    LaunchedEffect(recordingThisDoc) {
        if (wasRecording && !recordingThisDoc && playback.trackId == null) {
            // Alla chiusura della registrazione il pannello resta aperto, ridotto a icona compatta.
            minimized = true
        } else if (!wasRecording && recordingThisDoc) {
            minimized = false
        }
        wasRecording = recordingThisDoc
    }
    LaunchedEffect(minimized) { AudioDockMemory.minimized = minimized }
    LaunchedEffect(vertical) { AudioDockMemory.vertical = vertical }

    val micTint = when {
        recordingThisDoc && !recording.isPaused -> Color(0xFFD32F2F)
        recordingThisDoc && recording.isPaused -> Color(0xFFE8A33D)
        playback.isPlaying -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val borderColor = when {
        recordingThisDoc && !recording.isPaused -> Color(0xFFD32F2F)
        recordingThisDoc && recording.isPaused -> Color(0xFFE8A33D)
        else -> VgTheme.colors.border
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val viewportW = (maxWidth.value * density).coerceAtLeast(1f)
        val viewportH = (maxHeight.value * density).coerceAtLeast(1f)

        fun minX(): Float = if (toolbarPlacement == ToolbarPlacement.LEFT) 78f * density else 10f * density
        fun maxX(): Float {
            val rightClear = if (toolbarPlacement == ToolbarPlacement.RIGHT) 78f * density else 10f * density
            return (viewportW - widgetSize.width - rightClear).coerceAtLeast(minX())
        }
        fun minY(): Float = if (toolbarPlacement == ToolbarPlacement.TOP) (initialTopPad.value * density).coerceAtLeast(72f * density) else 10f * density
        fun maxY(): Float {
            val bottomClear = if (toolbarPlacement == ToolbarPlacement.BOTTOM) 104f * density else 12f * density
            return (viewportH - navBottomPx - widgetSize.height - bottomClear).coerceAtLeast(minY())
        }
        fun clampX(x: Float) = x.coerceIn(minX(), maxX())
        fun clampY(y: Float) = y.coerceIn(minY(), maxY())

        if (boxX.isNaN()) {
            val defaultW = if (widgetSize.width > 0) widgetSize.width.toFloat() else 164f * density
            boxX = (viewportW - defaultW - 14f * density).coerceAtLeast(minX())
            boxY = minY()
        }

        val posX = clampX(boxX)
        val posY = clampY(boxY)

        fun rotateTo(newVertical: Boolean, anchorPos: Offset? = null) {
            if (newVertical == vertical || widgetSize.width == 0) return
            pendingCenter = anchorPos ?: Offset(boxX + widgetSize.width / 2f, boxY + widgetSize.height / 2f)
            vertical = newVertical
        }

        fun autoOrientation(px: Float, py: Float, current: Boolean, pointerPos: Offset? = null): Boolean {
            val w = widgetSize.width
            val h = widgetSize.height
            if (w == 0 || h == 0 || viewportW <= 0f || viewportH <= 0f) return current
            val distLateral: Float
            val distVertical: Float
            val sideZone: Float
            val cornerClearance: Float
            if (pointerPos != null) {
                val x = pointerPos.x.coerceIn(0f, viewportW)
                val y = pointerPos.y.coerceIn(0f, viewportH)
                distLateral = min(x, viewportW - x)
                distVertical = min(y, viewportH - y)
                sideZone = 92f * density
                cornerClearance = 112f * density
            } else {
                val edgeLeft = px.coerceAtLeast(0f)
                val edgeRight = (viewportW - (px + w)).coerceAtLeast(0f)
                val edgeTop = py.coerceAtLeast(0f)
                val edgeBottom = (viewportH - (py + h)).coerceAtLeast(0f)
                distLateral = min(edgeLeft, edgeRight)
                distVertical = min(edgeTop, edgeBottom)
                sideZone = 48f * density
                cornerClearance = 76f * density
            }
            return when {
                distLateral < sideZone && distVertical > cornerClearance -> true
                distVertical < sideZone && distLateral > cornerClearance -> false
                else -> current
            }
        }

        val applyDragOrientation: (Offset?) -> Unit = { ptr ->
            val nv = autoOrientation(clampX(boxX), clampY(boxY), vertical, pointerPos = ptr)
            if (nv != vertical) rotateTo(nv, anchorPos = ptr)
        }

        val currentApplyDragOrientation by androidx.compose.runtime.rememberUpdatedState(applyDragOrientation)

        LaunchedEffect(widgetSize.width, widgetSize.height) {
            if (widgetSize.width == 0) return@LaunchedEffect
            if (!orientationResolved) {
                orientationResolved = true
                vertical = autoOrientation(boxX, boxY, vertical)
            }
            pendingCenter?.let { c ->
                boxX = clampX(c.x - widgetSize.width / 2f)
                boxY = clampY(c.y - widgetSize.height / 2f)
                AudioDockMemory.boxX = boxX
                AudioDockMemory.boxY = boxY
                pendingCenter = null
            }
        }
        LaunchedEffect(viewportW, viewportH, toolbarPlacement) {
            if (!dragging && orientationResolved && widgetSize.width > 0) {
                boxX = clampX(boxX)
                boxY = clampY(boxY)
                val nv = autoOrientation(boxX, boxY, vertical)
                if (nv != vertical) rotateTo(nv)
            }
        }

        val onDragEnd: () -> Unit = {
            dragging = false
            boxX = clampX(boxX)
            boxY = clampY(boxY)
            AudioDockMemory.boxX = boxX
            AudioDockMemory.boxY = boxY
            val nv = autoOrientation(boxX, boxY, vertical)
            if (nv != vertical) rotateTo(nv)
        }
        val currentOnDragEnd by androidx.compose.runtime.rememberUpdatedState(onDragEnd)

        Box(
            modifier = Modifier
                .offset { IntOffset(posX.roundToInt(), posY.roundToInt()) }
                .onSizeChanged { widgetSize = it }
                .testTag("audio-mini-player"),
        ) {
            if (minimized) {
                // Pillola minimizzata identica a Pen Box (15dp, 13dp padding, drag libero, 1 tap riapre)
                Surface(
                    shape = RoundedCornerShape(15.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(if (recordingThisDoc) 1.5.dp else 1.dp, borderColor),
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .onGloballyPositioned { pillRoot = it.positionInRoot() }
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val slop = awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                                if (slop != null) {
                                    dragging = true
                                    val downRoot = pillRoot + down.position
                                    val slopRoot = pillRoot + slop.position
                                    boxX += slopRoot.x - downRoot.x
                                    boxY += slopRoot.y - downRoot.y
                                    var prev = slopRoot
                                    while (true) {
                                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                                        if (change == null || !change.pressed) break
                                        val pos = pillRoot + change.position
                                        boxX += pos.x - prev.x
                                        boxY += pos.y - prev.y
                                        prev = pos
                                        currentApplyDragOrientation(pos)
                                        change.consume()
                                    }
                                    currentOnDragEnd()
                                } else {
                                    minimized = false
                                }
                            }
                        }
                        .testTag("audio-pill-toggle"),
                ) {
                    Box(
                        modifier = Modifier.padding(13.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CompactMicIcon(
                            color = micTint,
                            filled = recordingThisDoc && !recording.isPaused,
                            iconSize = 25.dp,
                        )
                        if (recordingThisDoc) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(micTint),
                            )
                        }
                    }
                }
            } else {
                // Maniglia a 3 puntini identica a Pen Box: drag sposta + ruota, long-press minimizza!
                val dragHandle: @Composable () -> Unit = {
                    Box(
                        modifier = Modifier
                            .then(
                                if (vertical) Modifier.fillMaxWidth().heightIn(min = 32.dp)
                                else Modifier.widthIn(min = 30.dp).heightIn(min = 44.dp),
                            )
                            .onGloballyPositioned { handleRoot = it.positionInRoot() }
                            .pointerInput(Unit) {
                                val longPressTimeout = viewConfiguration.longPressTimeoutMillis
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    var didMinimize = false
                                    val longPress = dragScope.launch {
                                        delay(longPressTimeout)
                                        didMinimize = true
                                        minimized = true
                                    }
                                    val slop = awaitTouchSlopOrCancellation(down.id) { change, _ ->
                                        longPress.cancel()
                                        change.consume()
                                    }
                                    if (slop != null && !didMinimize) {
                                        dragging = true
                                        val downRoot = handleRoot + down.position
                                        val slopRoot = handleRoot + slop.position
                                        boxX += slopRoot.x - downRoot.x
                                        boxY += slopRoot.y - downRoot.y
                                        var prev = slopRoot
                                        while (true) {
                                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                                            if (change == null || !change.pressed) break
                                            val pos = handleRoot + change.position
                                            boxX += pos.x - prev.x
                                            boxY += pos.y - prev.y
                                            prev = pos
                                            applyDragOrientation(pos)
                                            change.consume()
                                        }
                                        onDragEnd()
                                    } else {
                                        longPress.cancel()
                                    }
                                }
                            }
                            .padding(
                                horizontal = if (vertical) 10.dp else 5.dp,
                                vertical = if (vertical) 6.dp else 8.dp,
                            )
                            .testTag("audio-pill-drag-handle"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (vertical) NoteBelleIcons.MoreHoriz else Icons.Default.MoreVert,
                            contentDescription = l10n(it = "Sposta o tieni premuto per ridurre", en = "Drag to move or hold to minimize"),
                            modifier = Modifier.size(22.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                // Microfono + eventuale timer (1 tap minimizza comodamente, come seconda scorciatoia)
                val statusChip: @Composable () -> Unit = {
                    val timeLabel = when {
                        recordingThisDoc -> formatAudioClock(recording.elapsedMs)
                        playback.trackId != null -> formatAudioClock(playback.positionMs)
                        else -> null
                    }
                    if (vertical) {
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { minimized = true }
                                .padding(horizontal = 2.dp, vertical = 3.dp)
                                .testTag("audio-pill-toggle"),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            CompactMicIcon(color = micTint, filled = recordingThisDoc && !recording.isPaused, iconSize = 18.dp)
                            if (timeLabel != null) {
                                Text(
                                    text = timeLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = androidx.compose.ui.unit.TextUnit(10f, androidx.compose.ui.unit.TextUnitType.Sp)),
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (recordingThisDoc) micTint else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .height(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { minimized = true }
                                .padding(horizontal = 5.dp)
                                .testTag("audio-pill-toggle"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            CompactMicIcon(color = micTint, filled = recordingThisDoc && !recording.isPaused, iconSize = 18.dp)
                            if (timeLabel != null) {
                                Text(
                                    text = timeLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (recordingThisDoc) micTint else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                val actionSlots: @Composable () -> Unit = {
                    when {
                        recordingThisDoc -> {
                            DockSquareButton(
                                contentDesc = if (recording.isPaused) l10n(it = "Riprendi registrazione", en = "Resume recording") else l10n(it = "Metti in pausa", en = "Pause recording"),
                                bgColor = VgTheme.colors.tonal,
                                onClick = onPauseResumeRecord,
                                tag = "audio-rec-pause",
                            ) {
                                if (recording.isPaused) {
                                    PlayGlyph(color = MaterialTheme.colorScheme.onSurface)
                                } else {
                                    PauseGlyph(color = MaterialTheme.colorScheme.onSurface)
                                }
                            }
                            DockSquareButton(
                                contentDesc = l10n(it = "Ferma registrazione", en = "Stop recording"),
                                bgColor = Color(0x22D32F2F),
                                borderColor = Color(0x55D32F2F),
                                onClick = onStopRecord,
                                tag = "audio-rec-stop",
                            ) {
                                StopGlyph(color = Color(0xFFD32F2F))
                            }
                            DockSquareButton(
                                contentDesc = l10n(it = "Segnalibro rapido", en = "Quick bookmark"),
                                bgColor = VgTheme.colors.tonal,
                                onClick = { onQuickAddMarker(recording.elapsedMs, recording.trackId) },
                                tag = "audio-rec-marker",
                            ) {
                                Icon(
                                    VgLineIcons.Bookmark,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                        }

                        playback.trackId != null -> {
                            DockSquareButton(
                                contentDesc = if (playback.isPlaying) l10n(it = "Pausa", en = "Pause") else l10n(it = "Riproduci", en = "Play"),
                                bgColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                                onClick = onTogglePlayPause,
                                tag = "audio-play-pause",
                            ) {
                                if (playback.isPlaying) {
                                    PauseGlyph(color = MaterialTheme.colorScheme.primary)
                                } else {
                                    PlayGlyph(color = MaterialTheme.colorScheme.primary)
                                }
                            }
                            DockSquareBadge(label = "-10", onClick = { onSeekBy(-10_000L) }, tag = "audio-back-10")
                            DockSquareBadge(label = "+10", onClick = { onSeekBy(+10_000L) }, tag = "audio-fwd-10")
                            Box {
                                DockSquareBadge(
                                    label = "${formatSpeed(playback.speed)}x",
                                    onClick = { speedMenuOpen = true },
                                    tag = "audio-speed-btn",
                                )
                                DropdownMenu(expanded = speedMenuOpen, onDismissRequest = { speedMenuOpen = false }) {
                                    DocumentAudioPlayer.SPEED_STEPS.forEach { sp ->
                                        DropdownMenuItem(
                                            text = { Text("${formatSpeed(sp)}x") },
                                            onClick = {
                                                onSpeedChange(sp)
                                                speedMenuOpen = false
                                            },
                                        )
                                    }
                                }
                            }
                            DockSquareButton(
                                contentDesc = l10n(it = "Segnalibro rapido", en = "Quick bookmark"),
                                bgColor = VgTheme.colors.tonal,
                                onClick = { onQuickAddMarker(playback.positionMs, playback.trackId) },
                                tag = "audio-play-marker",
                            ) {
                                Icon(
                                    VgLineIcons.Bookmark,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                            if (onOpenTranscript != null) {
                                DockSquareBadge(
                                    label = "Aa",
                                    onClick = onOpenTranscript,
                                    tag = "audio-pill-transcript",
                                )
                            }
                        }

                        else -> {
                            DockSquareButton(
                                contentDesc = l10n(it = "Avvia registrazione", en = "Start recording"),
                                bgColor = Color(0x22D32F2F),
                                borderColor = Color(0x55D32F2F),
                                onClick = onStartRecord,
                                tag = "audio-start-rec",
                            ) {
                                RecordGlyph(color = Color(0xFFD32F2F))
                            }
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(if (recordingThisDoc) 1.5.dp else 1.dp, borderColor),
                    shadowElevation = 6.dp,
                    modifier = Modifier.animateContentSize(),
                ) {
                    if (vertical) {
                        // Esattamente 48dp di larghezza (38dp slot + 5dp+5dp padding), identico a CompactPenBox verticale!
                        Column(
                            modifier = Modifier
                                .width(48.dp)
                                .padding(bottom = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            dragHandle()
                            statusChip()
                            actionSlots()
                        }
                    } else {
                        // Esattamente 48dp di altezza nella riga principale (38dp slot + 5dp+5dp), identico a CompactPenBox orizzontale!
                        Column(
                            modifier = Modifier.widthIn(max = 440.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .height(48.dp)
                                    .horizontalScroll(rememberScrollState())
                                    .padding(end = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                dragHandle()
                                statusChip()
                                actionSlots()
                            }
                            if (!recordingThisDoc && playback.trackId != null) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 10.dp, end = 8.dp, bottom = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = playback.title.ifBlank { "Audio" },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 100.dp),
                                    )
                                    val dur = playback.durationMs.coerceAtLeast(1L).toFloat()
                                    Slider(
                                        value = playback.positionMs.coerceIn(0L, playback.durationMs.coerceAtLeast(1L)).toFloat(),
                                        onValueChange = { onSeekTo(it.toLong()) },
                                        valueRange = 0f..dur,
                                        modifier = Modifier.weight(1f).height(24.dp),
                                    )
                                    Text(
                                        text = formatAudioClock(playback.durationMs),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DockSquareButton(
    contentDesc: String,
    bgColor: Color,
    borderColor: Color = VgTheme.colors.border,
    onClick: () -> Unit,
    tag: String = "",
    content: @Composable () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .size(38.dp)
            .semantics { contentDescription = contentDesc }
            .then(if (tag.isNotEmpty()) Modifier.testTag(tag) else Modifier),
    ) {
        Box(contentAlignment = Alignment.Center) {
            content()
        }
    }
}

@Composable
private fun DockSquareBadge(
    label: String,
    onClick: () -> Unit,
    tag: String = "",
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = VgTheme.colors.tonal,
        border = BorderStroke(1.dp, VgTheme.colors.border),
        modifier = Modifier
            .size(38.dp)
            .then(if (tag.isNotEmpty()) Modifier.testTag(tag) else Modifier),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun RecordGlyph(color: Color) {
    Canvas(modifier = Modifier.size(16.dp)) {
        val sw = 1.6.dp.toPx()
        drawCircle(color = color, radius = size.minDimension * 0.44f, style = Stroke(width = sw))
        drawCircle(color = color, radius = size.minDimension * 0.25f)
    }
}

@Composable
private fun PauseGlyph(color: Color) {
    Canvas(modifier = Modifier.size(14.dp)) {
        val barW = size.width * 0.26f
        val barH = size.height * 0.76f
        val top = (size.height - barH) * 0.5f
        val r = CornerRadius(barW * 0.45f, barW * 0.45f)
        drawRoundRect(color = color, topLeft = Offset(size.width * 0.16f, top), size = Size(barW, barH), cornerRadius = r)
        drawRoundRect(color = color, topLeft = Offset(size.width * 0.58f, top), size = Size(barW, barH), cornerRadius = r)
    }
}

@Composable
private fun PlayGlyph(color: Color) {
    Canvas(modifier = Modifier.size(14.dp)) {
        val p = Path().apply {
            moveTo(size.width * 0.24f, size.height * 0.14f)
            lineTo(size.width * 0.86f, size.height * 0.50f)
            lineTo(size.width * 0.24f, size.height * 0.86f)
            close()
        }
        drawPath(p, color = color)
    }
}

@Composable
private fun StopGlyph(color: Color) {
    Canvas(modifier = Modifier.size(13.dp)) {
        val pad = size.minDimension * 0.12f
        val s = size.minDimension - pad * 2f
        drawRoundRect(
            color = color,
            topLeft = Offset(pad, pad),
            size = Size(s, s),
            cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx()),
        )
    }
}

@Composable
private fun CompactMicIcon(color: Color, filled: Boolean, iconSize: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(iconSize)) {
        val sw = (iconSize.value * 0.095f).dp.toPx()
        val cx = size.width * 0.5f
        val capW = size.width * 0.34f
        val capH = size.height * 0.46f
        if (filled) {
            drawRoundRect(
                color = color,
                topLeft = Offset(cx - capW / 2f, size.height * 0.12f),
                size = Size(capW, capH),
                cornerRadius = CornerRadius(capW / 2f, capW / 2f),
            )
        } else {
            drawRoundRect(
                color = color,
                topLeft = Offset(cx - capW / 2f, size.height * 0.12f),
                size = Size(capW, capH),
                cornerRadius = CornerRadius(capW / 2f, capW / 2f),
                style = Stroke(width = sw),
            )
        }
        val arcR = size.width * 0.30f
        drawArc(
            color = color,
            startAngle = 0f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(cx - arcR, size.height * 0.30f),
            size = Size(arcR * 2f, arcR * 1.9f),
            style = Stroke(width = sw, cap = StrokeCap.Round),
        )
        drawLine(
            color = color,
            start = Offset(cx, size.height * 0.69f),
            end = Offset(cx, size.height * 0.88f),
            strokeWidth = sw,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = color,
            start = Offset(cx - size.width * 0.18f, size.height * 0.88f),
            end = Offset(cx + size.width * 0.18f, size.height * 0.88f),
            strokeWidth = sw,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
internal fun AudioTracksSideSheet(
    tracks: List<AudioTrackMeta>,
    transcriptsByTrackId: Map<String, com.notebelle.core.model.AudioTranscript> = emptyMap(),
    strokeHighlightEnabled: Boolean = true,
    onToggleStrokeHighlight: (Boolean) -> Unit = {},
    recordingThisDoc: Boolean,
    playingTrackId: String?,
    isPlaying: Boolean,
    onDismiss: () -> Unit,
    onStartRecord: () -> Unit,
    onImportAudio: () -> Unit = {},
    onPlayTrack: (track: AudioTrackMeta, startMs: Long) -> Unit,
    onOpenTranscript: (track: AudioTrackMeta) -> Unit = {},
    onRenameTrack: (trackId: String, newTitle: String) -> Unit,
    onDeleteTrack: (trackId: String) -> Unit,
    onShareTrack: (track: AudioTrackMeta) -> Unit,
    onAddMarker: (trackId: String, positionMs: Long, label: String) -> Unit,
    onRenameMarker: (trackId: String, markerId: String, newLabel: String) -> Unit,
    onDeleteMarker: (trackId: String, markerId: String) -> Unit,
    currentPositionForTrack: (trackId: String) -> Long,
) {
    var renamingTrack by remember { mutableStateOf<AudioTrackMeta?>(null) }
    var deletingTrack by remember { mutableStateOf<AudioTrackMeta?>(null) }
    var addingMarkerTrack by remember { mutableStateOf<AudioTrackMeta?>(null) }
    var renamingMarker by remember { mutableStateOf<Pair<String, AudioMarker>?>(null) }

    VgRightSideSheet(
        title = l10n(it = "Registrazioni audio", en = "Audio recordings"),
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = {
                        onDismiss()
                        onStartRecord()
                    },
                    enabled = !recordingThisDoc,
                    modifier = Modifier.weight(1f).testTag("audio-sheet-new-rec"),
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        if (recordingThisDoc) l10n(it = "In corso…", en = "Recording…") else l10n(it = "Registra", en = "Record"),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                androidx.compose.material3.OutlinedButton(
                    onClick = onImportAudio,
                    modifier = Modifier.testTag("audio-sheet-import"),
                ) {
                    Text(l10n(it = "Importa audio", en = "Import audio"), maxLines = 1)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = l10n(it = "Evidenzia tratti sincronizzati", en = "Highlight synced strokes"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                androidx.compose.material3.Switch(
                    checked = strokeHighlightEnabled,
                    onCheckedChange = onToggleStrokeHighlight,
                    modifier = Modifier.testTag("audio-sheet-stroke-highlight"),
                )
            }

            if (tracks.isEmpty()) {
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = l10n(it = "Nessuna registrazione in questa nota.", en = "No recordings in this note."),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(tracks, key = { it.id }) { track ->
                        val active = playingTrackId == track.id
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (active) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f) else VgTheme.colors.tonal,
                            border = BorderStroke(
                                1.dp,
                                if (active) MaterialTheme.colorScheme.primary else VgTheme.colors.border,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    IconButton(
                                        onClick = { onPlayTrack(track, 0L) },
                                        modifier = Modifier.size(34.dp),
                                    ) {
                                        Icon(
                                            Icons.Default.PlayArrow,
                                            contentDescription = l10n(it = "Riproduci", en = "Play"),
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = track.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "${formatAudioClock(track.durationMs)} · ${track.bitrateBps / 1000} kbps" +
                                                if (active && isPlaying) l10n(it = " · in riproduzione", en = " · playing") else "",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    IconButton(onClick = { renamingTrack = track }, modifier = Modifier.size(30.dp)) {
                                        Icon(Icons.Default.Edit, contentDescription = l10n(it = "Rinomina", en = "Rename"), modifier = Modifier.size(16.dp))
                                    }
                                    IconButton(onClick = { onShareTrack(track) }, modifier = Modifier.size(30.dp)) {
                                        Icon(Icons.Default.Share, contentDescription = l10n(it = "Esporta .m4a", en = "Export .m4a"), modifier = Modifier.size(16.dp))
                                    }
                                    IconButton(onClick = { deletingTrack = track }, modifier = Modifier.size(30.dp)) {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = l10n(it = "Elimina", en = "Delete"),
                                            modifier = Modifier.size(16.dp),
                                            tint = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                }

                                HorizontalDivider(color = VgTheme.colors.border)

                                // Pulsante Trascrizione a metà schermo (#1A, #4)
                                val hasTranscript = transcriptsByTrackId[track.id]?.segments?.isNotEmpty() == true
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Surface(
                                        onClick = {
                                            onDismiss()
                                            onOpenTranscript(track)
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (hasTranscript) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(
                                            1.dp,
                                            if (hasTranscript) MaterialTheme.colorScheme.primary else VgTheme.colors.border,
                                        ),
                                        modifier = Modifier.weight(1f).testTag("audio-open-transcript-${track.id}"),
                                    ) {
                                        Text(
                                            text = if (hasTranscript) l10n(it = "Apri trascrizione (metà schermo)", en = "Open transcript (split screen)") else l10n(it = "Trascrivi offline (metà schermo)", en = "Transcribe offline (split screen)"),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (hasTranscript) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = l10n(it = "Segnalibri temporali (${track.markers.size})", en = "Time bookmarks (${track.markers.size})"),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    TextButton(onClick = { addingMarkerTrack = track }) {
                                        Text(l10n(it = "+ Segnalibro", en = "+ Bookmark"), style = MaterialTheme.typography.labelSmall)
                                    }
                                }

                                track.markers.forEach { marker ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { onPlayTrack(track, marker.positionMs) }
                                            .padding(horizontal = 6.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                        ) {
                                            Text(
                                                text = formatAudioClock(marker.positionMs),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                        Text(
                                            text = marker.label,
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Icon(
                                            Icons.Default.Edit,
                                            contentDescription = l10n(it = "Rinomina segnalibro", en = "Rename bookmark"),
                                            modifier = Modifier
                                                .size(16.dp)
                                                .clickable { renamingMarker = track.id to marker },
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = l10n(it = "Rimuovi segnalibro", en = "Remove bookmark"),
                                            modifier = Modifier
                                                .size(16.dp)
                                                .clickable { onDeleteMarker(track.id, marker.id) },
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    renamingTrack?.let { tr ->
        var draft by remember(tr) { mutableStateOf(tr.title) }
        AlertDialog(
            onDismissRequest = { renamingTrack = null },
            shape = RoundedCornerShape(20.dp),
            title = { Text(l10n(it = "Rinomina registrazione", en = "Rename recording")) },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text(l10n(it = "Titolo", en = "Title")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRenameTrack(tr.id, draft)
                        renamingTrack = null
                    },
                ) { Text(l10n(it = "Salva", en = "Save")) }
            },
            dismissButton = {
                TextButton(onClick = { renamingTrack = null }) { Text(l10n(it = "Annulla", en = "Cancel")) }
            },
        )
    }

    renamingMarker?.let { (trackId, marker) ->
        var draft by remember(marker) { mutableStateOf(marker.label) }
        AlertDialog(
            onDismissRequest = { renamingMarker = null },
            shape = RoundedCornerShape(20.dp),
            title = { Text(l10n(it = "Rinomina segnalibro (${formatAudioClock(marker.positionMs)})", en = "Rename bookmark (${formatAudioClock(marker.positionMs)})")) },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text(l10n(it = "Etichetta segnalibro", en = "Bookmark label")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRenameMarker(trackId, marker.id, draft)
                        renamingMarker = null
                    },
                ) { Text(l10n(it = "Salva", en = "Save")) }
            },
            dismissButton = {
                TextButton(onClick = { renamingMarker = null }) { Text(l10n(it = "Annulla", en = "Cancel")) }
            },
        )
    }

    deletingTrack?.let { tr ->
        AlertDialog(
            onDismissRequest = { deletingTrack = null },
            shape = RoundedCornerShape(20.dp),
            title = { Text(l10n(it = "Elimina registrazione?", en = "Delete recording?")) },
            text = {
                Text(
                    l10n(
                        it = "Vuoi eliminare definitivamente \"${tr.title}\"? I tratti disegnati sulla nota resteranno intatti.",
                        en = "Permanently delete \"${tr.title}\"? Strokes drawn on the note will remain intact.",
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteTrack(tr.id)
                        deletingTrack = null
                    },
                ) { Text(l10n(it = "Elimina", en = "Delete"), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deletingTrack = null }) { Text(l10n(it = "Annulla", en = "Cancel")) }
            },
        )
    }

    addingMarkerTrack?.let { tr ->
        val posMs = remember(tr) { currentPositionForTrack(tr.id) }
        val defaultLabel = remember(posMs) { l10nText(it = "Segnalibro ${formatAudioClock(posMs)}", en = "Bookmark ${formatAudioClock(posMs)}") }
        var label by remember(tr) { mutableStateOf(defaultLabel) }
        AlertDialog(
            onDismissRequest = { addingMarkerTrack = null },
            shape = RoundedCornerShape(20.dp),
            title = { Text(l10n(it = "Segnalibro a ${formatAudioClock(posMs)}", en = "Bookmark at ${formatAudioClock(posMs)}")) },
            text = {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text(l10n(it = "Etichetta (modificabile)", en = "Label (editable)")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onAddMarker(tr.id, posMs, label.ifBlank { defaultLabel })
                        addingMarkerTrack = null
                    },
                ) { Text(l10n(it = "Aggiungi", en = "Add")) }
            },
            dismissButton = {
                TextButton(onClick = { addingMarkerTrack = null }) { Text(l10n(it = "Annulla", en = "Cancel")) }
            },
        )
    }
}

private fun formatSpeed(speed: Float): String = when {
    kotlin.math.abs(speed - speed.toInt()) < 0.01f -> "${speed.toInt()}"
    else -> speed.toString()
}
