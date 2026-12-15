package com.notebelle.feature.editor

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.notebelle.core.designsystem.icons.NoteBelleIcons
import com.notebelle.core.designsystem.icons.VgLineIcons
import com.notebelle.core.designsystem.icons.VgPaperPattern
import com.notebelle.core.designsystem.icons.VgPaperTemplateIcon
import com.notebelle.core.designsystem.locale.l10n
import com.notebelle.core.designsystem.theme.VgTheme
import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.LinkInfo
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.PageLayoutMode
import com.notebelle.core.model.PaperColor
import com.notebelle.core.model.SceneObject
import com.notebelle.core.model.Template
import com.notebelle.core.model.ToolbarAction
import com.notebelle.core.model.ToolbarConfigCodec
import com.notebelle.engine.pdf.PdfDocumentHandle
import com.notebelle.feature.settings.PenAdvancedSettingsPanel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Contenitore Side Sheet destro animato stile VGnotes / Figma Make:
 * slide-in fluido da destra + backdrop leggero non-bloccante.
 */
@Composable
internal fun VgRightSideSheet(
    title: String,
    onDismiss: () -> Unit,
    onBack: (() -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }

    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = shown,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(140)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.22f))
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() },
                        onClick = onDismiss,
                    ),
            )
        }
        AnimatedVisibility(
            visible = shown,
            enter = slideInHorizontally(tween(220)) { it / 2 } + fadeIn(tween(180)),
            exit = slideOutHorizontally(tween(160)) { it / 2 } + fadeOut(tween(140)),
            modifier = Modifier.align(Alignment.CenterEnd),
        ) {
            Surface(
                shape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, VgTheme.colors.border),
                shadowElevation = 14.dp,
                modifier = Modifier
                    .fillMaxHeight()
                    .widthIn(min = 324.dp, max = 394.dp)
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() },
                        onClick = {},
                    ),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = if (onBack != null) 8.dp else 20.dp, end = 12.dp, top = 14.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (onBack != null) {
                            IconButton(onClick = onBack) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(R.string.editor_back),
                                    tint = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.action_close),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    HorizontalDivider(color = VgTheme.colors.border)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                        content = content,
                    )
                    if (footer != null) {
                        HorizontalDivider(color = VgTheme.colors.border)
                        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp)) {
                            footer()
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun DocumentMenuSideSheet(
    state: EditorUiState,
    vm: EditorViewModel,
    onDismiss: () -> Unit,
    onRename: () -> Unit,
    onBackground: () -> Unit,
    onPaper: () -> Unit,
    onPreset: () -> Unit,
    onLayers: () -> Unit,
    onLinks: () -> Unit,
    onVersions: () -> Unit,
    onDelete: () -> Unit,
    onCustomizeToolbar: () -> Unit,
    onOpenSettings: () -> Unit,
    onImportPdf: () -> Unit,
    onPdfToc: () -> Unit,
    onPdfLinks: () -> Unit,
    onBookmarks: () -> Unit = {},
    onArcMenu: () -> Unit = {},
    onExport: () -> Unit = {},
    onScanDocument: () -> Unit = {},
    onRunOcr: () -> Unit = {},
    onLibraries: () -> Unit = {},
    onSplitView: () -> Unit = {},
    onAudioPanel: () -> Unit = {},
    onInsertFrame: () -> Unit = {},
    onInsertTable: () -> Unit = {},
    onInsertFormula: () -> Unit = {},
    onAiStudio: () -> Unit = {},
    onFramesNavigator: () -> Unit = {},
) {
    var showPlacementRow by remember { mutableStateOf(false) }

    VgRightSideSheet(
        title = stringResource(R.string.editor_menu),
        onDismiss = onDismiss,
    ) {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            SheetSectionHeader(stringResource(R.string.settings_section_canvas))
            SheetMenuRow(VgLineIcons.Grid, stringResource(R.string.editor_background), stringResource(R.string.desc_background)) { onDismiss(); onBackground() }
            SheetMenuRow(VgLineIcons.FileText, stringResource(R.string.page_settings), stringResource(R.string.desc_page_settings)) { onDismiss(); onPaper() }
            SheetMenuRow(VgLineIcons.Palette, stringResource(R.string.editor_libraries), stringResource(R.string.desc_libraries)) { onDismiss(); onLibraries() }
            SheetMenuRow(VgLineIcons.Layers, stringResource(R.string.editor_layers), stringResource(R.string.desc_layers)) { onDismiss(); onLayers() }
            SheetMenuRow(VgLineIcons.Shapes, l10n("Inserisci Cornice", "Insert Frame"), l10n("Contenitore titolato per mappe e schemi", "Titled container for concept maps and diagrams")) { onDismiss(); onInsertFrame() }
            SheetMenuRow(VgLineIcons.Grid, l10n("Inserisci Tabella", "Insert Table"), l10n("Tabella con celle modificabili e righe/colonne dinamiche", "Editable table with dynamic rows and columns")) { onDismiss(); onInsertTable() }
            SheetMenuRow(VgLineIcons.Text, l10n("Inserisci Formula LaTeX", "Insert LaTeX Formula"), l10n("Formula matematica nitida offline con simboli rapidi", "Crisp offline math formula with quick symbols")) { onDismiss(); onInsertFormula() }
            SheetMenuRow(VgLineIcons.Search, "✦ AI Studio", l10n("Riassunti, punti chiave, quiz, chat e ChatGPT/Gemini", "Summaries, key points, quizzes, chat, and ChatGPT/Gemini")) { onDismiss(); onAiStudio() }
            if (vm.listFrames().isNotEmpty()) {
                SheetMenuRow(VgLineIcons.Bookmark, l10n("Vai a Cornice…", "Jump to Frame…"), l10n("Salta rapidamente tra le sezioni della mappa", "Quickly jump between map sections")) { onDismiss(); onFramesNavigator() }
            }

            SheetSectionHeader(stringResource(R.string.settings_section_ui))
            SheetMenuRow(VgLineIcons.LayoutDock, stringResource(R.string.editor_toolbar_position), stringResource(R.string.desc_toolbar_position)) {
                showPlacementRow = !showPlacementRow
            }
            if (showPlacementRow) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ToolbarPlacement.entries.forEach { p ->
                        FilterChip(
                            selected = state.toolbarPlacement == p,
                            onClick = { vm.setToolbarPlacement(p); onDismiss() },
                            label = { Text(placementLabelText(p)) },
                        )
                    }
                }
            }
            SheetMenuRow(VgLineIcons.Swap, stringResource(R.string.editor_toolbar_customize), stringResource(R.string.desc_toolbar_customize)) { onDismiss(); onCustomizeToolbar() }
            SheetMenuRow(VgLineIcons.Eye, stringResource(R.string.editor_focus_mode), stringResource(R.string.desc_focus)) { onDismiss(); vm.toggleFocusMode() }
            SheetMenuRow(VgLineIcons.Sparkles, l10n("Modalità Presentazione", "Presentation mode"), l10n("Schermo intero con Penna Laser e annotazioni temporanee", "Full screen with laser pointer and temporary annotations")) { onDismiss(); vm.enterPresentationMode() }

            SheetSectionHeader(stringResource(R.string.settings_section_input))
            SheetMenuRow(
                VgLineIcons.EditPen,
                if (state.fingerDrawingEnabled) {
                    l10n("Disegno con il dito: attivo", "Finger drawing: on")
                } else {
                    l10n("Disegno con il dito: disattivo", "Finger drawing: off")
                },
                l10n("Scrivi anche con 1 dito (2 dita per scorrere e zoomare)", "Also draw with 1 finger (2 fingers to pan and zoom)"),
            ) { vm.setFingerDrawingEnabled(!state.fingerDrawingEnabled) }
            SheetMenuRow(
                VgLineIcons.Sparkles,
                stringResource(if (state.shapeRecognitionEnabled) R.string.editor_recognition_on else R.string.editor_recognition_off),
                stringResource(R.string.desc_recognition),
            ) { vm.toggleShapeRecognition() }
            SheetMenuRow(
                VgLineIcons.Sparkles,
                stringResource(if (state.scribbleToEraseEnabled) R.string.editor_scribble_erase_on else R.string.editor_scribble_erase_off),
                stringResource(R.string.desc_scribble_erase),
            ) { vm.toggleScribbleToErase() }

            SheetSectionHeader(stringResource(R.string.settings_section_doc))
            SheetMenuRow(VgLineIcons.Sparkles, l10n("Registrazioni audio", "Audio recordings"), l10n("Visualizza e gestisci tutte le registrazioni della nota", "View and manage all recordings in this note")) { onDismiss(); onAudioPanel() }
            SheetMenuRow(VgLineIcons.CameraScan, stringResource(R.string.editor_scan_document), stringResource(R.string.desc_scan_document)) { onDismiss(); onScanDocument() }
            SheetMenuRow(VgLineIcons.ShareExport, stringResource(R.string.editor_export), stringResource(R.string.desc_export)) { onDismiss(); onExport() }
            if (vm.hasPdfPages()) {
                SheetMenuRow(VgLineIcons.ListToc, stringResource(R.string.editor_pdf_toc)) { onDismiss(); onPdfToc() }
                SheetMenuRow(VgLineIcons.Link, stringResource(R.string.editor_pdf_links)) { onDismiss(); onPdfLinks() }
            }
            SheetMenuRow(VgLineIcons.EditPen, stringResource(R.string.editor_rename)) { onDismiss(); onRename() }
            SheetMenuRow(VgLineIcons.History, stringResource(R.string.editor_versions)) { onDismiss(); onVersions() }
            SheetMenuRow(
                icon = VgLineIcons.Trash,
                label = stringResource(R.string.editor_delete),
                destructive = true,
            ) { onDismiss(); onDelete() }

            SheetSectionHeader(stringResource(R.string.settings_section_global))
            SheetMenuRow(
                VgLineIcons.Settings,
                stringResource(R.string.editor_global_settings),
                stringResource(R.string.desc_global_settings),
            ) { onDismiss(); onOpenSettings() }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PageSettingsSideSheet(
    state: EditorUiState,
    vm: EditorViewModel,
    onDismiss: () -> Unit,
) {
    VgRightSideSheet(
        title = stringResource(R.string.page_settings),
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (state.canvasType == CanvasType.PAGED) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.page_layout), style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PageLayoutMode.entries.forEach { mode ->
                            FilterChip(
                                selected = state.pageLayoutMode == mode,
                                onClick = { vm.setPageLayoutMode(mode) },
                                label = { Text(stringResource(pageLayoutLabelRes(mode))) },
                            )
                        }
                    }
                }
                if (state.pageLayoutMode == PageLayoutMode.GRID) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.page_columns), style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(0, 2, 3, 4, 5).forEach { n ->
                                FilterChip(
                                    selected = state.gridColumns == n,
                                    onClick = { vm.setGridColumns(n) },
                                    label = { Text(if (n == 0) stringResource(R.string.page_columns_auto) else "$n") },
                                )
                            }
                        }
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.editor_paper), style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaperColor.entries.forEach { pc ->
                        val swatch = when (pc) {
                            PaperColor.WHITE -> Color(0xFFFFFFFF)
                            PaperColor.BEIGE -> Color(0xFFFAF3E3)
                            PaperColor.DARK -> Color(0xFF1D222B)
                        }
                        val selected = state.paperColor == pc
                        Surface(
                            onClick = { vm.setPaperColor(pc) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                if (selected) 1.5.dp else 1.dp,
                                if (selected) MaterialTheme.colorScheme.primary else VgTheme.colors.border,
                            ),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clip(CircleShape)
                                        .background(swatch)
                                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                                )
                                Text(stringResource(paperColorLabelRes(pc)), style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.editor_background), style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Template.BACKGROUNDS.forEach { t ->
                        val selected = state.template == t
                        FilterChip(
                            selected = selected,
                            onClick = { vm.applyBackground(t) },
                            leadingIcon = {
                                VgPaperTemplateIcon(pattern = t.toVgPaperPattern(), active = selected, size = 16.dp)
                            },
                            label = { Text(templateLabelText(t)) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun LayersSideSheet(
    vm: EditorViewModel,
    state: EditorUiState,
    onDismiss: () -> Unit,
) {
    var newLayerName by remember { mutableStateOf("") }
    VgRightSideSheet(
        title = stringResource(R.string.editor_layers),
        onDismiss = onDismiss,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = newLayerName,
                onValueChange = { newLayerName = it },
                label = { Text(stringResource(R.string.editor_layer_new)) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = {
                    vm.createLayer(newLayerName)
                    newLayerName = ""
                },
            ) {
                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.editor_layer_add))
            }
        }
        Spacer(Modifier.height(10.dp))
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(state.layers, key = { it.id }) { layer ->
                val active = state.activeLayerId == layer.id
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (active) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else VgTheme.colors.tonal,
                    border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else VgTheme.colors.border),
                ) {
                    ListItem(
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        headlineContent = { Text(layer.name, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal) },
                        leadingContent = {
                            RadioButton(selected = active, onClick = { vm.setActiveLayer(layer.id) })
                        },
                        trailingContent = {
                            Row {
                                IconButton(onClick = { vm.setLayerVisible(layer.id, !layer.visible) }) {
                                    Icon(if (layer.visible) VgLineIcons.Eye else VgLineIcons.EyeOff, contentDescription = null, modifier = Modifier.size(19.dp))
                                }
                                IconButton(onClick = { vm.setLayerLocked(layer.id, !layer.locked) }) {
                                    Icon(if (layer.locked) VgLineIcons.Lock else VgLineIcons.Unlock, contentDescription = null, modifier = Modifier.size(19.dp))
                                }
                                IconButton(onClick = { vm.deleteLayer(layer.id) }) {
                                    Icon(VgLineIcons.Trash, contentDescription = null, modifier = Modifier.size(19.dp))
                                }
                            }
                        },
                    )
                }
            }
        }
        if (state.selection.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            FilledTonalButton(
                onClick = { state.activeLayerId?.let { vm.moveSelectionToLayer(it) } },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.editor_layer_move_selection))
            }
        }
    }
}

