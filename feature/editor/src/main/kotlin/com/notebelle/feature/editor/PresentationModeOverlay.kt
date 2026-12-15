package com.notebelle.feature.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.notebelle.core.designsystem.icons.VgLineIcons
import com.notebelle.core.designsystem.locale.l10n
import com.notebelle.core.model.CanvasType

/**
 * Sub-toolbar compatta per la Penna Laser nell'editor normale:
 * scelta tra i 4 colori ad alto contrasto + pulsante rapido Modalità Presentazione.
 */
@Composable
internal fun LaserSubContent(
    state: EditorUiState,
    vm: EditorViewModel,
    vertical: Boolean,
) {
    val swatches: @Composable () -> Unit = {
        LaserPalette.COLORS.forEach { (argb, name) ->
            val active = state.laserColorArgb == argb
            Box(
                modifier = Modifier
                    .size(if (active) 30.dp else 26.dp)
                    .clip(CircleShape)
                    .background(Color(argb))
                    .border(
                        width = if (active) 2.5.dp else 1.dp,
                        color = if (active) MaterialTheme.colorScheme.onSurface else Color.Black.copy(alpha = 0.25f),
                        shape = CircleShape,
                    )
                    .clickable { vm.setLaserColor(argb) }
                    .testTag("laser-color-$name"),
            )
        }
    }
    if (vertical) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            swatches()
        }
    } else {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Laser",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            swatches()
            Surface(
                onClick = { vm.enterPresentationMode() },
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
            ) {
                Text(
                    text = l10n("Presenta", "Present"),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }
    }
}

/**
 * Barra flottante compatta della Modalità Presentazione a tutto schermo (solo tablet):
 * Penna Laser (scia 1.8s), Penna Temporanea (overlay Salva/Scarta), Mano (Pan/Zoom),
 * 4 colori ad alto contrasto, cambio pagina (PAGED) e uscita.
 */
