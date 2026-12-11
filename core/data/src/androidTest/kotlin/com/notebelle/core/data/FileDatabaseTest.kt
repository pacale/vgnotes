package com.notebelle.core.data

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.notebelle.core.data.db.NoteBelleDatabase
import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.TargetType
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

// Regressione: su DB FILE le scritture FTS fallivano con "attempt to write a
// readonly database" (Room 2.8 genera le @RawQuery come sola lettura; in-memory
// il flag è ignorato). Questo test usa un DB file reale, come l'app.
@RunWith(AndroidJUnit4::class)
class FileDatabaseTest {

    private lateinit var dbFile: File
    private lateinit var db: NoteBelleDatabase
    private lateinit var repo: OrganizationRepository
    private lateinit var tagRepo: TagRepository
    private lateinit var searchRepo: SearchRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        dbFile = File(context.cacheDir, "test-file-${System.nanoTime()}.db")
        db = Room.databaseBuilder(context, NoteBelleDatabase::class.java, dbFile.absolutePath)
            .setDriver(BundledSQLiteDriver())
            .build()
        repo = OrganizationRepository(db.organizationDao(), db.tagDao(), db.favoriteDao(), db.searchDao(), db.versionDao(), db.linkDao())
        tagRepo = TagRepository(db.tagDao(), db.organizationDao(), db.searchDao())
        searchRepo = SearchRepository(db.searchDao())
    }

    @After
    fun tearDown() {
        db.close()
        dbFile.delete()
        File(dbFile.absolutePath + "-wal").delete()
        File(dbFile.absolutePath + "-shm").delete()
    }

    @Test
    fun createNotebookAndSearchOnFileDatabase() = runTest {
        val notebook = repo.createNotebook("Università")
        val section = repo.createSection(notebook.id, "Anatomia")
        val document = repo.createDocument(section.id, "Lezione 03", CanvasType.INFINITE)
        val tag = tagRepo.createTag("esame")
        tagRepo.assign(tag.id, TargetType.DOCUMENT, document.id)

        assertTrue(searchRepo.search("anatomia").any { it.targetId == section.id })
        assertTrue(searchRepo.search("esame").any { it.targetId == document.id })

        repo.deleteDocument(document.id)
        assertTrue(searchRepo.search("lezione").isEmpty())
        repo.restoreDocument(document.id)
        assertEquals(1, searchRepo.search("lezione").size)
    }

    @Test
    fun trashAndPurgeOnFileDatabase() = runTest {
        val notebook = repo.createNotebook("N")
        val section = repo.createSection(notebook.id, "S")
        val document = repo.createDocument(section.id, "Doc", CanvasType.INFINITE)
        repo.deleteNotebook(notebook.id)
        assertEquals(1, repo.trash.first().count { it.targetType == TargetType.DOCUMENT })
        repo.restoreNotebook(notebook.id)
        assertTrue(repo.trash.first().isEmpty())
        assertEquals(1, searchRepo.search("doc").size)
    }
}
