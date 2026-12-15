package com.notebelle.feature.editor

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.notebelle.core.designsystem.icons.NoteBelleIcons
import com.notebelle.core.designsystem.icons.VgLineIcons
import com.notebelle.core.designsystem.icons.VgPenTipIcon
import com.notebelle.core.designsystem.icons.VgPenTipStyle
import com.notebelle.core.designsystem.locale.l10n
import com.notebelle.core.designsystem.theme.VgTheme
import com.notebelle.core.model.BrushType
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.ShapeKind
import com.notebelle.core.model.ToolbarAction
import com.notebelle.core.model.ToolbarConfigCodec

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EditorTopBar(
    state: EditorUiState,
    vm: EditorViewModel,
    onBack: () -> Unit,
    menuExpanded: Boolean,
    onMenu: (Boolean) -> Unit,
    onBookmarks: () -> Unit = {},
    splitViewActive: Boolean = false,
    onSplitView: () -> Unit = {},
    onSplitSwap: () -> Unit = {},
    onSplitResetHalf: () -> Unit = {},
    onSplitClose: () -> Unit = {},
    audioPanelOpen: Boolean = false,
    onAudioToggle: () -> Unit = {},
) {
    var splitMenuOpen by remember { mutableStateOf(false) }
    Column {
        TopAppBar(
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface,
                titleContentColor = MaterialTheme.colorScheme.onSurface,
                navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
            title = {
                Text(
                    text = state.documentTitle.ifBlank { state.documentId },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.editor_back))
                }
            },
            actions = {
                // Isolato in un composable dedicato così il tick ogni 120ms del cronometro
                // ricompone SOLO questo badge e mai EditorScreen / InkCanvas.
                TopBarAudioActionButton(
                    documentId = state.documentId,
                    audioPanelOpen = audioPanelOpen,
                    onAudioToggle = onAudioToggle,
                )
                // Pulsante dedicato Modalità Presentazione (6C)
                IconButton(
                    onClick = { vm.enterPresentationMode() },
                    modifier = Modifier
                        .onGloballyPositioned {
                            com.notebelle.core.designsystem.onboarding.EditorTourAnchors.update(
                                com.notebelle.core.designsystem.onboarding.EditorTourTarget.PRESENTATION,
                                it.boundsInWindow(),
                            )
                        }
                        .testTag("topbar-presentation-mode"),
                ) {
                    PresentationGlyph(color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                // Pulsante dedicato Vista divisa (5A): in vista singola apre subito la scelta nota;
                // quando la vista divisa è attiva apre un menu rapido (Cambia / Scambia / 50-50 / Chiudi X).
                Box {
                    IconButton(
                        onClick = {
                            if (splitViewActive) splitMenuOpen = true else onSplitView()
                        },
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (splitViewActive) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                            .onGloballyPositioned {
                                com.notebelle.core.designsystem.onboarding.EditorTourAnchors.update(
                                    com.notebelle.core.designsystem.onboarding.EditorTourTarget.SPLIT_VIEW,
                                    it.boundsInWindow(),
                                )
                            }
                            .testTag("topbar-split-view"),
                    ) {
                        SplitViewGlyph(
                            color = if (splitViewActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    DropdownMenu(
                        expanded = splitMenuOpen && splitViewActive,
                        onDismissRequest = { splitMenuOpen = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text(l10n("Cambia nota pannello attivo", "Switch active panel note")) },
                            onClick = {
                                splitMenuOpen = false
                                onSplitView()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(l10n("Scambia sinistra ↔ destra", "Swap left ↔ right")) },
                            onClick = {
                                splitMenuOpen = false
                                onSplitSwap()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(l10n("Ripristina divisione 50 / 50", "Reset 50 / 50 split")) },
                            onClick = {
                                splitMenuOpen = false
                                onSplitResetHalf()
                            },
                        )
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text(l10n("✕ Chiudi vista divisa", "✕ Close split view"), color = MaterialTheme.colorScheme.error) },
                            onClick = {
                                splitMenuOpen = false
                                onSplitClose()
                            },
                        )
                    }
                }
                IconButton(
                    onClick = onBookmarks,
                    modifier = Modifier
                        .onGloballyPositioned {
                            com.notebelle.core.designsystem.onboarding.EditorTourAnchors.update(
                                com.notebelle.core.designsystem.onboarding.EditorTourTarget.BOOKMARKS,
                                it.boundsInWindow(),
                            )
                        }
                        .testTag("topbar-bookmarks"),
                ) {
                    Icon(
                        VgLineIcons.Bookmark,
                        contentDescription = stringResource(R.string.editor_bookmarks),
                        modifier = Modifier.size(21.dp),
                    )
                }
                IconButton(onClick = { onMenu(true) }) {
                    Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.editor_menu))
                }
            },
        )
        HorizontalDivider(color = VgTheme.colors.border)
    }
}

