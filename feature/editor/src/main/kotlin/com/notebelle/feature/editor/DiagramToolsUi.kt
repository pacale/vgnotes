package com.notebelle.feature.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.notebelle.core.designsystem.locale.l10n
import com.notebelle.core.designsystem.theme.VgTheme
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.SceneObject

private val FRAME_COLORS = listOf(
    0xFF1B5FAA.toInt() to "Blu",
    0xFF2E7D6F.toInt() to "Verde",
    0xFFE8A33D.toInt() to "Ambra",
    0xFFC64B4B.toInt() to "Rosso",
    0xFF7A4DA8.toInt() to "Viola",
)

@Composable
internal fun InsertFrameDialog(
    onInsert: (title: String, colorArgb: Int, width: Float, height: Float) -> Unit,
    onDismiss: () -> Unit,
) {
    val defaultSectionTitle = l10n("Sezione", "Section")
    var title by remember { mutableStateOf(defaultSectionTitle) }
    var colorArgb by remember { mutableIntStateOf(FRAME_COLORS.first().first) }
    var sizeIdx by remember { mutableIntStateOf(1) }
    val sizes = listOf(
        Triple(l10n("Compatta", "Compact"), 320f, 220f),
        Triple(l10n("Media", "Medium"), 440f, 320f),
        Triple(l10n("Grande", "Large"), 620f, 440f),
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        title = { Text(l10n("Inserisci Cornice", "Insert Frame")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(l10n("Titolo sezione", "Section title")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(l10n("Colore", "Color"), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FRAME_COLORS.forEach { (argb, _) ->
                        val active = colorArgb == argb
                        Box(
                            modifier = Modifier
                                .size(if (active) 32.dp else 28.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(
                                    if (active) 2.5.dp else 1.dp,
                                    if (active) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                    CircleShape,
                                )
                                .clickable { colorArgb = argb },
                        )
                    }
                }
                Text(l10n("Dimensione", "Size"), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    sizes.forEachIndexed { idx, (label, _, _) ->
                        val selected = sizeIdx == idx
                        Surface(
                            onClick = { sizeIdx = idx },
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else VgTheme.colors.tonal,
                            border = BorderStroke(
                                if (selected) 1.5.dp else 1.dp,
                                if (selected) MaterialTheme.colorScheme.primary else VgTheme.colors.border,
                            ),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
                Text(
                    text = l10n(
                        "Spostando la cornice si muoveranno insieme anche gli oggetti al suo interno.",
                        "Moving the frame will also move the objects inside it.",
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val (_, w, h) = sizes[sizeIdx]
                    onInsert(title, colorArgb, w, h)
                },
            ) { Text(l10n("Inserisci", "Insert")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(l10n("Annulla", "Cancel")) }
        },
    )
}

@Composable
internal fun RenameFrameDialog(
    initialTitle: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by remember(initialTitle) { mutableStateOf(initialTitle) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        title = { Text(l10n("Rinomina cornice", "Rename frame")) },
        text = {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text(l10n("Titolo", "Title")) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(onClick = { onConfirm(title) }) { Text(l10n("Salva", "Save")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(l10n("Annulla", "Cancel")) }
        },
    )
}

@Composable
internal fun FramesNavigatorDialog(
    frames: List<SceneObject>,
    onJump: (String) -> Unit,
    onNewFrame: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        title = { Text(l10n("Cornici della nota (${frames.size})", "Note frames (${frames.size})")) },
        text = {
            if (frames.isEmpty()) {
                Text(
                    l10n(
                        "Nessuna cornice presente in questa nota. Inserisci una cornice per organizzare sezioni e mappe concettuali.",
                        "No frames in this note yet. Insert a frame to organize sections and concept maps.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    frames.forEach { obj ->
                        val p = obj.payload as? ObjectPayload.FramePayload ?: return@forEach
                        Surface(
                            onClick = { onJump(obj.id) },
                            shape = RoundedCornerShape(12.dp),
                            color = VgTheme.colors.tonal,
                            border = BorderStroke(1.dp, Color(p.colorArgb).copy(alpha = 0.65f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(Color(p.colorArgb)),
                                )
                                Text(
                                    text = p.title.ifBlank { l10n("Cornice senza titolo", "Untitled frame") },
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            FilledTonalButton(onClick = onNewFrame) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(l10n("Nuova cornice", "New frame"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(l10n("Chiudi", "Close")) }
        },
    )
}

@Composable
internal fun InsertTableDialog(
    onInsert: (rows: Int, cols: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var rows by remember { mutableIntStateOf(3) }
    var cols by remember { mutableIntStateOf(3) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        title = { Text(l10n("Inserisci Tabella", "Insert Table")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(l10n("Righe", "Rows"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { if (rows > 1) rows-- }, enabled = rows > 1) { Text("−") }
                        Text("$rows", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        OutlinedButton(onClick = { if (rows < 10) rows++ }, enabled = rows < 10) { Text("+") }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(l10n("Colonne", "Columns"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { if (cols > 1) cols-- }, enabled = cols > 1) { Text("−") }
                        Text("$cols", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        OutlinedButton(onClick = { if (cols < 8) cols++ }, enabled = cols < 8) { Text("+") }
                    }
                }
                Text(
                    text = l10n(
                        "Dopo l'inserimento puoi toccare «Modifica celle» per scrivere testo nelle celle oppure scriverci sopra col pennino.",
                        "After inserting, you can tap \"Edit cells\" to type text in cells or write over them with your stylus.",
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onInsert(rows, cols) },
                modifier = Modifier.testTag("insert-table-confirm"),
            ) { Text(l10n("Inserisci (${rows}×${cols})", "Insert (${rows}×${cols})")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(l10n("Annulla", "Cancel")) }
        },
    )
}

@Composable
internal fun TableEditorDialog(
    tableObj: SceneObject,
    onUpdateCell: (row: Int, col: Int, text: String) -> Unit,
    onAddRow: () -> Unit,
    onRemoveRow: () -> Unit,
    onAddCol: () -> Unit,
    onRemoveCol: () -> Unit,
    onDismiss: () -> Unit,
) {
    val payload = tableObj.payload as? ObjectPayload.TablePayload ?: return
    var activeRow by remember(tableObj.id) { mutableIntStateOf(0) }
    var activeCol by remember(tableObj.id) { mutableIntStateOf(0) }
    val clampedRow = activeRow.coerceIn(0, (payload.rows - 1).coerceAtLeast(0))
    val clampedCol = activeCol.coerceIn(0, (payload.cols - 1).coerceAtLeast(0))
    val currentText = payload.cells.getOrElse(clampedRow * payload.cols + clampedCol) { "" }
    var draft by remember(tableObj.id, clampedRow, clampedCol, currentText) { mutableStateOf(currentText) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        title = { Text(l10n("Modifica Tabella (${payload.rows}×${payload.cols})", "Edit Table (${payload.rows}×${payload.cols})")) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Griglia selettore celle
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 210.dp)
                        .verticalScroll(rememberScrollState())
                        .horizontalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (r in 0 until payload.rows) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (c in 0 until payload.cols) {
                                val cellText = payload.cells.getOrElse(r * payload.cols + c) { "" }
                                val selected = r == clampedRow && c == clampedCol
                                Surface(
                                    onClick = {
                                        if (draft != currentText) {
                                            onUpdateCell(clampedRow, clampedCol, draft)
                                        }
                                        activeRow = r
                                        activeCol = c
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    color = when {
                                        selected -> MaterialTheme.colorScheme.primaryContainer
                                        r == 0 -> VgTheme.colors.tonal
                                        else -> MaterialTheme.colorScheme.surface
                                    },
                                    border = BorderStroke(
                                        if (selected) 1.5.dp else 1.dp,
                                        if (selected) MaterialTheme.colorScheme.primary else VgTheme.colors.border,
                                    ),
                                    modifier = Modifier.width(88.dp).height(34.dp),
                                ) {
                                    Box(
                                        modifier = Modifier.padding(horizontal = 6.dp),
                                        contentAlignment = Alignment.CenterStart,
                                    ) {
                                        Text(
                                            text = cellText.ifBlank { if (r == 0) l10n("Intest.", "Header") else "—" },
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (r == 0 || selected) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (cellText.isBlank()) {
                                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = VgTheme.colors.border)

                OutlinedTextField(
                    value = draft,
                    onValueChange = {
                        draft = it
                        onUpdateCell(clampedRow, clampedCol, it)
                    },
                    label = { Text(l10n("Cella R${clampedRow + 1} · C${clampedCol + 1}", "Cell R${clampedRow + 1} · C${clampedCol + 1}")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilledTonalButton(onClick = onAddRow, modifier = Modifier.weight(1f)) {
                        Text(l10n("+ Riga", "+ Row"), style = MaterialTheme.typography.labelSmall)
                    }
                    FilledTonalButton(onClick = onAddCol, modifier = Modifier.weight(1f)) {
                        Text("+ Col", style = MaterialTheme.typography.labelSmall)
                    }
                    if (payload.rows > 1) {
                        OutlinedButton(onClick = onRemoveRow) {
                            Text("−R", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    if (payload.cols > 1) {
                        OutlinedButton(onClick = onRemoveCol) {
                            Text("−C", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (draft != currentText) onUpdateCell(clampedRow, clampedCol, draft)
                    onDismiss()
                },
            ) { Text(l10n("Fine", "Done")) }
        },
    )
}

/**
 * Dialog per modificare qualsiasi freccia tracciata (sia Connettore collegato tra oggetti
 * sia forma Freccia/Linea libera): spessore (slider), colore, tratteggio, stile punte e inverti direzione.
 */
@Composable
internal fun EditArrowDialog(
    isConnector: Boolean,
    initialColorArgb: Int,
    initialStrokeWidth: Float,
    initialDashed: Boolean,
    initialBidirectional: Boolean,
    initialShowArrowHead: Boolean,
    onDismiss: () -> Unit,
    onApply: (
        colorArgb: Int,
        strokeWidth: Float,
        dashed: Boolean,
        bidirectional: Boolean,
        showArrowHead: Boolean,
        reverseDirection: Boolean,
    ) -> Unit,
) {
    var colorArgb by remember { mutableStateOf(initialColorArgb) }
    var strokeWidth by remember { mutableStateOf(initialStrokeWidth.coerceIn(1.5f, 16f)) }
    var dashed by remember { mutableStateOf(initialDashed) }
    var bidirectional by remember { mutableStateOf(initialBidirectional) }
    var showArrowHead by remember { mutableStateOf(initialShowArrowHead) }
    var reverseDirection by remember { mutableStateOf(false) }

    val palette = listOf(
        0xFF1B5FAA.toInt(),
        0xFF000000.toInt(),
        0xFF434343.toInt(),
        0xFFD32F2F.toInt(),
        0xFF0B8043.toInt(),
        0xFFE8A33D.toInt(),
        0xFF7B1FA2.toInt(),
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        title = { Text(if (isConnector) l10n("Modifica freccia connettore", "Edit connector arrow") else l10n("Modifica freccia / linea", "Edit arrow / line")) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(l10n("Spessore", "Thickness"), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
                        Text("${strokeWidth.toInt()} pt", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    androidx.compose.material3.Slider(
                        value = strokeWidth,
                        onValueChange = { strokeWidth = it },
                        valueRange = 1.5f..16f,
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(l10n("Colore", "Color"), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        palette.forEach { argb ->
                            val active = colorArgb == argb
                            Box(
                                modifier = Modifier
                                    .size(if (active) 32.dp else 26.dp)
                                    .clip(CircleShape)
                                    .background(Color(argb))
                                    .border(
                                        width = if (active) 2.5.dp else 1.dp,
                                        color = if (active) MaterialTheme.colorScheme.onSurface else Color.Black.copy(alpha = 0.25f),
                                        shape = CircleShape,
                                    )
                                    .clickable { colorArgb = argb },
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(l10n("Punte", "Arrowheads"), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val singleSel = showArrowHead && !bidirectional
                        val biSel = showArrowHead && bidirectional
                        val noneSel = !showArrowHead
                        @Composable
                        fun headChip(label: String, selected: Boolean, onClick: () -> Unit) {
                            Surface(
                                onClick = onClick,
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer else VgTheme.colors.tonal,
                                border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else VgTheme.colors.border),
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                )
                            }
                        }
                        headChip(l10n("Singola →", "Single →"), singleSel) { showArrowHead = true; bidirectional = false }
                        if (isConnector) {
                            headChip(l10n("Doppia ↔", "Double ↔"), biSel) { showArrowHead = true; bidirectional = true }
                        }
                        headChip(l10n("Linea —", "Line —"), noneSel) { showArrowHead = false; bidirectional = false }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(l10n("Linea tratteggiata", "Dashed line"), style = MaterialTheme.typography.bodyMedium)
                    androidx.compose.material3.Switch(checked = dashed, onCheckedChange = { dashed = it })
                }

                if (showArrowHead && !bidirectional) {
                    OutlinedButton(
                        onClick = { reverseDirection = !reverseDirection },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            if (reverseDirection) l10n("⇄ Direzione invertita (verrà applicata)", "⇄ Direction reversed (will be applied)")
                            else l10n("⇄ Inverti direzione freccia", "⇄ Reverse arrow direction"),
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onApply(colorArgb, strokeWidth, dashed, bidirectional, showArrowHead, reverseDirection)
                },
            ) { Text(l10n("Applica", "Apply")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(l10n("Annulla", "Cancel")) }
        },
    )
}
