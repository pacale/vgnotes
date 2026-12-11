package com.notebelle.core.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "notebooks")
data class NotebookEntity(
    @PrimaryKey val id: String,
    val title: String,
    val color: Int,
    val icon: String?,
    val sortOrder: Int,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long?,
    val isLocked: Boolean = false,
)

@Entity(
    tableName = "sections",
    indices = [Index("notebookId")],
)
data class SectionEntity(
    @PrimaryKey val id: String,
    val notebookId: String,
    val title: String,
    val color: Int,
    val sortOrder: Int,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long?,
)

@Entity(
    tableName = "documents",
    indices = [Index("sectionId")],
)
data class DocumentEntity(
    @PrimaryKey val id: String,
    val sectionId: String,
    val title: String,
    val canvasType: String,
    val pageWidth: Float?,
    val pageHeight: Float?,
    val pageGap: Float?,
    val sortOrder: Int,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long?,
    val template: String = "BLANK",
    // Pre-M4: colore carta e disposizione pagine (PAGED), scelti in creazione.
    val paperColor: String = "WHITE",
    val pageLayoutMode: String = "VERTICAL",
    val gridColumns: Int = 0,
    val coverStyle: String = "PREVIEW",
    val isLocked: Boolean = false,
)

@Entity(tableName = "tags")
data class TagEntity(
    @PrimaryKey val id: String,
    val name: String,
    val color: Int,
)

@Entity(
    tableName = "tag_assignments",
    primaryKeys = ["tagId", "targetType", "targetId"],
    indices = [Index("targetType", "targetId")],
)
data class TagAssignmentEntity(
    val tagId: String,
    val targetType: String,
    val targetId: String,
)

@Entity(
    tableName = "favorites",
    primaryKeys = ["targetType", "targetId"],
)
data class FavoriteEntity(
    val targetType: String,
    val targetId: String,
    val sortOrder: Int,
)

@Entity(
    tableName = "versions",
    indices = [Index("documentId")],
)
data class VersionEntity(
    @PrimaryKey val id: String,
    val documentId: String,
    val snapshotPath: String,
    val label: String?,
    val isManual: Boolean,
    val sizeBytes: Long,
    val seq: Long,
    val objectCount: Int,
    val createdAt: Long,
)

// Link tra documenti/punti: sourceObjectId/targetObjectId opzionali (link a
// oggetto), targetX/Y opzionali (link a punto della tela destinazione).
@Entity(
    tableName = "links",
    indices = [Index("sourceDocId"), Index("targetDocId")],
)
data class LinkEntity(
    @PrimaryKey val id: String,
    val sourceDocId: String,
    val sourceObjectId: String?,
    val targetDocId: String,
    val targetObjectId: String?,
    val targetX: Float?,
    val targetY: Float?,
    val label: String?,
    val createdAt: Long,
)

// Fase 2: segnalibri visivi intra-pagina e cross-nota (zona esatta worldX, worldY, zoom).
@Entity(
    tableName = "bookmarks",
    indices = [Index("documentId")],
)
data class BookmarkEntity(
    @PrimaryKey val id: String,
    val documentId: String,
    val title: String,
    val colorArgb: Int,
    val worldX: Float,
    val worldY: Float,
    val zoom: Float,
    val pageIndex: Int?,
    val createdAt: Long,
)

// Bandierina segnalibro visiva posizionata su una pagina e collegata a un segnalibro.
@Entity(
    tableName = "bookmark_pins",
    indices = [Index("sourceDocId"), Index("targetBookmarkId")],
)
data class BookmarkPinEntity(
    @PrimaryKey val id: String,
    val sourceDocId: String,
    val targetBookmarkId: String,
    val targetDocId: String,
    val title: String,
    val colorArgb: Int,
    val worldX: Float,
    val worldY: Float,
    val targetWorldX: Float,
    val targetWorldY: Float,
    val targetZoom: Float,
    val createdAt: Long,
)

// Riga dell'indice FTS5. La tabella virtuale search_index è creata manualmente
// (NoteBelleDatabase.CALLBACK): Room 2.8.5 non processa correttamente le entity @Fts5.
data class SearchIndexRow(
    val targetType: String,
    val targetId: String,
    val docId: String,
    val title: String,
    val tags: String,
    val body: String,
    val source: String,
)
