package com.notebelle.core.data

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.notebelle.core.data.db.NoteBelleDatabase
import com.notebelle.core.model.BrushSpec
import com.notebelle.core.model.BrushType
import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.Scene
import com.notebelle.core.model.SceneObject
import com.notebelle.core.model.StrokeData
import com.notebelle.core.model.StrokePoint
import com.notebelle.core.model.TargetType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OrganizationRepositoryTest {

    private lateinit var db: NoteBelleDatabase
    private lateinit var repo: OrganizationRepository
    private lateinit var tagRepo: TagRepository
    private lateinit var favoriteRepo: FavoriteRepository
    private lateinit var searchRepo: SearchRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            NoteBelleDatabase::class.java,
        ).allowMainThreadQueries()
            .setDriver(BundledSQLiteDriver())
            .addCallback(NoteBelleDatabase.CALLBACK).build()
        repo = OrganizationRepository(db.organizationDao(), db.tagDao(), db.favoriteDao(), db.searchDao(), db.versionDao(), db.linkDao())
        tagRepo = TagRepository(db.tagDao(), db.organizationDao(), db.searchDao())
        favoriteRepo = FavoriteRepository(db.favoriteDao())
        searchRepo = SearchRepository(db.searchDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun createHierarchyAndList() = runTest {
        val notebook = repo.createNotebook("Università")
        val section = repo.createSection(notebook.id, "Anatomia")
        val document = repo.createDocument(section.id, "Lezione 03", CanvasType.INFINITE)

        assertEquals(listOf("Università"), repo.notebooks.first().map { it.title })
        assertEquals(listOf("Anatomia"), repo.sections(notebook.id).first().map { it.title })
        assertEquals(listOf("Lezione 03"), repo.documentsBySection(section.id).first().map { it.title })
        assertEquals(listOf(document.id), repo.recentDocuments().first().map { it.id })
    }

    @Test
    fun softDeleteAndRestoreDocument() = runTest {
        val notebook = repo.createNotebook("N")
        val section = repo.createSection(notebook.id, "S")
        val document = repo.createDocument(section.id, "Doc", CanvasType.INFINITE)

        repo.deleteDocument(document.id)
        assertTrue(repo.documentsBySection(section.id).first().isEmpty())
        assertEquals(listOf(document.id), repo.trash.first().map { it.id })
        assertTrue(searchRepo.search("Doc").isEmpty())

        repo.restoreDocument(document.id)
        assertEquals(listOf("Doc"), repo.documentsBySection(section.id).first().map { it.title })
        assertTrue(repo.trash.first().isEmpty())
        assertEquals(1, searchRepo.search("Doc").size)
    }

    @Test
    fun deleteNotebookCascadesAndRestore() = runTest {
        val notebook = repo.createNotebook("N")
        val section = repo.createSection(notebook.id, "S")
        repo.createDocument(section.id, "Doc", CanvasType.INFINITE)

        repo.deleteNotebook(notebook.id)
        assertTrue(repo.notebooks.first().isEmpty())
        assertTrue(repo.trash.first().any { it.targetType == TargetType.DOCUMENT })

        repo.restoreNotebook(notebook.id)
        assertEquals(1, repo.notebooks.first().size)
        assertEquals(1, repo.documentsByNotebook(notebook.id).first().size)
        assertTrue(repo.trash.first().isEmpty())
    }

    @Test
    fun searchFindsTitleAndTags() = runTest {
        val notebook = repo.createNotebook("Università")
        val section = repo.createSection(notebook.id, "Anatomia")
        val document = repo.createDocument(section.id, "Lezione di anatomia", CanvasType.INFINITE)
        val tag = tagRepo.createTag("esame")
        tagRepo.assign(tag.id, TargetType.DOCUMENT, document.id)

        val byTitle = searchRepo.search("anatomia")
        assertTrue(byTitle.any { it.targetId == document.id })
        val byTag = searchRepo.search("esame")
        assertTrue(byTag.any { it.targetId == document.id })
        assertTrue(searchRepo.search("inesistente").isEmpty())
    }

    @Test
    fun favoritesToggle() = runTest {
        val notebook = repo.createNotebook("N")
        val section = repo.createSection(notebook.id, "S")
        val document = repo.createDocument(section.id, "Doc", CanvasType.INFINITE)

        favoriteRepo.toggle(TargetType.DOCUMENT, document.id)
        assertTrue(favoriteRepo.isFavorite(TargetType.DOCUMENT, document.id).first())
        assertEquals(1, favoriteRepo.favorites.first().size)
        favoriteRepo.toggle(TargetType.DOCUMENT, document.id)
        assertFalse(favoriteRepo.isFavorite(TargetType.DOCUMENT, document.id).first())
    }

    @Test
    fun purgeRemovesOnlyOldItems() = runTest {
        val notebook = repo.createNotebook("N")
        val section = repo.createSection(notebook.id, "S")
        val old = repo.createDocument(section.id, "Vecchio", CanvasType.INFINITE)
        val recent = repo.createDocument(section.id, "Recente", CanvasType.INFINITE)
        repo.deleteDocument(old.id)
        repo.deleteDocument(recent.id)
        // invecchia solo il primo oltre la soglia
        db.organizationDao().upsertDocument(
            db.organizationDao().document(old.id)!!.copy(deletedAt = System.currentTimeMillis() - 31L * 24 * 3600 * 1000),
        )

        val purged = repo.purge(System.currentTimeMillis() - 30L * 24 * 3600 * 1000)
        assertEquals(listOf(old.id), purged)
        assertNull(db.organizationDao().document(old.id))
        assertEquals(listOf(recent.id), repo.trash.first().map { it.id })
    }

    @Test
    fun tagFilterListsDocuments() = runTest {
        val notebook = repo.createNotebook("N")
        val section = repo.createSection(notebook.id, "S")
        val a = repo.createDocument(section.id, "A", CanvasType.INFINITE)
        repo.createDocument(section.id, "B", CanvasType.INFINITE)
        val tag = tagRepo.createTag("importante")
        tagRepo.assign(tag.id, TargetType.DOCUMENT, a.id)

        assertEquals(listOf(a.id), tagRepo.documentIdsByTag(tag.id).first())
        assertEquals(listOf("importante"), tagRepo.tagsFor(TargetType.DOCUMENT, a.id).first().map { it.name })
    }
}