@Composable
internal fun PresentationFloatingBar(
    state: EditorUiState,
    vm: EditorViewModel,
    onRequestExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var collapsed by remember { mutableStateOf(false) }
    val activeColorArgb = when (state.presentationTool) {
        PresentationTool.TEMP_PEN -> state.presentationTempPenColorArgb
        PresentationTool.LASER -> state.laserColorArgb
    }
    val tempCount = state.presentationTempStrokes.size
    val pillBg = Color(0xE8181C24)
    val pillBorder = Color(0x44FFFFFF)

    if (collapsed) {
        Surface(
            onClick = { collapsed = false },
            shape = CircleShape,
            color = pillBg,
            border = BorderStroke(1.dp, pillBorder),
            shadowElevation = 10.dp,
            modifier = modifier
                .navigationBarsPadding()
                .padding(bottom = 14.dp)
                .testTag("presentation-bar-collapsed"),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LaserToolGlyph(beamColor = Color(activeColorArgb), selected = true)
                Text(
                    text = l10n("Presentazione", "Presentation"),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    fontWeight = FontWeight.Medium,
                )
                Icon(
                    Icons.Default.KeyboardArrowUp,
                    contentDescription = l10n("Espandi controlli", "Expand controls"),
                    tint = Color.White.copy(alpha = 0.8f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        return
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = pillBg,
        border = BorderStroke(1.dp, pillBorder),
        shadowElevation = 12.dp,
        modifier = modifier
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag("presentation-floating-bar"),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // 1. Penna Laser
            PresentationModeChip(
                selected = state.presentationTool == PresentationTool.LASER,
                onClick = { vm.setPresentationTool(PresentationTool.LASER) },
                tag = "pres-tool-laser",
            ) {
                LaserToolGlyph(beamColor = Color(state.laserColorArgb), selected = state.presentationTool == PresentationTool.LASER)
                Spacer(Modifier.width(5.dp))
                Text("Laser", style = MaterialTheme.typography.labelMedium, color = Color.White)
            }

            // 2. Penna Temporanea
            PresentationModeChip(
                selected = state.presentationTool == PresentationTool.TEMP_PEN,
                onClick = { vm.setPresentationTool(PresentationTool.TEMP_PEN) },
                tag = "pres-tool-temp-pen",
            ) {
                Icon(
                    Icons.Default.Edit,
                    contentDescription = l10n("Penna temporanea", "Temporary pen"),
                    tint = Color(state.presentationTempPenColorArgb),
                    modifier = Modifier.size(17.dp),
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = if (tempCount > 0) l10n("Annota ($tempCount)", "Annotate ($tempCount)") else l10n("Annota", "Annotate"),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                )
            }

            // Separatore
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(22.dp)
                    .background(Color.White.copy(alpha = 0.2f)),
            )

            // 4 colori ad alto contrasto
            LaserPalette.COLORS.forEach { (argb, name) ->
                val selected = activeColorArgb == argb
                Box(
                    modifier = Modifier
                        .size(if (selected) 24.dp else 20.dp)
                        .clip(CircleShape)
                        .background(Color(argb))
                        .border(
                            width = if (selected) 2.5.dp else 1.dp,
                            color = if (selected) Color.White else Color.White.copy(alpha = 0.35f),
                            shape = CircleShape,
                        )
                        .clickable {
                            when (state.presentationTool) {
                                PresentationTool.TEMP_PEN -> vm.setPresentationTempPenColor(argb)
                                PresentationTool.LASER -> vm.setLaserColor(argb)
                            }
                        }
                        .testTag("pres-color-$name"),
                )
            }

            // Undo / Pulisci annotazioni temporanee (solo se presenti)
            if (tempCount > 0) {
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(22.dp)
                        .background(Color.White.copy(alpha = 0.2f)),
                )
                IconButton(
                    onClick = { vm.undoPresentationTempStroke() },
                    modifier = Modifier.size(32.dp).testTag("pres-undo-temp"),
                ) {
                    Icon(
                        VgLineIcons.Undo,
                        contentDescription = l10n("Annulla ultimo tratto temporaneo", "Undo last temporary stroke"),
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(
                    onClick = { vm.clearPresentationTempStrokes() },
                    modifier = Modifier.size(32.dp).testTag("pres-clear-temp"),
                ) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = l10n("Cancella annotazioni temporanee", "Clear temporary annotations"),
                        tint = Color(0xFFFF8A80),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            // Navigazione pagina per documenti PAGED
            if (state.canvasType == CanvasType.PAGED && state.pageCount > 1) {
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(22.dp)
                        .background(Color.White.copy(alpha = 0.2f)),
                )
                IconButton(
                    onClick = { vm.jumpPresentationPage(-1) },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = l10n("Pagina precedente", "Previous page"),
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(
                    onClick = { vm.jumpPresentationPage(1) },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = l10n("Pagina successiva", "Next page"),
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            // Riduci pillola
            IconButton(
                onClick = { collapsed = true },
                modifier = Modifier.size(30.dp),
            ) {
                Icon(
                    Icons.Default.KeyboardArrowDown,
                    contentDescription = l10n("Riduci barra", "Collapse bar"),
                    tint = Color.White.copy(alpha = 0.75f),
                    modifier = Modifier.size(18.dp),
                )
            }

            // Esci dalla Presentazione
            Surface(
                onClick = onRequestExit,
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFFD32F2F),
                modifier = Modifier.testTag("pres-exit"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = l10n("Esci", "Exit"),
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = l10n("Esci", "Exit"),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                }
            }
        }
    }
}

@Composable
private fun PresentationModeChip(
    selected: Boolean,
    onClick: () -> Unit,
    tag: String,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) Color(0x44FFFFFF) else Color.Transparent,
        border = if (selected) BorderStroke(1.dp, Color.White.copy(alpha = 0.55f)) else null,
        modifier = Modifier.testTag(tag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

@Composable
internal fun PresentationExitConfirmDialog(
    tempStrokeCount: Int,
    onSave: () -> Unit,
    onDiscard: () -> Unit,
    onStay: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onStay,
        shape = RoundedCornerShape(20.dp),
        title = { Text(l10n("Salvare le annotazioni temporanee?", "Save temporary annotations?")) },
        text = {
            Text(
                l10n(
                    "Hai disegnato $tempStrokeCount ${if (tempStrokeCount == 1) "tratto temporaneo" else "tratti temporanei"} durante la presentazione. Vuoi salvarli definitivamente nella nota oppure scartarli?",
                    "You drew $tempStrokeCount ${if (tempStrokeCount == 1) "temporary stroke" else "temporary strokes"} during the presentation. Do you want to save them permanently to the note or discard them?",
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            Button(onClick = onSave) {
                Text(l10n("Salva nella nota", "Save to note"))
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onStay) {
                    Text(l10n("Resta", "Stay"))
                }
                TextButton(onClick = onDiscard) {
                    Text(l10n("Scarta", "Discard"), color = MaterialTheme.colorScheme.error)
                }
            }
        },
    )
}
