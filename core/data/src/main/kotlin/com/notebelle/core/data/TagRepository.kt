package com.notebelle.core.data

import com.notebelle.core.data.db.OrganizationDao
import com.notebelle.core.data.db.SearchDao
import com.notebelle.core.data.db.SearchIndexRow
import com.notebelle.core.data.db.TagAssignmentEntity
import com.notebelle.core.data.db.TagDao
import com.notebelle.core.data.db.TagEntity
import com.notebelle.core.model.Tag
import com.notebelle.core.model.TargetType
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Singleton
class TagRepository @Inject constructor(
    private val tagDao: TagDao,
    private val orgDao: OrganizationDao,
    private val searchDao: SearchDao,
) {

    val tags: Flow<List<Tag>> = tagDao.tags().map { list -> list.map { it.toDomain() } }

    fun tagsFor(type: TargetType, targetId: String): Flow<List<Tag>> =
        tagDao.tagsFor(type.name, targetId).map { list -> list.map { it.toDomain() } }

    fun documentIdsByTag(tagId: String): Flow<List<String>> = tagDao.documentIdsByTag(tagId)

    suspend fun createTag(name: String): Tag {
        val tag = Tag(UUID.randomUUID().toString(), name.trim())
        tagDao.upsertTag(TagEntity(tag.id, tag.name, tag.color))
        return tag
    }

    suspend fun deleteTag(tagId: String) {
        val affected = tagDao.assignmentsForTag(tagId)
        tagDao.deleteAssignmentsForTag(tagId)
        tagDao.deleteTag(tagId)
        affected.filter { it.targetType == TargetType.DOCUMENT.name }.forEach { reindexDocument(it.targetId) }
    }

    suspend fun assign(tagId: String, type: TargetType, targetId: String) {
        tagDao.insertAssignment(TagAssignmentEntity(tagId, type.name, targetId))
        if (type == TargetType.DOCUMENT) reindexDocument(targetId)
    }

    suspend fun unassign(tagId: String, type: TargetType, targetId: String) {
        tagDao.deleteAssignment(tagId, type.name, targetId)
        if (type == TargetType.DOCUMENT) reindexDocument(targetId)
    }

    private suspend fun reindexDocument(documentId: String) {
        val document = orgDao.document(documentId) ?: return
        if (document.deletedAt != null) return
        val parentLocked = orgDao.section(document.sectionId)?.let { sec ->
            orgDao.notebook(sec.notebookId)?.isLocked == true
        } ?: false
        if (document.isLocked || parentLocked) {
            searchDao.deleteAllForDocument(documentId)
            return
        }
        val tags = tagDao.tagNamesFor(TargetType.DOCUMENT.name, documentId).joinToString(" ")
        val existingBody = searchDao.existingBodyBySource(TargetType.DOCUMENT.name, documentId, OrganizationRepository.SOURCE_TYPED)
        searchDao.replaceBySource(
            TargetType.DOCUMENT.name,
            documentId,
            OrganizationRepository.SOURCE_TYPED,
            SearchIndexRow(
                TargetType.DOCUMENT.name,
                documentId,
                documentId,
                document.title,
                tags,
                existingBody,
                OrganizationRepository.SOURCE_TYPED,
            ),
        )
    }
}