/**
 * Side Sheet Collegamenti tra note con navigazione multi-step integrata dentro lo stesso pannello
 * (Lista -> Scegli nota -> Scegli punto di arrivo + etichetta), senza dialoghi sovrapposti.
 */
@Composable
internal fun LinksSideSheet(
    vm: EditorViewModel,
    currentDocId: String,
    sourceObjectId: String?,
    onDismiss: () -> Unit,
    onOpenLink: (LinkInfo) -> Unit,
) {
    val links by vm.links.collectAsStateWithLifecycle()
    val backlinks by vm.backlinks.collectAsStateWithLifecycle()
    val documentsFlow = remember(vm) { vm.allDocuments() }
    val allDocumentsRaw by documentsFlow.collectAsState(initial = emptyList())
    val lockedIdsFlow = remember(vm) { vm.lockedDocumentIdsFlow() }
    val lockedIds by lockedIdsFlow.collectAsState(initial = emptySet())
    // Nasconde le note protette da biometria (eccetto la nota corrente già sbloccata)
    val documents = remember(allDocumentsRaw, lockedIds, currentDocId) {
        allDocumentsRaw.filter { it.id == currentDocId || it.id !in lockedIds }
    }
    val lockedNoteTitle = l10n("Nota protetta", "Locked note")
    val titles = remember(allDocumentsRaw, lockedIds, currentDocId, lockedNoteTitle) {
        allDocumentsRaw.associate { doc ->
            val safeTitle = if (doc.id != currentDocId && doc.id in lockedIds) lockedNoteTitle else doc.title
            doc.id to safeTitle
        }
    }
    var showCreatePicker by remember { mutableStateOf(false) }
    var editLink by remember { mutableStateOf<LinkInfo?>(null) }
    var customLabel by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    var targetObjects by remember { mutableStateOf<List<SceneObject>>(emptyList()) }
    var targetDocId by remember { mutableStateOf<String?>(null) }

    val inPartStep = targetDocId != null
    val inDocStep = !inPartStep && (showCreatePicker || editLink != null)

    val sheetTitle = when {
        inPartStep -> stringResource(R.string.editor_link_target_part)
        inDocStep -> stringResource(R.string.editor_link_pick)
        else -> stringResource(R.string.editor_links)
    }
    val sheetBack: (() -> Unit)? = when {
        inPartStep -> ({ targetDocId = null })
        inDocStep -> ({ showCreatePicker = false; editLink = null })
        else -> null
    }

    VgRightSideSheet(
        title = sheetTitle,
        onDismiss = onDismiss,
        onBack = sheetBack,
    ) {
        when {
            inPartStep -> {
                val chosenDocId = targetDocId!!
                val pdfPages = remember(targetObjects) {
                    targetObjects.filter { it.payload is ObjectPayload.PdfPagePayload }
                        .sortedBy { (it.payload as ObjectPayload.PdfPagePayload).pageIndex }
                }
                val textItems = remember(targetObjects) {
                    targetObjects.filter { it.payload is ObjectPayload.TextPayload }
                }
                val allBms by vm.allBookmarks.collectAsStateWithLifecycle()
                val targetBookmarks = remember(allBms, chosenDocId) {
                    allBms.filter { it.documentId == chosenDocId }
                }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize()) {
                    OutlinedTextField(
                        value = customLabel,
                        onValueChange = { customLabel = it },
                        label = { Text(stringResource(R.string.editor_link_label_optional)) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().testTag("link-label-input"),
                    )
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = VgTheme.colors.tonal,
                                border = BorderStroke(1.dp, VgTheme.colors.border),
                                modifier = Modifier.fillMaxWidth().clickable {
                                    val edit = editLink
                                    val resolvedLabel = customLabel.trim().ifBlank { titles[chosenDocId] }
                                    if (edit != null) {
                                        vm.updateLink(edit.id, chosenDocId, null, 0f, 0f, resolvedLabel)
                                    } else {
                                        vm.createLinkFromObject(sourceObjectId, chosenDocId, null, 0f, 0f, resolvedLabel)
                                    }
                                    targetDocId = null; showCreatePicker = false; editLink = null
                                },
                            ) {
                                ListItem(
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                    leadingContent = { Icon(VgLineIcons.FileText, null, tint = MaterialTheme.colorScheme.primary) },
                                    headlineContent = { Text(stringResource(R.string.editor_link_target_start), fontWeight = FontWeight.Medium) },
                                )
                            }
                        }
                        // Segnalibri salvati nella nota destinazione (zone esatte di qualsiasi tela!).
                        items(targetBookmarks, key = { "bm-${it.id}" }) { bm ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = VgTheme.colors.tonal,
                                border = BorderStroke(1.dp, VgTheme.colors.border),
                                modifier = Modifier.fillMaxWidth().clickable {
                                    val edit = editLink
                                    val defaultLabel = if (chosenDocId == currentDocId) {
                                        bm.title
                                    } else {
                                        "${titles[chosenDocId] ?: chosenDocId} · ${bm.title}"
                                    }
                                    val resolvedLabel = customLabel.trim().ifBlank { defaultLabel }
                                    if (edit != null) {
                                        vm.updateLink(edit.id, chosenDocId, null, bm.worldX, bm.worldY, resolvedLabel)
                                    } else {
                                        vm.createLinkFromObject(sourceObjectId, chosenDocId, null, bm.worldX, bm.worldY, resolvedLabel)
                                    }
                                    targetDocId = null; showCreatePicker = false; editLink = null
                                },
                            ) {
                                ListItem(
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                    leadingContent = { Icon(VgLineIcons.Bookmark, null, tint = Color(bm.colorArgb)) },
                                    headlineContent = { Text(bm.title, fontWeight = FontWeight.Medium) },
                                    supportingContent = {
                                        Text(
                                            if (bm.pageIndex != null) {
                                                l10n("Segnalibro · Pagina ${bm.pageIndex!! + 1}", "Bookmark · Page ${bm.pageIndex!! + 1}")
                                            } else {
                                                l10n("Segnalibro · Zona tela", "Bookmark · Canvas area")
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                        )
                                    },
                                )
                            }
                        }
                        items(textItems, key = { it.id }) { obj ->
                            val text = (obj.payload as ObjectPayload.TextPayload).text
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = VgTheme.colors.tonal,
                                border = BorderStroke(1.dp, VgTheme.colors.border),
                                modifier = Modifier.fillMaxWidth().clickable {
                                    val b = obj.transformedBounds()
                                    val cx = (b.minX + b.maxX) / 2f
                                    val cy = (b.minY + b.maxY) / 2f
                                    val edit = editLink
                                    val defaultLabel = if (chosenDocId == currentDocId) {
                                        text.take(32)
                                    } else {
                                        "${titles[chosenDocId] ?: chosenDocId} · ${text.take(24)}"
                                    }
                                    val resolvedLabel = customLabel.trim().ifBlank { defaultLabel }
                                    if (edit != null) {
                                        vm.updateLink(edit.id, chosenDocId, obj.id, cx, cy, resolvedLabel)
                                    } else {
                                        vm.createLinkFromObject(sourceObjectId, chosenDocId, obj.id, cx, cy, resolvedLabel)
                                    }
                                    targetDocId = null; showCreatePicker = false; editLink = null
                                },
                            ) {
                                ListItem(
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                    leadingContent = { Icon(VgLineIcons.Text, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                                    headlineContent = { Text(text.take(40)) },
                                )
                            }
                        }
                        items(pdfPages, key = { it.id }) { obj ->
                            val p = obj.payload as ObjectPayload.PdfPagePayload
                            val pageLabel = stringResource(R.string.editor_link_pdf_page, p.pageIndex + 1)
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = VgTheme.colors.tonal,
                                border = BorderStroke(1.dp, VgTheme.colors.border),
                                modifier = Modifier.fillMaxWidth().clickable {
                                    val cx = obj.transform.tx + p.width / 2f
                                    val cy = obj.transform.ty + p.height / 2f
                                    val edit = editLink
                                    val defaultLabel = if (chosenDocId == currentDocId) {
                                        pageLabel
                                    } else {
                                        "${titles[chosenDocId] ?: chosenDocId} · $pageLabel"
                                    }
                                    val resolvedLabel = customLabel.trim().ifBlank { defaultLabel }
                                    if (edit != null) {
                                        vm.updateLink(edit.id, chosenDocId, obj.id, cx, cy, resolvedLabel)
                                    } else {
                                        vm.createLinkFromObject(sourceObjectId, chosenDocId, obj.id, cx, cy, resolvedLabel)
                                    }
                                    targetDocId = null; showCreatePicker = false; editLink = null
                                },
                            ) {
                                ListItem(
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                    leadingContent = { Icon(VgLineIcons.FilePdf, null, tint = MaterialTheme.colorScheme.primary) },
                                    headlineContent = { Text(pageLabel) },
                                )
                            }
                        }
                    }
                }
            }

            inDocStep -> {
                val sortedDocs = remember(documents, currentDocId) {
                    val current = documents.filter { it.id == currentDocId }
                    val others = documents.filter { it.id != currentDocId }
                    current + others
                }
                if (sortedDocs.isEmpty()) {
                    Text(
                        stringResource(R.string.editor_link_no_docs),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(sortedDocs, key = { it.id }) { doc ->
                            val docTitle = if (doc.id == currentDocId) {
                                stringResource(R.string.editor_link_this_doc, doc.title)
                            } else {
                                doc.title
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = VgTheme.colors.tonal,
                                border = BorderStroke(1.dp, VgTheme.colors.border),
                                modifier = Modifier.fillMaxWidth().clickable {
                                    targetDocId = doc.id
                                    scope.launch { targetObjects = vm.documentObjects(doc.id) }
                                },
                            ) {
                                ListItem(
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                    leadingContent = { Icon(VgLineIcons.FileText, null, tint = MaterialTheme.colorScheme.primary) },
                                    headlineContent = { Text(docTitle, fontWeight = FontWeight.Medium) },
                                    trailingContent = { Icon(NoteBelleIcons.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                                )
                            }
                        }
                    }
                }
            }

            else -> {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FilledTonalButton(
                        onClick = {
                            customLabel = ""
                            showCreatePicker = true
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().testTag("link-create-btn"),
                    ) {
                        Text(stringResource(R.string.editor_link_create), fontWeight = FontWeight.SemiBold)
                    }

                    Text(
                        stringResource(R.string.editor_links_outgoing),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    if (links.isEmpty()) {
                        Text(
                            stringResource(R.string.editor_links_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f, fill = false).heightIn(max = 220.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            items(links, key = { it.id }) { link ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = VgTheme.colors.tonal,
                                    border = BorderStroke(1.dp, VgTheme.colors.border),
                                    modifier = Modifier.clickable { onOpenLink(link) },
                                ) {
                                    ListItem(
                                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                        headlineContent = { Text(link.label ?: titles[link.targetDocId] ?: link.targetDocId) },
                                        trailingContent = {
                                            Row {
                                                TextButton(onClick = { customLabel = link.label.orEmpty(); editLink = link }) {
                                                    Text(stringResource(R.string.editor_link_edit))
                                                }
                                                TextButton(onClick = { vm.deleteLink(link.id) }) {
                                                    Text(stringResource(R.string.selection_delete))
                                                }
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = VgTheme.colors.border)

                    Text(
                        stringResource(R.string.editor_backlinks),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    if (backlinks.isEmpty()) {
                        Text(
                            stringResource(R.string.editor_backlinks_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f, fill = false).heightIn(max = 200.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            items(backlinks, key = { it.id }) { link ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = VgTheme.colors.tonal,
                                    border = BorderStroke(1.dp, VgTheme.colors.border),
                                    modifier = Modifier.clickable {
                                        onOpenLink(
                                            link.copy(
                                                targetDocId = link.sourceDocId,
                                                targetObjectId = link.sourceObjectId,
                                                targetX = null,
                                                targetY = null,
                                            ),
                                        )
                                    },
                                ) {
                                    ListItem(
                                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                        headlineContent = { Text(titles[link.sourceDocId] ?: link.sourceDocId) },
                                        supportingContent = { Text(stringResource(R.string.editor_backlink_from)) },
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
internal fun ToolbarCustomizeSideSheet(
    state: EditorUiState,
    vm: EditorViewModel,
    onDismiss: () -> Unit,
) {
    val items = ToolbarConfigCodec.normalize(state.toolbarItems)
    val visibleCount = items.count { it.visible }
    VgRightSideSheet(
        title = stringResource(R.string.editor_toolbar_customize),
        onDismiss = onDismiss,
        footer = {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { vm.resetToolbarItems() }) {
                    Text(stringResource(R.string.editor_toolbar_reset))
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_close), fontWeight = FontWeight.SemiBold)
                }
            }
        },
    ) {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            items.forEachIndexed { index, item ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = { vm.moveToolbarItem(item.action, -1) },
                        enabled = index > 0,
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(NoteBelleIcons.ArrowUpward, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    IconButton(
                        onClick = { vm.moveToolbarItem(item.action, 1) },
                        enabled = index < items.lastIndex,
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(NoteBelleIcons.ArrowDownward, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(toolbarActionLabelResId(item.action)),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = item.visible,
                        enabled = !item.visible || visibleCount > 1,
                        onCheckedChange = { vm.setToolbarItemVisible(item.action, it) },
                    )
                }
            }
        }
    }
}

@Composable
internal fun VersionsSideSheet(
    vm: EditorViewModel,
    onDismiss: () -> Unit,
) {
    val versionsFlow = remember(vm) { vm.versions() }
    val versions by versionsFlow.collectAsState(initial = emptyList())
    VgRightSideSheet(
        title = stringResource(R.string.editor_versions),
        onDismiss = onDismiss,
    ) {
        FilledTonalButton(
            onClick = { vm.saveManualVersion(null) },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.editor_save_version), fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(10.dp))
        if (versions.isEmpty()) {
            Text(
                stringResource(R.string.editor_versions_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(versions, key = { it.id }) { version ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = VgTheme.colors.tonal,
                        border = BorderStroke(1.dp, VgTheme.colors.border),
                    ) {
                        ListItem(
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            headlineContent = { Text(version.label ?: formatVersionDateText(version.createdAt)) },
                            supportingContent = {
                                Text(
                                    stringResource(
                                        R.string.editor_version_info,
                                        version.objectCount,
                                        version.sizeBytes / 1024,
                                        if (version.isManual) stringResource(R.string.editor_version_manual) else stringResource(R.string.editor_version_auto),
                                    ),
                                )
                            },
                            trailingContent = {
                                Row {
                                    TextButton(onClick = { vm.showVersionPreview(version.id) }) {
                                        Text(stringResource(R.string.editor_preview))
                                    }
                                    TextButton(onClick = { vm.restoreVersion(version.id) }) {
                                        Text(stringResource(R.string.action_restore))
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun PenAdvancedSideSheet(
    state: EditorUiState,
    vm: EditorViewModel,
    onDismiss: () -> Unit,
) {
    VgRightSideSheet(
        title = stringResource(R.string.pen_advanced_title),
        onDismiss = onDismiss,
        footer = {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.pen_advanced_close), fontWeight = FontWeight.SemiBold)
                }
            }
        },
    ) {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            PenAdvancedSettingsPanel(
                pressureGamma = state.pressureGamma,
                onPressureGammaChange = { vm.setPressureGamma(it) },
                velocityFallback = state.velocityFallback,
                onVelocityFallbackChange = { vm.setVelocityFallback(it) },
                stylusPrimaryAction = state.stylusPrimaryAction,
                onStylusPrimaryActionChange = { vm.setStylusPrimaryAction(it) },
                stylusSecondaryAction = state.stylusSecondaryAction,
                onStylusSecondaryActionChange = { vm.setStylusSecondaryAction(it) },
                stylusPrimaryKeyCode = state.stylusPrimaryKeyCode,
                onStylusPrimaryKeyCodeChange = { vm.setStylusPrimaryKeyCode(it) },
                stylusSecondaryKeyCode = state.stylusSecondaryKeyCode,
                onStylusSecondaryKeyCodeChange = { vm.setStylusSecondaryKeyCode(it) },
                stylusHasPressure = state.stylusHasPressure,
                stylusHasTilt = state.stylusHasTilt,
                stylusHasButtons = state.stylusHasButtons,
                stabilizerStrength = state.stabilizerStrength,
                onStabilizerStrengthChange = { vm.setStabilizerStrength(it) },
                arcMenuActions = state.arcMenuActions,
                onArcMenuActionsChange = { vm.setArcMenuActions(it) },
                fingerDrawingEnabled = state.fingerDrawingEnabled,
                onFingerDrawingEnabledChange = { vm.setFingerDrawingEnabled(it) },
            )
        }
    }
}

/**
 * Side Sheet Segnalibri visivi (intra-pagina e cross-nota, stile CollaNote potenziato — Fase 2).
 */
@Composable
internal fun BookmarksSideSheet(
    vm: EditorViewModel,
    currentDocId: String,
    onDismiss: () -> Unit,
    onJumpCrossNote: (docId: String, x: Float, y: Float) -> Unit,
) {
    val docBookmarks by vm.bookmarks.collectAsStateWithLifecycle()
    val allBookmarksRaw by vm.allBookmarks.collectAsStateWithLifecycle()
    val editorState by vm.uiState.collectAsStateWithLifecycle()
    val docsFlow = remember(vm) { vm.allDocuments() }
    val docs by docsFlow.collectAsState(initial = emptyList())
    val lockedIdsFlow = remember(vm) { vm.lockedDocumentIdsFlow() }
    val lockedIds by lockedIdsFlow.collectAsState(initial = emptySet())
    val allBookmarks = remember(allBookmarksRaw, lockedIds, currentDocId) {
        allBookmarksRaw.filter { it.documentId == currentDocId || it.documentId !in lockedIds }
    }
    val lockedDocTitle = l10n("Nota protetta", "Locked note")
    val docTitles = remember(docs, lockedIds, currentDocId, lockedDocTitle) {
        docs.associate { doc ->
            doc.id to if (doc.id != currentDocId && doc.id in lockedIds) lockedDocTitle else doc.title
        }
    }
    var activeTab by remember { mutableStateOf(0) } // 0 = Questa nota, 1 = Tutte le note
    val pageShortPrefix = l10n("Pag.", "Page")
    val bookmarkPrefix = l10n("Segnalibro", "Bookmark")
    val suggestedBookmarkTitle = remember(docBookmarks.size, pageShortPrefix, bookmarkPrefix) {
        vm.currentPageDisplay()?.let { (cur, _) -> "$pageShortPrefix $cur" } ?: "$bookmarkPrefix #${docBookmarks.size + 1}"
    }
    var newTitle by remember(suggestedBookmarkTitle) { mutableStateOf(suggestedBookmarkTitle) }
    var selectedColor by remember { mutableStateOf(com.notebelle.core.model.Bookmark.DEFAULT_COLOR) }
    val presetImportant = l10n("Importante", "Important")
    val presetExam = l10n("Esame", "Exam")
    val presetReview = l10n("Da rivedere", "Review")
    val presetFormula = l10n("Formula", "Formula")
    val quickPresets = remember(suggestedBookmarkTitle, presetImportant, presetExam, presetReview, presetFormula) {
        listOf(suggestedBookmarkTitle, presetImportant, presetExam, presetReview, presetFormula).distinct()
    }

    val displayed = if (activeTab == 0) docBookmarks else allBookmarks

    VgRightSideSheet(
        title = stringResource(R.string.editor_bookmarks),
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Opzione rapida per mostrare/nascondere segnalibri visivi (barra destra + bandierine sul foglio)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = VgTheme.colors.tonal,
                border = BorderStroke(1.dp, VgTheme.colors.border),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = l10n("Mostra segnalibri visivi", "Show visual bookmarks"),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = l10n(
                                "Linguette sul bordo destro e bandierine sul foglio",
                                "Right-edge tabs and on-page bookmark flags",
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = editorState.visualBookmarksVisible,
                        onCheckedChange = { vm.setVisualBookmarksVisible(it) },
                        modifier = Modifier.testTag("bookmark-visual-toggle"),
                    )
                }
            }

            // Creazione 1-tap della vista attuale
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = VgTheme.colors.tonal,
                border = BorderStroke(1.dp, VgTheme.colors.border),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Chip 1-tap con etichette pre-scritte per creare segnalibri al volo
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        quickPresets.forEach { preset ->
                            Surface(
                                onClick = {
                                    vm.addBookmarkAtCurrentView(preset, selectedColor)
                                },
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                            ) {
                                Text(
                                    text = "+ $preset",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = newTitle,
                        onValueChange = { newTitle = it },
                        label = { Text(stringResource(R.string.bookmark_title_hint)) },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().testTag("bookmark-title-input"),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            com.notebelle.core.model.Bookmark.PALETTE.forEach { argb ->
                                val picked = selectedColor == argb
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(Color(argb))
                                        .border(
                                            if (picked) 2.5.dp else 1.dp,
                                            if (picked) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                            CircleShape,
                                        )
                                        .clickable { selectedColor = argb },
                                )
                            }
                        }
                        FilledTonalButton(
                            onClick = {
                                vm.addBookmarkAtCurrentView(newTitle, selectedColor)
                                newTitle = ""
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("bookmark-add-btn"),
                        ) {
                            Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.bookmark_add_current), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            // Tab: Questa nota vs Tutte le note
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = activeTab == 0,
                    onClick = { activeTab = 0 },
                    label = { Text("${stringResource(R.string.bookmark_tab_this_note)} (${docBookmarks.size})") },
                    modifier = Modifier.testTag("bookmark-tab-note"),
                )
                FilterChip(
                    selected = activeTab == 1,
                    onClick = { activeTab = 1 },
                    label = { Text("${stringResource(R.string.bookmark_tab_all_notes)} (${allBookmarks.size})") },
                    modifier = Modifier.testTag("bookmark-tab-all"),
                )
            }

            if (displayed.isEmpty()) {
                Text(
                    text = stringResource(if (activeTab == 0) R.string.bookmark_empty_note else R.string.bookmark_empty_all),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(displayed, key = { it.id }) { bm ->
                        val docName = docTitles[bm.documentId]
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = VgTheme.colors.tonal,
                            border = BorderStroke(1.dp, VgTheme.colors.border),
                            modifier = Modifier.fillMaxWidth().clickable {
                                if (bm.documentId == currentDocId) {
                                    vm.jumpToBookmark(bm)
                                } else {
                                    onJumpCrossNote(bm.documentId, bm.worldX, bm.worldY)
                                }
                                onDismiss()
                            },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(width = 4.dp, height = 30.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(Color(bm.colorArgb)),
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = bm.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    val sub = buildString {
                                        if (activeTab == 1 && !docName.isNullOrBlank()) {
                                            append(docName)
                                            append(" · ")
                                        }
                                        if (bm.pageIndex != null) {
                                            append("Pag. ${bm.pageIndex!! + 1}")
                                        } else {
                                            append("Zona (${bm.worldX.toInt()}, ${bm.worldY.toInt()})")
                                        }
                                        append(" · ${(bm.zoom * 100).toInt()}%")
                                    }
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        vm.placeBookmarkPinOnSheet(bm)
                                        onDismiss()
                                    },
                                    modifier = Modifier.size(32.dp).testTag("bookmark-pin-btn"),
                                ) {
                                    Icon(
                                        VgLineIcons.Bookmark,
                                        contentDescription = stringResource(R.string.bookmark_pin_to_sheet),
                                        tint = Color(bm.colorArgb),
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                IconButton(
                                    onClick = { vm.deleteBookmark(bm.id) },
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Icon(
                                        VgLineIcons.Trash,
                                        contentDescription = stringResource(R.string.selection_delete),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(17.dp),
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
internal fun PdfTocSideSheet(
    vm: EditorViewModel,
    onDismiss: () -> Unit,
) {
    var entries by remember { mutableStateOf<List<PdfDocumentHandle.TocEntry>?>(null) }
    LaunchedEffect(Unit) {
        entries = withContext(Dispatchers.IO) { vm.pdfToc() }
    }
    VgRightSideSheet(
        title = stringResource(R.string.pdf_toc_title),
        onDismiss = onDismiss,
    ) {
        val list = entries
        if (list.isNullOrEmpty()) {
            Text(
                stringResource(R.string.pdf_toc_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(list) { e ->
                    Surface(
                        onClick = { vm.jumpToPdfPage(e.pageIndex); onDismiss() },
                        shape = RoundedCornerShape(10.dp),
                        color = Color.Transparent,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = (e.level.coerceAtMost(4) * 14).dp, top = 8.dp, bottom = 8.dp, end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = e.title,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "p.${e.pageIndex + 1}",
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

@Composable
internal fun PdfLinksSideSheet(
    vm: EditorViewModel,
    onDismiss: () -> Unit,
) {
    var links by remember { mutableStateOf<List<Pair<Int, PdfDocumentHandle.PdfLink>>?>(null) }
    LaunchedEffect(Unit) {
        links = withContext(Dispatchers.IO) { vm.pdfLinks() }
    }
    val context = LocalContext.current
    VgRightSideSheet(
        title = stringResource(R.string.pdf_links_title),
        onDismiss = onDismiss,
    ) {
        val list = links
        if (list.isNullOrEmpty()) {
            Text(
                stringResource(R.string.pdf_links_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(list) { (page, link) ->
                    Surface(
                        onClick = {
                            val tp = link.targetPage
                            if (tp != null) {
                                vm.jumpToPdfPage(tp)
                                onDismiss()
                            } else if (link.url != null) {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link.url)))
                                }
                                onDismiss()
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = VgTheme.colors.tonal,
                        border = BorderStroke(1.dp, VgTheme.colors.border),
                    ) {
                        Text(
                            text = "p.${page + 1} · " + (link.url ?: "→ pagina ${(link.targetPage ?: 0) + 1}"),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetSectionHeader(label: String) {
    Text(
        text = label.uppercase(java.util.Locale.ITALIAN),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 14.dp, bottom = 6.dp, start = 6.dp),
    )
}

/**
 * Pannello unico Esportazione & Stampa (C.2):
 * formato (PDF / PNG / .nbdoc / Stampa), nome file, qualità PDF (Vettoriale default / Immagine),
 * sfondo carta, selezione pagine (solo note a pagine), Salva sul dispositivo + Condividi.
 */
internal enum class ExportFormatTab { PDF, PNG, NBDOC, PRINT }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ExportSideSheet(
    busy: Boolean,
    initialFileName: String,
    isInfiniteCanvas: Boolean,
    totalPages: Int,
    currentPageIndex: Int,
    onDismiss: () -> Unit,
    onSavePdf: (fileName: String, options: com.notebelle.export.PdfExportOptions) -> Unit,
    onSavePng: (fileName: String, includeBackground: Boolean, pages: Set<Int>?) -> Unit,
    onSaveNbDoc: (fileName: String) -> Unit,
    onShare: (format: String, fileName: String, options: com.notebelle.export.PdfExportOptions) -> Unit,
    onPrint: () -> Unit,
) {
    var format by remember { mutableStateOf(ExportFormatTab.PDF) }
    var fileName by remember(initialFileName) {
        mutableStateOf(initialFileName.ifBlank { "VGnotes" })
    }
    var pdfQuality by remember { mutableStateOf(com.notebelle.export.PdfExportQuality.VECTOR) }
    var includeBackground by remember { mutableStateOf(true) }
    // 0 = tutte, 1 = pagina corrente, 2 = seleziona pagine
    var pageRangeMode by remember { mutableStateOf(0) }
    var customPages by remember(totalPages, currentPageIndex) {
        mutableStateOf(setOf(currentPageIndex.coerceIn(0, (totalPages - 1).coerceAtLeast(0))))
    }

    val resolvedSelectedPages: Set<Int>? = if (isInfiniteCanvas || totalPages <= 1) {
        null
    } else {
        when (pageRangeMode) {
            1 -> setOf(currentPageIndex.coerceIn(0, totalPages - 1))
            2 -> customPages.ifEmpty { setOf(currentPageIndex.coerceIn(0, totalPages - 1)) }
            else -> null
        }
    }
    val currentPdfOptions = com.notebelle.export.PdfExportOptions(
        quality = pdfQuality,
        includeBackground = includeBackground,
        selectedPageIndices = resolvedSelectedPages,
    )
    val sanitizedName = fileName.trim().ifBlank { "VGnotes" }.replace(Regex("[^a-zA-Z0-9._ -]"), "_")

    VgRightSideSheet(
        title = stringResource(R.string.editor_export),
        onDismiss = onDismiss,
        footer = {
            if (format == ExportFormatTab.PRINT) {
                FilledTonalButton(
                    onClick = { onDismiss(); onPrint() },
                    enabled = !busy,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("export-print"),
                ) {
                    Icon(VgLineIcons.Printer, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.export_print), fontWeight = FontWeight.SemiBold)
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    androidx.compose.material3.OutlinedButton(
                        onClick = {
                            onDismiss()
                            val fmt = when (format) {
                                ExportFormatTab.PNG -> "PNG"
                                ExportFormatTab.NBDOC -> "NBDOC"
                                else -> "PDF"
                            }
                            onShare(fmt, sanitizedName, currentPdfOptions)
                        },
                        enabled = !busy,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).testTag("export-share-btn"),
                    ) {
                        Icon(VgLineIcons.ShareExport, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.export_share))
                    }
                    FilledTonalButton(
                        onClick = {
                            onDismiss()
                            when (format) {
                                ExportFormatTab.PDF -> onSavePdf(sanitizedName, currentPdfOptions)
                                ExportFormatTab.PNG -> onSavePng(sanitizedName, includeBackground, resolvedSelectedPages)
                                ExportFormatTab.NBDOC -> onSaveNbDoc(sanitizedName)
                                ExportFormatTab.PRINT -> onPrint()
                            }
                        },
                        enabled = !busy,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1.2f).testTag("export-save-btn"),
                    ) {
                        Text(stringResource(R.string.export_save_device), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (busy) {
                androidx.compose.material3.LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            // 1. Selettore formato unificato
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.export_format_label), style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(
                        ExportFormatTab.PDF to "PDF",
                        ExportFormatTab.PNG to "PNG",
                        ExportFormatTab.NBDOC to ".vgdoc",
                        ExportFormatTab.PRINT to "Stampa",
                    ).forEach { (tab, label) ->
                        FilterChip(
                            selected = format == tab,
                            onClick = { format = tab },
                            label = { Text(label) },
                            modifier = Modifier.testTag("export-tab-${tab.name}"),
                        )
                    }
                }
            }

            if (format != ExportFormatTab.PRINT) {
                OutlinedTextField(
                    value = fileName,
                    onValueChange = { fileName = it },
                    label = { Text(stringResource(R.string.export_filename_label)) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("export-filename"),
                )
            }

            // 2. Toggle qualità PDF: ON = alta qualità (vettoriale se ammesso, altrimenti immagine 250 DPI);
            //    OFF = qualità standard (immagine 150 DPI più compatta).
            if (format == ExportFormatTab.PDF) {
                val highQuality = pdfQuality != com.notebelle.export.PdfExportQuality.IMAGE_STANDARD
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = VgTheme.colors.tonal,
                    border = BorderStroke(1.dp, VgTheme.colors.border),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.export_pdf_high_quality_toggle),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(
                                    if (highQuality) R.string.export_quality_high_auto_hint
                                    else R.string.export_quality_standard_hint,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = highQuality,
                            onCheckedChange = { enabled ->
                                pdfQuality = if (enabled) {
                                    com.notebelle.export.PdfExportQuality.VECTOR
                                } else {
                                    com.notebelle.export.PdfExportQuality.IMAGE_STANDARD
                                }
                            },
                            modifier = Modifier.testTag("export-pdf-quality-toggle"),
                        )
                    }
                }
            }

            // 3. Toggle sfondo / pattern carta (PDF e PNG)
            if (format == ExportFormatTab.PDF || format == ExportFormatTab.PNG) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.export_include_background),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = includeBackground,
                        onCheckedChange = { includeBackground = it },
                        modifier = Modifier.testTag("export-include-bg"),
                    )
                }
            }

            // 4. Gestione pagine: canvas infinito (pagina unica continua) vs note a pagine (selezione pagine)
            if (format == ExportFormatTab.PDF || format == ExportFormatTab.PNG) {
                if (isInfiniteCanvas) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = VgTheme.colors.tonal,
                        border = BorderStroke(1.dp, VgTheme.colors.border),
                    ) {
                        Text(
                            text = stringResource(R.string.export_infinite_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                } else if (totalPages > 1) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.export_pages_label), style = MaterialTheme.typography.labelLarge)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            FilterChip(
                                selected = pageRangeMode == 0,
                                onClick = { pageRangeMode = 0 },
                                label = { Text(stringResource(R.string.export_pages_all, totalPages)) },
                            )
                            FilterChip(
                                selected = pageRangeMode == 1,
                                onClick = { pageRangeMode = 1 },
                                label = { Text(stringResource(R.string.export_pages_current, currentPageIndex + 1)) },
                            )
                            FilterChip(
                                selected = pageRangeMode == 2,
                                onClick = { pageRangeMode = 2 },
                                label = { Text(stringResource(R.string.export_pages_custom)) },
                            )
                        }
                        if (pageRangeMode == 2) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                for (i in 0 until totalPages) {
                                    val picked = i in customPages
                                    FilterChip(
                                        selected = picked,
                                        onClick = {
                                            customPages = if (picked && customPages.size > 1) customPages - i else customPages + i
                                        },
                                        label = { Text("${i + 1}") },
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
private fun SheetMenuRow(
    icon: ImageVector,
    label: String,
    description: String? = null,
    destructive: Boolean = false,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val fg = when {
        !enabled -> MaterialTheme.colorScheme.outline
        destructive -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurface
    }
    val iconTint = when {
        !enabled -> MaterialTheme.colorScheme.outline
        destructive -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = fg)
            if (description != null) {
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun Template.toVgPaperPattern(): VgPaperPattern = when (this) {
    Template.BLANK -> VgPaperPattern.BLANK
    Template.RULED -> VgPaperPattern.RULED
    Template.GRID -> VgPaperPattern.GRID
    Template.DOTS -> VgPaperPattern.DOTS
    Template.CORNELL -> VgPaperPattern.CORNELL
    Template.WIDE_SHEET -> VgPaperPattern.WIDE_SHEET
    else -> VgPaperPattern.BLANK
}

@Composable
private fun templateLabelText(template: Template): String = when (template) {
    Template.BLANK -> stringResource(R.string.template_blank)
    Template.RULED -> stringResource(R.string.template_ruled)
    Template.GRID -> stringResource(R.string.template_grid)
    Template.DOTS -> stringResource(R.string.template_dots)
    Template.CORNELL -> stringResource(R.string.template_cornell)
    Template.TIMELINE -> stringResource(R.string.template_timeline)
    Template.MINDMAP -> stringResource(R.string.template_mindmap)
    Template.TABLE -> stringResource(R.string.template_table)
    Template.WIDE_SHEET -> stringResource(R.string.template_wide_sheet)
    Template.ISOMETRIC -> stringResource(R.string.template_isometric)
    Template.STAFF -> stringResource(R.string.template_staff)
    Template.PLANNER_DAILY -> stringResource(R.string.template_planner_daily)
    Template.PLANNER_WEEKLY -> stringResource(R.string.template_planner_weekly)
    Template.PLANNER_MONTHLY -> stringResource(R.string.template_planner_monthly)
}

private fun paperColorLabelRes(color: PaperColor): Int = when (color) {
    PaperColor.WHITE -> R.string.paper_white
    PaperColor.BEIGE -> R.string.paper_beige
    PaperColor.DARK -> R.string.paper_dark
}

private fun pageLayoutLabelRes(mode: PageLayoutMode): Int = when (mode) {
    PageLayoutMode.VERTICAL -> R.string.page_layout_vertical
    PageLayoutMode.GRID -> R.string.page_layout_grid
}

@Composable
private fun placementLabelText(p: ToolbarPlacement): String = when (p) {
    ToolbarPlacement.TOP -> stringResource(R.string.placement_top)
    ToolbarPlacement.BOTTOM -> stringResource(R.string.placement_bottom)
    ToolbarPlacement.LEFT -> stringResource(R.string.placement_left)
    ToolbarPlacement.RIGHT -> stringResource(R.string.placement_right)
}

private fun toolbarActionLabelResId(action: ToolbarAction): Int = when (action) {
    ToolbarAction.PEN -> R.string.tool_pen
    ToolbarAction.PENCIL -> R.string.tool_pencil
    ToolbarAction.HIGHLIGHTER -> R.string.tool_highlighter
    ToolbarAction.ERASER -> R.string.tool_eraser
    ToolbarAction.SELECT -> R.string.tool_select
    ToolbarAction.TEXT -> R.string.tool_text
    ToolbarAction.IMAGE -> R.string.tool_image
    ToolbarAction.IMPORT_PDF -> R.string.tool_import_pdf
    ToolbarAction.SHAPE -> R.string.tool_shape
    ToolbarAction.RULER -> R.string.tool_ruler
    ToolbarAction.LASER -> R.string.tool_laser
    ToolbarAction.TAPE -> R.string.tool_tape
    ToolbarAction.PEN_BOX -> R.string.pen_box_toggle
    ToolbarAction.AI_STUDIO -> R.string.tool_ai_studio
    ToolbarAction.UNDO -> R.string.editor_undo
    ToolbarAction.REDO -> R.string.editor_redo
}

private fun formatVersionDateText(millis: Long): String =
    java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.ITALIAN).format(java.util.Date(millis))
