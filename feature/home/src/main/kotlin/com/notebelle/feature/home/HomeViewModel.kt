package com.notebelle.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.notebelle.core.data.FavoriteRepository
import com.notebelle.core.data.OrganizationRepository
import com.notebelle.core.data.TagRepository
import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.DocumentMeta
import com.notebelle.core.model.Notebook
import com.notebelle.core.model.PageLayoutMode
import com.notebelle.core.model.PaperColor
import com.notebelle.core.model.Section
import com.notebelle.core.model.Tag
import com.notebelle.core.model.TargetType
import com.notebelle.core.model.Template
import com.notebelle.core.model.TrashItem
import com.notebelle.core.model.l10nText
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class HomeSection { ALL, NOTEBOOKS, FAVORITES, RECENTS, TAGS, TRASH }

enum class HomeDocFilter { ALL, PAGED, INFINITE }

data class HomeUiState(
    val section: HomeSection = HomeSection.ALL,
    val docFilter: HomeDocFilter = HomeDocFilter.ALL,
    val notebooks: List<Notebook> = emptyList(),
    val selectedNotebookId: String? = null,
    val sections: List<Section> = emptyList(),
    val allSections: List<Section> = emptyList(),
    val selectedSectionId: String? = null,
    val allDocuments: List<DocumentMeta> = emptyList(),
    val documents: List<DocumentMeta> = emptyList(),
    val favoriteDocuments: List<DocumentMeta> = emptyList(),
    val recentDocuments: List<DocumentMeta> = emptyList(),
    val tags: List<Tag> = emptyList(),
    val selectedTagId: String? = null,
    val tagDocuments: List<DocumentMeta> = emptyList(),
    val trash: List<TrashItem> = emptyList(),
    val favoriteIds: Set<String> = emptySet(),
    val docCountByNotebook: Map<String, Int> = emptyMap(),
    val notebookBySectionId: Map<String, Notebook> = emptyMap(),
    val hasLoaded: Boolean = false,
)

