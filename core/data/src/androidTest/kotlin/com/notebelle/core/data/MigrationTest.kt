package com.notebelle.core.data

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.notebelle.core.data.db.LinkEntity
import com.notebelle.core.data.db.NoteBelleDatabase
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

// Verifica la migrazione 1→2 (M3): colonna template sui documenti esistenti
// e nuova tabella links, senza perdita di dati.
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    private lateinit var dbFile: File
    private lateinit var db: NoteBelleDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        dbFile = File(context.cacheDir, "migration-test-${System.nanoTime()}.db")
        createV1Database(dbFile)
        db = Room.databaseBuilder(context, NoteBelleDatabase::class.java, dbFile.absolutePath)
            .setDriver(BundledSQLiteDriver())
            .addMigrations(
                NoteBelleDatabase.MIGRATION_1_2,
                NoteBelleDatabase.MIGRATION_2_3,
                NoteBelleDatabase.MIGRATION_3_4,
                NoteBelleDatabase.MIGRATION_4_5,
                NoteBelleDatabase.MIGRATION_5_6,
                NoteBelleDatabase.MIGRATION_6_7,
            )
            .build()
    }

    @After
    fun tearDown() {
        db.close()
        dbFile.delete()
        File(dbFile.absolutePath + "-wal").delete()
        File(dbFile.absolutePath + "-shm").delete()
    }

    private fun createV1Database(file: File) {
        val connection = BundledSQLiteDriver().open(file.absolutePath)
        val statements = listOf(
            "CREATE TABLE notebooks (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, color INTEGER NOT NULL, icon TEXT, sortOrder INTEGER NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, deletedAt INTEGER)",
            "CREATE TABLE sections (id TEXT NOT NULL PRIMARY KEY, notebookId TEXT NOT NULL, title TEXT NOT NULL, color INTEGER NOT NULL, sortOrder INTEGER NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, deletedAt INTEGER)",
            "CREATE INDEX index_sections_notebookId ON sections (notebookId)",
            "CREATE TABLE documents (id TEXT NOT NULL PRIMARY KEY, sectionId TEXT NOT NULL, title TEXT NOT NULL, canvasType TEXT NOT NULL, pageWidth REAL, pageHeight REAL, pageGap REAL, sortOrder INTEGER NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, deletedAt INTEGER)",
            "CREATE INDEX index_documents_sectionId ON documents (sectionId)",
            "CREATE TABLE tags (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, color INTEGER NOT NULL)",
            "CREATE TABLE tag_assignments (tagId TEXT NOT NULL, targetType TEXT NOT NULL, targetId TEXT NOT NULL, PRIMARY KEY(tagId, targetType, targetId))",
            "CREATE INDEX index_tag_assignments_targetType_targetId ON tag_assignments (targetType, targetId)",
            "CREATE TABLE favorites (targetType TEXT NOT NULL, targetId TEXT NOT NULL, sortOrder INTEGER NOT NULL, PRIMARY KEY(targetType, targetId))",
            "CREATE TABLE versions (id TEXT NOT NULL PRIMARY KEY, documentId TEXT NOT NULL, snapshotPath TEXT NOT NULL, label TEXT, isManual INTEGER NOT NULL, sizeBytes INTEGER NOT NULL, seq INTEGER NOT NULL, objectCount INTEGER NOT NULL, createdAt INTEGER NOT NULL)",
            "CREATE INDEX index_versions_documentId ON versions (documentId)",
            "INSERT INTO notebooks VALUES ('n1', 'Università', 0xFF1B5FAA, NULL, 1, 100, 100, NULL)",
            "INSERT INTO sections VALUES ('s1', 'n1', 'Anatomia', 0xFF1B5FAA, 1, 100, 100, NULL)",
            "INSERT INTO documents VALUES ('d1', 's1', 'Lezione 01', 'INFINITE', NULL, NULL, NULL, 1, 100, 100, NULL)",
            // Senza user_version Room tratterebbe il DB come nuovo (onCreate)
            // invece di eseguire la migrazione 1→2.
            "PRAGMA user_version = 1",
        )
        statements.forEach { sql ->
            connection.prepare(sql).use { it.step() }
        }
        connection.close()
    }

    @Test
    fun migrationPreservesDataAndAddsTemplate() = runTest {
        val documents = db.organizationDao().allDocuments().first()
        assertEquals(1, documents.size)
        assertEquals("Lezione 01", documents[0].title)
        assertEquals("BLANK", documents[0].template)
        assertEquals(false, documents[0].isLocked)
        assertEquals(false, db.organizationDao().notebook("n1")?.isLocked)
        assertEquals("Anatomia", db.organizationDao().sections("n1").first()[0].title)
    }

    @Test
    fun linksTableWorksAfterMigration() = runTest {
        db.linkDao().upsert(
            LinkEntity("l1", "d1", null, "d2", null, 10f, 20f, "collegamento", 100L),
        )
        val backlinks = db.linkDao().backlinks("d2").first()
        assertEquals(1, backlinks.size)
        assertEquals("d1", backlinks[0].sourceDocId)
        assertEquals(10f, backlinks[0].targetX)
        db.linkDao().deleteForDocument("d1")
        assertNull(db.linkDao().link("l1"))
    }
}