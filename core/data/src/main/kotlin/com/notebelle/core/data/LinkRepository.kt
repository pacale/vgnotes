package com.notebelle.core.data

import com.notebelle.core.data.db.LinkDao
import com.notebelle.core.model.LinkInfo
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Singleton
class LinkRepository @Inject constructor(
    private val linkDao: LinkDao,
) {

    fun linksFrom(documentId: String): Flow<List<LinkInfo>> =
        linkDao.linksFrom(documentId).map { list -> list.map { it.toDomain() } }

    // Backlink automatici: tutti i link che puntano a questo documento.
    fun backlinks(documentId: String): Flow<List<LinkInfo>> =
        linkDao.backlinks(documentId).map { list -> list.map { it.toDomain() } }

    suspend fun createLink(
        sourceDocId: String,
        targetDocId: String,
        sourceObjectId: String? = null,
        targetObjectId: String? = null,
        targetX: Float? = null,
        targetY: Float? = null,
        label: String? = null,
    ): LinkInfo {
        val link = LinkInfo(
            id = UUID.randomUUID().toString(),
            sourceDocId = sourceDocId,
            sourceObjectId = sourceObjectId,
            targetDocId = targetDocId,
            targetObjectId = targetObjectId,
            targetX = targetX,
            targetY = targetY,
            label = label,
            createdAt = System.currentTimeMillis(),
        )
        linkDao.upsert(link.toEntity())
        return link
    }

    suspend fun deleteLink(id: String) {
        linkDao.delete(id)
    }

    suspend fun deleteForDocument(documentId: String) {
        linkDao.deleteForDocument(documentId)
    }
}