@Composable
private fun SplitViewGlyph(color: Color) {
    androidx.compose.foundation.Canvas(modifier = Modifier.size(20.dp)) {
        val sw = 1.8.dp.toPx()
        val inset = sw / 2f
        val r = 3.dp.toPx()
        drawRoundRect(
            color = color,
            topLeft = androidx.compose.ui.geometry.Offset(inset, inset + 1.dp.toPx()),
            size = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw - 2.dp.toPx()),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(r, r),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = sw),
        )
        drawLine(
            color = color,
            start = androidx.compose.ui.geometry.Offset(size.width * 0.5f, inset + 1.dp.toPx()),
            end = androidx.compose.ui.geometry.Offset(size.width * 0.5f, size.height - inset - 1.dp.toPx()),
            strokeWidth = sw,
        )
    }
}

@Composable
private fun MicrophoneGlyph(color: Color) {
    androidx.compose.foundation.Canvas(modifier = Modifier.size(20.dp)) {
        val sw = 1.8.dp.toPx()
        val cx = size.width * 0.5f
        val capW = size.width * 0.34f
        val capH = size.height * 0.46f
        drawRoundRect(
            color = color,
            topLeft = androidx.compose.ui.geometry.Offset(cx - capW / 2f, size.height * 0.12f),
            size = androidx.compose.ui.geometry.Size(capW, capH),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(capW / 2f, capW / 2f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = sw),
        )
        val arcR = size.width * 0.30f
        drawArc(
            color = color,
            startAngle = 0f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = androidx.compose.ui.geometry.Offset(cx - arcR, size.height * 0.30f),
            size = androidx.compose.ui.geometry.Size(arcR * 2f, arcR * 1.9f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = sw, cap = androidx.compose.ui.graphics.StrokeCap.Round),
        )
        drawLine(
            color = color,
            start = androidx.compose.ui.geometry.Offset(cx, size.height * 0.69f),
            end = androidx.compose.ui.geometry.Offset(cx, size.height * 0.88f),
            strokeWidth = sw,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        drawLine(
            color = color,
            start = androidx.compose.ui.geometry.Offset(cx - size.width * 0.18f, size.height * 0.88f),
            end = androidx.compose.ui.geometry.Offset(cx + size.width * 0.18f, size.height * 0.88f),
            strokeWidth = sw,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
    }
}

internal fun formatAudioClock(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L).toInt()
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(java.util.Locale.US, "%02d:%02d", m, s)
}

@Composable
internal fun EditorToolbar(
    state: EditorUiState,
    vm: EditorViewModel,
    shapeMenuExpanded: Boolean,
    onShapeMenu: (Boolean) -> Unit,
    vertical: Boolean,
    onGallery: () -> Unit,
    onImportPdf: () -> Unit = {},
    onOpenAiStudio: () -> Unit = {},
) {
    val visibleItems = remember(state.toolbarItems) {
        ToolbarConfigCodec.normalize(state.toolbarItems).filter { it.visible }
    }
    val content: @Composable () -> Unit = {
        visibleItems.forEach { item ->
            when (item.action) {
                ToolbarAction.PEN ->
                    VgDrawingToolButton(VgPenTipStyle.PEN, stringResource(R.string.tool_pen), BrushType.PEN, state, vm)
                ToolbarAction.PENCIL ->
                    VgDrawingToolButton(VgPenTipStyle.PENCIL, stringResource(R.string.tool_pencil), BrushType.PENCIL, state, vm)
                ToolbarAction.HIGHLIGHTER ->
                    VgDrawingToolButton(VgPenTipStyle.HIGHLIGHTER, stringResource(R.string.tool_highlighter), BrushType.HIGHLIGHTER, state, vm)
                ToolbarAction.ERASER -> {
                    val selected = state.tool == EditorTool.Eraser
                    val eraserLabel = stringResource(R.string.tool_eraser)
                    val tint = editorToolTint(selected)
                    IconButton(
                        onClick = { if (selected) vm.toggleSubToolbar() else vm.setTool(EditorTool.Eraser) },
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                            .semantics { contentDescription = eraserLabel },
                    ) {
                        VgPenTipIcon(style = VgPenTipStyle.ERASER, color = tint, size = 22.dp)
                    }
                }
                ToolbarAction.SELECT -> {
                    val selected = state.tool == EditorTool.Select
                    VgToolIcon(
                        if (state.selectMode == SelectMode.LASSO) LassoIcon else CursorArrowIcon,
                        stringResource(R.string.tool_select),
                        selected,
                    ) {
                        if (selected) vm.toggleSubToolbar() else vm.setTool(EditorTool.Select)
                    }
                }
                ToolbarAction.TEXT -> {
                    val selected = state.tool == EditorTool.Text
                    VgToolIcon(VgLineIcons.Text, stringResource(R.string.tool_text), selected) {
                        if (selected) vm.toggleSubToolbar() else vm.setTool(EditorTool.Text)
                    }
                }
                ToolbarAction.IMAGE ->
                    VgToolIcon(VgLineIcons.Image, stringResource(R.string.tool_image), false) { onGallery() }
                ToolbarAction.IMPORT_PDF ->
                    VgToolIcon(VgLineIcons.FilePdf, stringResource(R.string.tool_import_pdf), false) { onImportPdf() }
                ToolbarAction.SHAPE ->
                    VgToolIcon(
                        VgLineIcons.Shapes,
                        stringResource(R.string.tool_shape),
                        state.tool is EditorTool.Shape,
                    ) {
                        onShapeMenu(false)
                        vm.selectShapeTool()
                    }
                ToolbarAction.RULER ->
                    VgToolIcon(VgLineIcons.Ruler, stringResource(R.string.tool_ruler), state.rulerEnabled) { vm.toggleRuler() }
                ToolbarAction.LASER -> {
                    val selected = state.tool == EditorTool.Laser
                    val label = stringResource(R.string.tool_laser)
                    IconButton(
                        onClick = { if (selected) vm.toggleSubToolbar() else vm.setTool(EditorTool.Laser) },
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                            .semantics { contentDescription = label }
                            .testTag("toolbar-laser"),
                    ) {
                        LaserToolGlyph(
                            beamColor = Color(state.laserColorArgb),
                            selected = selected,
                        )
                    }
                }
                ToolbarAction.TAPE -> {
                    val selected = state.tool == EditorTool.Tape
                    val label = stringResource(R.string.tool_tape)
                    IconButton(
                        onClick = { if (selected) vm.toggleSubToolbar() else vm.setTool(EditorTool.Tape) },
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                            .semantics { contentDescription = label }
                            .testTag("toolbar-tape"),
                    ) {
                        StudyTapeGlyph(
                            tapeColor = Color(state.tapeColorArgb),
                            borderColor = editorToolTint(selected),
                        )
                    }
                }
                ToolbarAction.PEN_BOX ->
                    VgToolIcon(VgLineIcons.PenCase, stringResource(R.string.pen_box_toggle), state.penBoxPanelOpen, badge = state.penBoxVisible) { vm.togglePenBoxPanel() }
                ToolbarAction.AI_STUDIO -> {
                    IconButton(
                        onClick = onOpenAiStudio,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .testTag("toolbar-ai-studio"),
                    ) {
                        Text(
                            text = "✦",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                ToolbarAction.UNDO ->
                    VgToolIcon(VgLineIcons.Undo, stringResource(R.string.editor_undo), false, enabled = state.canUndo) { vm.undo() }
                ToolbarAction.REDO ->
                    VgToolIcon(VgLineIcons.Redo, stringResource(R.string.editor_redo), false, enabled = state.canRedo) { vm.redo() }
            }
        }
    }
    Surface(
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, VgTheme.colors.border),
        tonalElevation = 0.dp,
        shadowElevation = 6.dp,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.padding(6.dp),
    ) {
        if (vertical) {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState())
                    .padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) { content() }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) { content() }
        }
    }
}

