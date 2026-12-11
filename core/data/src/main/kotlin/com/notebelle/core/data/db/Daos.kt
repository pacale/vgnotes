package com.notebelle.core.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.RoomDatabase
import androidx.room.Upsert
import androidx.room.util.performSuspending
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery
import kotlinx.coroutines.flow.Flow

@Dao
interface OrganizationDao {

    @Query("SELECT * FROM notebooks WHERE deletedAt IS NULL ORDER BY sortOrder, createdAt")
    fun notebooks(): Flow<List<NotebookEntity>>

    @Query("SELECT * FROM notebooks WHERE id = :id")
    suspend fun notebook(id: String): NotebookEntity?

    @Upsert
    suspend fun upsertNotebook(notebook: NotebookEntity)

    @Query("SELECT * FROM sections WHERE notebookId = :notebookId AND deletedAt IS NULL ORDER BY sortOrder, createdAt")
    fun sections(notebookId: String): Flow<List<SectionEntity>>

    @Query("SELECT * FROM sections WHERE deletedAt IS NULL ORDER BY notebookId, sortOrder, createdAt")
    fun allActiveSections(): Flow<List<SectionEntity>>

    @Query("SELECT * FROM sections WHERE id = :id")
    suspend fun section(id: String): SectionEntity?

    @Upsert
    suspend fun upsertSection(section: SectionEntity)

    @Query("SELECT * FROM documents WHERE sectionId = :sectionId AND deletedAt IS NULL ORDER BY sortOrder, createdAt")
    fun documentsBySection(sectionId: String): Flow<List<DocumentEntity>>

