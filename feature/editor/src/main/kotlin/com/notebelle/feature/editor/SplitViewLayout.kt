package com.notebelle.feature.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.notebelle.core.designsystem.theme.VgTheme
import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.DocumentMeta
import kotlin.math.abs

/**
 * Configurazione attiva dello Split-view in-app (Fase 5A).
 * Quando presente, l'editor visualizza due pannelli (orizzontali su landscape,
 * verticali su portrait) con divisore trascinabile e barra strumenti condivisa.
 */
data class SplitViewConfig(
    val primaryState: EditorUiState,
    val primaryVm: EditorViewModel,
    val secondaryState: EditorUiState,
    val secondaryVm: EditorViewModel,
    val activePane: Int, // 0 = primary, 1 = secondary
    val swapped: Boolean,
    val splitFraction: Float,
    val onActivatePane: (Int) -> Unit,
    val onSplitFractionChange: (Float) -> Unit,
    val onSwapPanes: () -> Unit,
    val onChangePaneNote: (paneIndex: Int) -> Unit,
    val onCloseSplit: () -> Unit,
)

@Composable
internal fun SplitCanvasContainer(
    config: SplitViewConfig,
    modifier: Modifier = Modifier,
    renderPaneCanvas: @Composable (paneIndex: Int, paneState: EditorUiState, paneVm: EditorViewModel) -> Unit,
) {
    val firstPaneIdx = if (config.swapped) 1 else 0
    val secondPaneIdx = if (config.swapped) 0 else 1
    val firstState = if (firstPaneIdx == 0) config.primaryState else config.secondaryState
    val firstVm = if (firstPaneIdx == 0) config.primaryVm else config.secondaryVm
    val secondState = if (secondPaneIdx == 0) config.primaryState else config.secondaryState
    val secondVm = if (secondPaneIdx == 0) config.primaryVm else config.secondaryVm

    val density = LocalDensity.current.density
    val clampedFraction = config.splitFraction.coerceIn(0.30f, 0.70f)

    BoxWithConstraints(modifier = modifier.fillMaxSize().testTag("split-view-container")) {
        val sideBySide = maxWidth >= 600.dp
        val totalPx = if (sideBySide) maxWidth.value * density else maxHeight.value * density

        if (sideBySide) {
            Row(modifier = Modifier.fillMaxSize()) {
                SplitPaneFrame(
                    paneIndex = firstPaneIdx,
                    state = firstState,
                    vm = firstVm,
                    isActive = config.activePane == firstPaneIdx,
                    isSideBySide = true,
                    onActivate = { config.onActivatePane(firstPaneIdx) },
                    onChangeNote = { config.onChangePaneNote(firstPaneIdx) },
                    onSwap = config.onSwapPanes,
                    onClose = config.onCloseSplit,
                    modifier = Modifier.weight(clampedFraction).fillMaxHeight(),
                ) {
                    renderPaneCanvas(firstPaneIdx, firstState, firstVm)
                }

                SplitDividerHandle(
                    vertical = true,
                    fraction = clampedFraction,
                    totalPx = totalPx,
                    onFractionChange = config.onSplitFractionChange,
                )

                SplitPaneFrame(
                    paneIndex = secondPaneIdx,
                    state = secondState,
                    vm = secondVm,
                    isActive = config.activePane == secondPaneIdx,
                    isSideBySide = true,
                    onActivate = { config.onActivatePane(secondPaneIdx) },
                    onChangeNote = { config.onChangePaneNote(secondPaneIdx) },
                    onSwap = config.onSwapPanes,
                    onClose = config.onCloseSplit,
                    modifier = Modifier.weight(1f - clampedFraction).fillMaxHeight(),
                ) {
                    renderPaneCanvas(secondPaneIdx, secondState, secondVm)
                }
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                SplitPaneFrame(
                    paneIndex = firstPaneIdx,
                    state = firstState,
                    vm = firstVm,
                    isActive = config.activePane == firstPaneIdx,
                    isSideBySide = false,
                    onActivate = { config.onActivatePane(firstPaneIdx) },
                    onChangeNote = { config.onChangePaneNote(firstPaneIdx) },
                    onSwap = config.onSwapPanes,
                    onClose = config.onCloseSplit,
                    modifier = Modifier.weight(clampedFraction).fillMaxWidth(),
                ) {
                    renderPaneCanvas(firstPaneIdx, firstState, firstVm)
                }

                SplitDividerHandle(
                    vertical = false,
                    fraction = clampedFraction,
                    totalPx = totalPx,
                    onFractionChange = config.onSplitFractionChange,
                )

                SplitPaneFrame(
                    paneIndex = secondPaneIdx,
                    state = secondState,
                    vm = secondVm,
                    isActive = config.activePane == secondPaneIdx,
                    isSideBySide = false,
                    onActivate = { config.onActivatePane(secondPaneIdx) },
                    onChangeNote = { config.onChangePaneNote(secondPaneIdx) },
                    onSwap = config.onSwapPanes,
                    onClose = config.onCloseSplit,
                    modifier = Modifier.weight(1f - clampedFraction).fillMaxWidth(),
                ) {
                    renderPaneCanvas(secondPaneIdx, secondState, secondVm)
                }
            }
        }
    }
}