@Composable
private fun VgDrawingToolButton(
    style: VgPenTipStyle,
    label: String,
    brush: BrushType,
    state: EditorUiState,
    vm: EditorViewModel,
) {
    val selected = state.tool == EditorTool.Ink(brush)
    val toolColor = animateColorAsState(
        Color(state.toolColorArgb[brush] ?: state.colorArgb),
        label = "toolColor",
    ).value
    IconButton(
        onClick = { if (selected) vm.toggleSubToolbar() else vm.setTool(EditorTool.Ink(brush)) },
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .then(
                if (selected) Modifier.border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                else Modifier,
            )
            .semantics { contentDescription = label },
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            VgPenTipIcon(style = style, color = toolColor, size = 22.dp)
            Spacer(Modifier.height(2.dp))
            Box(
                modifier = Modifier
                    .width(16.dp)
                    .height(2.5.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(toolColor),
            )
        }
    }
}

@Composable
internal fun editorToolTint(selected: Boolean, enabled: Boolean = true): Color {
    val target = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
        selected -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    return animateColorAsState(target, label = "toolTint").value
}

@Composable
internal fun VgToolIcon(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    enabled: Boolean = true,
    badge: Boolean = false,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = label, tint = editorToolTint(selected, enabled))
            if (badge) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 3.dp, y = (-3).dp)
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                )
            }
        }
    }
}

