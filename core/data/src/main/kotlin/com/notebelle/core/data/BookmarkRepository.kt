package com.notebelle.core.data

import com.notebelle.core.data.db.BookmarkDao
import com.notebelle.core.data.db.BookmarkEntity
import com.notebelle.core.data.db.BookmarkPinEntity
import com.notebelle.core.model.Bookmark
import com.notebelle.core.model.BookmarkPin
import com.notebelle.core.model.l10nText
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Singleton
class BookmarkRepository @Inject constructor(
    private val dao: BookmarkDao,
) {
    fun bookmarksForDocument(documentId: String): Flow<List<Bookmark>> =
        dao.bookmarksForDocument(documentId).map { list -> list.map { it.toDomain() } }

    fun allBookmarks(): Flow<List<Bookmark>> =
        dao.allBookmarks().map { list -> list.map { it.toDomain() } }

    fun pinsForDocument(documentId: String): Flow<List<BookmarkPin>> =
        dao.pinsForDocument(documentId).map { list -> list.map { it.toDomain() } }

    suspend fun create(
        documentId: String,
        title: String,
        colorArgb: Int,
        worldX: Float,
        worldY: Float,
        zoom: Float,
        pageIndex: Int? = null,
    ): Bookmark {
        val now = System.currentTimeMillis()
        val bookmark = Bookmark(
            id = UUID.randomUUID().toString(),
            documentId = documentId,
            title = title.trim().ifBlank { l10nText("Segnalibro", "Bookmark") },
            colorArgb = colorArgb,
            worldX = worldX,
            worldY = worldY,
            zoom = zoom.coerceIn(0.05f, 64f),
            pageIndex = pageIndex,
            createdAt = now,
        )
        dao.upsert(bookmark.toEntity())
        return bookmark
    }

    suspend fun createPin(
        sourceDocId: String,
        target: Bookmark,
        worldX: Float,
        worldY: Float,
    ): BookmarkPin {
        val pin = BookmarkPin(
            id = UUID.randomUUID().toString(),
            sourceDocId = sourceDocId,
            targetBookmarkId = target.id,
            targetDocId = target.documentId,
            title = target.title,
            colorArgb = target.colorArgb,
            worldX = worldX,
            worldY = worldY,
            targetWorldX = target.worldX,
            targetWorldY = target.worldY,
            targetZoom = target.zoom,
            createdAt = System.currentTimeMillis(),
        )
        dao.upsertPin(pin.toEntity())
        return pin
    }

    suspend fun movePin(id: String, worldX: Float, worldY: Float) {
        val existing = dao.pin(id) ?: return
        dao.upsertPin(existing.copy(worldX = worldX, worldY = worldY))
    }

    suspend fun deletePin(id: String) {
        dao.deletePin(id)
    }

    suspend fun rename(id: String, title: String, colorArgb: Int? = null) {
        val existing = dao.bookmark(id) ?: return
        val newTitle = title.trim().ifBlank { existing.title }
        val newColor = colorArgb ?: existing.colorArgb
        dao.upsert(existing.copy(title = newTitle, colorArgb = newColor))
        dao.updatePinsForBookmark(id, newTitle, newColor)
    }

    suspend fun delete(id: String) {
        dao.deletePinsForBookmark(id)
        dao.delete(id)
    }

    suspend fun deleteForDocument(documentId: String) {
        dao.deletePinsForDocument(documentId)
        dao.deleteForDocument(documentId)
    }

    private fun BookmarkEntity.toDomain(): Bookmark = Bookmark(
        id = id,
        documentId = documentId,
        title = title,
        colorArgb = colorArgb,
        worldX = worldX,
        worldY = worldY,
        zoom = zoom,
        pageIndex = pageIndex,
        createdAt = createdAt,
    )

    private fun Bookmark.toEntity(): BookmarkEntity = BookmarkEntity(
        id = id,
        documentId = documentId,
        title = title,
        colorArgb = colorArgb,
        worldX = worldX,
        worldY = worldY,
        zoom = zoom,
        pageIndex = pageIndex,
        createdAt = createdAt,
    )

    private fun BookmarkPinEntity.toDomain(): BookmarkPin = BookmarkPin(
        id = id,
        sourceDocId = sourceDocId,
        targetBookmarkId = targetBookmarkId,
        targetDocId = targetDocId,
        title = title,
        colorArgb = colorArgb,
        worldX = worldX,
        worldY = worldY,
        targetWorldX = targetWorldX,
        targetWorldY = targetWorldY,
        targetZoom = targetZoom,
        createdAt = createdAt,
    )

    private fun BookmarkPin.toEntity(): BookmarkPinEntity = BookmarkPinEntity(
        id = id,
        sourceDocId = sourceDocId,
        targetBookmarkId = targetBookmarkId,
        targetDocId = targetDocId,
        title = title,
        colorArgb = colorArgb,
        worldX = worldX,
        worldY = worldY,
        targetWorldX = targetWorldX,
        targetWorldY = targetWorldY,
        targetZoom = targetZoom,
        createdAt = createdAt,
    )
}
