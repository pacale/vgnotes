package com.notebelle.feature.editor

import androidx.compose.foundation.layout.navigationBars

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.notebelle.core.designsystem.icons.NoteBelleIcons
import com.notebelle.core.designsystem.icons.VgLineIcons
import com.notebelle.core.designsystem.icons.VgPenTipIcon
import com.notebelle.core.designsystem.icons.VgPenTipStyle
import com.notebelle.core.designsystem.theme.VgTheme
import com.notebelle.core.model.BrushType
import com.notebelle.core.model.PenPreset
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Pen Box flottante compatta VGnotes:
 * - Solo punte vettoriali Figma (`VgPenTipIcon`) + barretta colore (niente testi, niente X di chiusura).
 * - Preserva integralmente l'interazione esistente: 1 tap seleziona, re-tap / double-tap apre modifica live,
 *   long-press entra in gestione (jiggle + riordino drag + rimozione), drag sulla maniglia sposta liberamente,
 *   long-press maniglia minimizza, orientamento automatico ai bordi.
 */
@Composable
internal fun CompactPenBox(
    state: EditorUiState,
    vm: EditorViewModel,
    toolbarBounds: Rect = Rect.Zero,
    onSaveCurrent: () -> Unit,
) {
    val densityObj = LocalDensity.current
    val density = densityObj.density
    val navBottomPx = androidx.compose.foundation.layout.WindowInsets.navigationBars.getBottom(densityObj).toFloat()
    val dragScope = rememberCoroutineScope()
    var widgetSize by remember { mutableStateOf(IntSize.Zero) }
    var boxX by remember { mutableStateOf(Float.NaN) }
    var boxY by remember { mutableStateOf(Float.NaN) }
    var dragging by remember { mutableStateOf(false) }
    var handleRoot by remember { mutableStateOf(Offset.Zero) }
    var pillRoot by remember { mutableStateOf(Offset.Zero) }
    var vertical by remember { mutableStateOf(false) }
    var orientationResolved by remember { mutableStateOf(false) }
    var pendingCenter by remember { mutableStateOf<Offset?>(null) }

    // Attende la prima misura reale del viewport prima di calcolare la posizione di default
    // (evita che al primo avvio con viewport 0x0 il Pen Box finisca in alto a sinistra sopra la toolbar).
    if (state.viewportWidthPx <= 0 || state.viewportHeightPx <= 0) return

    if (boxX.isNaN()) {
        boxX = if (state.penBoxX.isNaN()) {
            (state.viewportWidthPx / 2f - 140f * density).coerceAtLeast(16f * density)
        } else {
            state.penBoxX
        }
        boxY = if (state.penBoxY.isNaN()) {
            (state.viewportHeightPx - navBottomPx - 88f * density).coerceAtLeast(88f * density)
        } else {
            state.penBoxY
        }
    }
    LaunchedEffect(state.penBoxX, state.penBoxY) {
        if (!dragging && !state.penBoxX.isNaN()) {
            boxX = state.penBoxX
            boxY = state.penBoxY
        }
    }

    val barClearanceGapPx = 10f * density
    fun minX(): Float {
        if (state.toolbarPlacement != ToolbarPlacement.LEFT) return 8f * density
        val barW = if (toolbarBounds.width > 0f) toolbarBounds.width else 68f * density
        return barW + barClearanceGapPx
    }
    fun maxX(): Float {
        val rightClearance = if (state.toolbarPlacement == ToolbarPlacement.RIGHT) {
            val barW = if (toolbarBounds.width > 0f) toolbarBounds.width else 68f * density
            barW + barClearanceGapPx
        } else {
            8f * density
        }
        return (state.viewportWidthPx - widgetSize.width - rightClearance).toFloat().coerceAtLeast(minX())
    }
    fun minY(): Float {
        if (state.toolbarPlacement != ToolbarPlacement.TOP) return 8f * density
        val barH = if (toolbarBounds.height > 0f) toolbarBounds.height else 104f * density
        return barH + barClearanceGapPx
    }
    fun maxY(): Float {
        val bottomClearance = if (state.toolbarPlacement == ToolbarPlacement.BOTTOM) {
            val barH = if (toolbarBounds.height > 0f) toolbarBounds.height else 96f * density
            barH + barClearanceGapPx
        } else {
            10f * density
        }
        return (state.viewportHeightPx - navBottomPx - widgetSize.height - bottomClearance)
            .toFloat()
            .coerceAtLeast(minY())
    }
    fun clampX(x: Float) = x.coerceIn(minX(), maxX())
    fun clampY(y: Float) = y.coerceIn(minY(), maxY())

    val posX = clampX(boxX)
    val posY = clampY(boxY)

    fun rotateTo(newVertical: Boolean, anchorPos: Offset? = null) {
        if (newVertical == vertical || widgetSize.width == 0) return
        pendingCenter = anchorPos ?: Offset(boxX + widgetSize.width / 2f, boxY + widgetSize.height / 2f)
        vertical = newVertical
    }

    // Calcolo stabile dell'orientamento:
    // - Durante il drag usa la posizione del DITO (`pointerPos`), indipendente da w/h del widget:
    //   ruota subito quando ti avvicini ai bordi laterali o alto/basso e NON oscilla mai negli angoli.
    // - Da fermo (avvio / rilascio) usa la distanza dei BORDI esterni del box (non del centro,
    //   che per un box largo 248dp non poteva mai scendere sotto 124dp!).
    fun autoOrientation(px: Float, py: Float, current: Boolean, pointerPos: Offset? = null): Boolean {
        val w = widgetSize.width
        val h = widgetSize.height
        val vw = state.viewportWidthPx.toFloat()
        val vh = state.viewportHeightPx.toFloat()
        if (w == 0 || h == 0 || vw <= 0f || vh <= 0f) return current
        val distLateral: Float
        val distVertical: Float
        val sideZone: Float
        val cornerClearance: Float
        if (pointerPos != null) {
            val x = pointerPos.x.coerceIn(0f, vw)
            val y = pointerPos.y.coerceIn(0f, vh)
            distLateral = kotlin.math.min(x, vw - x)
            distVertical = kotlin.math.min(y, vh - y)
            sideZone = 92f * density
            cornerClearance = 112f * density
        } else {
            val edgeLeft = px.coerceAtLeast(0f)
            val edgeRight = (vw - (px + w)).coerceAtLeast(0f)
            val edgeTop = py.coerceAtLeast(0f)
            val edgeBottom = (vh - (py + h)).coerceAtLeast(0f)
            distLateral = kotlin.math.min(edgeLeft, edgeRight)
            distVertical = kotlin.math.min(edgeTop, edgeBottom)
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
        if (widgetSize.width == 0 || state.viewportWidthPx == 0) return@LaunchedEffect
        if (!orientationResolved) {
            orientationResolved = true
            vertical = autoOrientation(boxX, boxY, vertical)
        }
        pendingCenter?.let { c ->
            boxX = clampX(c.x - widgetSize.width / 2f)
            boxY = clampY(c.y - widgetSize.height / 2f)
            pendingCenter = null
        }
    }
    LaunchedEffect(state.viewportWidthPx, state.viewportHeightPx, state.toolbarPlacement, toolbarBounds) {
        if (!dragging && orientationResolved && widgetSize.width > 0) {
            boxX = clampX(boxX)
            boxY = clampY(boxY)
            val nv = autoOrientation(boxX, boxY, vertical)
            if (nv != vertical) rotateTo(nv)
        }
    }
    val onBoxDragEnd: () -> Unit = {
        dragging = false
        boxX = clampX(boxX)
        boxY = clampY(boxY)
        vm.setPenBoxPosition(boxX, boxY)
        val nv = autoOrientation(boxX, boxY, vertical)
        if (nv != vertical) rotateTo(nv)
    }
    val currentOnBoxDragEnd by androidx.compose.runtime.rememberUpdatedState(onBoxDragEnd)

    val manageMode = state.penBoxManageMode
    var dragSource by remember { mutableStateOf(-1) }
    var dragTarget by remember { mutableStateOf(-1) }
    val listState = rememberLazyListState()
    var listBounds by remember { mutableStateOf(Rect.Zero) }
    val slotPitchPx = 44f * density

    val jiggleAngleState: State<Float>? = if (manageMode && !state.penBoxMinimized) {
        val jiggle = rememberInfiniteTransition(label = "penbox-jiggle")
        jiggle.animateFloat(
            initialValue = -2.5f,
            targetValue = 2.5f,
            animationSpec = infiniteRepeatable(tween(160, easing = LinearEasing), RepeatMode.Reverse),
            label = "penbox-jiggle-angle",
        )
    } else {
        null
    }

    val addSlot: @Composable () -> Unit = {
        Surface(
            onClick = onSaveCurrent,
            shape = RoundedCornerShape(10.dp),
            color = VgTheme.colors.tonal,
            border = BorderStroke(1.dp, VgTheme.colors.border),
            modifier = Modifier.size(38.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Default.Add,
                    contentDescription = stringResource(R.string.pen_box_save),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }

    Box(
        modifier = Modifier
            .offset { IntOffset(posX.toInt(), posY.toInt()) }
            .onSizeChanged { widgetSize = it }
            .onGloballyPositioned {
                com.notebelle.core.designsystem.onboarding.EditorTourAnchors.update(
                    com.notebelle.core.designsystem.onboarding.EditorTourTarget.PEN_BOX_WIDGET,
                    it.boundsInWindow(),
                )
            },
    ) {
        if (state.penBoxMinimized) {
            Surface(
                shape = RoundedCornerShape(15.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, VgTheme.colors.border),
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
                                dragging = false
                                currentOnBoxDragEnd()
                            } else {
                                vm.setPenBoxMinimized(false)
                            }
                        }
                    },
            ) {
                Box(
                    modifier = Modifier.padding(13.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    VgPenTipIcon(
                        style = VgPenTipStyle.PEN,
                        color = MaterialTheme.colorScheme.primary,
                        size = 25.dp,
                    )
                    // Mantieni contentDescription per espansione/test
                    Icon(
                        NoteBelleIcons.Brush,
                        contentDescription = stringResource(R.string.pen_box_expand),
                        tint = Color.Transparent,
                        modifier = Modifier.size(25.dp),
                    )
                }
            }
        } else {
            val dragHandle: @Composable () -> Unit = {
                // Maniglia di trascinamento sempre all'INIZIO delle penne (a sinistra in orizzontale,
                // in alto in verticale): drag = sposta liberamente, long-press = minimizza.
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
                                var minimized = false
                                val longPress = dragScope.launch {
                                    delay(longPressTimeout)
                                    minimized = true
                                    vm.setPenBoxMinimized(true)
                                }
                                val slop = awaitTouchSlopOrCancellation(down.id) { change, _ ->
                                    longPress.cancel()
                                    change.consume()
                                }
                                if (slop != null && !minimized) {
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
                                    dragging = false
                                    onBoxDragEnd()
                                } else {
                                    longPress.cancel()
                                }
                            }
                        }
                        .padding(
                            horizontal = if (vertical) 10.dp else 5.dp,
                            vertical = if (vertical) 6.dp else 8.dp,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (vertical) NoteBelleIcons.MoreHoriz else Icons.Default.MoreVert,
                        contentDescription = stringResource(R.string.pen_box_drag),
                        modifier = Modifier.size(22.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, VgTheme.colors.border),
                shadowElevation = 6.dp,
            ) {
                if (vertical) {
                    Column(
                        modifier = Modifier.widthIn(max = 56.dp).heightIn(max = 320.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        dragHandle()
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .heightIn(max = 280.dp)
                                .onGloballyPositioned { listBounds = it.boundsInWindow() }
                                .padding(start = 5.dp, end = 5.dp, bottom = 6.dp, top = 2.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            itemsIndexed(state.penPresets, key = { _, p -> p.id }) { index, preset ->
                                PenSlot(
                                    preset = preset, index = index, vertical = true,
                                    active = isActivePreset(state, preset),
                                    manageMode = manageMode, jiggleAngleState = jiggleAngleState, slotPitchPx = slotPitchPx,
                                    listState = listState, listBounds = listBounds,
                                    presetCount = state.penPresets.size,
                                    dragSource = dragSource, dragTarget = dragTarget,
                                    onClick = { vm.applyPenPreset(preset) },
                                    onEdit = { vm.openPresetEditor(preset.id) },
                                    onDelete = { vm.removePenPreset(preset.id) },
                                    onEnterManage = { vm.setPenBoxManageMode(true) },
                                    onExitManage = { vm.setPenBoxManageMode(false) },
                                    onDragStart = { src -> dragSource = src; dragTarget = src },
                                    onDragTarget = { tgt -> dragTarget = tgt },
                                    onDragCommit = { src, tgt -> vm.reorderPenPreset(src, tgt); dragSource = -1; dragTarget = -1 },
                                    onDragReset = { dragSource = -1; dragTarget = -1 },
                                )
                            }
                            item { addSlot() }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.widthIn(max = 278.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        dragHandle()
                        LazyRow(
                            state = listState,
                            modifier = Modifier
                                .widthIn(max = 240.dp)
                                .onGloballyPositioned { listBounds = it.boundsInWindow() }
                                .padding(start = 2.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            itemsIndexed(state.penPresets, key = { _, p -> p.id }) { index, preset ->
                                PenSlot(
                                    preset = preset, index = index, vertical = false,
                                    active = isActivePreset(state, preset),
                                    manageMode = manageMode, jiggleAngleState = jiggleAngleState, slotPitchPx = slotPitchPx,
                                    listState = listState, listBounds = listBounds,
                                    presetCount = state.penPresets.size,
                                    dragSource = dragSource, dragTarget = dragTarget,
                                    onClick = { vm.applyPenPreset(preset) },
                                    onEdit = { vm.openPresetEditor(preset.id) },
                                    onDelete = { vm.removePenPreset(preset.id) },
                                    onEnterManage = { vm.setPenBoxManageMode(true) },
                                    onExitManage = { vm.setPenBoxManageMode(false) },
                                    onDragStart = { src -> dragSource = src; dragTarget = src },
                                    onDragTarget = { tgt -> dragTarget = tgt },
                                    onDragCommit = { src, tgt -> vm.reorderPenPreset(src, tgt); dragSource = -1; dragTarget = -1 },
                                    onDragReset = { dragSource = -1; dragTarget = -1 },
                                )
                            }
                            item { addSlot() }
                        }
                    }
                }
            }
        }
    }
}

private fun isActivePreset(state: EditorUiState, preset: PenPreset): Boolean {
    val ink = state.tool as? EditorTool.Ink ?: return false
    return ink.brush == preset.brushType &&
        state.colorArgb == preset.colorArgb &&
        state.brushSize == preset.size &&
        kotlin.math.abs(state.brushOpacity - preset.opacity) < 0.02f
}

@Composable
private fun PenSlot(
    preset: PenPreset,
    index: Int,
    vertical: Boolean,
    active: Boolean,
    manageMode: Boolean,
    jiggleAngleState: State<Float>?,
    slotPitchPx: Float,
    listState: LazyListState,
    listBounds: Rect,
    presetCount: Int,
    dragSource: Int,
    dragTarget: Int,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onEnterManage: () -> Unit,
    onExitManage: () -> Unit,
    onDragStart: (Int) -> Unit,
    onDragTarget: (Int) -> Unit,
    onDragCommit: (Int, Int) -> Unit,
    onDragReset: () -> Unit,
) {
    val density = LocalDensity.current.density
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var dragging by remember { mutableStateOf(false) }
    var slotWindow by remember { mutableStateOf(Offset.Zero) }
    var pointerListPos by remember { mutableStateOf(0f) }
    var autoScrollDir by remember { mutableStateOf(0f) }

    LaunchedEffect(dragging, autoScrollDir) {
        while (dragging && autoScrollDir != 0f) {
            listState.scrollBy(autoScrollDir * 6f * density)
            withFrameNanos { }
        }
    }

    val shiftTarget = when {
        dragging || dragSource < 0 || dragTarget < 0 || dragSource == dragTarget -> 0f
        dragSource < dragTarget && index > dragSource && index <= dragTarget -> -slotPitchPx
        dragSource > dragTarget && index >= dragTarget && index < dragSource -> slotPitchPx
        else -> 0f
    }
    val shift by animateFloatAsState(shiftTarget, animationSpec = tween(150), label = "slotShift")
    val penColor = Color(preset.colorArgb)

    Box(
        modifier = Modifier
            .zIndex(if (dragging) 1f else 0f)
            .onGloballyPositioned { slotWindow = it.positionInWindow() }
            .graphicsLayer {
                val s = if (dragging) 1.15f else 1f
                scaleX = s
                scaleY = s
                translationX = dragOffset.x + (if (vertical) 0f else shift)
                translationY = dragOffset.y + (if (vertical) shift else 0f)
                rotationZ = if (manageMode && !dragging) (jiggleAngleState?.value ?: 0f) else 0f
                shadowElevation = if (dragging) 12f * density else 0f
                shape = RoundedCornerShape(10.dp)
                clip = false
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = {
                        when {
                            manageMode -> { onExitManage(); onClick() }
                            active -> onEdit()
                            else -> onClick()
                        }
                    },
                    onDoubleTap = { onEdit() },
                    onLongPress = { onEnterManage() },
                )
            }
            .then(
                if (manageMode) Modifier.pointerInput(index, slotPitchPx, vertical, listBounds, presetCount) {
                    detectDragGestures(
                        onDragStart = { dragging = true; onDragStart(index) },
                        onDrag = { change, drag ->
                            change.consume()
                            val slotViewPos = if (vertical) slotWindow.y - listBounds.top else slotWindow.x - listBounds.left
                            val extent = if (vertical) listBounds.height else listBounds.width
                            val slotSize = 38f * density
                            val minOff = -slotViewPos
                            val maxOff = (extent - slotSize - slotViewPos).coerceAtLeast(minOff)
                            dragOffset = if (vertical) {
                                Offset(0f, (dragOffset.y + drag.y).coerceIn(minOff, maxOff))
                            } else {
                                Offset((dragOffset.x + drag.x).coerceIn(minOff, maxOff), 0f)
                            }
                            val dragPos = slotViewPos + (if (vertical) dragOffset.y else dragOffset.x)
                            pointerListPos = dragPos.coerceIn(0f, extent)
                            val contentPos = pointerListPos + listState.firstVisibleItemScrollOffset
                            val liveTarget = (listState.firstVisibleItemIndex + kotlin.math.round(contentPos / slotPitchPx).toInt())
                                .coerceIn(0, (presetCount - 1).coerceAtLeast(0))
                            onDragTarget(liveTarget)
                            val band = 48f * density
                            autoScrollDir = when {
                                pointerListPos < band -> -1f
                                pointerListPos > extent - band -> 1f
                                else -> 0f
                            }
                        },
                        onDragEnd = {
                            dragging = false
                            autoScrollDir = 0f
                            val contentPos = pointerListPos + listState.firstVisibleItemScrollOffset
                            val target = (listState.firstVisibleItemIndex + kotlin.math.round(contentPos / slotPitchPx).toInt())
                                .coerceIn(0, (presetCount - 1).coerceAtLeast(0))
                            onDragCommit(index, target)
                            dragOffset = Offset.Zero
                        },
                        onDragCancel = { dragging = false; autoScrollDir = 0f; dragOffset = Offset.Zero; onDragReset() },
                    )
                } else Modifier,
            ),
    ) {
        val slotBg = if (active) MaterialTheme.colorScheme.primaryContainer else VgTheme.colors.tonal
        val penLum = 0.299f * penColor.red + 0.587f * penColor.green + 0.114f * penColor.blue
        val bgLum = 0.299f * slotBg.red + 0.587f * slotBg.green + 0.114f * slotBg.blue
        // Opzione 2.A.3: alone/contorno automatico quando il colore della penna ha poco contrasto
        // con lo sfondo dello slot (es. penna nera su tema scuro o bianca su tema chiaro).
        val contrastHalo = if (kotlin.math.abs(penLum - bgLum) < 0.28f) {
            if (bgLum < 0.5f) Color.White.copy(alpha = 0.78f) else Color(0xFF1F2937).copy(alpha = 0.65f)
        } else {
            null
        }
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = slotBg,
            border = if (active) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else BorderStroke(0.5.dp, VgTheme.colors.border),
        ) {
            Column(
                modifier = Modifier.size(38.dp).padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                VgPenTipIcon(
                    style = preset.brushType.toVgPenTipStyle(),
                    color = penColor,
                    size = if (active) 21.dp else 19.dp,
                    contrastHalo = contrastHalo,
                )
                Spacer(Modifier.height(2.dp))
                Box(
                    modifier = Modifier
                        .width(16.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(penColor.copy(alpha = preset.opacity.coerceIn(0.4f, 1f)))
                        .then(
                            if (contrastHalo != null) Modifier.border(0.75.dp, contrastHalo, RoundedCornerShape(2.dp))
                            else Modifier,
                        ),
                )
            }
        }
        // Badge rimozione visibile SOLO durante long-press manageMode
        if (manageMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 5.dp, y = (-5).dp)
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.error)
                    .clickable { onDelete() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = stringResource(R.string.pen_box_menu_delete),
                    modifier = Modifier.size(10.dp),
                    tint = Color.White,
                )
            }
        }
    }
}

internal fun BrushType.toVgPenTipStyle(): VgPenTipStyle = when (this) {
    BrushType.PEN -> VgPenTipStyle.PEN
    BrushType.PENCIL -> VgPenTipStyle.PENCIL
    BrushType.HIGHLIGHTER -> VgPenTipStyle.HIGHLIGHTER
    BrushType.ERASER -> VgPenTipStyle.ERASER
}
