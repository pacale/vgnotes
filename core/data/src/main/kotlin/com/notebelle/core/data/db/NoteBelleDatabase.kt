package com.notebelle.core.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        NotebookEntity::class,
        SectionEntity::class,
        DocumentEntity::class,
        TagEntity::class,
        TagAssignmentEntity::class,
        FavoriteEntity::class,
        VersionEntity::class,
        LinkEntity::class,
        BookmarkEntity::class,
        BookmarkPinEntity::class,
    ],
    version = 7,
    exportSchema = false,
)
abstract class NoteBelleDatabase : RoomDatabase() {
    abstract fun organizationDao(): OrganizationDao
    abstract fun tagDao(): TagDao
    abstract fun favoriteDao(): FavoriteDao
    abstract fun versionDao(): VersionDao
    abstract fun searchDao(): SearchDao
    abstract fun linkDao(): LinkDao
    abstract fun bookmarkDao(): BookmarkDao

    companion object {
        const val CREATE_SEARCH_INDEX =
            "CREATE VIRTUAL TABLE IF NOT EXISTS search_index USING fts5(" +
                "targetType, targetId, docId, title, tags, body, source)"

        val CALLBACK = object : Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL(CREATE_SEARCH_INDEX)
            }
        }

        // v2 (M3): template sui documenti + tabella links.
        // Con SQLiteDriver custom (BundledSQLiteDriver) Room 2.8 invoca
        // migrate(SQLiteConnection): senza quell'override la migrazione
        // fallisce con NotImplementedError (e l'upgrade dell'app crasherebbe).
        val MIGRATION_1_2 = object : Migration(1, 2) {
            private val statements = listOf(
                "ALTER TABLE documents ADD COLUMN template TEXT NOT NULL DEFAULT 'BLANK'",
                "CREATE TABLE IF NOT EXISTS links (" +
                    "id TEXT NOT NULL PRIMARY KEY, " +
                    "sourceDocId TEXT NOT NULL, " +
                    "sourceObjectId TEXT, " +
                    "targetDocId TEXT NOT NULL, " +
                    "targetObjectId TEXT, " +
                    "targetX REAL, " +
                    "targetY REAL, " +
                    "label TEXT, " +
                    "createdAt INTEGER NOT NULL)",
                "CREATE INDEX IF NOT EXISTS index_links_sourceDocId ON links(sourceDocId)",
                "CREATE INDEX IF NOT EXISTS index_links_targetDocId ON links(targetDocId)",
            )

            override fun migrate(connection: androidx.sqlite.SQLiteConnection) {
                statements.forEach { sql ->
                    connection.prepare(sql).use { it.step() }
                }
            }

            override fun migrate(db: SupportSQLiteDatabase) {
                statements.forEach { db.execSQL(it) }
            }
        }

        // v3 (Pre-M4): colore carta + disposizione pagine sui documenti.
        val MIGRATION_2_3 = object : Migration(2, 3) {
            private val statements = listOf(
                "ALTER TABLE documents ADD COLUMN paperColor TEXT NOT NULL DEFAULT 'WHITE'",
                "ALTER TABLE documents ADD COLUMN pageLayoutMode TEXT NOT NULL DEFAULT 'VERTICAL'",
            )

            override fun migrate(connection: androidx.sqlite.SQLiteConnection) {
                statements.forEach { sql -> connection.prepare(sql).use { it.step() } }
            }

            override fun migrate(db: SupportSQLiteDatabase) {
                statements.forEach { db.execSQL(it) }
            }
        }

        // v4 (Pre-M4): numero colonne griglia scelto dall'utente.
        val MIGRATION_3_4 = object : Migration(3, 4) {
            private val statements = listOf(
                "ALTER TABLE documents ADD COLUMN gridColumns INTEGER NOT NULL DEFAULT 0",
            )

            override fun migrate(connection: androidx.sqlite.SQLiteConnection) {
                statements.forEach { sql -> connection.prepare(sql).use { it.step() } }
            }

            override fun migrate(db: SupportSQLiteDatabase) {
                statements.forEach { db.execSQL(it) }
            }
        }

        // v5 (Fase 2): tabella bookmarks per segnalibri visivi intra-pagina e cross-nota.
        val MIGRATION_4_5 = object : Migration(4, 5) {
            private val statements = listOf(
                "CREATE TABLE IF NOT EXISTS bookmarks (" +
                    "id TEXT NOT NULL PRIMARY KEY, " +
                    "documentId TEXT NOT NULL, " +
                    "title TEXT NOT NULL, " +
                    "colorArgb INTEGER NOT NULL, " +
                    "worldX REAL NOT NULL, " +
                    "worldY REAL NOT NULL, " +
                    "zoom REAL NOT NULL, " +
                    "pageIndex INTEGER, " +
                    "createdAt INTEGER NOT NULL)",
                "CREATE INDEX IF NOT EXISTS index_bookmarks_documentId ON bookmarks(documentId)",
            )

            override fun migrate(connection: androidx.sqlite.SQLiteConnection) {
                statements.forEach { sql -> connection.prepare(sql).use { it.step() } }
            }

            override fun migrate(db: SupportSQLiteDatabase) {
                statements.forEach { db.execSQL(it) }
            }
        }

        // v6: copertine note (coverStyle) + bandierine segnalibro posizionabili sul foglio (bookmark_pins).
        val MIGRATION_5_6 = object : Migration(5, 6) {
            private val statements = listOf(
                "ALTER TABLE documents ADD COLUMN coverStyle TEXT NOT NULL DEFAULT 'PREVIEW'",
                "CREATE TABLE IF NOT EXISTS bookmark_pins (" +
                    "id TEXT NOT NULL PRIMARY KEY, " +
                    "sourceDocId TEXT NOT NULL, " +
                    "targetBookmarkId TEXT NOT NULL, " +
                    "targetDocId TEXT NOT NULL, " +
                    "title TEXT NOT NULL, " +
                    "colorArgb INTEGER NOT NULL, " +
                    "worldX REAL NOT NULL, " +
                    "worldY REAL NOT NULL, " +
                    "targetWorldX REAL NOT NULL, " +
                    "targetWorldY REAL NOT NULL, " +
                    "targetZoom REAL NOT NULL, " +
                    "createdAt INTEGER NOT NULL)",
                "CREATE INDEX IF NOT EXISTS index_bookmark_pins_sourceDocId ON bookmark_pins(sourceDocId)",
                "CREATE INDEX IF NOT EXISTS index_bookmark_pins_targetBookmarkId ON bookmark_pins(targetBookmarkId)",
            )

            override fun migrate(connection: androidx.sqlite.SQLiteConnection) {
                statements.forEach { sql -> connection.prepare(sql).use { it.step() } }
            }

            override fun migrate(db: SupportSQLiteDatabase) {
                statements.forEach { db.execSQL(it) }
            }
        }

        // v7 (Fase 6B): flag isLocked su quaderni e documenti per privacy e blocco biometrico.
        val MIGRATION_6_7 = object : Migration(6, 7) {
            private val statements = listOf(
                "ALTER TABLE notebooks ADD COLUMN isLocked INTEGER NOT NULL DEFAULT 0",
                "ALTER TABLE documents ADD COLUMN isLocked INTEGER NOT NULL DEFAULT 0",
            )

            override fun migrate(connection: androidx.sqlite.SQLiteConnection) {
                statements.forEach { sql -> connection.prepare(sql).use { it.step() } }
            }

            override fun migrate(db: SupportSQLiteDatabase) {
                statements.forEach { db.execSQL(it) }
            }
        }
    }
}