data class HomeImportSummary(
    val documentId: String?,
    val title: String,
    val format: String,
    val objectCount: Int,
    val notes: List<String>,
    val warnings: List<String>,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel(
    private val orgRepo: OrganizationRepository,
    private val tagRepo: TagRepository,
    private val favRepo: FavoriteRepository,
) : ViewModel() {

    private var store: com.notebelle.engine.document.DocumentStore? = null
    private var appContext: android.content.Context? = null

    @Inject
    constructor(
        orgRepo: OrganizationRepository,
        tagRepo: TagRepository,
        favRepo: FavoriteRepository,
        store: com.notebelle.engine.document.DocumentStore,
        @dagger.hilt.android.qualifiers.ApplicationContext appContext: android.content.Context,
    ) : this(orgRepo, tagRepo, favRepo) {
        this.store = store
        this.appContext = appContext
    }

    private val currentSection = MutableStateFlow(HomeSection.ALL)
    private val currentDocFilter = MutableStateFlow(HomeDocFilter.ALL)
    private val selectedNotebook = MutableStateFlow<String?>(null)
    private val selectedSection = MutableStateFlow<String?>(null)
    private val selectedTag = MutableStateFlow<String?>(null)

    val tags: StateFlow<List<Tag>> =
        tagRepo.tags.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val effectiveNotebookFlow = combine(selectedNotebook, orgRepo.notebooks) { id, nbs ->
        id?.takeIf { sel -> nbs.any { it.id == sel } } ?: nbs.firstOrNull()?.id
    }

    private val sectionsFlow = effectiveNotebookFlow.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else orgRepo.sections(id)
    }

    // In Opzione B le Sezioni sono nascoste nella UI: un quaderno mostra TUTTE le note
    // contenute in qualsiasi sezione esistente al suo interno (zero perdita di note).
    private val documentsFlow = effectiveNotebookFlow.flatMapLatest { nb ->
        if (nb != null) orgRepo.documentsByNotebook(nb) else flowOf(emptyList())
    }

    private val favoriteDocumentsFlow = combine(favRepo.favorites, orgRepo.allDocuments()) { favorites, allDocs ->
        val byId = allDocs.associateBy { it.id }
        favorites.filter { it.targetType == TargetType.DOCUMENT }
            .mapNotNull { byId[it.targetId] }
    }

    private val tagDocumentsFlow = combine(
        selectedTag.flatMapLatest { tagId ->
            if (tagId == null) flowOf(emptyList()) else tagRepo.documentIdsByTag(tagId)
        },
        orgRepo.allDocuments(),
    ) { ids, allDocs ->
        val byId = allDocs.associateBy { it.id }
        ids.mapNotNull { byId[it] }
    }

    @Suppress("UNCHECKED_CAST")
    val uiState: StateFlow<HomeUiState> = combine(
        currentSection,
        currentDocFilter,
        orgRepo.notebooks,
        selectedNotebook,
        sectionsFlow,
        orgRepo.allSections,
        selectedSection,
        orgRepo.allDocuments(),
        documentsFlow,
        favoriteDocumentsFlow,
        orgRepo.recentDocuments(),
        tagRepo.tags,
        selectedTag,
        tagDocumentsFlow,
        orgRepo.trash,
        favRepo.favorites,
    ) { values ->
        val notebooks = values[2] as List<Notebook>
        val rawSelectedNb = values[3] as String?
        val effectiveNb = rawSelectedNb?.takeIf { id -> notebooks.any { it.id == id } }
            ?: notebooks.firstOrNull()?.id
        val sections = values[4] as List<Section>
        val allSections = values[5] as List<Section>
        val rawSelectedSec = values[6] as String?
        val effectiveSec = rawSelectedSec?.takeIf { id -> sections.any { it.id == id } }
        val allDocs = values[7] as List<DocumentMeta>
        val notebookById = notebooks.associateBy { it.id }
        val nbBySec = allSections.mapNotNull { sec ->
            notebookById[sec.notebookId]?.let { nb -> sec.id to nb }
        }.toMap()
        val counts = HashMap<String, Int>()
        allDocs.forEach { doc ->
            val nbId = nbBySec[doc.sectionId]?.id ?: return@forEach
            counts[nbId] = (counts[nbId] ?: 0) + 1
        }
        HomeUiState(
            section = values[0] as HomeSection,
            docFilter = values[1] as HomeDocFilter,
            notebooks = notebooks,
            selectedNotebookId = effectiveNb,
            sections = sections,
            allSections = allSections,
            selectedSectionId = effectiveSec,
            allDocuments = allDocs,
            documents = values[8] as List<DocumentMeta>,
            favoriteDocuments = values[9] as List<DocumentMeta>,
            recentDocuments = values[10] as List<DocumentMeta>,
            tags = values[11] as List<Tag>,
            selectedTagId = values[12] as String?,
            tagDocuments = values[13] as List<DocumentMeta>,
            trash = values[14] as List<TrashItem>,
            favoriteIds = (values[15] as List<com.notebelle.core.model.Favorite>)
                .map { it.targetId }.toSet(),
            docCountByNotebook = counts,
            notebookBySectionId = nbBySec,
            hasLoaded = true,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeUiState())

    fun selectSection(section: HomeSection) {
        currentSection.value = section
        if (section != HomeSection.TAGS) {
            selectedTag.value = null
        }
    }

    fun setDocFilter(filter: HomeDocFilter) {
        currentDocFilter.value = filter
    }

    fun selectNotebook(id: String?) {
        selectedNotebook.value = id
        selectedSection.value = null
        selectedTag.value = null
        if (id != null) {
            currentSection.value = HomeSection.NOTEBOOKS
        }
    }

    fun selectSection(id: String?) {
        selectedSection.value = id
    }

    fun selectTag(id: String?) {
        if (id == null || selectedTag.value == id) {
            selectedTag.value = null
            if (currentSection.value == HomeSection.TAGS) {
                currentSection.value = HomeSection.ALL
            }
        } else {
            selectedTag.value = id
            currentSection.value = HomeSection.TAGS
        }
    }

    fun createNotebook(title: String) {
        viewModelScope.launch {
            val nb = orgRepo.createNotebook(title)
            // Crea una sezione di default trasparente così l'utente può subito aggiungere note.
            val defaultSec = orgRepo.createSection(nb.id, defaultSectionTitle)
            selectedNotebook.value = nb.id
            selectedSection.value = defaultSec.id
            selectedTag.value = null
            currentSection.value = HomeSection.NOTEBOOKS
        }
    }

    fun renameNotebook(id: String, title: String) {
        viewModelScope.launch { orgRepo.renameNotebook(id, title) }
    }

    fun setNotebookLocked(id: String, locked: Boolean) {
        viewModelScope.launch { orgRepo.setNotebookLocked(id, locked) }
    }

    fun setDocumentLocked(id: String, locked: Boolean) {
        viewModelScope.launch { orgRepo.setDocumentLocked(id, locked) }
    }

    fun deleteNotebook(id: String) {
        viewModelScope.launch {
            orgRepo.deleteNotebook(id)
            if (selectedNotebook.value == id) {
                selectedNotebook.value = null
                selectedSection.value = null
                if (currentSection.value == HomeSection.NOTEBOOKS) {
                    currentSection.value = HomeSection.ALL
                }
            }
        }
    }

    fun moveNotebook(id: String, delta: Int) {
        viewModelScope.launch { orgRepo.moveNotebook(id, delta) }
    }

    fun createSection(title: String) {
        val notebookId = selectedNotebook.value ?: uiState.value.selectedNotebookId ?: return
        viewModelScope.launch {
            selectedNotebook.value = notebookId
            val sec = orgRepo.createSection(notebookId, title)
            selectedSection.value = sec.id
        }
    }

    fun renameSection(id: String, title: String) {
        viewModelScope.launch { orgRepo.renameSection(id, title) }
    }

    fun deleteSection(id: String) {
        viewModelScope.launch {
            orgRepo.deleteSection(id)
            if (selectedSection.value == id) selectSection(null)
        }
    }

    fun moveSection(id: String, delta: Int) {
        viewModelScope.launch { orgRepo.moveSection(id, delta) }
    }

    private suspend fun ensureDefaultSectionForNotebook(notebookId: String): String {
        val existing = orgRepo.sections(notebookId).first().firstOrNull()
        return existing?.id ?: orgRepo.createSection(notebookId, defaultSectionTitle).id
    }

    fun createDocument(
        title: String,
        canvasType: CanvasType,
        template: Template = Template.BLANK,
        paperColor: PaperColor = PaperColor.WHITE,
        pageLayoutMode: PageLayoutMode = PageLayoutMode.VERTICAL,
        gridColumns: Int = 0,
        targetNotebookId: String? = null,
        coverStyle: String = com.notebelle.core.model.NoteCoverStyle.PREVIEW.key,
    ) {
        viewModelScope.launch {
            val nbId = targetNotebookId
                ?: selectedNotebook.value
                ?: uiState.value.selectedNotebookId
                ?: orgRepo.notebooks.first().firstOrNull()?.id
                ?: orgRepo.createNotebook(defaultNotebookTitle).id
            val sectionId = ensureDefaultSectionForNotebook(nbId)
            selectedNotebook.value = nbId
            selectedSection.value = sectionId
            orgRepo.createDocument(sectionId, title, canvasType, template, paperColor, pageLayoutMode, gridColumns, coverStyle)
        }
    }

    fun updateDocumentCover(id: String, coverStyle: String) {
        viewModelScope.launch { orgRepo.updateDocumentCover(id, coverStyle) }
    }

    /** Crea subito una nota PAGED per importare un PDF e restituisce l'ID creato su Main thread. */
    fun createDocumentForPdf(
        title: String,
        targetNotebookId: String? = null,
        onCreated: (String) -> Unit,
    ) {
        viewModelScope.launch {
            val nbId = targetNotebookId
                ?: selectedNotebook.value
                ?: uiState.value.selectedNotebookId
                ?: orgRepo.notebooks.first().firstOrNull()?.id
                ?: orgRepo.createNotebook(defaultNotebookTitle).id
            val sectionId = ensureDefaultSectionForNotebook(nbId)
            selectedNotebook.value = nbId
            selectedSection.value = sectionId
            val cleanTitle = title.trim().ifBlank { l10nText(it = "Documento PDF", en = "PDF document") }
            val doc = orgRepo.createDocument(
                sectionId = sectionId,
                title = cleanTitle,
                canvasType = CanvasType.PAGED,
                template = Template.BLANK,
                paperColor = PaperColor.WHITE,
                pageLayoutMode = PageLayoutMode.VERTICAL,
                gridColumns = 0,
                coverStyle = com.notebelle.core.model.NoteCoverStyle.PREVIEW.key,
            )
            onCreated(doc.id)
        }
    }

    /**
     * Importa offline un file StarNote (`.note`) oppure un archivio VGnotes (`.vgdoc` / `.nbdoc`)
     * creando una nuova nota nel quaderno corrente e restituendo un [HomeImportSummary].
     */
    fun importExternalNoteFile(
        uri: android.net.Uri,
        fallbackTitle: String,
        targetNotebookId: String? = null,
        onComplete: (HomeImportSummary) -> Unit,
    ) {
        val docStore = store ?: return
        val ctx = appContext ?: return
        viewModelScope.launch {
            val summary = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val tmpImport = java.io.File.createTempFile("vg_import_", ".bin", ctx.cacheDir)
                try {
                    val copiedBytes = runCatching {
                        ctx.contentResolver.openInputStream(uri)?.use { ins ->
                            java.io.FileOutputStream(tmpImport).use { outs ->
                                ins.copyTo(outs, bufferSize = 64 * 1024)
                            }
                        } ?: 0L
                    }.getOrDefault(0L)
                    if (copiedBytes <= 0L || !tmpImport.isFile) {
                        return@withContext HomeImportSummary(
                            documentId = null,
                            title = fallbackTitle,
                            format = l10nText(it = "Sconosciuto", en = "Unknown"),
                            objectCount = 0,
                            notes = emptyList(),
                            warnings = listOf(l10nText(it = "Impossibile leggere il file selezionato.", en = "Unable to read the selected file.")),
                        )
                    }
                    val nbId = targetNotebookId
                        ?: selectedNotebook.value
                        ?: uiState.value.selectedNotebookId
                        ?: orgRepo.notebooks.first().firstOrNull()?.id
                        ?: orgRepo.createNotebook(defaultNotebookTitle).id
                    val sectionId = ensureDefaultSectionForNotebook(nbId)
                    selectedNotebook.value = nbId
                    selectedSection.value = sectionId

                    // Controlla in streaming su disco se è un archivio VGnotes (.vgdoc / .nbdoc) contenente scene.pb
                    val isVgDoc = runCatching {
                        var hasScenePb = false
                        java.util.zip.ZipInputStream(java.io.BufferedInputStream(java.io.FileInputStream(tmpImport))).use { zis ->
                            var e = zis.nextEntry
                            while (e != null) {
                                if (e.name == "scene.pb") { hasScenePb = true; break }
                                zis.closeEntry()
                                e = zis.nextEntry
                            }
                        }
                        hasScenePb
                    }.getOrDefault(false)

                    if (isVgDoc) {
                        val createdDoc = orgRepo.createDocument(
                            sectionId = sectionId,
                            title = fallbackTitle.ifBlank { l10nText(it = "Nota VGnotes", en = "VGnotes note") },
                            canvasType = CanvasType.PAGED,
                        )
                        val imported = runCatching {
                            java.io.BufferedInputStream(java.io.FileInputStream(tmpImport)).use { ins ->
                                com.notebelle.export.NbDocExporter.importNbDoc(
                                    input = ins,
                                    targetDocumentId = createdDoc.id,
                                    assets = docStore.assets,
                                    targetAudioDir = docStore.audio.audioDir(createdDoc.id),
                                )
                            }
                        }.getOrNull()
                        if (imported == null) {
                            orgRepo.deleteDocument(createdDoc.id)
                            return@withContext HomeImportSummary(
                                null, fallbackTitle, "VGnotes (.vgdoc)", 0, emptyList(),
                                listOf(l10nText(it = "Archivio .vgdoc/.nbdoc danneggiato o non valido.", en = "Corrupted or invalid .vgdoc/.nbdoc archive.")),
                            )
                        }
                        if (imported.importedAudioFiles > 0) {
                            docStore.audio.rewriteManifestDocumentId(createdDoc.id)
                        }
                        val finalTitle = imported.title.ifBlank { fallbackTitle }
                        if (finalTitle != createdDoc.title) orgRepo.renameDocument(createdDoc.id, finalTitle)
                        docStore.saveInitialScene(imported.scene.copy(documentId = createdDoc.id))
                        return@withContext HomeImportSummary(
                            documentId = createdDoc.id,
                            title = finalTitle,
                            format = "VGnotes (.vgdoc)",
                            objectCount = imported.scene.objects.size,
                            notes = listOf(
                                l10nText(
                                    it = "${imported.scene.objects.size} elementi importati",
                                    en = "${imported.scene.objects.size} items imported",
                                ),
                                l10nText(
                                    it = "${imported.importedAssetIds.size} asset preservati",
                                    en = "${imported.importedAssetIds.size} assets preserved",
                                ),
                            ),
                            warnings = emptyList(),
                        )
                    }

                    // Altrimenti importa come StarNote (.note) offline in streaming da disco
                    val createdDoc = orgRepo.createDocument(
                        sectionId = sectionId,
                        title = fallbackTitle.ifBlank { l10nText(it = "Nota StarNote", en = "StarNote note") },
                        canvasType = CanvasType.PAGED,
                        template = Template.BLANK,
                        paperColor = PaperColor.WHITE,
                        pageLayoutMode = PageLayoutMode.VERTICAL,
                    )
                    val pdfMgr = com.notebelle.engine.pdf.PdfManager(ctx)
                    val parsed = try {
                        java.io.BufferedInputStream(java.io.FileInputStream(tmpImport)).use { ins ->
                            com.notebelle.imports.starnote.StarNoteParser.parseToScene(
                                input = ins,
                                targetDocumentId = createdDoc.id,
                                assets = docStore.assets,
                                fallbackTitle = fallbackTitle,
                                pdfInspector = { pdfBytes ->
                                    val tmp = java.io.File.createTempFile("sn_inspect_", ".pdf", ctx.cacheDir)
                                    try {
                                        tmp.writeBytes(pdfBytes)
                                        val handle = pdfMgr.handle(tmp.name, tmp)
                                        if (handle != null && handle.pageCount > 0) {
                                            val sizes = (0 until handle.pageCount).map { idx -> handle.pageSizePoints(idx) }
                                            com.notebelle.imports.starnote.StarNoteParser.PdfPageInfo(handle.pageCount, sizes)
                                        } else null
                                    } finally {
                                        tmp.delete()
                                    }
                                },
                            )
                        }
                    } finally {
                        pdfMgr.closeAll()
                    }
                    if (parsed.title != createdDoc.title) orgRepo.renameDocument(createdDoc.id, parsed.title)
                    if (parsed.scene.canvasType != createdDoc.canvasType || parsed.scene.pageSetup != null) {
                        orgRepo.updateDocumentCanvas(createdDoc.id, parsed.scene.canvasType, parsed.scene.pageSetup)
                    }
                    docStore.saveInitialScene(parsed.scene)
                    HomeImportSummary(
                        documentId = createdDoc.id,
                        title = parsed.title,
                        format = parsed.report.format,
                        objectCount = parsed.report.objectCount,
                        notes = parsed.report.fidelityNotes,
                        warnings = parsed.warnings,
                    )
                } finally {
                    runCatching { tmpImport.delete() }
                }
            }
            onComplete(summary)
        }
    }

    fun renameDocument(id: String, title: String) {
        viewModelScope.launch { orgRepo.renameDocument(id, title) }
    }

    fun deleteDocument(id: String) {
        viewModelScope.launch { orgRepo.deleteDocument(id) }
    }

    fun moveDocument(id: String, delta: Int) {
        viewModelScope.launch { orgRepo.moveDocument(id, delta) }
    }

    fun moveDocumentToSection(documentId: String, targetSectionId: String) {
        viewModelScope.launch { orgRepo.moveDocumentToSection(documentId, targetSectionId) }
    }

    fun moveDocumentToNotebook(documentId: String, targetNotebookId: String) {
        viewModelScope.launch {
            val targetSectionId = ensureDefaultSectionForNotebook(targetNotebookId)
            orgRepo.moveDocumentToSection(documentId, targetSectionId)
        }
    }

    fun toggleFavorite(type: TargetType, id: String) {
        viewModelScope.launch { favRepo.toggle(type, id) }
    }

    fun createTag(name: String) {
        viewModelScope.launch { tagRepo.createTag(name) }
    }

    fun deleteTag(id: String) {
        viewModelScope.launch {
            tagRepo.deleteTag(id)
            if (selectedTag.value == id) selectTag(null)
        }
    }

    fun assignTag(tagId: String, documentId: String) {
        viewModelScope.launch { tagRepo.assign(tagId, TargetType.DOCUMENT, documentId) }
    }

    fun unassignTag(tagId: String, documentId: String) {
        viewModelScope.launch { tagRepo.unassign(tagId, TargetType.DOCUMENT, documentId) }
    }

    fun tagsForDocument(documentId: String): Flow<List<Tag>> =
        tagRepo.tagsFor(TargetType.DOCUMENT, documentId)

    fun restore(item: TrashItem) {
        viewModelScope.launch {
            when (item.targetType) {
                TargetType.NOTEBOOK -> orgRepo.restoreNotebook(item.id)
                TargetType.SECTION -> orgRepo.restoreSection(item.id)
                TargetType.DOCUMENT -> orgRepo.restoreDocument(item.id)
                TargetType.OBJECT -> Unit
            }
        }
    }

    fun deleteForever(item: TrashItem) {
        viewModelScope.launch { orgRepo.deleteForever(item) }
    }

    fun emptyTrash() {
        viewModelScope.launch { orgRepo.emptyTrash() }
    }

    private companion object {
        val defaultNotebookTitle: String get() = l10nText(it = "Personale", en = "Personal")
        val defaultSectionTitle: String get() = l10nText(it = "Generale", en = "General")
    }
}
