package com.notebelle.feature.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.notebelle.core.designsystem.icons.VgLineIcons
import com.notebelle.core.designsystem.icons.VgPenTipIcon
import com.notebelle.core.designsystem.icons.VgPenTipStyle
import com.notebelle.core.designsystem.locale.l10n
import com.notebelle.core.designsystem.theme.VgTheme
import com.notebelle.core.model.ArcMenuAction
import com.notebelle.core.model.BrushType
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Arc Menu radiale opzionale e personalizzabile (Fase 2):
 * attivabile con 1 clic dal tasto laterale stylus (HyperOS-friendly) o dal menu.
 */
@Composable
internal fun ArcMenuOverlay(
    visible: Boolean,
    actions: List<ArcMenuAction>,
    state: EditorUiState,
    anchorPx: Offset? = null,
    onAction: (ArcMenuAction) -> Unit,
    onDismiss: () -> Unit,
) {
    var rootSize by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val menuDiamPx = with(density) { 292.dp.toPx() }
    val marginPx = with(density) { 16.dp.toPx() }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(140)) + scaleIn(tween(160), initialScale = 0.85f),
        exit = fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.9f),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { rootSize = it }
                .background(Color.Black.copy(alpha = 0.22f))
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = onDismiss,
                )
                .testTag("arc-menu-overlay"),
        ) {
            val topLeft = if (anchorPx != null && rootSize.width > 0 && rootSize.height > 0) {
                val half = menuDiamPx / 2f
                val maxX = (rootSize.width - menuDiamPx - marginPx).coerceAtLeast(marginPx)
                val maxY = (rootSize.height - menuDiamPx - marginPx).coerceAtLeast(marginPx)
                IntOffset(
                    x = (anchorPx.x - half).coerceIn(marginPx, maxX).roundToInt(),
                    y = (anchorPx.y - half).coerceIn(marginPx, maxY).roundToInt(),
                )
            } else if (rootSize.width > 0 && rootSize.height > 0) {
                IntOffset(
                    x = ((rootSize.width - menuDiamPx) / 2f).roundToInt(),
                    y = ((rootSize.height - menuDiamPx) / 2f).roundToInt(),
                )
            } else {
                IntOffset.Zero
            }
            // Anello radiale traslucido (centrato sulla penna se rilevata sullo schermo, altrimenti al centro)
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                border = BorderStroke(1.dp, VgTheme.colors.border),
                shadowElevation = 14.dp,
                modifier = Modifier
                    .offset { topLeft }
                    .size(292.dp)
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() },
                        onClick = {},
                    ),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    // Bottone centrale di chiusura
                    Surface(
                        onClick = onDismiss,
                        shape = CircleShape,
                        color = VgTheme.colors.tonal,
                        border = BorderStroke(1.dp, VgTheme.colors.border),
                        modifier = Modifier.size(56.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = l10n("Chiudi Arc Menu", "Close Arc Menu"),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }

                    // Spicchi radiali configurabili (3..8)
                    val radiusPx = with(androidx.compose.ui.platform.LocalDensity.current) { 104.dp.toPx() }
                    val count = actions.size.coerceAtLeast(1)
                    actions.forEachIndexed { idx, action ->
                        val angle = -PI / 2.0 + (2.0 * PI * idx / count)
                        val ox = (cos(angle) * radiusPx).roundToInt()
                        val oy = (sin(angle) * radiusPx).roundToInt()
                        val selected = isArcActionSelected(action, state)
                        Surface(
                            onClick = {
                                onAction(action)
                                onDismiss()
                            },
                            shape = CircleShape,
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                if (selected) 1.5.dp else 1.dp,
                                if (selected) MaterialTheme.colorScheme.primary else VgTheme.colors.border,
                            ),
                            shadowElevation = 3.dp,
                            modifier = Modifier
                                .offset { IntOffset(ox, oy) }
                                .size(62.dp)
                                .testTag("arc-slice-${action.name}"),
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier.padding(4.dp),
                            ) {
                                ArcActionGlyph(action, state, selected)
                                Text(
                                    text = arcActionShortLabel(action),
                                    fontSize = 9.5.sp,
                                    lineHeight = 11.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ArcActionGlyph(action: ArcMenuAction, state: EditorUiState, selected: Boolean) {
    val defaultTint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    when (action) {
        ArcMenuAction.PEN -> VgPenTipIcon(
            VgPenTipStyle.PEN,
            Color(state.toolColorArgb[BrushType.PEN] ?: state.colorArgb),
            size = 22.dp,
        )
        ArcMenuAction.PENCIL -> VgPenTipIcon(
            VgPenTipStyle.PENCIL,
            Color(state.toolColorArgb[BrushType.PENCIL] ?: state.colorArgb),
            size = 22.dp,
        )
        ArcMenuAction.HIGHLIGHTER -> VgPenTipIcon(
            VgPenTipStyle.HIGHLIGHTER,
            Color(state.toolColorArgb[BrushType.HIGHLIGHTER] ?: state.colorArgb),
            size = 22.dp,
        )
        ArcMenuAction.ERASER -> VgPenTipIcon(VgPenTipStyle.ERASER, defaultTint, size = 22.dp)
        ArcMenuAction.SELECT -> Icon(
            if (state.selectMode == SelectMode.LASSO) LassoIcon else CursorArrowIcon,
            contentDescription = null,
            tint = defaultTint,
            modifier = Modifier.size(20.dp),
        )
        ArcMenuAction.TEXT -> Icon(VgLineIcons.Text, null, tint = defaultTint, modifier = Modifier.size(20.dp))
        ArcMenuAction.UNDO -> Icon(
            VgLineIcons.Undo,
            null,
            tint = if (state.canUndo) defaultTint else defaultTint.copy(alpha = 0.35f),
            modifier = Modifier.size(20.dp),
        )
        ArcMenuAction.REDO -> Icon(
            VgLineIcons.Redo,
            null,
            tint = if (state.canRedo) defaultTint else defaultTint.copy(alpha = 0.35f),
            modifier = Modifier.size(20.dp),
        )
        ArcMenuAction.BOOKMARKS -> Icon(VgLineIcons.Bookmark, null, tint = defaultTint, modifier = Modifier.size(20.dp))
        ArcMenuAction.RULER -> Icon(VgLineIcons.Ruler, null, tint = defaultTint, modifier = Modifier.size(20.dp))
        ArcMenuAction.PEN_BOX -> Icon(VgLineIcons.PenCase, null, tint = defaultTint, modifier = Modifier.size(20.dp))
        ArcMenuAction.FOCUS_MODE -> Icon(VgLineIcons.Eye, null, tint = defaultTint, modifier = Modifier.size(20.dp))
    }
}

private fun isArcActionSelected(action: ArcMenuAction, state: EditorUiState): Boolean = when (action) {
    ArcMenuAction.PEN -> state.tool == EditorTool.Ink(BrushType.PEN)
    ArcMenuAction.PENCIL -> state.tool == EditorTool.Ink(BrushType.PENCIL)
    ArcMenuAction.HIGHLIGHTER -> state.tool == EditorTool.Ink(BrushType.HIGHLIGHTER)
    ArcMenuAction.ERASER -> state.tool == EditorTool.Eraser
    ArcMenuAction.SELECT -> state.tool == EditorTool.Select
    ArcMenuAction.TEXT -> state.tool == EditorTool.Text
    ArcMenuAction.RULER -> state.rulerEnabled
    ArcMenuAction.PEN_BOX -> state.penBoxVisible
    ArcMenuAction.FOCUS_MODE -> state.focusMode
    else -> false
}

@Composable
private fun arcActionShortLabel(action: ArcMenuAction): String = when (action) {
    ArcMenuAction.PEN -> l10n("Penna", "Pen")
    ArcMenuAction.PENCIL -> l10n("Matita", "Pencil")
    ArcMenuAction.HIGHLIGHTER -> l10n("Evid.", "Highl.")
    ArcMenuAction.ERASER -> l10n("Gomma", "Eraser")
    ArcMenuAction.SELECT -> l10n("Selez.", "Select")
    ArcMenuAction.TEXT -> l10n("Testo", "Text")
    ArcMenuAction.UNDO -> l10n("Annulla", "Undo")
    ArcMenuAction.REDO -> l10n("Riprist.", "Redo")
    ArcMenuAction.BOOKMARKS -> l10n("Segnal.", "Bookm.")
    ArcMenuAction.RULER -> l10n("Righello", "Ruler")
    ArcMenuAction.PEN_BOX -> l10n("Astuccio", "Pen Box")
    ArcMenuAction.FOCUS_MODE -> "Focus"
}
