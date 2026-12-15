package com.notebelle.feature.home

import androidx.activity.compose.ReportDrawnWhen
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.launch
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.notebelle.core.designsystem.icons.NoteBelleIcons
import com.notebelle.core.designsystem.icons.VgCanvasTypeIllustration
import com.notebelle.core.designsystem.icons.VgLineIcons
import com.notebelle.core.designsystem.icons.VgLogoMark
import com.notebelle.core.designsystem.icons.VgPaperPattern
import com.notebelle.core.designsystem.icons.VgPaperTemplateIcon
import com.notebelle.core.designsystem.locale.l10n
import com.notebelle.core.designsystem.theme.LocalNoteBelleDarkTheme
import com.notebelle.core.designsystem.theme.NotebookSpinePalette
import com.notebelle.core.designsystem.theme.VgTheme
import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.DocumentMeta
import com.notebelle.core.model.Notebook
import com.notebelle.core.model.PageLayoutMode
import com.notebelle.core.model.PaperColor
import com.notebelle.core.model.Tag
import com.notebelle.core.model.TargetType
import com.notebelle.core.model.Template
import com.notebelle.core.model.TrashItem
import com.notebelle.core.model.l10nText
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class TextDialogState(
    val title: String,
    val initial: String,
    val onConfirm: (String) -> Unit,
)

@Composable
fun HomeRoute(
    onOpenDocument: (String) -> Unit,
    onOpenDocumentWithPdf: (documentId: String, pdfUri: String) -> Unit = { docId, _ -> onOpenDocument(docId) },
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onRequestBiometricAuth: (title: String, subtitle: String, onSuccess: () -> Unit) -> Unit = { _, _, ok -> ok() },
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    HomeScreen(state, viewModel, onOpenDocument, onOpenDocumentWithPdf, onOpenSearch, onOpenSettings, onRequestBiometricAuth)
}