@Composable
private fun SplitPaneFrame(
    paneIndex: Int,
    state: EditorUiState,
    vm: EditorViewModel,
    isActive: Boolean,
    isSideBySide: Boolean,
    onActivate: () -> Unit,
    onChangeNote: () -> Unit,
    onSwap: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val borderColor = if (isActive) MaterialTheme.colorScheme.primary else VgTheme.colors.border
    val borderWidth = if (isActive) 2.dp else 1.dp
    val pageBadge = remember(state.canvasType, state.pageCount, state.panX, state.panY, state.zoom, state.sceneSeq) {
        vm.currentPageDisplay()?.let { (cur, total) -> "Pag. $cur/$total" }
    }

    Column(
        modifier = modifier
            .padding(2.dp)
            .clip(RoundedCornerShape(10.dp))
            .border(borderWidth, borderColor, RoundedCornerShape(10.dp))
            .pointerInput(paneIndex) {
                // Cambia il pannello attivo al primo tocco/penna senza consumare l'evento,
                // così si può scrivere o scorrere subito in un solo gesto.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    onActivate()
                }
            }
            .testTag("split-pane-$paneIndex"),
    ) {
        // Intestazione compatta del pannello (titolo, pagina, cambia nota, scambia, chiudi)
        Surface(
            color = if (isActive) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.surface
            },
            modifier = Modifier.fillMaxWidth().height(34.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            if (isActive) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                        ),
                )
                Text(
                    text = state.documentTitle.ifBlank { state.documentId },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (pageBadge != null) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = VgTheme.colors.tonal,
                    ) {
                        Text(
                            text = pageBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                Text(
                    text = "Cambia",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onChangeNote() }
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                        .testTag("split-change-$paneIndex"),
                )
                IconButton(
                    onClick = onSwap,
                    modifier = Modifier.size(26.dp).testTag("split-swap-$paneIndex"),
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = if (isSideBySide) "Scambia sinistra/destra" else "Scambia sopra/sotto",
                        modifier = Modifier.size(15.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.size(26.dp).testTag("split-close-$paneIndex"),
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Chiudi vista divisa",
                        modifier = Modifier.size(15.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        HorizontalDivider(color = VgTheme.colors.border)
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            content()
        }
    }
}

@Composable
private fun SplitDividerHandle(
    vertical: Boolean,
    fraction: Float,
    totalPx: Float,
    onFractionChange: (Float) -> Unit,
) {
    var currentFraction by remember(fraction) { mutableStateOf(fraction) }
    Box(
        contentAlignment = Alignment.Center,
        modifier = (if (vertical) Modifier.width(14.dp).fillMaxHeight() else Modifier.height(14.dp).fillMaxWidth())
            .pointerInput(vertical, totalPx) {
                detectTapGestures(onDoubleTap = { onFractionChange(0.5f) })
            }
            .pointerInput(vertical, totalPx) {
                detectDragGestures(
                    onDrag = { change, dragAmount ->
                        change.consume()
                        if (totalPx > 1f) {
                            val delta = (if (vertical) dragAmount.x else dragAmount.y) / totalPx
                            currentFraction = (currentFraction + delta).coerceIn(0.30f, 0.70f)
                            onFractionChange(currentFraction)
                        }
                    },
                    onDragEnd = {
                        // Snap magnetico a 50/50 se vicino al centro
                        if (abs(currentFraction - 0.5f) <= 0.035f) {
                            currentFraction = 0.5f
                            onFractionChange(0.5f)
                        }
                    },
                )
            }
            .testTag("split-divider"),
    ) {
        Box(
            modifier = Modifier
                .size(
                    width = if (vertical) 4.dp else 44.dp,
                    height = if (vertical) 44.dp else 4.dp,
                )
                .clip(RoundedCornerShape(4.dp))
                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.42f)),
        )
    }
}

@Composable
internal fun SplitNotePickerSideSheet(
    currentDocumentId: String,
    currentDocumentTitle: String,
    allDocuments: List<DocumentMeta>,
    onDismiss: () -> Unit,
    onSelectSameNote: () -> Unit,
    onCreateBlankNote: () -> Unit,
    onSelectDocument: (String) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(allDocuments, query) {
        val q = query.trim().lowercase()
        allDocuments
            .sortedByDescending { it.updatedAt }
            .filter { q.isEmpty() || it.title.lowercase().contains(q) }
    }

    VgRightSideSheet(
        title = "Vista divisa · Scegli nota",
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Azioni rapide: Stessa nota (2ª vista) + Nuova nota vuota
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = onSelectSameNote,
                    modifier = Modifier.weight(1f).testTag("split-pick-same"),
                ) {
                    Text("Stessa nota", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = onCreateBlankNote,
                    modifier = Modifier.weight(1f).testTag("split-pick-new"),
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Nuova nota", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Text(
                text = "Apri \"${currentDocumentTitle.ifBlank { currentDocumentId }}\" in una seconda vista indipendente, oppure scegli un'altra nota qui sotto.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Cerca tra le note...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("split-pick-search"),
            )

            Text(
                text = "Note recenti (${filtered.size})",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(filtered, key = { it.id }) { doc ->
                    val isCurrent = doc.id == currentDocumentId
                    Surface(
                        onClick = { onSelectDocument(doc.id) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (isCurrent) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        } else {
                            VgTheme.colors.tonal
                        },
                        border = BorderStroke(
                            1.dp,
                            if (isCurrent) MaterialTheme.colorScheme.primary else VgTheme.colors.border,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = doc.title.ifBlank { doc.id },
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = buildString {
                                        append(if (doc.canvasType == CanvasType.INFINITE) "Tela infinita" else "A pagine")
                                        if (isCurrent) append(" · nota attuale")
                                    },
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