@Composable
internal fun SelectionBar(
    state: EditorUiState,
    vm: EditorViewModel,
    modifier: Modifier = Modifier,
    onEditText: (String) -> Unit,
    onLink: (String) -> Unit,
    onOpenLink: (String) -> Unit = {},
    onSaveToLibrary: () -> Unit = {},
    onCropSticker: () -> Unit = {},
    onEditTable: (String) -> Unit = {},
    onRenameFrame: (String) -> Unit = {},
    onEditArrow: (String) -> Unit = {},
    onEditFormula: (String) -> Unit = {},
    onAskAi: () -> Unit = {},
    colorPickerContent: @Composable (initialColor: Int, onPick: (Int) -> Unit) -> Unit,
) {
    val count = state.selection.size
    val singleId = if (count == 1) state.selection.first() else null
    val singleTextId = remember(singleId, state.sceneSeq) {
        if (singleId != null) {
            val isText = state.renderObjects.any { it.id == singleId && it.payload is ObjectPayload.TextPayload } ||
                vm.textObjectOf(singleId) != null
            if (isText) singleId else null
        } else {
            null
        }
    }
    val singleTableId = remember(singleId, state.sceneSeq) {
        if (singleId != null && vm.tableObjectOf(singleId) != null) singleId else null
    }
    val singleFrameId = remember(singleId, state.sceneSeq) {
        if (singleId != null && vm.frameObjectOf(singleId) != null) singleId else null
    }
    val singleArrowId = remember(singleId, state.sceneSeq) {
        if (singleId != null && (vm.connectorObjectOf(singleId) != null || vm.arrowOrLineShapeOf(singleId) != null)) {
            singleId
        } else {
            null
        }
    }
    val singleFormulaId = remember(singleId, state.sceneSeq) {
        if (singleId != null && vm.formulaObjectOf(singleId) != null) singleId else null
    }
    val hasLink = singleId != null && singleId in state.linkedObjectIds
    val isLocked = remember(state.selection, state.sceneSeq) { vm.selectionHasLocked() }
    val canRunOcr = remember(state.selection, state.sceneSeq) { vm.selectionSupportsOcr() }
    val fillableShape = remember(state.selection, state.sceneSeq) { !isLocked && vm.selectionHasFillableShape() }
    val anyShape = remember(state.selection, state.sceneSeq) { !isLocked && vm.selectionHasAnyShape() }
    val recolorable = remember(state.selection, state.sceneSeq) { !isLocked && vm.selectionAllRecolorable() }
    val hasGroup = remember(state.selection, state.sceneSeq) { !isLocked && vm.selectionHasGroup() }
    val audioTarget = remember(state.selection, state.sceneSeq) { vm.selectionAudioTarget() }
    var showColorPicker by remember { mutableStateOf(false) }
    var showFillPicker by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, VgTheme.colors.border),
        shadowElevation = 6.dp,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 2.dp),
        ) {
            if (isLocked) {
                Icon(
                    Icons.Default.Lock,
                    contentDescription = stringResource(R.string.selection_locked_badge),
                    modifier = Modifier.padding(start = 6.dp).size(16.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    stringResource(R.string.selection_locked_badge),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
                if (canRunOcr) {
                    TextButton(
                        onClick = { vm.runOcrOnSelection() },
                        modifier = Modifier.testTag("selection-ocr"),
                    ) { Text(stringResource(R.string.selection_ocr)) }
                }
                TextButton(
                    onClick = onCropSticker,
                    modifier = Modifier.testTag("selection-crop-sticker-locked"),
                ) { Text(l10n("Ritaglia Sticker", "Crop Sticker")) }
                TextButton(
                    onClick = { vm.setSelectionLocked(false) },
                    modifier = Modifier.testTag("selection-unlock"),
                ) { Text(stringResource(R.string.selection_unlock)) }
            } else {
                Text(stringResource(R.string.selection_count, count), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(4.dp))
                if (singleTextId != null) {
                    TextButton(onClick = { onEditText(singleTextId) }) { Text(stringResource(R.string.text_edit)) }
                }
                if (singleTableId != null) {
                    TextButton(onClick = { onEditTable(singleTableId) }, modifier = Modifier.testTag("selection-edit-table")) {
                        Text(l10n("Modifica celle", "Edit cells"))
                    }
                    TextButton(onClick = { vm.addTableRow(singleTableId) }) { Text(l10n("+ Riga", "+ Row")) }
                    TextButton(onClick = { vm.addTableColumn(singleTableId) }) { Text("+ Col") }
                }
                if (singleFrameId != null) {
                    TextButton(onClick = { onRenameFrame(singleFrameId) }, modifier = Modifier.testTag("selection-rename-frame")) {
                        Text(l10n("Rinomina", "Rename"))
                    }
                }
                if (singleArrowId != null) {
                    TextButton(onClick = { onEditArrow(singleArrowId) }, modifier = Modifier.testTag("selection-edit-arrow")) {
                        Text(l10n("Modifica freccia", "Edit arrow"))
                    }
                }
                if (singleFormulaId != null) {
                    TextButton(onClick = { onEditFormula(singleFormulaId) }, modifier = Modifier.testTag("selection-edit-formula")) {
                        Text(l10n("Modifica formula", "Edit formula"))
                    }
                }
                TextButton(onClick = onAskAi, modifier = Modifier.testTag("selection-ask-ai")) {
                    Text(l10n("✦ Chiedi all'AI", "✦ Ask AI"))
                }
                if (audioTarget != null) {
                    TextButton(
                        onClick = { vm.playAudioTrack(audioTarget.first, audioTarget.second) },
                        modifier = Modifier.testTag("selection-audio-jump"),
                    ) { Text("Audio ${formatAudioClock(audioTarget.second)}") }
                }
                if (canRunOcr) {
                    TextButton(
                        onClick = { vm.runOcrOnSelection() },
                        modifier = Modifier.testTag("selection-ocr"),
                    ) { Text(stringResource(R.string.selection_ocr)) }
                }
                if (recolorable) {
                    TextButton(onClick = { showColorPicker = true }) { Text(stringResource(R.string.selection_color)) }
                }
                if (fillableShape) {
                    TextButton(onClick = { showFillPicker = true }) { Text(stringResource(R.string.shape_fill_toggle)) }
                }
                if (anyShape) {
                    TextButton(onClick = { vm.toggleSelectionShapesDashed() }) { Text(stringResource(R.string.shape_dashed_toggle)) }
                }
                TextButton(onClick = { vm.duplicateSelection() }) { Text(stringResource(R.string.selection_duplicate)) }
                TextButton(onClick = onCropSticker, modifier = Modifier.testTag("selection-crop-sticker")) { Text("Sticker") }
                TextButton(onClick = onSaveToLibrary, modifier = Modifier.testTag("selection-save-library")) { Text(stringResource(R.string.selection_save_library)) }
                TextButton(onClick = { vm.deleteSelection() }) { Text(stringResource(R.string.selection_delete)) }
                if (count >= 2) {
                    TextButton(onClick = { vm.groupSelection() }) { Text(stringResource(R.string.selection_group)) }
                }
                if (hasGroup) {
                    TextButton(onClick = { vm.ungroupSelection() }) { Text(stringResource(R.string.selection_ungroup)) }
                }
                TextButton(onClick = { vm.setSelectionLocked(true) }) { Text(stringResource(R.string.selection_lock)) }
                TextButton(onClick = { vm.setSelectionHidden(true) }) { Text(stringResource(R.string.selection_hide)) }
            }
        }
    }
    if (showColorPicker) {
        val initialSelectionColor = remember(state.selection, state.sceneSeq, state.colorArgb) {
            vm.selectionPrimaryColor() ?: state.colorArgb
        }
        AlertDialog(
            onDismissRequest = { showColorPicker = false },
            title = { Text(stringResource(R.string.color_picker_title)) },
            text = {
                colorPickerContent(initialSelectionColor) { picked ->
                    vm.recolorSelection(picked)
                    showColorPicker = false
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showColorPicker = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
    if (showFillPicker) {
        val initialSelectionColor = remember(state.selection, state.sceneSeq, state.colorArgb) {
            vm.selectionPrimaryColor() ?: state.colorArgb
        }
        AlertDialog(
            onDismissRequest = { showFillPicker = false },
            title = { Text(stringResource(R.string.shape_fill_picker_title)) },
            text = {
                colorPickerContent(initialSelectionColor) { picked ->
                    vm.fillSelectionShapes(picked)
                    showFillPicker = false
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.fillSelectionShapes(null)
                        showFillPicker = false
                    },
                ) { Text(stringResource(R.string.shape_fill_clear)) }
            },
            dismissButton = {
                TextButton(onClick = { showFillPicker = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
internal fun PdfTextSelectionBar(
    selection: PdfTextSelection,
    vm: EditorViewModel,
    modifier: Modifier = Modifier,
    onSaveToLibrary: (String) -> Unit = {},
    onAskAi: () -> Unit = {},
) {
    val context = LocalContext.current
    val selectedText = selection.selectedText
    Surface(
        modifier = modifier.testTag("pdf-text-selection-bar"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, VgTheme.colors.border),
        shadowElevation = 6.dp,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 2.dp),
        ) {
            TextButton(
                onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("PDF", selectedText))
                    Toast.makeText(context, R.string.pdf_text_copied, Toast.LENGTH_SHORT).show()
                    vm.clearPdfTextSelection()
                },
                modifier = Modifier.testTag("pdf-text-copy"),
            ) { Text(stringResource(R.string.pdf_text_copy)) }
            TextButton(
                onClick = { vm.highlightPdfTextSelection() },
                modifier = Modifier.testTag("pdf-text-highlight"),
            ) { Text(stringResource(R.string.pdf_text_highlight)) }
            TextButton(
                onClick = {
                    val intent = buildGoogleTranslateIntent(context, selectedText)
                    runCatching { context.startActivity(intent) }
                },
                modifier = Modifier.testTag("pdf-text-translate"),
            ) { Text(stringResource(R.string.pdf_text_translate)) }
            TextButton(
                onClick = { onSaveToLibrary(selectedText) },
                modifier = Modifier.testTag("pdf-text-save-library"),
            ) { Text(stringResource(R.string.selection_save_library)) }
            TextButton(
                onClick = onAskAi,
                modifier = Modifier.testTag("pdf-text-ask-ai"),
            ) { Text("✦ AI") }
            IconButton(
                onClick = { vm.clearPdfTextSelection() },
                modifier = Modifier.size(34.dp).testTag("pdf-text-close"),
            ) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = stringResource(R.string.pdf_text_close),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun TopBarAudioActionButton(
    documentId: String,
    audioPanelOpen: Boolean,
    onAudioToggle: () -> Unit,
) {
    val recordingState by com.notebelle.feature.editor.audio.AudioRecordingService.state.collectAsStateWithLifecycle()
    val recordingActive = recordingState.isRecording && recordingState.documentId == documentId
    if (recordingActive) {
        Surface(
            onClick = onAudioToggle,
            shape = RoundedCornerShape(16.dp),
            color = Color(0x22D32F2F),
            border = BorderStroke(1.dp, Color(0xFFD32F2F)),
            modifier = Modifier.padding(end = 4.dp).testTag("topbar-audio-rec"),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (recordingState.isPaused) Color(0xFFE8A33D) else Color(0xFFD32F2F)),
                )
                Text(
                    text = formatAudioClock(recordingState.elapsedMs),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFFD32F2F),
                )
            }
        }
    } else {
        IconButton(
            onClick = onAudioToggle,
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(if (audioPanelOpen) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                .onGloballyPositioned {
                    com.notebelle.core.designsystem.onboarding.EditorTourAnchors.update(
                        com.notebelle.core.designsystem.onboarding.EditorTourTarget.AUDIO,
                        it.boundsInWindow(),
                    )
                }
                .testTag("topbar-audio"),
        ) {
            MicrophoneGlyph(
                color = if (audioPanelOpen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun StudyTapeGlyph(tapeColor: Color, borderColor: Color) {
    androidx.compose.foundation.Canvas(modifier = Modifier.size(22.dp)) {
        val left = size.width * 0.08f
        val top = size.height * 0.28f
        val w = size.width * 0.84f
        val h = size.height * 0.44f
        drawRoundRect(
            color = tapeColor,
            topLeft = androidx.compose.ui.geometry.Offset(left, top),
            size = androidx.compose.ui.geometry.Size(w, h),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.minDimension * 0.10f),
        )
        // Strisce diagonali caratteristiche del nastro copri-studio
        val stripeColor = Color.White.copy(alpha = 0.55f)
        val sw = size.minDimension * 0.07f
        for (i in 0..3) {
            val sx = left + w * (0.16f + i * 0.22f)
            drawLine(
                color = stripeColor,
                start = androidx.compose.ui.geometry.Offset(sx, top + h * 0.15f),
                end = androidx.compose.ui.geometry.Offset(sx - h * 0.35f, top + h * 0.85f),
                strokeWidth = sw,
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
            )
        }
        drawRoundRect(
            color = borderColor.copy(alpha = 0.7f),
            topLeft = androidx.compose.ui.geometry.Offset(left, top),
            size = androidx.compose.ui.geometry.Size(w, h),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.minDimension * 0.10f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = size.minDimension * 0.06f),
        )
    }
}

@Composable
internal fun LaserToolGlyph(beamColor: Color, selected: Boolean) {
    androidx.compose.foundation.Canvas(modifier = Modifier.size(22.dp)) {
        val cx = size.width * 0.56f
        val cy = size.height * 0.44f
        // Scia diagonale luminosa
        drawLine(
            color = beamColor.copy(alpha = 0.35f),
            start = androidx.compose.ui.geometry.Offset(size.width * 0.14f, size.height * 0.84f),
            end = androidx.compose.ui.geometry.Offset(cx, cy),
            strokeWidth = 5.5f * density / 2.2f,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        drawLine(
            color = beamColor.copy(alpha = 0.85f),
            start = androidx.compose.ui.geometry.Offset(size.width * 0.24f, size.height * 0.74f),
            end = androidx.compose.ui.geometry.Offset(cx, cy),
            strokeWidth = 2.4f * density / 2.2f,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        // Alone esterno del punto laser
        drawCircle(
            color = beamColor.copy(alpha = if (selected) 0.42f else 0.28f),
            radius = size.minDimension * 0.30f,
            center = androidx.compose.ui.geometry.Offset(cx, cy),
        )
        drawCircle(
            color = beamColor,
            radius = size.minDimension * 0.17f,
            center = androidx.compose.ui.geometry.Offset(cx, cy),
        )
        drawCircle(
            color = Color.White,
            radius = size.minDimension * 0.08f,
            center = androidx.compose.ui.geometry.Offset(cx, cy),
        )
    }
}

@Composable
private fun PresentationGlyph(color: Color) {
    androidx.compose.foundation.Canvas(modifier = Modifier.size(22.dp)) {
        val sw = size.minDimension * 0.09f
        val left = size.width * 0.12f
        val top = size.height * 0.16f
        val w = size.width * 0.76f
        val h = size.height * 0.52f
        drawRoundRect(
            color = color,
            topLeft = androidx.compose.ui.geometry.Offset(left, top),
            size = androidx.compose.ui.geometry.Size(w, h),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.minDimension * 0.10f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = sw),
        )
        // Triangolo Play al centro dello schermo
        val playPath = androidx.compose.ui.graphics.Path().apply {
            moveTo(size.width * 0.44f, size.height * 0.30f)
            lineTo(size.width * 0.44f, size.height * 0.54f)
            lineTo(size.width * 0.62f, size.height * 0.42f)
            close()
        }
        drawPath(playPath, color = color)
        // Piedistallo inferiore
        drawLine(
            color = color,
            start = androidx.compose.ui.geometry.Offset(size.width * 0.50f, top + h),
            end = androidx.compose.ui.geometry.Offset(size.width * 0.50f, size.height * 0.84f),
            strokeWidth = sw,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        drawLine(
            color = color,
            start = androidx.compose.ui.geometry.Offset(size.width * 0.32f, size.height * 0.84f),
            end = androidx.compose.ui.geometry.Offset(size.width * 0.68f, size.height * 0.84f),
            strokeWidth = sw,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
    }
}

@Composable
private fun shapeKindLabel(kind: ShapeKind): String = when (kind) {
    ShapeKind.RECT -> stringResource(R.string.shape_rect)
    ShapeKind.ELLIPSE -> stringResource(R.string.shape_ellipse)
    ShapeKind.LINE -> stringResource(R.string.shape_line)
    ShapeKind.ARROW -> stringResource(R.string.shape_arrow)
    ShapeKind.TRIANGLE -> stringResource(R.string.shape_triangle)
    ShapeKind.DIAMOND -> stringResource(R.string.shape_diamond)
    ShapeKind.POLYLINE -> stringResource(R.string.shape_polyline)
}