@RunWith(AndroidJUnit4::class)
class VersionRepositoryTest {

    private lateinit var db: NoteBelleDatabase
    private lateinit var repo: VersionRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            NoteBelleDatabase::class.java,
        ).allowMainThreadQueries()
            .setDriver(BundledSQLiteDriver())
            .addCallback(NoteBelleDatabase.CALLBACK).build()
        repo = VersionRepository(db.versionDao(), ApplicationProvider.getApplicationContext())
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun scene(seq: Long, id: String): Scene = Scene(
        documentId = "doc-test",
        objects = listOf(
            SceneObject(
                id = id,
                payload = ObjectPayload.StrokePayload(
                    StrokeData(id, BrushSpec(BrushType.PEN, 0xFF000000.toInt(), 3f), listOf(StrokePoint(1f, 2f, 0L, 0.5f))),
                ),
            ),
        ),
        lastSeq = seq,
    )

    @Test
    fun saveAndLoadSnapshotRoundTrip() = runTest {
        val original = scene(5, "a")
        val version = repo.saveVersion("doc-test", original, "manuale", isManual = true)
        val loaded = repo.loadSnapshot(version.id)
        assertEquals(original, loaded)
        assertEquals(1, repo.versions("doc-test").first().size)
    }

    @Test
    fun autoSnapshotCoalescesWithinFiveMinutes() = runTest {
        repo.maybeAutoSnapshot("doc-test", scene(1, "a"))
        repo.maybeAutoSnapshot("doc-test", scene(2, "b"))
        assertEquals(1, repo.versions("doc-test").first().size)
    }

    @Test
    fun autoSnapshotSkippedWithoutChanges() = runTest {
        repo.maybeAutoSnapshot("doc-test", scene(1, "a"))
        repo.maybeAutoSnapshot("doc-test", scene(1, "a"))
        assertEquals(1, repo.versions("doc-test").first().size)
    }

    @Test
    fun autoVersionsPrunedToTwenty() = runTest {
        repeat(25) { i ->
            repo.saveVersion("doc-test", scene(i.toLong() + 1, "s$i"), null, isManual = false)
        }
        val versions = repo.versions("doc-test").first()
        assertEquals(20, versions.size)
    }

    @Test
    fun deleteVersionRemovesFileAndRow() = runTest {
        val version = repo.saveVersion("doc-test", scene(1, "a"), null, isManual = true)
        repo.deleteVersion(version.id)
        assertTrue(repo.versions("doc-test").first().isEmpty())
        assertNull(repo.loadSnapshot(version.id))
    }
}
