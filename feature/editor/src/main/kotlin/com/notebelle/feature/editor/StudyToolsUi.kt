package com.notebelle.feature.editor

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.notebelle.core.designsystem.icons.VgLineIcons
import com.notebelle.core.designsystem.locale.l10n
import com.notebelle.core.designsystem.theme.VgTheme
import com.notebelle.core.model.Bookmark
import com.notebelle.core.model.Bounds

/**
 * Sub-toolbar dedicata al Nastro copri-studio (Study Tape, Blocco 7A):
 * 5 colori pastello + tasto rapido "Rivela tutti / Copri tutti".
 */
@Composable
internal fun TapeSubContent(
    state: EditorUiState,
    vm: EditorViewModel,
    vertical: Boolean,
) {
    val hasTapes = remember(state.sceneSeq) { vm.hasAnyStudyTapes() }
    val allRevealed = remember(state.sceneSeq) { vm.allStudyTapesRevealed() }
    val swatches: @Composable () -> Unit = {
        TapePalette.COLORS.forEach { (argb, name) ->
            val active = state.tapeColorArgb == argb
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
                    .clickable { vm.setTapeColor(argb) }
                    .testTag("tape-color-$name"),
            )
        }
    }
    val modeChip: @Composable (String, Boolean, () -> Unit) -> Unit = { label, active, onClick ->
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(8.dp),
            color = if (active) MaterialTheme.colorScheme.primaryContainer else VgTheme.colors.tonal,
            border = BorderStroke(
                1.dp,
                if (active) MaterialTheme.colorScheme.primary else VgTheme.colors.border,
            ),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            )
        }
    }
    if (vertical) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            modeChip(if (state.tapeRectMode) l10n("Riquadro", "Box") else l10n("Striscia", "Strip"), true) {
                vm.setTapeRectMode(!state.tapeRectMode)
            }
            if (!state.tapeRectMode) {
                Text(
                    text = "${state.tapeHeight.toInt()}pt",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Slider(
                    value = state.tapeHeight.coerceIn(16f, 90f),
                    onValueChange = { vm.setTapeHeight(it) },
                    valueRange = 16f..90f,
                    modifier = Modifier.width(108.dp),
                )
            }
            swatches()
            if (hasTapes) {
                Surface(
                    onClick = { vm.setAllStudyTapesRevealed(!allRevealed) },
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Icon(
                        VgLineIcons.Eye,
                        contentDescription = if (allRevealed) l10n("Copri tutti", "Hide all") else l10n("Rivela tutti", "Reveal all"),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(8.dp).size(18.dp),
                    )
                }
            }
        }
    } else {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            modeChip(l10n("Striscia", "Strip"), !state.tapeRectMode) { vm.setTapeRectMode(false) }
            modeChip(l10n("Riquadro", "Box"), state.tapeRectMode) { vm.setTapeRectMode(true) }
            if (!state.tapeRectMode) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Slider(
                        value = state.tapeHeight.coerceIn(16f, 90f),
                        onValueChange = { vm.setTapeHeight(it) },
                        valueRange = 16f..90f,
                        modifier = Modifier.width(110.dp),
                    )
                    Text(
                        text = "${state.tapeHeight.toInt()}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.width(2.dp))
            swatches()
            if (hasTapes) {
                Surface(
                    onClick = { vm.setAllStudyTapesRevealed(!allRevealed) },
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.testTag("tape-toggle-all"),
                ) {
                    Text(
                        text = if (allRevealed) l10n("Copri tutti", "Hide all") else l10n("Rivela tutti", "Reveal all"),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

/**
 * Dialog anteprima per Ritaglio regione → Sticker (Blocco 7A):
 * permette di incollare subito la zona ritagliata come immagine mobile nella nota
 * oppure di salvarla come Sticker riutilizzabile nella Libreria personale.
 */
@Composable
internal fun StickerCropPreviewDialog(
    bitmap: Bitmap,
    bounds: Bounds,
    existingCategories: List<String>,
    onPasteInNote: () -> Unit,
    onSaveToLibrary: (name: String, category: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var saveLibraryExpanded by remember { mutableStateOf(false) }
    var stickerName by remember { mutableStateOf("Sticker") }
    val personalCategory = l10n("Personali", "Personal")
    val categories = remember(existingCategories, personalCategory) {
        (listOf("Sticker", personalCategory) + existingCategories).distinct()
    }
    var selectedCategory by remember { mutableStateOf(categories.first()) }
    var categoryMenuOpen by remember { mutableStateOf(false) }
    val previewImg = remember(bitmap) { bitmap.asImageBitmap() }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        title = { Text(l10n("Ritaglia come Sticker", "Crop as Sticker")) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = VgTheme.colors.tonal,
                    border = BorderStroke(1.dp, VgTheme.colors.border),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 110.dp, max = 220.dp),
                ) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            bitmap = previewImg,
                            contentDescription = l10n("Anteprima sticker", "Sticker preview"),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.heightIn(max = 196.dp),
                        )
                    }
                }

                if (saveLibraryExpanded) {
                    OutlinedTextField(
                        value = stickerName,
                        onValueChange = { stickerName = it },
                        label = { Text(l10n("Nome sticker", "Sticker name")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Box {
                        OutlinedButton(
                            onClick = { categoryMenuOpen = true },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(l10n("Categoria: $selectedCategory", "Category: $selectedCategory"))
                        }
                        DropdownMenu(
                            expanded = categoryMenuOpen,
                            onDismissRequest = { categoryMenuOpen = false },
                        ) {
                            categories.forEach { cat ->
                                DropdownMenuItem(
                                    text = { Text(cat) },
                                    onClick = {
                                        selectedCategory = cat
                                        categoryMenuOpen = false
                                    },
                                )
                            }
                        }
                    }
                    Button(
                        onClick = { onSaveToLibrary(stickerName.trim(), selectedCategory) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(l10n("Conferma salvataggio in Libreria", "Confirm save to Library"))
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = onPasteInNote,
                            modifier = Modifier.weight(1f).testTag("sticker-paste-in-note"),
                        ) {
                            Text(l10n("Incolla qui", "Paste here"))
                        }
                        FilledTonalButton(
                            onClick = { saveLibraryExpanded = true },
                            modifier = Modifier.weight(1f).testTag("sticker-save-to-library"),
                        ) {
                            Text(l10n("In Libreria", "To Library"))
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(l10n("Chiudi", "Close")) }
        },
    )
}

/**
 * Linguette segnalibro visive e cliccabili sul bordo destro (scelte 1A, 2B, 3A, 4A, 5B):
 * - Di default sporgono solo tacche sottili colorate stile post-it fisici (zero intralcio per la mano)
 *   con numerino pagina e indicatore evidenziato sul segnalibro della zona/pagina attuale.
 * - Un micro-pulsante ‹ / › espande e richiude le etichette coi titoli completi (scroll verticale).
 * - 1 tap salta subito alla pagina/zona segnata; pressione prolungata (long-press) apre Rinomina/Colore/Elimina.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ClickableBookmarkRail(
    bookmarks: List<Bookmark>,
    activeBookmarkId: String?,
    onJumpToBookmark: (Bookmark) -> Unit,
    onLongPressBookmark: (Bookmark) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (bookmarks.isEmpty()) return
    var expanded by remember { mutableStateOf(false) }
    val ordered = remember(bookmarks) {
        bookmarks.sortedWith(
            compareBy<Bookmark> { it.pageIndex ?: Int.MAX_VALUE }
                .thenBy { it.worldY }
                .thenBy { it.createdAt },
        )
    }

    Column(
        modifier = modifier
            .heightIn(max = 420.dp)
            .verticalScroll(rememberScrollState())
            .testTag("bookmark-visual-rail"),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        // Toggle compatto ‹ / › per espandere/richiudere le etichette
        Surface(
            onClick = { expanded = !expanded },
            shape = RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
            border = BorderStroke(1.dp, VgTheme.colors.border),
            shadowElevation = 3.dp,
            modifier = Modifier.testTag("bookmark-rail-toggle"),
        ) {
            Icon(
                imageVector = if (expanded) Icons.Default.KeyboardArrowRight else Icons.Default.KeyboardArrowLeft,
                contentDescription = if (expanded) l10n("Comprimi segnalibri", "Collapse bookmarks") else l10n("Espandi segnalibri", "Expand bookmarks"),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 3.dp).size(16.dp),
            )
        }

        ordered.forEach { bm ->
            val accent = Color(bm.colorArgb)
            val isActive = bm.id == activeBookmarkId
            val pageLabel = bm.pageIndex?.let { "${it + 1}" }
            Surface(
                shape = RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp, topEnd = 0.dp, bottomEnd = 0.dp),
                color = if (isActive) {
                    accent.copy(alpha = if (expanded) 0.18f else 0.96f)
                } else {
                    if (expanded) MaterialTheme.colorScheme.surface.copy(alpha = 0.95f) else accent.copy(alpha = 0.80f)
                },
                border = BorderStroke(
                    width = if (isActive) 1.6.dp else 1.dp,
                    color = if (isActive) accent else accent.copy(alpha = 0.65f),
                ),
                shadowElevation = if (isActive) 5.dp else 2.dp,
                modifier = Modifier
                    .combinedClickable(
                        onClick = {
                            onJumpToBookmark(bm)
                            if (expanded) expanded = false
                        },
                        onLongClick = { onLongPressBookmark(bm) },
                    )
                    .testTag("bookmark-rail-item-${bm.id}"),
            ) {
                if (expanded) {
                    Row(
                        modifier = Modifier.padding(start = 9.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (pageLabel != null) {
                            Surface(
                                shape = RoundedCornerShape(5.dp),
                                color = accent.copy(alpha = 0.22f),
                            ) {
                                Text(
                                    text = "P.$pageLabel",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = accent,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                )
                            }
                        } else {
                            Icon(
                                VgLineIcons.Bookmark,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(13.dp),
                            )
                        }
                        Text(
                            text = bm.title,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 132.dp),
                        )
                        Box(
                            modifier = Modifier
                                .size(width = 4.dp, height = 16.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(accent),
                        )
                    }
                } else {
                    // Tacca post-it compatta (14-24 dp) sul bordo destro
                    Box(
                        modifier = Modifier
                            .width(if (isActive) 28.dp else 20.dp)
                            .height(if (isActive) 28.dp else 24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (pageLabel != null) {
                            Text(
                                text = pageLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(if (isActive) 7.dp else 5.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.92f)),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Dialog rapido da long-press su una linguetta o bandierina segnalibro: Rinomina · Colore · Elimina. */
@Composable
internal fun EditBookmarkQuickDialog(
    bookmark: Bookmark,
    onDismiss: () -> Unit,
    onSave: (title: String, colorArgb: Int) -> Unit,
    onDelete: () -> Unit,
) {
    var title by remember(bookmark.id) { mutableStateOf(bookmark.title) }
    var colorArgb by remember(bookmark.id) { mutableStateOf(bookmark.colorArgb) }
    val palette = listOf(
        0xFFE53935.toInt(),
        0xFFFB8C00.toInt(),
        0xFFFDD835.toInt(),
        0xFF43A047.toInt(),
        0xFF1E88E5.toInt(),
        0xFF8E24AA.toInt(),
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        title = { Text(l10n("Modifica segnalibro", "Edit bookmark")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(l10n("Titolo", "Title")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    palette.forEach { argb ->
                        val selected = colorArgb == argb
                        Box(
                            modifier = Modifier
                                .size(if (selected) 32.dp else 26.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Black.copy(alpha = 0.2f),
                                    shape = CircleShape,
                                )
                                .clickable { colorArgb = argb },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(title.trim().ifBlank { bookmark.title }, colorArgb) }) {
                Text(l10n("Salva", "Save"))
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(
                    onClick = onDelete,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(l10n("Elimina", "Delete"))
                }
                TextButton(onClick = onDismiss) { Text(l10n("Annulla", "Cancel")) }
            }
        },
    )
}

/** Pillola fluttuante di navigazione risultati multi-pagina quando si apre una nota dalla Ricerca Globale. */
@Composable
internal fun EditorSearchNavBar(
    query: String,
    hits: List<SearchHitLocation>,
    currentIndex: Int,
    scanning: Boolean = false,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (hits.isEmpty() && !scanning) return
    val current = hits.getOrNull(currentIndex)
    val pagePart = current?.pageNumber?.let { " · P.$it" }.orEmpty()
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
        shadowElevation = 6.dp,
        modifier = modifier.testTag("editor-search-nav-bar"),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 3.dp, bottom = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (scanning) {
                androidx.compose.material3.CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary,
                )
            } else {
                Icon(
                    VgLineIcons.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                text = "\"$query\"",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 120.dp),
            )
            Text(
                text = if (hits.isEmpty()) {
                    l10n("Ricerca…", "Searching…")
                } else {
                    "${currentIndex + 1}/${hits.size}${if (scanning) "+" else ""}$pagePart"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (hits.isNotEmpty()) {
                IconButton(onClick = onPrev, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Default.KeyboardArrowUp, contentDescription = l10n("Precedente", "Previous"), modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onNext, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = l10n("Successivo", "Next"), modifier = Modifier.size(18.dp))
                }
            }
            IconButton(onClick = onClose, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Default.Close, contentDescription = l10n("Chiudi ricerca", "Close search"), modifier = Modifier.size(16.dp))
            }
        }
    }
}