@Composable
fun HomeScreen(
    state: HomeUiState,
    vm: HomeViewModel,
    onOpenDocument: (String) -> Unit,
    onOpenDocumentWithPdf: (documentId: String, pdfUri: String) -> Unit = { docId, _ -> onOpenDocument(docId) },
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onRequestBiometricAuth: (title: String, subtitle: String, onSuccess: () -> Unit) -> Unit = { _, _, ok -> ok() },
) {
    var textDialog by remember { mutableStateOf<TextDialogState?>(null) }
    var newDocumentDialog by remember { mutableStateOf(false) }
    var tagDialogDocument by remember { mutableStateOf<DocumentMeta?>(null) }
    var moveDialogDocument by remember { mutableStateOf<DocumentMeta?>(null) }
    var coverDialogDocument by remember { mutableStateOf<DocumentMeta?>(null) }
    var importSummaryDialog by remember { mutableStateOf<HomeImportSummary?>(null) }
    val screenWidthDp = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
    var sidebarCollapsed by remember { mutableStateOf(screenWidthDp < 700) }
    androidx.compose.runtime.LaunchedEffect(screenWidthDp) {
        if (screenWidthDp < 700) {
            sidebarCollapsed = true
        }
    }

    val externalImportContext = androidx.compose.ui.platform.LocalContext.current
    val importExternalLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            val insideNb = state.section == HomeSection.NOTEBOOKS && state.selectedNotebookId != null
            val fallbackTitle = queryDisplayNameWithoutExt(externalImportContext, uri)
            vm.importExternalNoteFile(
                uri = uri,
                fallbackTitle = fallbackTitle,
                targetNotebookId = if (insideNb) state.selectedNotebookId else null,
            ) { summary ->
                importSummaryDialog = summary
            }
        }
    }

    ReportDrawnWhen { state.hasLoaded }

    val baseDocuments = when (state.section) {
        HomeSection.ALL -> state.allDocuments
        HomeSection.NOTEBOOKS -> state.documents
        HomeSection.FAVORITES -> state.favoriteDocuments
        HomeSection.RECENTS -> state.recentDocuments
        HomeSection.TAGS -> state.tagDocuments
        HomeSection.TRASH -> emptyList()
    }
    val visibleDocuments = remember(baseDocuments, state.docFilter) {
        when (state.docFilter) {
            HomeDocFilter.ALL -> baseDocuments
            HomeDocFilter.PAGED -> baseDocuments.filter { it.canvasType == CanvasType.PAGED }
            HomeDocFilter.INFINITE -> baseDocuments.filter { it.canvasType == CanvasType.INFINITE }
        }
    }

    val activeNotebook = state.notebooks.find { it.id == state.selectedNotebookId }
    val activeTag = state.tags.find { it.id == state.selectedTagId }

    val headerTitle = when (state.section) {
        HomeSection.ALL -> stringResource(R.string.title_all_notes)
        HomeSection.NOTEBOOKS -> activeNotebook?.title ?: stringResource(R.string.title_notebooks)
        HomeSection.FAVORITES -> stringResource(R.string.title_favorites)
        HomeSection.RECENTS -> stringResource(R.string.title_recents)
        HomeSection.TAGS -> activeTag?.let { "#${it.name}" } ?: stringResource(R.string.title_tags)
        HomeSection.TRASH -> stringResource(R.string.title_trash)
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            VgHomeSidebar(
                state = state,
                collapsed = sidebarCollapsed,
                onToggleCollapse = { sidebarCollapsed = !sidebarCollapsed },
                onSelectSection = { vm.selectSection(it) },
                onSelectNotebook = { vm.selectNotebook(it) },
                onNewNotebook = {
                    textDialog = TextDialogState(l10nText(it = "Nuovo notebook", en = "New notebook"), "") { vm.createNotebook(it) }
                },
                onRenameNotebook = { nb ->
                    if (nb.isLocked) {
                        onRequestBiometricAuth(
                            l10nText(it = "Sblocca quaderno", en = "Unlock notebook"),
                            l10nText(it = "Autenticati per rinominare «${nb.title}»", en = "Authenticate to rename «${nb.title}»"),
                        ) {
                            textDialog = TextDialogState(nb.title, nb.title) { vm.renameNotebook(nb.id, it) }
                        }
                    } else {
                        textDialog = TextDialogState(nb.title, nb.title) { vm.renameNotebook(nb.id, it) }
                    }
                },
                onToggleLockNotebook = { nb ->
                    if (nb.isLocked) {
                        onRequestBiometricAuth(
                            l10nText(it = "Rimuovi blocco quaderno", en = "Remove notebook lock"),
                            l10nText(it = "Autenticati per sbloccare «${nb.title}»", en = "Authenticate to unlock «${nb.title}»"),
                        ) {
                            vm.setNotebookLocked(nb.id, false)
                        }
                    } else {
                        onRequestBiometricAuth(
                            l10nText(it = "Blocca quaderno", en = "Lock notebook"),
                            l10nText(it = "Conferma per proteggere «${nb.title}» con biometria o PIN", en = "Confirm to protect «${nb.title}» with biometrics or PIN"),
                        ) {
                            vm.setNotebookLocked(nb.id, true)
                        }
                    }
                },
                onMoveNotebook = { id, delta -> vm.moveNotebook(id, delta) },
                onDeleteNotebook = { nb ->
                    if (nb.isLocked) {
                        onRequestBiometricAuth(
                            l10nText(it = "Elimina quaderno bloccato", en = "Delete locked notebook"),
                            l10nText(it = "Autenticati per spostare «${nb.title}» nel cestino", en = "Authenticate to move «${nb.title}» to trash"),
                        ) {
                            vm.deleteNotebook(nb.id)
                        }
                    } else {
                        vm.deleteNotebook(nb.id)
                    }
                },
                onSelectTag = { vm.selectTag(it) },
                onNewTag = {
                    textDialog = TextDialogState(l10nText(it = "Nuovo tag", en = "New tag"), "") { vm.createTag(it) }
                },
                onDeleteTag = { vm.deleteTag(it) },
                onOpenSettings = onOpenSettings,
            )

            // Divisore verticale sottile Digital Stationery
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(1.dp)
                    .background(VgTheme.colors.border),
            )

            // Area principale documenti
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .statusBarsPadding(),
            ) {
                VgHomeTopBar(
                    title = headerTitle,
                    subtitleCount = if (state.section == HomeSection.TRASH) state.trash.size else visibleDocuments.size,
                    showFilters = state.section != HomeSection.TRASH,
                    activeFilter = state.docFilter,
                    onFilterChange = { vm.setDocFilter(it) },
                    onOpenSearch = onOpenSearch,
                    onImportExternal = { importExternalLauncher.launch(arrayOf("*/*")) },
                )

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    if (state.section == HomeSection.TRASH) {
                        TrashContent(state = state, vm = vm)
                    } else {
                        val emptyText = when (state.section) {
                            HomeSection.ALL -> stringResource(R.string.home_all_empty)
                            HomeSection.NOTEBOOKS -> if (state.notebooks.isEmpty()) {
                                stringResource(R.string.home_select_notebook)
                            } else {
                                stringResource(R.string.home_documents_empty)
                            }
                            HomeSection.FAVORITES -> stringResource(R.string.home_favorites_empty)
                            HomeSection.RECENTS -> stringResource(R.string.home_recents_empty)
                            HomeSection.TAGS -> stringResource(R.string.home_tag_documents_empty)
                            HomeSection.TRASH -> stringResource(R.string.home_trash_empty)
                        }
                        DocumentGrid(
                            documents = visibleDocuments,
                            favoriteIds = state.favoriteIds,
                            notebookBySectionId = state.notebookBySectionId,
                            notebooks = state.notebooks,
                            showNotebookBadge = state.section != HomeSection.NOTEBOOKS,
                            vm = vm,
                            onOpenDocument = { doc, effectivelyLocked ->
                                if (effectivelyLocked) {
                                    onRequestBiometricAuth(
                                        l10nText(it = "Sblocca nota", en = "Unlock note"),
                                        l10nText(it = "Autenticati per aprire «${doc.title}»", en = "Authenticate to open «${doc.title}»"),
                                    ) {
                                        onOpenDocument(doc.id)
                                    }
                                } else {
                                    onOpenDocument(doc.id)
                                }
                            },
                            onRenameDocument = { doc, effectivelyLocked ->
                                val run = { textDialog = TextDialogState(doc.title, doc.title) { vm.renameDocument(doc.id, it) } }
                                if (effectivelyLocked) {
                                    onRequestBiometricAuth(
                                        l10nText(it = "Nota bloccata", en = "Locked note"),
                                        l10nText(it = "Autenticati per rinominare «${doc.title}»", en = "Authenticate to rename «${doc.title}»"),
                                        run,
                                    )
                                } else run()
                            },
                            onTagsDocument = { doc, effectivelyLocked ->
                                if (effectivelyLocked) {
                                    onRequestBiometricAuth(
                                        l10nText(it = "Nota bloccata", en = "Locked note"),
                                        l10nText(it = "Autenticati per gestire i tag di «${doc.title}»", en = "Authenticate to manage tags for «${doc.title}»"),
                                    ) {
                                        tagDialogDocument = doc
                                    }
                                } else {
                                    tagDialogDocument = doc
                                }
                            },
                            onCoverDocument = { doc, effectivelyLocked ->
                                if (effectivelyLocked) {
                                    onRequestBiometricAuth(
                                        l10nText(it = "Nota bloccata", en = "Locked note"),
                                        l10nText(it = "Autenticati per cambiare la copertina di «${doc.title}»", en = "Authenticate to change the cover of «${doc.title}»"),
                                    ) {
                                        coverDialogDocument = doc
                                    }
                                } else {
                                    coverDialogDocument = doc
                                }
                            },
                            onMoveDocument = { doc, effectivelyLocked ->
                                if (effectivelyLocked) {
                                    onRequestBiometricAuth(
                                        l10nText(it = "Nota bloccata", en = "Locked note"),
                                        l10nText(it = "Autenticati per spostare «${doc.title}»", en = "Authenticate to move «${doc.title}»"),
                                    ) {
                                        moveDialogDocument = doc
                                    }
                                } else {
                                    moveDialogDocument = doc
                                }
                            },
                            onToggleLockDocument = { doc ->
                                if (doc.isLocked) {
                                    onRequestBiometricAuth(
                                        l10nText(it = "Rimuovi blocco nota", en = "Remove note lock"),
                                        l10nText(it = "Autenticati per rimuovere la protezione da «${doc.title}»", en = "Authenticate to remove protection from «${doc.title}»"),
                                    ) {
                                        vm.setDocumentLocked(doc.id, false)
                                    }
                                } else {
                                    onRequestBiometricAuth(
                                        l10nText(it = "Blocca nota", en = "Lock note"),
                                        l10nText(it = "Conferma per proteggere «${doc.title}» con biometria o PIN", en = "Confirm to protect «${doc.title}» with biometrics or PIN"),
                                    ) {
                                        vm.setDocumentLocked(doc.id, true)
                                    }
                                }
                            },
                            onDeleteDocument = { doc, effectivelyLocked ->
                                if (effectivelyLocked) {
                                    onRequestBiometricAuth(
                                        l10nText(it = "Elimina nota bloccata", en = "Delete locked note"),
                                        l10nText(it = "Autenticati per spostare «${doc.title}» nel cestino", en = "Authenticate to move «${doc.title}» to trash"),
                                    ) {
                                        vm.deleteDocument(doc.id)
                                    }
                                } else {
                                    vm.deleteDocument(doc.id)
                                }
                            },
                            emptyText = emptyText,
                        )
                    }

                    if (state.section != HomeSection.TRASH) {
                        val importPdfContext = androidx.compose.ui.platform.LocalContext.current
                        val importScope = androidx.compose.runtime.rememberCoroutineScope()
                        val insideNotebook = state.section == HomeSection.NOTEBOOKS && state.selectedNotebookId != null
                        var pptxProgressText by remember { mutableStateOf<String?>(null) }
                        var pptxErrorText by remember { mutableStateOf<String?>(null) }
                        val importPdfLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                            contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
                        ) { uri ->
                            if (uri != null) {
                                runCatching {
                                    importPdfContext.contentResolver.takePersistableUriPermission(
                                        uri,
                                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
                                    )
                                }
                                val title = queryDisplayNameWithoutExt(importPdfContext, uri)
                                val targetNb = if (insideNotebook) state.selectedNotebookId else null
                                importScope.launch {
                                    val header = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                        runCatching {
                                            importPdfContext.contentResolver.openInputStream(uri)?.use { ins ->
                                                val buf = ByteArray(4)
                                                val n = ins.read(buf)
                                                if (n == 4) buf else null
                                            }
                                        }.getOrNull()
                                    }
                                    val isZipPptx = header != null &&
                                        header[0] == 0x50.toByte() && header[1] == 0x4B.toByte() &&
                                        header[2] == 0x03.toByte() && header[3] == 0x04.toByte()
                                    if (isZipPptx) {
                                        pptxProgressText = l10nText(
                                            it = "Lettura presentazione PowerPoint…",
                                            en = "Reading PowerPoint presentation…",
                                        )
                                        val convertedResult = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                            val dir = java.io.File(importPdfContext.cacheDir, "incoming_pdfs").apply { mkdirs() }
                                            val ts = System.currentTimeMillis()
                                            val tmpPptx = java.io.File(dir, "pptx_$ts.pptx")
                                            val outPdf = java.io.File(dir, "pptx_$ts.pdf")
                                            try {
                                                val copied = runCatching {
                                                    importPdfContext.contentResolver.openInputStream(uri)?.use { ins ->
                                                        tmpPptx.outputStream().use { outs -> ins.copyTo(outs, bufferSize = 64 * 1024) }
                                                    } != null
                                                }.getOrDefault(false)
                                                if (!copied || !tmpPptx.exists()) return@withContext (null to null)
                                                val res = com.notebelle.imports.pptx.PptxToPdfConverter.convertToPdf(
                                                    pptxFile = tmpPptx,
                                                    outputPdfFile = outPdf,
                                                    onProgress = { cur, tot ->
                                                        importScope.launch(kotlinx.coroutines.Dispatchers.Main) {
                                                            pptxProgressText = l10nText(
                                                                it = "Conversione in PDF: slide $cur / $tot…",
                                                                en = "Converting to PDF: slide $cur / $tot…",
                                                            )
                                                        }
                                                    },
                                                )
                                                android.net.Uri.fromFile(res.pdfFile).toString() to null
                                            } catch (t: Throwable) {
                                                null to (t.message ?: l10nText(
                                                    it = "Impossibile convertire il file PowerPoint.",
                                                    en = "Unable to convert the PowerPoint file.",
                                                ))
                                            } finally {
                                                runCatching { tmpPptx.delete() }
                                            }
                                        }
                                        val convertedUri = convertedResult.first
                                        if (convertedResult.second != null) {
                                            pptxErrorText = convertedResult.second
                                        }
                                        pptxProgressText = null
                                        if (convertedUri != null) {
                                            vm.createDocumentForPdf(
                                                title = title,
                                                targetNotebookId = targetNb,
                                            ) { docId ->
                                                onOpenDocumentWithPdf(docId, convertedUri)
                                            }
                                        }
                                    } else {
                                        vm.createDocumentForPdf(
                                            title = title,
                                            targetNotebookId = targetNb,
                                        ) { docId ->
                                            onOpenDocumentWithPdf(docId, uri.toString())
                                        }
                                    }
                                }
                            }
                        }
                        if (pptxProgressText != null) {
                            AlertDialog(
                                onDismissRequest = {},
                                title = { Text(l10n(it = "Importa PowerPoint", en = "Import PowerPoint"), fontWeight = FontWeight.SemiBold) },
                                text = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    ) {
                                        androidx.compose.material3.CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                                        Text(pptxProgressText.orEmpty())
                                    }
                                },
                                confirmButton = {},
                            )
                        }
                        if (pptxErrorText != null) {
                            AlertDialog(
                                onDismissRequest = { pptxErrorText = null },
                                title = { Text(l10n(it = "Errore importazione PPTX", en = "PPTX import error"), fontWeight = FontWeight.SemiBold) },
                                text = { Text(pptxErrorText.orEmpty()) },
                                confirmButton = {
                                    TextButton(onClick = { pptxErrorText = null }) { Text("OK") }
                                },
                            )
                        }
                        val newNoteCd = stringResource(R.string.home_new_note)
                        val importPdfCd = stringResource(R.string.home_import_pdf)
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .navigationBarsPadding()
                                .padding(20.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ExtendedFloatingActionButton(
                                onClick = {
                                    importPdfLauncher.launch(
                                        arrayOf(
                                            "application/pdf",
                                            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                                        ),
                                    )
                                },
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .testTag("home-import-pdf")
                                    .semantics { contentDescription = importPdfCd },
                                icon = { Icon(VgLineIcons.FilePdf, contentDescription = null, modifier = Modifier.size(20.dp)) },
                                text = { Text("PDF / PPTX", fontWeight = FontWeight.Medium) },
                            )
                            ExtendedFloatingActionButton(
                                onClick = { newDocumentDialog = true },
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.semantics { contentDescription = newNoteCd },
                                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                                text = { Text(newNoteCd, fontWeight = FontWeight.SemiBold) },
                            )
                        }
                    }
                }
            }
        }
    }

    textDialog?.let { dialog ->
        TextInputDialog(
            title = dialog.title,
            initial = dialog.initial,
            onDismiss = { textDialog = null },
            onConfirm = { value ->
                dialog.onConfirm(value)
                textDialog = null
            },
        )
    }
    if (newDocumentDialog) {
        val insideNotebook = state.section == HomeSection.NOTEBOOKS && state.selectedNotebookId != null
        NewDocumentDialog(
            notebooks = state.notebooks,
            initialNotebookId = if (insideNotebook) state.selectedNotebookId else state.notebooks.firstOrNull()?.id,
            allowNotebookSelection = !insideNotebook,
            onDismiss = { newDocumentDialog = false },
            onConfirm = { title, type, template, paperColor, layoutMode, gridColumns, targetNbId, coverStyle ->
                vm.createDocument(title, type, template, paperColor, layoutMode, gridColumns, targetNbId, coverStyle)
                newDocumentDialog = false
            },
        )
    }
    val coverPhotoContext = androidx.compose.ui.platform.LocalContext.current
    val coverPhotoScope = androidx.compose.runtime.rememberCoroutineScope()
    var pendingCoverPhotoDocId by remember { mutableStateOf<String?>(null) }
    val pickCoverPhotoLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.GetContent(),
    ) { uri ->
        val docId = pendingCoverPhotoDocId
        pendingCoverPhotoDocId = null
        if (uri != null && docId != null) {
            coverPhotoScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                val savedName = saveCustomCoverPhoto(coverPhotoContext, docId, uri)
                if (savedName != null) {
                    vm.updateDocumentCover(docId, com.notebelle.core.model.NoteCoverStyle.customPhotoKey(savedName))
                }
            }
        }
    }
    coverDialogDocument?.let { document ->
        CoverPickerDialog(
            currentKey = document.coverStyle,
            onDismiss = { coverDialogDocument = null },
            onSelect = { style ->
                vm.updateDocumentCover(document.id, style.key)
                coverDialogDocument = null
            },
            onPickPhoto = {
                pendingCoverPhotoDocId = document.id
                coverDialogDocument = null
                pickCoverPhotoLauncher.launch("image/*")
            },
        )
    }
    tagDialogDocument?.let { document ->
        TagAssignmentDialog(
            document = document,
            vm = vm,
            onDismiss = { tagDialogDocument = null },
        )
    }
    moveDialogDocument?.let { document ->
        MoveDocumentToNotebookDialog(
            document = document,
            currentNotebookId = state.notebookBySectionId[document.sectionId]?.id,
            notebooks = state.notebooks,
            onDismiss = { moveDialogDocument = null },
            onConfirm = { targetNotebookId ->
                vm.moveDocumentToNotebook(document.id, targetNotebookId)
                moveDialogDocument = null
            },
        )
    }
    importSummaryDialog?.let { summary ->
        AlertDialog(
            onDismissRequest = { importSummaryDialog = null },
            shape = RoundedCornerShape(20.dp),
            title = { Text(stringResource(R.string.import_report_title), style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(summary.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        l10n(
                            it = "${summary.format} · ${summary.objectCount} elementi",
                            en = "${summary.format} · ${summary.objectCount} items",
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    summary.notes.forEach { n ->
                        Text("• $n", style = MaterialTheme.typography.bodySmall)
                    }
                    summary.warnings.forEach { w ->
                        Text("⚠ $w", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                if (summary.documentId != null) {
                    TextButton(
                        onClick = {
                            val id = summary.documentId
                            importSummaryDialog = null
                            onOpenDocument(id)
                        },
                    ) { Text(stringResource(R.string.import_report_open), fontWeight = FontWeight.SemiBold) }
                } else {
                    TextButton(onClick = { importSummaryDialog = null }) { Text(stringResource(R.string.action_close)) }
                }
            },
            dismissButton = if (summary.documentId != null) {
                { TextButton(onClick = { importSummaryDialog = null }) { Text(stringResource(R.string.action_close)) } }
            } else null,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VgHomeSidebar(
    state: HomeUiState,
    collapsed: Boolean,
    onToggleCollapse: () -> Unit,
    onSelectSection: (HomeSection) -> Unit,
    onSelectNotebook: (String) -> Unit,
    onNewNotebook: () -> Unit,
    onRenameNotebook: (Notebook) -> Unit,
    onToggleLockNotebook: (Notebook) -> Unit,
    onMoveNotebook: (String, Int) -> Unit,
    onDeleteNotebook: (Notebook) -> Unit,
    onSelectTag: (String) -> Unit,
    onNewTag: () -> Unit,
    onDeleteTag: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val width = if (collapsed) 72.dp else 256.dp
    Column(
        modifier = Modifier
            .width(width)
            .fillMaxHeight()
            .background(VgTheme.colors.sidebarBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .displayCutoutPadding()
            .animateContentSize()
            .padding(horizontal = if (collapsed) 10.dp else 14.dp, vertical = 12.dp),
    ) {
        // Brand header VGnotes
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (collapsed) Arrangement.Center else Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = if (collapsed) Modifier.clickable(onClick = onToggleCollapse) else Modifier,
            ) {
                VgLogoMark(size = 32.dp)
                if (!collapsed) {
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.home_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            if (!collapsed) {
                IconButton(onClick = onToggleCollapse, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = VgLineIcons.PanelLeftClose,
                        contentDescription = stringResource(R.string.home_collapse_sidebar),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Viste rapide + Quaderni + Tag in una colonna scorrevole
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            SidebarNavItem(
                icon = VgLineIcons.FileText,
                label = stringResource(R.string.nav_all_notes),
                count = state.allDocuments.size,
                selected = state.section == HomeSection.ALL,
                collapsed = collapsed,
                onClick = { onSelectSection(HomeSection.ALL) },
            )
            SidebarNavItem(
                icon = VgLineIcons.Clock,
                label = stringResource(R.string.nav_recents),
                count = null,
                selected = state.section == HomeSection.RECENTS,
                collapsed = collapsed,
                onClick = { onSelectSection(HomeSection.RECENTS) },
            )
            SidebarNavItem(
                icon = if (state.section == HomeSection.FAVORITES) Icons.Default.Star else VgLineIcons.StarOutline,
                label = stringResource(R.string.nav_favorites),
                count = state.favoriteDocuments.size.takeIf { it > 0 },
                selected = state.section == HomeSection.FAVORITES,
                collapsed = collapsed,
                iconTint = if (state.section == HomeSection.FAVORITES) MaterialTheme.colorScheme.primary else VgTheme.colors.amber,
                onClick = { onSelectSection(HomeSection.FAVORITES) },
            )
            SidebarNavItem(
                icon = VgLineIcons.Trash,
                label = stringResource(R.string.nav_trash),
                count = state.trash.size.takeIf { it > 0 },
                selected = state.section == HomeSection.TRASH,
                collapsed = collapsed,
                onClick = { onSelectSection(HomeSection.TRASH) },
            )

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = VgTheme.colors.border)
            Spacer(Modifier.height(12.dp))

            // Sezione QUADERNI (senza Sezioni!)
            if (!collapsed) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.nav_notebooks).uppercase(Locale.ITALIAN),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Surface(
                        onClick = onNewNotebook,
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Default.Add,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(3.dp))
                            Text(
                                text = stringResource(R.string.home_new_notebook),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
            } else {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    IconButton(onClick = onNewNotebook) {
                        Icon(
                            Icons.Default.Add,
                            contentDescription = stringResource(R.string.home_new_notebook),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            state.notebooks.forEachIndexed { index, notebook ->
                val isSelected = state.section == HomeSection.NOTEBOOKS && state.selectedNotebookId == notebook.id
                val spineColor = NotebookSpinePalette[index % NotebookSpinePalette.size]
                val count = state.docCountByNotebook[notebook.id] ?: 0
                NotebookSidebarRow(
                    notebook = notebook,
                    spineColor = spineColor,
                    count = count,
                    selected = isSelected,
                    collapsed = collapsed,
                    onClick = { onSelectNotebook(notebook.id) },
                    onRename = { onRenameNotebook(notebook) },
                    onToggleLock = { onToggleLockNotebook(notebook) },
                    onMoveUp = { onMoveNotebook(notebook.id, -1) },
                    onMoveDown = { onMoveNotebook(notebook.id, 1) },
                    onDelete = { onDeleteNotebook(notebook) },
                )
            }

            // Sezione TAG trasversali
            if (!collapsed) {
                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = VgTheme.colors.border)
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.nav_tags).uppercase(Locale.ITALIAN),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold,
                    )
                    IconButton(onClick = onNewTag, modifier = Modifier.size(26.dp)) {
                        Icon(
                            Icons.Default.Add,
                            contentDescription = stringResource(R.string.home_new_tag),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                if (state.tags.isEmpty()) {
                    Text(
                        text = stringResource(R.string.home_tags_sidebar_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                } else {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        state.tags.forEach { tag ->
                            val selected = state.section == HomeSection.TAGS && state.selectedTagId == tag.id
                            TagSidebarChip(
                                tag = tag,
                                selected = selected,
                                onClick = { onSelectTag(tag.id) },
                                onDelete = { onDeleteTag(tag.id) },
                            )
                        }
                    }
                }
            }
        }

        // Footer Impostazioni
        Spacer(Modifier.height(8.dp))
        HorizontalDivider(color = VgTheme.colors.border)
        Spacer(Modifier.height(8.dp))
        val settingsCd = stringResource(R.string.home_settings)
        Surface(
            onClick = onOpenSettings,
            shape = RoundedCornerShape(12.dp),
            color = Color.Transparent,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = settingsCd },
        ) {
            Row(
                modifier = Modifier.padding(horizontal = if (collapsed) 8.dp else 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (collapsed) Arrangement.Center else Arrangement.Start,
            ) {
                Icon(
                    imageVector = VgLineIcons.Settings,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                if (!collapsed) {
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = settingsCd,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun SidebarNavItem(
    icon: ImageVector,
    label: String,
    count: Int?,
    selected: Boolean,
    collapsed: Boolean,
    iconTint: Color? = null,
    onClick: () -> Unit,
) {
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    val fg = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    val resolvedIconTint = iconTint ?: if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = bg,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = if (collapsed) 8.dp else 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (collapsed) Arrangement.Center else Arrangement.Start,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = if (collapsed) label else null,
                tint = resolvedIconTint,
                modifier = Modifier.size(20.dp),
            )
            if (!collapsed) {
                Spacer(Modifier.width(10.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = fg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (count != null) {
                    Text(
                        text = count.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun NotebookSidebarRow(
    notebook: Notebook,
    spineColor: Color,
    count: Int,
    selected: Boolean,
    collapsed: Boolean,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onToggleLock: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    val fg = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = bg,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(
                start = if (collapsed) 8.dp else 10.dp,
                end = if (collapsed) 8.dp else 4.dp,
                top = 7.dp,
                bottom = 7.dp,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (collapsed) Arrangement.Center else Arrangement.Start,
        ) {
            Box(
                modifier = Modifier
                    .size(width = 4.dp, height = 18.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(spineColor),
            )
            if (!collapsed) {
                Spacer(Modifier.width(10.dp))
                Text(
                    text = notebook.title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = fg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (notebook.isLocked) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = l10n(it = "Quaderno bloccato", en = "Locked notebook"),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(end = 4.dp).size(13.dp),
                    )
                }
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Box {
                    IconButton(
                        onClick = { menuOpen = true },
                        modifier = Modifier.size(28.dp),
                    ) {
                        Icon(
                            Icons.Default.MoreVert,
                            contentDescription = stringResource(R.string.home_manage_notebook),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_rename)) },
                            leadingIcon = { Icon(Icons.Default.Edit, null) },
                            onClick = { menuOpen = false; onRename() },
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (notebook.isLocked) l10n(it = "Rimuovi blocco", en = "Remove lock")
                                    else l10n(it = "Blocca quaderno", en = "Lock notebook"),
                                )
                            },
                            leadingIcon = { Icon(Icons.Default.Lock, null, modifier = Modifier.size(18.dp)) },
                            onClick = { menuOpen = false; onToggleLock() },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_move_up)) },
                            leadingIcon = { Icon(NoteBelleIcons.ArrowUpward, null) },
                            onClick = { menuOpen = false; onMoveUp() },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_move_down)) },
                            leadingIcon = { Icon(NoteBelleIcons.ArrowDownward, null) },
                            onClick = { menuOpen = false; onMoveDown() },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_delete)) },
                            leadingIcon = { Icon(Icons.Default.Delete, null) },
                            onClick = { menuOpen = false; onDelete() },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TagSidebarChip(
    tag: Tag,
    selected: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else VgTheme.colors.border),
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "#${tag.name}",
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Medium,
            )
            if (selected) {
                var confirmDeleteTag by remember { mutableStateOf(false) }
                Spacer(Modifier.width(2.dp))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable { confirmDeleteTag = true },
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.action_delete),
                        tint = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f),
                        modifier = Modifier.size(14.dp),
                    )
                }
                if (confirmDeleteTag) {
                    AlertDialog(
                        onDismissRequest = { confirmDeleteTag = false },
                        title = { Text(l10n(it = "Elimina tag #${tag.name}?", en = "Delete tag #${tag.name}?")) },
                        text = {
                            Text(
                                l10n(
                                    it = "Il tag verrà rimosso da tutte le note collegate. Le note non verranno eliminate.",
                                    en = "The tag will be removed from all linked notes. Your notes will not be deleted.",
                                ),
                            )
                        },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    confirmDeleteTag = false
                                    onDelete()
                                },
                            ) {
                                Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { confirmDeleteTag = false }) {
                                Text(stringResource(R.string.action_cancel))
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun VgHomeTopBar(
    title: String,
    subtitleCount: Int,
    showFilters: Boolean,
    activeFilter: HomeDocFilter,
    onFilterChange: (HomeDocFilter) -> Unit,
    onOpenSearch: () -> Unit,
    onImportExternal: () -> Unit = {},
) {
    val searchCd = stringResource(R.string.home_search)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(10.dp))
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = VgTheme.colors.tonal,
                ) {
                    Text(
                        text = subtitleCount.toString(),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                    )
                }
            }
            // Pill barra ricerca globale (preserva contentDescription "Cerca ovunque")
            Surface(
                onClick = onOpenSearch,
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, VgTheme.colors.border),
                modifier = Modifier.semantics { contentDescription = searchCd },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = VgLineIcons.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "$searchCd…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (showFilters) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VgFilterPill(
                    label = stringResource(R.string.filter_all),
                    selected = activeFilter == HomeDocFilter.ALL,
                    onClick = { onFilterChange(HomeDocFilter.ALL) },
                )
                VgFilterPill(
                    label = stringResource(R.string.canvas_paged),
                    selected = activeFilter == HomeDocFilter.PAGED,
                    onClick = { onFilterChange(HomeDocFilter.PAGED) },
                )
                VgFilterPill(
                    label = stringResource(R.string.canvas_infinite),
                    selected = activeFilter == HomeDocFilter.INFINITE,
                    onClick = { onFilterChange(HomeDocFilter.INFINITE) },
                )
            }
        }
    }
}

@Composable
private fun VgFilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else VgTheme.colors.border,
        ),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun DocumentGrid(
    documents: List<DocumentMeta>,
    favoriteIds: Set<String>,
    notebookBySectionId: Map<String, Notebook>,
    notebooks: List<Notebook>,
    showNotebookBadge: Boolean,
    vm: HomeViewModel,
    onOpenDocument: (DocumentMeta, Boolean) -> Unit,
    onRenameDocument: (DocumentMeta, Boolean) -> Unit,
    onTagsDocument: (DocumentMeta, Boolean) -> Unit,
    onCoverDocument: (DocumentMeta, Boolean) -> Unit,
    onMoveDocument: (DocumentMeta, Boolean) -> Unit,
    onToggleLockDocument: (DocumentMeta) -> Unit,
    onDeleteDocument: (DocumentMeta, Boolean) -> Unit,
    emptyText: String,
) {
    if (documents.isEmpty()) {
        EmptyHint(emptyText)
        return
    }
    val notebookColorById = remember(notebooks) {
        notebooks.mapIndexed { idx, nb -> nb.id to NotebookSpinePalette[idx % NotebookSpinePalette.size] }.toMap()
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(236.dp),
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 96.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(documents, key = { it.id }) { document ->
            val parentNb = notebookBySectionId[document.sectionId]
            val nbColor = parentNb?.let { notebookColorById[it.id] } ?: MaterialTheme.colorScheme.primary
            val docTagsFlow = remember(vm, document.id) { vm.tagsForDocument(document.id) }
            val docTags by docTagsFlow.collectAsState(initial = emptyList())
            val effectivelyLocked = document.isLocked || parentNb?.isLocked == true
            VgDocumentCard(
                document = document,
                effectivelyLocked = effectivelyLocked,
                lockedByNotebook = !document.isLocked && parentNb?.isLocked == true,
                isFavorite = document.id in favoriteIds,
                docTags = docTags,
                notebookTitle = if (showNotebookBadge) parentNb?.title else null,
                notebookColor = nbColor,
                onClick = { onOpenDocument(document, effectivelyLocked) },
                onToggleFavorite = { vm.toggleFavorite(TargetType.DOCUMENT, document.id) },
                onRename = { onRenameDocument(document, effectivelyLocked) },
                onTags = { onTagsDocument(document, effectivelyLocked) },
                onChangeCover = { onCoverDocument(document, effectivelyLocked) },
                onMove = { onMoveDocument(document, effectivelyLocked) },
                onToggleLock = { onToggleLockDocument(document) },
                onDelete = { onDeleteDocument(document, effectivelyLocked) },
            )
        }
    }
}

@Composable
private fun VgDocumentCard(
    document: DocumentMeta,
    effectivelyLocked: Boolean,
    lockedByNotebook: Boolean,
    isFavorite: Boolean,
    docTags: List<Tag>,
    notebookTitle: String?,
    notebookColor: Color,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRename: () -> Unit,
    onTags: () -> Unit,
    onChangeCover: () -> Unit,
    onMove: () -> Unit,
    onToggleLock: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val isCustomPhoto = com.notebelle.core.model.NoteCoverStyle.isCustomPhoto(document.coverStyle)
    val customPhotoFile = com.notebelle.core.model.NoteCoverStyle.customPhotoFileName(document.coverStyle)
    val coverStyle = com.notebelle.core.model.NoteCoverStyle.fromKey(document.coverStyle)
    val coverCacheKey = "${document.id}|${document.updatedAt}|${document.coverStyle}"
    val cachedCover = remember(coverCacheKey, effectivelyLocked) {
        if (effectivelyLocked) null else HomeCoverBitmapCache.get(coverCacheKey)
    }
    val previewBitmap by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(
        initialValue = cachedCover,
        key1 = coverCacheKey,
        key2 = effectivelyLocked,
    ) {
        if (effectivelyLocked) {
            value = null
            return@produceState
        }
        if (value != null) return@produceState
        val decoded = when {
            isCustomPhoto && customPhotoFile != null -> {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val file = java.io.File(context.filesDir, "covers/$customPhotoFile")
                    if (file.exists() && file.length() > 0) {
                        runCatching {
                            android.graphics.BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
                        }.getOrNull()
                    } else null
                }
            }
            coverStyle == com.notebelle.core.model.NoteCoverStyle.PREVIEW -> {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val file = java.io.File(context.filesDir, "covers/${document.id}.png")
                    if (file.exists() && file.length() > 0) {
                        runCatching {
                            android.graphics.BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
                        }.getOrNull()
                    } else null
                }
            }
            else -> null
        }
        if (decoded != null) {
            HomeCoverBitmapCache.put(coverCacheKey, decoded)
        }
        value = decoded
    }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, VgTheme.colors.border),
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            // Anteprima reale del foglio (default), foto personalizzata oppure copertina grafica.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(126.dp)
                    .padding(10.dp),
            ) {
                val thumbMod = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(10.dp))
                    .border(1.dp, VgTheme.colors.border.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                when {
                    effectivelyLocked -> {
                        Box(
                            modifier = thumbMod.background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier.size(44.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.Lock,
                                            contentDescription = l10n(it = "Nota bloccata", en = "Locked note"),
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = if (lockedByNotebook) l10n(it = "Quaderno protetto", en = "Protected notebook") else l10n(it = "Nota protetta", en = "Protected note"),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    previewBitmap != null && (isCustomPhoto || coverStyle == com.notebelle.core.model.NoteCoverStyle.PREVIEW) -> {
                        androidx.compose.foundation.Image(
                            bitmap = previewBitmap!!,
                            contentDescription = document.title,
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = thumbMod,
                        )
                    }
                    !isCustomPhoto && coverStyle != com.notebelle.core.model.NoteCoverStyle.PREVIEW -> {
                        DocumentGraphicCover(
                            style = coverStyle,
                            title = document.title,
                            modifier = thumbMod,
                        )
                    }
                    else -> {
                        DocumentPaperThumbnail(
                            canvasType = document.canvasType,
                            paperColor = document.paperColor,
                            template = document.template,
                            modifier = thumbMod,
                        )
                    }
                }
                // Pill tipo tela in alto a sinistra
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                    border = BorderStroke(0.5.dp, VgTheme.colors.border),
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
                ) {
                    Text(
                        text = canvasLabel(document.canvasType),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
                // Stella preferito in alto a destra
                Surface(
                    onClick = onToggleFavorite,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(30.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Default.Star else VgLineIcons.StarOutline,
                            contentDescription = stringResource(R.string.home_favorite),
                            tint = if (isFavorite) VgTheme.colors.amber else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
            }

            // Metadati + menu azioni
            Column(modifier = Modifier.padding(start = 14.dp, end = 6.dp, bottom = 12.dp, top = 2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = document.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Box {
                        IconButton(onClick = { menu = true }, modifier = Modifier.size(32.dp)) {
                            Icon(
                                Icons.Default.MoreVert,
                                contentDescription = stringResource(R.string.home_document_menu),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_rename)) },
                                leadingIcon = { Icon(VgLineIcons.EditPen, null, modifier = Modifier.size(18.dp)) },
                                onClick = { menu = false; onRename() },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_tags)) },
                                leadingIcon = { Icon(VgLineIcons.Tag, null, modifier = Modifier.size(18.dp)) },
                                onClick = { menu = false; onTags() },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_change_cover)) },
                                leadingIcon = { Icon(VgLineIcons.Palette, null, modifier = Modifier.size(18.dp)) },
                                onClick = { menu = false; onChangeCover() },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_move_to_notebook)) },
                                leadingIcon = { Icon(VgLineIcons.Folder, null, modifier = Modifier.size(18.dp)) },
                                onClick = { menu = false; onMove() },
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (document.isLocked) l10n(it = "Rimuovi blocco", en = "Remove lock")
                                        else l10n(it = "Blocca nota", en = "Lock note"),
                                    )
                                },
                                leadingIcon = { Icon(Icons.Default.Lock, null, modifier = Modifier.size(18.dp)) },
                                onClick = { menu = false; onToggleLock() },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_delete)) },
                                leadingIcon = { Icon(VgLineIcons.Trash, null, modifier = Modifier.size(18.dp)) },
                                onClick = { menu = false; onDelete() },
                            )
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (!notebookTitle.isNullOrBlank()) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(notebookColor),
                        )
                        Text(
                            text = notebookTitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Text(
                            text = "·",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = formatDate(document.updatedAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                if (docTags.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        docTags.take(3).forEach { tag ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                            ) {
                                Text(
                                    text = "#${tag.name}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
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
private fun DocumentGraphicCover(
    style: com.notebelle.core.model.NoteCoverStyle,
    title: String,
    modifier: Modifier = Modifier,
) {
    val base = Color(style.baseColorArgb)
    val spine = Color(style.spineColorArgb)
    val accent = Color(style.accentColorArgb)
    val fg = if (style.darkText) Color(0xFF1F2937) else Color(0xFFF8FAFC)
    Row(modifier = modifier.background(base)) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(14.dp)
                .background(spine),
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            contentAlignment = Alignment.BottomStart,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(
                    modifier = Modifier
                        .width(26.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(accent),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = fg.copy(alpha = 0.92f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CoverPickerDialog(
    currentKey: String,
    onDismiss: () -> Unit,
    onSelect: (com.notebelle.core.model.NoteCoverStyle) -> Unit,
    onPickPhoto: () -> Unit,
) {
    val isCustomPhoto = com.notebelle.core.model.NoteCoverStyle.isCustomPhoto(currentKey)
    val current = com.notebelle.core.model.NoteCoverStyle.fromKey(currentKey)
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(stringResource(R.string.action_change_cover), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    onClick = onPickPhoto,
                    shape = RoundedCornerShape(12.dp),
                    color = if (isCustomPhoto) MaterialTheme.colorScheme.primaryContainer else VgTheme.colors.tonal,
                    border = BorderStroke(
                        if (isCustomPhoto) 2.dp else 1.dp,
                        if (isCustomPhoto) MaterialTheme.colorScheme.primary else VgTheme.colors.border,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            VgLineIcons.Image,
                            contentDescription = null,
                            tint = if (isCustomPhoto) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.cover_pick_photo),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    com.notebelle.core.model.NoteCoverStyle.entries.forEach { style ->
                        val selected = !isCustomPhoto && style == current
                        Surface(
                            onClick = { onSelect(style) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else VgTheme.colors.tonal,
                            border = BorderStroke(
                                if (selected) 2.dp else 1.dp,
                                if (selected) MaterialTheme.colorScheme.primary else VgTheme.colors.border,
                            ),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(Color(style.baseColorArgb))
                                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(5.dp)),
                                )
                                Text(
                                    text = stringResource(coverStyleLabelRes(style)),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
        },
    )
}

private val HomeCoverBitmapCache = android.util.LruCache<String, androidx.compose.ui.graphics.ImageBitmap>(48)

fun clearHomeCoverBitmapCache() {
    HomeCoverBitmapCache.evictAll()
}

private fun queryDisplayNameWithoutExt(context: android.content.Context, uri: android.net.Uri): String {
    val raw = runCatching {
        context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment
    return raw?.substringAfterLast('/')?.substringBeforeLast('.')?.trim()?.takeIf { it.isNotBlank() }
        ?: l10nText(it = "Documento PDF", en = "PDF document")
}

private fun saveCustomCoverPhoto(
    context: android.content.Context,
    docId: String,
    uri: android.net.Uri,
): String? = runCatching {
    val coversDir = java.io.File(context.filesDir, "covers").apply { mkdirs() }
    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
    var sample = 1
    while (bounds.outWidth / sample > 960 || bounds.outHeight / sample > 960) sample *= 2
    val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
    val bmp = context.contentResolver.openInputStream(uri)?.use {
        android.graphics.BitmapFactory.decodeStream(it, null, opts)
    } ?: return@runCatching null
    // Rimuove eventuali vecchie foto copertina di questo documento.
    coversDir.listFiles()?.filter { it.name.startsWith("${docId}_photo_") }?.forEach { it.delete() }
    val fileName = "${docId}_photo_${System.currentTimeMillis()}.jpg"
    val outFile = java.io.File(coversDir, fileName)
    try {
        java.io.FileOutputStream(outFile).use { fos ->
            bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, fos)
        }
    } finally {
        if (!bmp.isRecycled) bmp.recycle()
    }
    fileName
}.getOrNull()

private fun coverStyleLabelRes(style: com.notebelle.core.model.NoteCoverStyle): Int = when (style) {
    com.notebelle.core.model.NoteCoverStyle.PREVIEW -> R.string.cover_preview
    com.notebelle.core.model.NoteCoverStyle.COBALT -> R.string.cover_cobalt
    com.notebelle.core.model.NoteCoverStyle.SAGE -> R.string.cover_sage
    com.notebelle.core.model.NoteCoverStyle.TERRACOTTA -> R.string.cover_terracotta
    com.notebelle.core.model.NoteCoverStyle.LAVENDER -> R.string.cover_lavender
    com.notebelle.core.model.NoteCoverStyle.GRAPHITE -> R.string.cover_graphite
    com.notebelle.core.model.NoteCoverStyle.CREAM -> R.string.cover_cream
}

@Composable
private fun DocumentPaperThumbnail(
    canvasType: CanvasType,
    paperColor: PaperColor,
    template: Template,
    modifier: Modifier = Modifier,
) {
    val bg = when (paperColor) {
        PaperColor.WHITE -> Color(0xFFFFFFFF)
        PaperColor.BEIGE -> Color(0xFFFAF3E3)
        PaperColor.DARK -> Color(0xFF1D222B)
    }
    val lineColor = when (paperColor) {
        PaperColor.WHITE -> Color(0xFFE3E0D8)
        PaperColor.BEIGE -> Color(0xFFE2D7BE)
        PaperColor.DARK -> Color(0xFF313845)
    }
    Canvas(modifier = modifier.background(bg)) {
        val w = size.width
        val h = size.height
        when (template) {
            Template.RULED, Template.WIDE_SHEET -> {
                val step = if (template == Template.WIDE_SHEET) h / 5f else h / 7f
                var y = step
                while (y < h - 4f) {
                    drawLine(lineColor, Offset(12f, y), Offset(w - 12f, y), strokeWidth = 1.dp.toPx())
                    y += step
                }
            }
            Template.GRID -> {
                val step = 16.dp.toPx()
                var x = step
                while (x < w) {
                    drawLine(lineColor, Offset(x, 0f), Offset(x, h), strokeWidth = 0.8.dp.toPx())
                    x += step
                }
                var y = step
                while (y < h) {
                    drawLine(lineColor, Offset(0f, y), Offset(w, y), strokeWidth = 0.8.dp.toPx())
                    y += step
                }
            }
            Template.DOTS -> {
                val step = 14.dp.toPx()
                var x = step
                while (x < w - 4f) {
                    var y = step
                    while (y < h - 4f) {
                        drawCircle(lineColor, radius = 1.1.dp.toPx(), center = Offset(x, y))
                        y += step
                    }
                    x += step
                }
            }
            Template.CORNELL -> {
                drawLine(lineColor, Offset(w * 0.28f, 0f), Offset(w * 0.28f, h * 0.78f), strokeWidth = 1.2.dp.toPx())
                drawLine(lineColor, Offset(0f, h * 0.78f), Offset(w, h * 0.78f), strokeWidth = 1.2.dp.toPx())
                var y = h * 0.22f
                while (y < h * 0.75f) {
                    drawLine(lineColor, Offset(w * 0.32f, y), Offset(w - 12f, y), strokeWidth = 0.9.dp.toPx())
                    y += h * 0.16f
                }
            }
            else -> Unit
        }
        if (canvasType == CanvasType.INFINITE) {
            drawRect(
                color = lineColor.copy(alpha = 0.7f),
                style = Stroke(
                    width = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f),
                ),
            )
        }
    }
}

@Composable
private fun TrashContent(state: HomeUiState, vm: HomeViewModel) {
    if (state.trash.isEmpty()) {
        EmptyHint(stringResource(R.string.home_trash_empty))
        return
    }
    var confirmEmpty by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = { confirmEmpty = true },
                modifier = Modifier.testTag("empty-trash-button"),
            ) {
                Icon(NoteBelleIcons.DeleteForever, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.action_empty_trash),
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        var confirmDeleteTrashItem by remember { mutableStateOf<TrashItem?>(null) }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            items(state.trash, key = { it.targetType.name + it.id }) { item ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, VgTheme.colors.border),
                ) {
                    ListItem(
                        headlineContent = { Text(item.title, fontWeight = FontWeight.Medium) },
                        supportingContent = { Text("${trashTypeLabel(item)} · ${formatDate(item.deletedAt)}") },
                        trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { vm.restore(item) }) {
                                    Text(stringResource(R.string.action_restore))
                                }
                                IconButton(onClick = { confirmDeleteTrashItem = item }) {
                                    Icon(
                                        NoteBelleIcons.DeleteForever,
                                        contentDescription = stringResource(R.string.action_delete_forever),
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        },
                    )
                }
            }
        }
        confirmDeleteTrashItem?.let { item ->
            AlertDialog(
                onDismissRequest = { confirmDeleteTrashItem = null },
                title = { Text(l10n(it = "Elimina definitivamente?", en = "Delete permanently?")) },
                text = {
                    Text(
                        l10n(
                            it = "Vuoi eliminare per sempre \"${item.title}\"? Questa azione non può essere annullata.",
                            en = "Permanently delete \"${item.title}\"? This action cannot be undone.",
                        ),
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            confirmDeleteTrashItem = null
                            vm.deleteForever(item)
                        },
                    ) {
                        Text(stringResource(R.string.action_delete_forever), color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { confirmDeleteTrashItem = null }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                },
            )
        }
    }
    if (confirmEmpty) {
        AlertDialog(
            onDismissRequest = { confirmEmpty = false },
            title = { Text(stringResource(R.string.action_empty_trash_confirm_title)) },
            text = { Text(stringResource(R.string.action_empty_trash_confirm_msg)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmEmpty = false
                        vm.emptyTrash()
                    },
                ) {
                    Text(stringResource(R.string.action_empty_trash), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmEmpty = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun MoveDocumentToNotebookDialog(
    document: DocumentMeta,
    currentNotebookId: String?,
    notebooks: List<Notebook>,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val candidates = remember(notebooks, currentNotebookId) {
        notebooks.filter { it.id != currentNotebookId }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(stringResource(R.string.home_move_document_notebook_title, document.title), style = MaterialTheme.typography.titleLarge) },
        text = {
            if (candidates.isEmpty()) {
                Text(stringResource(R.string.home_no_other_notebooks))
            } else {
                LazyColumn(modifier = Modifier.height(240.dp)) {
                    items(candidates, key = { it.id }) { nb ->
                        ListItem(
                            leadingContent = {
                                Icon(VgLineIcons.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            },
                            headlineContent = { Text(nb.title) },
                            modifier = Modifier.clickable { onConfirm(nb.id) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

@Composable
private fun EmptyHint(text: String) {
    Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            VgLogoMark(size = 44.dp)
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun TextInputDialog(title: String, initial: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().testTag("dialog-input"),
            )
        },
        confirmButton = {
            TextButton(onClick = { if (value.isNotBlank()) onConfirm(value) }, enabled = value.isNotBlank()) {
                Text(stringResource(R.string.action_save), fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NewDocumentDialog(
    notebooks: List<Notebook>,
    initialNotebookId: String?,
    allowNotebookSelection: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String, CanvasType, Template, PaperColor, PageLayoutMode, Int, String?, String) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var canvasType by remember { mutableStateOf(CanvasType.PAGED) }
    var template by remember { mutableStateOf(Template.RULED) }
    val darkTheme = LocalNoteBelleDarkTheme.current
    var paperColor by remember {
        mutableStateOf(if (darkTheme) PaperColor.DARK else PaperColor.WHITE)
    }
    var layoutMode by remember { mutableStateOf(PageLayoutMode.VERTICAL) }
    var gridColumns by remember { mutableStateOf(0) }
    var targetNotebookId by remember { mutableStateOf(initialNotebookId ?: notebooks.firstOrNull()?.id) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        title = { Text(stringResource(R.string.home_new_note), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.home_document_title)) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (allowNotebookSelection && notebooks.size > 1) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(stringResource(R.string.type_notebook), style = MaterialTheme.typography.labelLarge)
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        notebooks.forEach { nb ->
                            FilterChip(
                                selected = targetNotebookId == nb.id,
                                onClick = { targetNotebookId = nb.id },
                                label = { Text(nb.title) },
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                Text(stringResource(R.string.home_canvas_type), style = MaterialTheme.typography.labelLarge)
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(CanvasType.PAGED, CanvasType.INFINITE).forEach { type ->
                        CanvasTypeCard(type, canvasType == type, Modifier.weight(1f)) { canvasType = type }
                    }
                }
                if (canvasType == CanvasType.PAGED) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(stringResource(R.string.page_layout), style = MaterialTheme.typography.labelLarge)
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PageLayoutMode.entries.forEach { mode ->
                            FilterChip(
                                selected = layoutMode == mode,
                                onClick = { layoutMode = mode },
                                label = { Text(stringResource(pageLayoutLabel(mode))) },
                            )
                        }
                    }
                    if (layoutMode == PageLayoutMode.GRID) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(stringResource(R.string.page_columns), style = MaterialTheme.typography.labelLarge)
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf(0, 2, 3, 4, 5).forEach { n ->
                                FilterChip(
                                    selected = gridColumns == n,
                                    onClick = { gridColumns = n },
                                    label = { Text(if (n == 0) stringResource(R.string.page_columns_auto) else "$n") },
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text(stringResource(R.string.editor_paper), style = MaterialTheme.typography.labelLarge)
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaperColor.entries.forEach { pc ->
                        val swatch = when (pc) {
                            PaperColor.WHITE -> Color(0xFFFFFFFF)
                            PaperColor.BEIGE -> Color(0xFFFAF3E3)
                            PaperColor.DARK -> Color(0xFF1D222B)
                        }
                        val selected = paperColor == pc
                        Surface(
                            onClick = { paperColor = pc },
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
                                Text(
                                    text = stringResource(paperColorLabel(pc)),
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text(stringResource(R.string.home_template), style = MaterialTheme.typography.labelLarge)
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Template.BACKGROUNDS.forEach { t ->
                        val selected = template == t
                        FilterChip(
                            selected = selected,
                            onClick = { template = t },
                            leadingIcon = {
                                VgPaperTemplateIcon(
                                    pattern = t.toVgPattern(),
                                    active = selected,
                                    size = 16.dp,
                                )
                            },
                            label = { Text(templateLabel(t)) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (title.isNotBlank()) {
                        onConfirm(
                            title,
                            canvasType,
                            template,
                            paperColor,
                            layoutMode,
                            gridColumns,
                            targetNotebookId,
                            com.notebelle.core.model.NoteCoverStyle.PREVIEW.key,
                        )
                    }
                },
                enabled = title.isNotBlank(),
            ) {
                Text(stringResource(R.string.action_create), fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun CanvasTypeCard(type: CanvasType, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val borderColor = if (selected) MaterialTheme.colorScheme.primary else VgTheme.colors.border
    val bgColor = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surface
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor)
            .border(if (selected) 2.dp else 1.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        VgCanvasTypeIllustration(
            isInfinite = type == CanvasType.INFINITE,
            active = selected,
            modifier = Modifier.fillMaxWidth().height(60.dp),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            canvasLabel(type),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Text(
            canvasDesc(type),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 2,
        )
    }
}

private fun Template.toVgPattern(): VgPaperPattern = when (this) {
    Template.BLANK -> VgPaperPattern.BLANK
    Template.RULED -> VgPaperPattern.RULED
    Template.GRID -> VgPaperPattern.GRID
    Template.DOTS -> VgPaperPattern.DOTS
    Template.CORNELL -> VgPaperPattern.CORNELL
    Template.WIDE_SHEET -> VgPaperPattern.WIDE_SHEET
    else -> VgPaperPattern.BLANK
}

@Composable
private fun TagAssignmentDialog(document: DocumentMeta, vm: HomeViewModel, onDismiss: () -> Unit) {
    val allTags by vm.tags.collectAsStateWithLifecycle()
    val assignedFlow = remember(vm, document.id) { vm.tagsForDocument(document.id) }
    val assigned by assignedFlow.collectAsState(initial = emptyList())
    var newTag by remember { mutableStateOf("") }
    val assignedIds = assigned.map { it.id }.toSet()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.home_tags_for, document.title)) },
        text = {
            Column {
                allTags.forEach { tag ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable {
                            if (tag.id in assignedIds) vm.unassignTag(tag.id, document.id) else vm.assignTag(tag.id, document.id)
                        },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = tag.id in assignedIds,
                            onCheckedChange = {
                                if (it) vm.assignTag(tag.id, document.id) else vm.unassignTag(tag.id, document.id)
                            },
                        )
                        Text("#${tag.name}")
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newTag,
                        onValueChange = { newTag = it },
                        label = { Text(stringResource(R.string.home_new_tag)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            if (newTag.isNotBlank()) {
                                vm.createTag(newTag)
                                newTag = ""
                            }
                        },
                        enabled = newTag.isNotBlank(),
                    ) { Text(stringResource(R.string.action_create)) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
    )
}

private fun pageLayoutLabel(mode: PageLayoutMode): Int = when (mode) {
    PageLayoutMode.VERTICAL -> R.string.page_layout_vertical
    PageLayoutMode.GRID -> R.string.page_layout_grid
}

private fun paperColorLabel(color: PaperColor): Int = when (color) {
    PaperColor.WHITE -> R.string.paper_white
    PaperColor.BEIGE -> R.string.paper_beige
    PaperColor.DARK -> R.string.paper_dark
}

@Composable
private fun canvasDesc(type: CanvasType): String = when (type) {
    CanvasType.INFINITE -> stringResource(R.string.canvas_infinite_desc)
    CanvasType.PAGED -> stringResource(R.string.canvas_paged_desc)
}

@Composable
private fun templateLabel(template: Template): String = when (template) {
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

@Composable
private fun canvasLabel(type: CanvasType): String = when (type) {
    CanvasType.INFINITE -> stringResource(R.string.canvas_infinite)
    CanvasType.PAGED -> stringResource(R.string.canvas_paged)
}

@Composable
private fun trashTypeLabel(item: TrashItem): String = when (item.targetType) {
    TargetType.NOTEBOOK -> stringResource(R.string.type_notebook)
    TargetType.SECTION -> stringResource(R.string.type_section)
    TargetType.DOCUMENT -> stringResource(R.string.type_document)
    TargetType.OBJECT -> stringResource(R.string.type_object)
}

private fun formatDate(millis: Long): String =
    SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.ITALIAN).format(Date(millis))