    @Query(
        "SELECT d.* FROM documents d JOIN sections s ON d.sectionId = s.id " +
            "WHERE s.notebookId = :notebookId AND d.deletedAt IS NULL AND s.deletedAt IS NULL " +
            "ORDER BY d.updatedAt DESC",
    )
    fun documentsByNotebook(notebookId: String): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE deletedAt IS NULL ORDER BY updatedAt DESC LIMIT :limit")
    fun recentDocuments(limit: Int): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE deletedAt IS NULL ORDER BY title")
    fun allDocuments(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE id = :id")
    suspend fun document(id: String): DocumentEntity?

    @Upsert
    suspend fun upsertDocument(document: DocumentEntity)

    @Query("SELECT * FROM notebooks WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    fun deletedNotebooks(): Flow<List<NotebookEntity>>

    @Query("SELECT * FROM sections WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    fun deletedSections(): Flow<List<SectionEntity>>

    @Query("SELECT * FROM documents WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    fun deletedDocuments(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM sections WHERE notebookId = :notebookId")
    suspend fun allSectionsOf(notebookId: String): List<SectionEntity>

    @Query("SELECT * FROM documents WHERE sectionId IN (:sectionIds)")
    suspend fun documentsOfSections(sectionIds: List<String>): List<DocumentEntity>

    @Query("DELETE FROM documents WHERE id = :id")
    suspend fun hardDeleteDocument(id: String)

    @Query("DELETE FROM sections WHERE id = :id")
    suspend fun hardDeleteSection(id: String)

    @Query("DELETE FROM notebooks WHERE id = :id")
    suspend fun hardDeleteNotebook(id: String)

    @Query("SELECT * FROM documents WHERE deletedAt IS NOT NULL AND deletedAt < :cutoff")
    suspend fun documentsDeletedBefore(cutoff: Long): List<DocumentEntity>

    @Query("SELECT * FROM sections WHERE deletedAt IS NOT NULL AND deletedAt < :cutoff")
    suspend fun sectionsDeletedBefore(cutoff: Long): List<SectionEntity>

    @Query("SELECT * FROM notebooks WHERE deletedAt IS NOT NULL AND deletedAt < :cutoff")
    suspend fun notebooksDeletedBefore(cutoff: Long): List<NotebookEntity>

    @Query("SELECT COALESCE(MAX(sortOrder), 0) + 1 FROM notebooks WHERE deletedAt IS NULL")
    suspend fun nextNotebookOrder(): Int

    @Query("SELECT COALESCE(MAX(sortOrder), 0) + 1 FROM sections WHERE notebookId = :notebookId AND deletedAt IS NULL")
    suspend fun nextSectionOrder(notebookId: String): Int

    @Query("SELECT COALESCE(MAX(sortOrder), 0) + 1 FROM documents WHERE sectionId = :sectionId AND deletedAt IS NULL")
    suspend fun nextDocumentOrder(sectionId: String): Int

    // Backup & Restore (.vgbackup)
    @Query("SELECT * FROM notebooks")
    suspend fun allNotebooksRaw(): List<NotebookEntity>

    @Query("SELECT * FROM sections")
    suspend fun allSectionsRaw(): List<SectionEntity>

    @Query("SELECT * FROM documents")
    suspend fun allDocumentsRaw(): List<DocumentEntity>

    @Upsert
    suspend fun upsertNotebooks(items: List<NotebookEntity>)

    @Upsert
    suspend fun upsertSections(items: List<SectionEntity>)

    @Upsert
    suspend fun upsertDocuments(items: List<DocumentEntity>)

    @Query("DELETE FROM documents")
    suspend fun clearAllDocuments()

    @Query("DELETE FROM sections")
    suspend fun clearAllSections()

    @Query("DELETE FROM notebooks")
    suspend fun clearAllNotebooks()
}

@Dao
interface TagDao {

    @Query("SELECT * FROM tags ORDER BY name")
    fun tags(): Flow<List<TagEntity>>

    @Upsert
    suspend fun upsertTag(tag: TagEntity)

    @Query("DELETE FROM tags WHERE id = :tagId")
    suspend fun deleteTag(tagId: String)

    @Query("DELETE FROM tag_assignments WHERE tagId = :tagId")
    suspend fun deleteAssignmentsForTag(tagId: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAssignment(assignment: TagAssignmentEntity)

    @Query("DELETE FROM tag_assignments WHERE tagId = :tagId AND targetType = :type AND targetId = :targetId")
    suspend fun deleteAssignment(tagId: String, type: String, targetId: String)

    @Query(
        "SELECT t.* FROM tags t JOIN tag_assignments a ON t.id = a.tagId " +
            "WHERE a.targetType = :type AND a.targetId = :targetId ORDER BY t.name",
    )
    fun tagsFor(type: String, targetId: String): Flow<List<TagEntity>>

    @Query("SELECT targetId FROM tag_assignments WHERE tagId = :tagId AND targetType = 'DOCUMENT'")
    fun documentIdsByTag(tagId: String): Flow<List<String>>

    @Query("SELECT * FROM tag_assignments WHERE targetType = :type AND targetId = :targetId")
    suspend fun assignmentsFor(type: String, targetId: String): List<TagAssignmentEntity>

    @Query("SELECT * FROM tag_assignments WHERE tagId = :tagId")
    suspend fun assignmentsForTag(tagId: String): List<TagAssignmentEntity>

    @Query("DELETE FROM tag_assignments WHERE targetType = :type AND targetId = :targetId")
    suspend fun deleteAssignmentsForTarget(type: String, targetId: String)

    @Query("SELECT t.name FROM tags t JOIN tag_assignments a ON t.id = a.tagId WHERE a.targetType = :type AND a.targetId = :targetId")
    suspend fun tagNamesFor(type: String, targetId: String): List<String>

    // Backup & Restore (.vgbackup)
    @Query("SELECT * FROM tags")
    suspend fun allTagsRaw(): List<TagEntity>

    @Query("SELECT * FROM tag_assignments")
    suspend fun allTagAssignmentsRaw(): List<TagAssignmentEntity>

    @Upsert
    suspend fun upsertTags(items: List<TagEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAssignments(items: List<TagAssignmentEntity>)

    @Query("DELETE FROM tag_assignments")
    suspend fun clearAllTagAssignments()

    @Query("DELETE FROM tags")
    suspend fun clearAllTags()
}

@Dao
interface FavoriteDao {

    @Query("SELECT * FROM favorites ORDER BY sortOrder")
    fun favorites(): Flow<List<FavoriteEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE targetType = :type AND targetId = :targetId)")
    fun isFavorite(type: String, targetId: String): Flow<Boolean>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(favorite: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE targetType = :type AND targetId = :targetId")
    suspend fun delete(type: String, targetId: String)

    @Query("DELETE FROM favorites WHERE targetType = :type AND targetId = :targetId")
    suspend fun deleteByTarget(type: String, targetId: String)

    @Query("SELECT COALESCE(MAX(sortOrder), 0) + 1 FROM favorites")
    suspend fun nextOrder(): Int

    // Backup & Restore (.vgbackup)
    @Query("SELECT * FROM favorites")
    suspend fun allFavoritesRaw(): List<FavoriteEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(items: List<FavoriteEntity>)

    @Query("DELETE FROM favorites")
    suspend fun clearAll()
}

@Dao
interface VersionDao {

    @Query("SELECT * FROM versions WHERE documentId = :documentId ORDER BY createdAt DESC")
    fun versions(documentId: String): Flow<List<VersionEntity>>

    @Query("SELECT * FROM versions WHERE id = :id")
    suspend fun version(id: String): VersionEntity?

    @Query("SELECT * FROM versions WHERE documentId = :documentId AND isManual = 0 ORDER BY createdAt DESC LIMIT 1")
    suspend fun lastAutoVersion(documentId: String): VersionEntity?

    @Query("SELECT * FROM versions WHERE documentId = :documentId ORDER BY createdAt DESC LIMIT 1")
    suspend fun lastVersion(documentId: String): VersionEntity?

    @Insert
    suspend fun insert(version: VersionEntity)

    @Query("DELETE FROM versions WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM versions WHERE documentId = :documentId")
    suspend fun deleteForDocument(documentId: String)

    @Query(
        "SELECT * FROM versions WHERE documentId = :documentId AND isManual = 0 " +
            "ORDER BY createdAt DESC LIMIT -1 OFFSET :keep",
    )
    suspend fun autoVersionsBeyond(documentId: String, keep: Int): List<VersionEntity>

    // Backup & Restore (.vgbackup)
    @Query("SELECT * FROM versions")
    suspend fun allVersionsRaw(): List<VersionEntity>

    @Upsert
    suspend fun upsertAll(items: List<VersionEntity>)

    @Query("DELETE FROM versions")
    suspend fun clearAll()
}

data class SearchResultRow(
    val targetType: String,
    val targetId: String,
    val docId: String,
    val title: String,
    val snippet: String,
    val source: String,
)

// Room 2.8 genera le @RawQuery come connessioni SOLA LETTURA: le scritture FTS
// (CREATE/INSERT/DELETE) usano performSuspending(isReadOnly = false) esplicito,
// altrimenti su DB file falliscono con "attempt to write a readonly database"
// (su DB in-memory il flag read-only è ignorato, da cui il falso positivo nei test).
@Dao
abstract class SearchDao(private val db: RoomDatabase) {

    @Volatile
    private var tableEnsured: Boolean = false

    @RawQuery
    abstract suspend fun searchRows(query: SupportSQLiteQuery): List<SearchResultRow>

    suspend fun ensureTable() {
        if (tableEnsured) return
        performSuspending(db, false, true) { connection ->
            connection.prepare(NoteBelleDatabase.CREATE_SEARCH_INDEX).use { it.step() }
        }
        tableEnsured = true
    }

    suspend fun insert(row: SearchIndexRow) {
        ensureTable()
        performSuspending(db, false, true) { connection ->
            connection.prepare(
                "INSERT INTO search_index(targetType, targetId, docId, title, tags, body, source) VALUES (?, ?, ?, ?, ?, ?, ?)",
            ).use { stmt ->
                stmt.bindText(1, row.targetType)
                stmt.bindText(2, row.targetId)
                stmt.bindText(3, row.docId)
                stmt.bindText(4, row.title)
                stmt.bindText(5, row.tags)
                stmt.bindText(6, row.body)
                stmt.bindText(7, row.source)
                stmt.step()
            }
        }
    }

    suspend fun delete(type: String, targetId: String) {
        ensureTable()
        performSuspending(db, false, true) { connection ->
            connection.prepare("DELETE FROM search_index WHERE targetType = ? AND targetId = ?").use { stmt ->
                stmt.bindText(1, type)
                stmt.bindText(2, targetId)
                stmt.step()
            }
        }
    }

    suspend fun deleteBySource(type: String, targetId: String, source: String) {
        ensureTable()
        performSuspending(db, false, true) { connection ->
            connection.prepare(
                "DELETE FROM search_index WHERE targetType = ? AND targetId = ? AND source = ?",
            ).use { stmt ->
                stmt.bindText(1, type)
                stmt.bindText(2, targetId)
                stmt.bindText(3, source)
                stmt.step()
            }
        }
    }

    suspend fun deleteAllForDocument(docId: String) {
        ensureTable()
        performSuspending(db, false, true) { connection ->
            connection.prepare(
                "DELETE FROM search_index WHERE docId = ? OR (targetType = 'DOCUMENT' AND targetId = ?)",
            ).use { stmt ->
                stmt.bindText(1, docId)
                stmt.bindText(2, docId)
                stmt.step()
            }
        }
    }

    suspend fun clear() {
        ensureTable()
        performSuspending(db, false, true) { connection ->
            connection.prepare("DELETE FROM search_index").use { it.step() }
        }
    }

    suspend fun search(query: String, sourceFilter: String? = null): List<SearchResultRow> {
        ensureTable()
        return if (sourceFilter.isNullOrBlank()) {
            searchRows(
                SimpleSQLiteQuery(
                    "SELECT targetType, targetId, docId, title, " +
                        "snippet(search_index, 5, '', '', '…', 8) AS snippet, source " +
                        "FROM search_index WHERE search_index MATCH ? " +
                        "ORDER BY bm25(search_index, 0.0, 0.0, 0.0, 10.0, 5.0, 1.0, 0.0) LIMIT 50",
                    arrayOf(query),
                ),
            )
        } else {
            searchRows(
                SimpleSQLiteQuery(
                    "SELECT targetType, targetId, docId, title, " +
                        "snippet(search_index, 5, '', '', '…', 8) AS snippet, source " +
                        "FROM search_index WHERE search_index MATCH ? AND source = ? " +
                        "ORDER BY bm25(search_index, 0.0, 0.0, 0.0, 10.0, 5.0, 1.0, 0.0) LIMIT 50",
                    arrayOf(query, sourceFilter),
                ),
            )
        }
    }

    suspend fun existingBody(type: String, targetId: String): String =
        existingBodyBySource(type, targetId, "TYPED")

    suspend fun existingBodyBySource(type: String, targetId: String, source: String): String {
        ensureTable()
        return performSuspending(db, true, false) { connection ->
            connection.prepare(
                "SELECT body FROM search_index WHERE targetType = ? AND targetId = ? AND source = ? LIMIT 1",
            ).use { stmt ->
                stmt.bindText(1, type)
                stmt.bindText(2, targetId)
                stmt.bindText(3, source)
                if (stmt.step()) stmt.getText(0) else ""
            }
        }
    }

    suspend fun rowsForDocument(docId: String): List<SearchIndexRow> {
        ensureTable()
        return performSuspending(db, true, false) { connection ->
            val out = mutableListOf<SearchIndexRow>()
            connection.prepare(
                "SELECT targetType, targetId, docId, title, tags, body, source FROM search_index WHERE docId = ?",
            ).use { stmt ->
                stmt.bindText(1, docId)
                while (stmt.step()) {
                    out += SearchIndexRow(
                        targetType = stmt.getText(0),
                        targetId = stmt.getText(1),
                        docId = stmt.getText(2),
                        title = stmt.getText(3),
                        tags = stmt.getText(4),
                        body = stmt.getText(5),
                        source = stmt.getText(6),
                    )
                }
            }
            out
        }
    }

    suspend fun replace(type: String, targetId: String, row: SearchIndexRow) {
        delete(type, targetId)
        insert(row)
    }

    suspend fun replaceBySource(type: String, targetId: String, source: String, row: SearchIndexRow) {
        deleteBySource(type, targetId, source)
        insert(row)
    }
}

@Dao
interface LinkDao {

    @Query("SELECT * FROM links WHERE sourceDocId = :docId ORDER BY createdAt")
    fun linksFrom(docId: String): Flow<List<LinkEntity>>

    @Query("SELECT * FROM links WHERE targetDocId = :docId ORDER BY createdAt DESC")
    fun backlinks(docId: String): Flow<List<LinkEntity>>

    @Query("SELECT * FROM links WHERE id = :id")
    suspend fun link(id: String): LinkEntity?

    @Upsert
    suspend fun upsert(link: LinkEntity)

    @Query("DELETE FROM links WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM links WHERE sourceDocId = :docId OR targetDocId = :docId")
    suspend fun deleteForDocument(docId: String)

    // Backup & Restore (.vgbackup)
    @Query("SELECT * FROM links")
    suspend fun allLinksRaw(): List<LinkEntity>

    @Upsert
    suspend fun upsertAll(items: List<LinkEntity>)

    @Query("DELETE FROM links")
    suspend fun clearAll()
}

@Dao
interface BookmarkDao {

    @Query("SELECT * FROM bookmarks WHERE documentId = :docId ORDER BY createdAt DESC")
    fun bookmarksForDocument(docId: String): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC")
    fun allBookmarks(): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE id = :id")
    suspend fun bookmark(id: String): BookmarkEntity?

    @Upsert
    suspend fun upsert(bookmark: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM bookmarks WHERE documentId = :docId")
    suspend fun deleteForDocument(docId: String)

    @Query("SELECT * FROM bookmark_pins WHERE sourceDocId = :docId ORDER BY createdAt ASC")
    fun pinsForDocument(docId: String): Flow<List<BookmarkPinEntity>>

    @Query("SELECT * FROM bookmark_pins WHERE id = :id")
    suspend fun pin(id: String): BookmarkPinEntity?

    @Upsert
    suspend fun upsertPin(pin: BookmarkPinEntity)

    @Query("DELETE FROM bookmark_pins WHERE id = :id")
    suspend fun deletePin(id: String)

    @Query("DELETE FROM bookmark_pins WHERE targetBookmarkId = :bookmarkId")
    suspend fun deletePinsForBookmark(bookmarkId: String)

    @Query("UPDATE bookmark_pins SET title = :title, colorArgb = :colorArgb WHERE targetBookmarkId = :bookmarkId")
    suspend fun updatePinsForBookmark(bookmarkId: String, title: String, colorArgb: Int)

    @Query("DELETE FROM bookmark_pins WHERE sourceDocId = :docId OR targetDocId = :docId")
    suspend fun deletePinsForDocument(docId: String)

    // Backup & Restore (.vgbackup)
    @Query("SELECT * FROM bookmarks")
    suspend fun allBookmarksRaw(): List<BookmarkEntity>

    @Query("SELECT * FROM bookmark_pins")
    suspend fun allBookmarkPinsRaw(): List<BookmarkPinEntity>

    @Upsert
    suspend fun upsertBookmarks(items: List<BookmarkEntity>)

    @Upsert
    suspend fun upsertPins(items: List<BookmarkPinEntity>)

    @Query("DELETE FROM bookmark_pins")
    suspend fun clearAllBookmarkPins()

    @Query("DELETE FROM bookmarks")
    suspend fun clearAllBookmarks()
}
