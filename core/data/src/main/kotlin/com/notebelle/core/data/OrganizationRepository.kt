package com.notebelle.core.data

import android.content.Context
import com.notebelle.core.data.db.DocumentEntity
import com.notebelle.core.data.db.FavoriteDao
import com.notebelle.core.data.db.NotebookEntity
import com.notebelle.core.data.db.OrganizationDao
import com.notebelle.core.data.db.SearchDao
import com.notebelle.core.data.db.SearchIndexRow
import com.notebelle.core.data.db.SectionEntity
import com.notebelle.core.data.db.TagDao
import com.notebelle.core.data.db.VersionDao
import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.DocumentMeta
import com.notebelle.core.model.Notebook
import com.notebelle.core.model.PageSetup
import com.notebelle.core.model.Section
import com.notebelle.core.model.TargetType
import com.notebelle.core.model.TrashItem
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

@Singleton
class OrganizationRepository @Inject constructor(
    private val orgDao: OrganizationDao,
    private val tagDao: TagDao,
    private val favoriteDao: FavoriteDao,
    private val searchDao: SearchDao,
    private val versionDao: VersionDao,
    private val linkDao: com.notebelle.core.data.db.LinkDao,
    @ApplicationContext private val context: Context? = null,
) {
    constructor(
        orgDao: OrganizationDao,
        tagDao: TagDao,
        favoriteDao: FavoriteDao,
        searchDao: SearchDao,
        versionDao: VersionDao,
        linkDao: com.notebelle.core.data.db.LinkDao,
    ) : this(orgDao, tagDao, favoriteDao, searchDao, versionDao, linkDao, null)

    val notebooks: Flow<List<Notebook>> =
        orgDao.notebooks().map { list -> list.map { it.toDomain() } }

    val allSections: Flow<List<Section>> =
        orgDao.allActiveSections().map { list -> list.map { it.toDomain() } }

    fun sections(notebookId: String): Flow<List<Section>> =
        orgDao.sections(notebookId).map { list -> list.map { it.toDomain() } }

    fun documentsBySection(sectionId: String): Flow<List<DocumentMeta>> =
        orgDao.documentsBySection(sectionId).map { list -> list.map { it.toDomain() } }

    fun allDocuments(): Flow<List<DocumentMeta>> =
        orgDao.allDocuments().map { list -> list.map { it.toDomain() } }

    fun documentsByNotebook(notebookId: String): Flow<List<DocumentMeta>> =
        orgDao.documentsByNotebook(notebookId).map { list -> list.map { it.toDomain() } }

    fun recentDocuments(limit: Int = 20): Flow<List<DocumentMeta>> =
        orgDao.recentDocuments(limit).map { list -> list.map { it.toDomain() } }

    suspend fun document(id: String): DocumentMeta? = orgDao.document(id)?.toDomain()

    suspend fun section(id: String): Section? = orgDao.section(id)?.toDomain()

    suspend fun notebook(id: String): Notebook? = orgDao.notebook(id)?.toDomain()

    val trash: Flow<List<TrashItem>> = combine(
        orgDao.deletedNotebooks(),
        orgDao.deletedSections(),
        orgDao.deletedDocuments(),
    ) { notebooks, sections, documents ->
        (
            notebooks.map { TrashItem(TargetType.NOTEBOOK, it.id, it.title, it.deletedAt ?: 0L) } +
                sections.map { TrashItem(TargetType.SECTION, it.id, it.title, it.deletedAt ?: 0L) } +
                documents.map { TrashItem(TargetType.DOCUMENT, it.id, it.title, it.deletedAt ?: 0L) }
            ).sortedByDescending { it.deletedAt }
    }

    suspend fun createNotebook(title: String): Notebook {
        val now = System.currentTimeMillis()
        val notebook = Notebook(
            id = UUID.randomUUID().toString(),
            title = title.trim(),
            sortOrder = orgDao.nextNotebookOrder(),
            createdAt = now,
            updatedAt = now,
        )
        orgDao.upsertNotebook(
            NotebookEntity(notebook.id, notebook.title, notebook.color, null, notebook.sortOrder, now, now, null),
        )
        indexNotebook(notebook.id, notebook.title)
        return notebook
    }

    suspend fun renameNotebook(id: String, title: String) {
        val existing = orgDao.notebook(id) ?: return
        val updated = existing.copy(title = title.trim(), updatedAt = System.currentTimeMillis())
        orgDao.upsertNotebook(updated)
        if (!updated.isLocked) {
            indexNotebook(id, updated.title)
        } else {
            removeFromIndexes(TargetType.NOTEBOOK, id)
        }
    }

    suspend fun setNotebookLocked(id: String, locked: Boolean) {
        val existing = orgDao.notebook(id) ?: return
        if (existing.isLocked == locked) return
        val updated = existing.copy(isLocked = locked, updatedAt = System.currentTimeMillis())
        orgDao.upsertNotebook(updated)
        val sections = orgDao.allSectionsOf(id)
        val documents = orgDao.documentsOfSections(sections.map { it.id })
        if (locked) {
            removeFromIndexes(TargetType.NOTEBOOK, id)
            sections.forEach { removeFromIndexes(TargetType.SECTION, it.id) }
            documents.forEach { removeFromIndexes(TargetType.DOCUMENT, it.id) }
        } else if (updated.deletedAt == null) {
            indexNotebook(updated.id, updated.title)
            sections.filter { it.deletedAt == null }.forEach { indexSection(it.id, it.title) }
            documents.filter { it.deletedAt == null && !it.isLocked }.forEach { indexDocument(it) }
        }
    }

    suspend fun setDocumentLocked(id: String, locked: Boolean) {
        val existing = orgDao.document(id) ?: return
        if (existing.isLocked == locked) return
        val updated = existing.copy(isLocked = locked, updatedAt = System.currentTimeMillis())
        orgDao.upsertDocument(updated)
        if (locked) {
            removeFromIndexes(TargetType.DOCUMENT, id)
        } else {
            indexDocument(updated)
        }
    }

    suspend fun isDocumentEffectivelyLocked(documentId: String): Boolean {
        val doc = orgDao.document(documentId) ?: return false
        if (doc.isLocked) return true
        val section = orgDao.section(doc.sectionId) ?: return false
        val notebook = orgDao.notebook(section.notebookId) ?: return false
        return notebook.isLocked
    }

    suspend fun deleteNotebook(id: String) {
        val now = System.currentTimeMillis()
        val sections = orgDao.allSectionsOf(id)
        val documents = orgDao.documentsOfSections(sections.map { it.id })
        orgDao.upsertNotebook(orgDao.notebook(id)?.copy(deletedAt = now) ?: return)
        sections.forEach { orgDao.upsertSection(it.copy(deletedAt = now)) }
        documents.forEach { orgDao.upsertDocument(it.copy(deletedAt = now)) }
        documents.forEach { removeFromIndexes(TargetType.DOCUMENT, it.id) }
        sections.forEach { removeFromIndexes(TargetType.SECTION, it.id) }
        removeFromIndexes(TargetType.NOTEBOOK, id)
    }

    suspend fun restoreNotebook(id: String) {
        val notebook = orgDao.notebook(id) ?: return
        orgDao.upsertNotebook(notebook.copy(deletedAt = null))
        val sections = orgDao.allSectionsOf(id)
        sections.forEach { orgDao.upsertSection(it.copy(deletedAt = null)) }
        val documents = orgDao.documentsOfSections(sections.map { it.id })
        documents.forEach {
            val restored = it.copy(deletedAt = null)
            orgDao.upsertDocument(restored)
            if (!notebook.isLocked && !restored.isLocked) indexDocument(restored)
        }
        if (!notebook.isLocked) {
            indexNotebook(id, notebook.title)
            sections.forEach { indexSection(it.id, it.title) }
        }
    }

    suspend fun createSection(notebookId: String, title: String): Section {
        val now = System.currentTimeMillis()
        val section = Section(
            id = UUID.randomUUID().toString(),
            notebookId = notebookId,
            title = title.trim(),
            sortOrder = orgDao.nextSectionOrder(notebookId),
            createdAt = now,
            updatedAt = now,
        )
        orgDao.upsertSection(
            SectionEntity(section.id, notebookId, section.title, section.color, section.sortOrder, now, now, null),
        )
        if (orgDao.notebook(notebookId)?.isLocked != true) {
            indexSection(section.id, section.title)
        }
        return section
    }

    suspend fun renameSection(id: String, title: String) {
        val existing = orgDao.section(id) ?: return
        val updated = existing.copy(title = title.trim(), updatedAt = System.currentTimeMillis())
        orgDao.upsertSection(updated)
        if (orgDao.notebook(updated.notebookId)?.isLocked != true) {
            indexSection(id, updated.title)
        } else {
            removeFromIndexes(TargetType.SECTION, id)
        }
    }

    suspend fun deleteSection(id: String) {
        val now = System.currentTimeMillis()
        val section = orgDao.section(id) ?: return
        orgDao.upsertSection(section.copy(deletedAt = now))
        orgDao.documentsOfSections(listOf(id)).forEach {
            orgDao.upsertDocument(it.copy(deletedAt = now))
            removeFromIndexes(TargetType.DOCUMENT, it.id)
        }
        removeFromIndexes(TargetType.SECTION, id)
    }

    suspend fun restoreSection(id: String) {
        val section = orgDao.section(id) ?: return
        orgDao.upsertSection(section.copy(deletedAt = null))
        val parentNotebook = orgDao.notebook(section.notebookId)
        val notebookLocked = parentNotebook?.isLocked == true
        if (parentNotebook != null && parentNotebook.deletedAt != null) {
            orgDao.upsertNotebook(parentNotebook.copy(deletedAt = null))
            if (!notebookLocked) {
                indexNotebook(parentNotebook.id, parentNotebook.title)
            }
        }
        orgDao.documentsOfSections(listOf(id)).forEach {
            val restored = it.copy(deletedAt = null)
            orgDao.upsertDocument(restored)
            if (!notebookLocked && !restored.isLocked) {
                indexDocument(restored)
            }
        }
        if (!notebookLocked) {
            indexSection(id, section.title)
        }
    }

    suspend fun createDocument(
        sectionId: String,
        title: String,
        canvasType: CanvasType,
        template: com.notebelle.core.model.Template = com.notebelle.core.model.Template.BLANK,
        paperColor: com.notebelle.core.model.PaperColor = com.notebelle.core.model.PaperColor.WHITE,
        pageLayoutMode: com.notebelle.core.model.PageLayoutMode = com.notebelle.core.model.PageLayoutMode.VERTICAL,
        gridColumns: Int = 0,
        coverStyle: String = com.notebelle.core.model.NoteCoverStyle.PREVIEW.key,
    ): DocumentMeta {
        val now = System.currentTimeMillis()
        val setup = if (canvasType == CanvasType.PAGED) PageSetup() else null
        val document = DocumentMeta(
            id = UUID.randomUUID().toString(),
            sectionId = sectionId,
            title = title.trim(),
            canvasType = canvasType,
            pageSetup = setup,
            sortOrder = orgDao.nextDocumentOrder(sectionId),
            createdAt = now,
            updatedAt = now,
            template = template,
            paperColor = paperColor,
            pageLayoutMode = pageLayoutMode,
            gridColumns = gridColumns,
            coverStyle = coverStyle,
        )
        orgDao.upsertDocument(document.toEntity())
        indexDocument(document.toEntity())
        return document
    }

    suspend fun updateDocumentCover(id: String, coverStyle: String) {
        val existing = orgDao.document(id) ?: return
        orgDao.upsertDocument(existing.copy(coverStyle = coverStyle, updatedAt = System.currentTimeMillis()))
    }

    suspend fun renameDocument(id: String, title: String) {
        val existing = orgDao.document(id) ?: return
        val updated = existing.copy(title = title.trim(), updatedAt = System.currentTimeMillis())
        orgDao.upsertDocument(updated)
        indexDocument(updated)
    }

    suspend fun updateDocumentCanvas(id: String, canvasType: CanvasType, pageSetup: PageSetup?) {
        updateDocumentMetadata(
            id = id,
            canvasType = canvasType,
            pageSetup = pageSetup,
            updatePageSetup = true,
        )
    }

    suspend fun updateDocumentMetadata(
        id: String,
        canvasType: CanvasType? = null,
        pageSetup: PageSetup? = null,
        updatePageSetup: Boolean = false,
        template: com.notebelle.core.model.Template? = null,
        paperColor: com.notebelle.core.model.PaperColor? = null,
        pageLayoutMode: com.notebelle.core.model.PageLayoutMode? = null,
        gridColumns: Int? = null,
    ) {
        val existing = orgDao.document(id) ?: return
        orgDao.upsertDocument(
            existing.copy(
                canvasType = canvasType?.name ?: existing.canvasType,
                pageWidth = if (updatePageSetup) pageSetup?.width else existing.pageWidth,
                pageHeight = if (updatePageSetup) pageSetup?.height else existing.pageHeight,
                pageGap = if (updatePageSetup) pageSetup?.gap else existing.pageGap,
                template = template?.name ?: existing.template,
                paperColor = paperColor?.name ?: existing.paperColor,
                pageLayoutMode = pageLayoutMode?.name ?: existing.pageLayoutMode,
                gridColumns = gridColumns ?: existing.gridColumns,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun touchDocument(id: String) {
        val existing = orgDao.document(id) ?: return
        orgDao.upsertDocument(existing.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun deleteDocument(id: String) {
        val existing = orgDao.document(id) ?: return
        orgDao.upsertDocument(existing.copy(deletedAt = System.currentTimeMillis()))
        removeFromIndexes(TargetType.DOCUMENT, id)
    }

    suspend fun restoreDocument(id: String) {
        val existing = orgDao.document(id) ?: return
        val restored = existing.copy(deletedAt = null)
        orgDao.upsertDocument(restored)
        val parentSection = orgDao.section(existing.sectionId)
        val parentNotebook = parentSection?.let { orgDao.notebook(it.notebookId) }
        val notebookLocked = parentNotebook?.isLocked == true
        if (parentSection != null && parentSection.deletedAt != null) {
            orgDao.upsertSection(parentSection.copy(deletedAt = null))
            if (!notebookLocked) {
                indexSection(parentSection.id, parentSection.title)
            }
            if (parentNotebook != null && parentNotebook.deletedAt != null) {
                orgDao.upsertNotebook(parentNotebook.copy(deletedAt = null))
                if (!notebookLocked) {
                    indexNotebook(parentNotebook.id, parentNotebook.title)
                }
            }
        }
        if (!notebookLocked && !restored.isLocked) {
            indexDocument(restored)
        }
    }

    suspend fun moveDocumentToSection(documentId: String, targetSectionId: String) {
        val existing = orgDao.document(documentId) ?: return
        if (existing.sectionId == targetSectionId) return
        val targetSection = orgDao.section(targetSectionId) ?: return
        if (targetSection.deletedAt != null) return
        val nextOrder = orgDao.nextDocumentOrder(targetSectionId)
        val moved = existing.copy(
            sectionId = targetSectionId,
            sortOrder = nextOrder,
            updatedAt = System.currentTimeMillis(),
        )
        orgDao.upsertDocument(moved)
        indexDocument(moved)
    }

    suspend fun moveNotebook(id: String, delta: Int) {
        val list = orgDao.notebooks().first()
        swapOrder(list, id, delta) { orgDao.upsertNotebook(it) }
    }

    suspend fun moveSection(id: String, delta: Int) {
        val section = orgDao.section(id) ?: return
        val list = orgDao.sections(section.notebookId).first()
        swapOrder(list, id, delta) { orgDao.upsertSection(it) }
    }

    suspend fun moveDocument(id: String, delta: Int) {
        val document = orgDao.document(id) ?: return
        val list = orgDao.documentsBySection(document.sectionId).first()
        swapOrder(list, id, delta) { orgDao.upsertDocument(it) }
    }

    private suspend fun <T> swapOrder(list: List<T>, id: String, delta: Int, upsert: suspend (T) -> Unit)
        where T : Any {
        val indexOf = list.indexOfFirst { entityId(it) == id }
        val target = indexOf + delta
        if (indexOf < 0 || target < 0 || target >= list.size) return
        val a = list[indexOf]
        val b = list[target]
        upsert(withOrder(a, entityOrder(b)))
        upsert(withOrder(b, entityOrder(a)))
    }

    private fun entityId(entity: Any): String = when (entity) {
        is NotebookEntity -> entity.id
        is SectionEntity -> entity.id
        is DocumentEntity -> entity.id
        else -> ""
    }

    private fun entityOrder(entity: Any): Int = when (entity) {
        is NotebookEntity -> entity.sortOrder
        is SectionEntity -> entity.sortOrder
        is DocumentEntity -> entity.sortOrder
        else -> 0
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> withOrder(entity: T, order: Int): T = when (entity) {
        is NotebookEntity -> entity.copy(sortOrder = order) as T
        is SectionEntity -> entity.copy(sortOrder = order) as T
        is DocumentEntity -> entity.copy(sortOrder = order) as T
        else -> entity
    }

    suspend fun deleteForever(item: TrashItem) {
        when (item.targetType) {
            TargetType.DOCUMENT -> purgeDocument(item.id)
            TargetType.SECTION -> {
                orgDao.documentsOfSections(listOf(item.id)).forEach { purgeDocument(it.id) }
                orgDao.hardDeleteSection(item.id)
                tagDao.deleteAssignmentsForTarget(TargetType.SECTION.name, item.id)
                favoriteDao.deleteByTarget(TargetType.SECTION.name, item.id)
                searchDao.delete(TargetType.SECTION.name, item.id)
            }
            TargetType.NOTEBOOK -> {
                val sections = orgDao.allSectionsOf(item.id)
                sections.forEach { section ->
                    orgDao.documentsOfSections(listOf(section.id)).forEach { purgeDocument(it.id) }
                    orgDao.hardDeleteSection(section.id)
                    tagDao.deleteAssignmentsForTarget(TargetType.SECTION.name, section.id)
                    searchDao.delete(TargetType.SECTION.name, section.id)
                }
                orgDao.hardDeleteNotebook(item.id)
                tagDao.deleteAssignmentsForTarget(TargetType.NOTEBOOK.name, item.id)
                favoriteDao.deleteByTarget(TargetType.NOTEBOOK.name, item.id)
                searchDao.delete(TargetType.NOTEBOOK.name, item.id)
            }
            TargetType.OBJECT -> Unit
        }
    }

    // Ritorna gli id dei documenti eliminati definitivamente (per la pulizia file).
    suspend fun purge(cutoff: Long): List<String> {
        val purgedDocs = mutableListOf<String>()
        orgDao.documentsDeletedBefore(cutoff).forEach {
            purgeDocument(it.id)
            purgedDocs.add(it.id)
        }
        orgDao.sectionsDeletedBefore(cutoff).forEach { section ->
            orgDao.documentsOfSections(listOf(section.id)).forEach {
                purgeDocument(it.id)
                purgedDocs.add(it.id)
            }
            orgDao.hardDeleteSection(section.id)
            tagDao.deleteAssignmentsForTarget(TargetType.SECTION.name, section.id)
            favoriteDao.deleteByTarget(TargetType.SECTION.name, section.id)
        }
        orgDao.notebooksDeletedBefore(cutoff).forEach { notebook ->
            val sections = orgDao.allSectionsOf(notebook.id)
            sections.forEach { section ->
                orgDao.documentsOfSections(listOf(section.id)).forEach {
                    purgeDocument(it.id)
                    purgedDocs.add(it.id)
                }
                orgDao.hardDeleteSection(section.id)
                tagDao.deleteAssignmentsForTarget(TargetType.SECTION.name, section.id)
            }
            orgDao.hardDeleteNotebook(notebook.id)
            tagDao.deleteAssignmentsForTarget(TargetType.NOTEBOOK.name, notebook.id)
            favoriteDao.deleteByTarget(TargetType.NOTEBOOK.name, notebook.id)
        }
        return purgedDocs
    }

    suspend fun emptyTrash(): List<String> = purge(Long.MAX_VALUE)

    private suspend fun purgeDocument(id: String) {
        val versions = runCatching { versionDao.versions(id).first() }.getOrDefault(emptyList())
        withContext(Dispatchers.IO) {
            versions.forEach { runCatching { File(it.snapshotPath).delete() } }
            context?.let { ctx ->
                runCatching { File(ctx.filesDir, "store/documents/$id").deleteRecursively() }
            }
        }
        orgDao.hardDeleteDocument(id)
        searchDao.deleteAllForDocument(id)
        tagDao.deleteAssignmentsForTarget(TargetType.DOCUMENT.name, id)
        favoriteDao.deleteByTarget(TargetType.DOCUMENT.name, id)
        versionDao.deleteForDocument(id)
        linkDao.deleteForDocument(id)
    }

    suspend fun reindexAll() {
        val existingRowsByDoc = HashMap<String, List<SearchIndexRow>>()
        val notebooks = orgDao.notebooks().first()
        notebooks.forEach { notebook ->
            val sections = orgDao.sections(notebook.id).first()
            sections.forEach { section ->
                val documents = orgDao.documentsBySection(section.id).first()
                documents.forEach { doc ->
                    val rows = searchDao.rowsForDocument(doc.id)
                    if (rows.isNotEmpty()) existingRowsByDoc[doc.id] = rows
                }
            }
        }
        searchDao.clear()
        notebooks.filter { !it.isLocked }.forEach { notebook ->
            indexNotebook(notebook.id, notebook.title)
            val sections = orgDao.sections(notebook.id).first()
            sections.forEach { section ->
                indexSection(section.id, section.title)
                val documents = orgDao.documentsBySection(section.id).first()
                documents.filter { !it.isLocked }.forEach { doc ->
                    val tags = tagDao.tagNamesFor(TargetType.DOCUMENT.name, doc.id).joinToString(" ")
                    val prevRows = existingRowsByDoc[doc.id].orEmpty()
                    val typedBody = prevRows.firstOrNull {
                        it.targetType == TargetType.DOCUMENT.name && it.source == SOURCE_TYPED
                    }?.body.orEmpty()
                    searchDao.replaceBySource(
                        TargetType.DOCUMENT.name,
                        doc.id,
                        SOURCE_TYPED,
                        SearchIndexRow(TargetType.DOCUMENT.name, doc.id, doc.id, doc.title, tags, typedBody, SOURCE_TYPED),
                    )
                    // Preserva gli indici multi-sorgente (OCR, HWR, TRANSCRIPT) per i documenti sbloccati
                    prevRows.filter { it.source != SOURCE_TYPED && it.body.isNotBlank() }.forEach { row ->
                        val updatedTitle = if (row.source == SOURCE_TRANSCRIPT) row.title else doc.title
                        searchDao.replaceBySource(
                            row.targetType,
                            row.targetId,
                            row.source,
                            row.copy(title = updatedTitle, tags = tags),
                        )
                    }
                }
            }
        }
    }

    internal suspend fun indexDocument(document: DocumentEntity) {
        if (document.deletedAt != null) return
        if (document.isLocked || isSectionParentNotebookLocked(document.sectionId)) {
            removeFromIndexes(TargetType.DOCUMENT, document.id)
            return
        }
        val tags = tagDao.tagNamesFor(TargetType.DOCUMENT.name, document.id).joinToString(" ")
        val existingBody = searchDao.existingBodyBySource(TargetType.DOCUMENT.name, document.id, SOURCE_TYPED)
        searchDao.replaceBySource(
            TargetType.DOCUMENT.name,
            document.id,
            SOURCE_TYPED,
            SearchIndexRow(TargetType.DOCUMENT.name, document.id, document.id, document.title, tags, existingBody, SOURCE_TYPED),
        )
    }

    // Corpo testuale del documento (oggetti testo, celle tabella, titoli riquadri): chiamato
    // dall'editor con debounce quando il contenuto testuale cambia.
    suspend fun indexDocumentBody(documentId: String, body: String) {
        val document = orgDao.document(documentId) ?: return
        if (document.deletedAt != null) return
        if (document.isLocked || isSectionParentNotebookLocked(document.sectionId)) {
            removeFromIndexes(TargetType.DOCUMENT, documentId)
            return
        }
        val tags = tagDao.tagNamesFor(TargetType.DOCUMENT.name, documentId).joinToString(" ")
        searchDao.replaceBySource(
            TargetType.DOCUMENT.name,
            documentId,
            SOURCE_TYPED,
            SearchIndexRow(TargetType.DOCUMENT.name, documentId, documentId, document.title, tags, body, SOURCE_TYPED),
        )
    }

    // Testo estratto da PDF (nativo + OCR su scansioni/immagini).
    suspend fun indexDocumentOcr(documentId: String, ocrText: String) {
        val document = orgDao.document(documentId) ?: return
        if (document.deletedAt != null) return
        if (document.isLocked || isSectionParentNotebookLocked(document.sectionId)) {
            removeFromIndexes(TargetType.DOCUMENT, documentId)
            return
        }
        val clean = ocrText.trim()
        if (clean.isEmpty()) {
            searchDao.deleteBySource(TargetType.DOCUMENT.name, documentId, SOURCE_OCR)
            return
        }
        val tags = tagDao.tagNamesFor(TargetType.DOCUMENT.name, documentId).joinToString(" ")
        searchDao.replaceBySource(
            TargetType.DOCUMENT.name,
            documentId,
            SOURCE_OCR,
            SearchIndexRow(TargetType.DOCUMENT.name, documentId, documentId, document.title, tags, clean, SOURCE_OCR),
        )
    }

    // Testo riconosciuto dalla scrittura a mano (ML Kit Digital Ink on-device).
    suspend fun indexDocumentHandwriting(documentId: String, hwrText: String) {
        val document = orgDao.document(documentId) ?: return
        if (document.deletedAt != null) return
        if (document.isLocked || isSectionParentNotebookLocked(document.sectionId)) {
            removeFromIndexes(TargetType.DOCUMENT, documentId)
            return
        }
        val clean = hwrText.trim()
        if (clean.isEmpty()) {
            searchDao.deleteBySource(TargetType.DOCUMENT.name, documentId, SOURCE_HWR)
            return
        }
        val tags = tagDao.tagNamesFor(TargetType.DOCUMENT.name, documentId).joinToString(" ")
        searchDao.replaceBySource(
            TargetType.DOCUMENT.name,
            documentId,
            SOURCE_HWR,
            SearchIndexRow(TargetType.DOCUMENT.name, documentId, documentId, document.title, tags, clean, SOURCE_HWR),
        )
    }

    // Trascrizione audio di una singola traccia (indicizzata come OBJECT con targetId="transcript:<docId>:<trackId>").
    suspend fun indexDocumentTranscript(
        documentId: String,
        trackId: String,
        trackTitle: String,
        transcriptText: String,
    ) {
        val document = orgDao.document(documentId) ?: return
        if (document.deletedAt != null) return
        if (document.isLocked || isSectionParentNotebookLocked(document.sectionId)) {
            removeFromIndexes(TargetType.DOCUMENT, documentId)
            return
        }
        val targetId = transcriptSearchTargetId(documentId, trackId)
        val clean = transcriptText.trim()
        if (clean.isEmpty()) {
            searchDao.deleteBySource(TargetType.OBJECT.name, targetId, SOURCE_TRANSCRIPT)
            return
        }
        val tags = tagDao.tagNamesFor(TargetType.DOCUMENT.name, documentId).joinToString(" ")
        val displayTitle = if (trackTitle.isNotBlank()) "${document.title} · $trackTitle" else document.title
        searchDao.replaceBySource(
            TargetType.OBJECT.name,
            targetId,
            SOURCE_TRANSCRIPT,
            SearchIndexRow(TargetType.OBJECT.name, targetId, documentId, displayTitle, tags, clean, SOURCE_TRANSCRIPT),
        )
    }

    suspend fun deleteDocumentTranscriptIndex(documentId: String, trackId: String) {
        searchDao.deleteBySource(
            TargetType.OBJECT.name,
            transcriptSearchTargetId(documentId, trackId),
            SOURCE_TRANSCRIPT,
        )
    }

    private suspend fun isSectionParentNotebookLocked(sectionId: String): Boolean {
        val section = orgDao.section(sectionId) ?: return false
        return orgDao.notebook(section.notebookId)?.isLocked == true
    }

    private suspend fun indexNotebook(id: String, title: String) {
        val tags = tagDao.tagNamesFor(TargetType.NOTEBOOK.name, id).joinToString(" ")
        searchDao.replaceBySource(
            TargetType.NOTEBOOK.name, id, SOURCE_TYPED,
            SearchIndexRow(TargetType.NOTEBOOK.name, id, "", title, tags, "", SOURCE_TYPED),
        )
    }

    private suspend fun indexSection(id: String, title: String) {
        val tags = tagDao.tagNamesFor(TargetType.SECTION.name, id).joinToString(" ")
        searchDao.replaceBySource(
            TargetType.SECTION.name, id, SOURCE_TYPED,
            SearchIndexRow(TargetType.SECTION.name, id, "", title, tags, "", SOURCE_TYPED),
        )
    }

    private suspend fun removeFromIndexes(type: TargetType, id: String) {
        if (type == TargetType.DOCUMENT) {
            searchDao.deleteAllForDocument(id)
        } else {
            searchDao.delete(type.name, id)
        }
    }

    companion object {
        const val SOURCE_TYPED = "TYPED"
        const val SOURCE_OCR = "OCR"
        const val SOURCE_HWR = "HWR"
        const val SOURCE_TRANSCRIPT = "TRANSCRIPT"

        fun transcriptSearchTargetId(documentId: String, trackId: String): String =
            "transcript:$documentId:$trackId"

        fun parseTranscriptTrackId(targetId: String): String? {
            if (!targetId.startsWith("transcript:")) return null
            val parts = targetId.split(':')
            return if (parts.size >= 3) parts.drop(2).joinToString(":") else null
        }
    }
}
