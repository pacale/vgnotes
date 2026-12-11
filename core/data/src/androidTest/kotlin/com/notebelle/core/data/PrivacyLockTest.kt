package com.notebelle.core.data

import android.content.Context
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.notebelle.core.data.backup.VgBackupManager
import com.notebelle.core.data.db.NoteBelleDatabase
import com.notebelle.core.model.BackupRestoreMode
import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.TargetType
import com.notebelle.engine.document.DocumentStore
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Verifica end-to-end del Blocco 6B (Privacy e Blocco):
 * - blocco/sblocco singola nota e esclusione totale da FTS5 (anche dopo indexDocumentBody, TagRepository e reindexAll)
 * - blocco/sblocco intero quaderno e cascata su sezioni e documenti
 * - spostamento nota in quaderno bloccato e ritorno in quaderno sbloccato
 * - preservazione flag isLocked nei backup `.vgbackup` + non-portabilità di `app_lock_enabled`
 */
@RunWith(AndroidJUnit4::class)
class PrivacyLockTest {

    private lateinit var context: Context
    private lateinit var db: NoteBelleDatabase
    private lateinit var orgRepo: OrganizationRepository
    private lateinit var tagRepo: TagRepository
    private lateinit var searchRepo: SearchRepository
    private lateinit var prefs: AppPreferences
    private lateinit var docStore: DocumentStore
    private lateinit var backupManager: VgBackupManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        listOf("store", "covers", "vg_libraries").forEach {
            File(context.filesDir, it).deleteRecursively()
        }
        db = Room.inMemoryDatabaseBuilder(context, NoteBelleDatabase::class.java)
            .allowMainThreadQueries()
            .setDriver(BundledSQLiteDriver())
            .addCallback(NoteBelleDatabase.CALLBACK)
            .build()
        orgRepo = OrganizationRepository(
            db.organizationDao(),
            db.tagDao(),
            db.favoriteDao(),
            db.searchDao(),
            db.versionDao(),
            db.linkDao(),
            context,
        )
        tagRepo = TagRepository(db.tagDao(), db.organizationDao(), db.searchDao())
        searchRepo = SearchRepository(db.searchDao())
        prefs = AppPreferences(context)
        docStore = DocumentStore(File(context.filesDir, "store"))
        backupManager = VgBackupManager(
            context = context,
            db = db,
            orgDao = db.organizationDao(),
            tagDao = db.tagDao(),
            favoriteDao = db.favoriteDao(),
            versionDao = db.versionDao(),
            linkDao = db.linkDao(),
            bookmarkDao = db.bookmarkDao(),
            orgRepo = orgRepo,
            prefs = prefs,
            documentStore = docStore,
        )
    }

    @After
    fun tearDown() {
        docStore.closeAllSessions()
        db.close()
        listOf("store", "covers", "vg_libraries").forEach {
            File(context.filesDir, it).deleteRecursively()
        }
    }

    @Test
    fun lockedDocumentIsExcludedFromSearchEvenAfterBodyTagAndReindex() = runTest {
        val nb = orgRepo.createNotebook("Personale")
        val sec = orgRepo.createSection(nb.id, "Generale")
        val doc = orgRepo.createDocument(sec.id, "Diario Segreto", CanvasType.PAGED)
        val tag = tagRepo.createTag("confidenziale")
        orgRepo.indexDocumentBody(doc.id, "parolachiave segreta banca")
        tagRepo.assign(tag.id, TargetType.DOCUMENT, doc.id)

        // Prima del blocco: trovabile per titolo, corpo e tag
        assertTrue(searchRepo.search("Diario").any { it.documentId == doc.id })
        assertTrue(searchRepo.search("banca").any { it.documentId == doc.id })
        assertTrue(searchRepo.search("confidenziale").any { it.documentId == doc.id })

        // Blocca la nota -> deve sparire subito dalla ricerca FTS5
        orgRepo.setDocumentLocked(doc.id, true)
        assertTrue(orgRepo.isDocumentEffectivelyLocked(doc.id))
        assertTrue(searchRepo.search("Diario").none { it.documentId == doc.id })
        assertTrue(searchRepo.search("banca").none { it.documentId == doc.id })
        assertTrue(searchRepo.search("confidenziale").none { it.documentId == doc.id })

        // Anche dopo indexDocumentBody, nuova assegnazione tag e reindexAll NON deve rientrare!
        orgRepo.indexDocumentBody(doc.id, "nuovotesto supersegreto")
        val tag2 = tagRepo.createTag("privato")
        tagRepo.assign(tag2.id, TargetType.DOCUMENT, doc.id)
        orgRepo.reindexAll()
        assertTrue(searchRepo.search("Diario").none { it.documentId == doc.id })
        assertTrue(searchRepo.search("supersegreto").none { it.documentId == doc.id })
        assertTrue(searchRepo.search("privato").none { it.documentId == doc.id })

        // Rimuovi blocco -> torna trovabile
        orgRepo.setDocumentLocked(doc.id, false)
        assertFalse(orgRepo.isDocumentEffectivelyLocked(doc.id))
        assertTrue(searchRepo.search("Diario").any { it.documentId == doc.id })
    }

    @Test
    fun lockedNotebookHidesAllChildDocsAndRespectsMove() = runTest {
        val nbLocked = orgRepo.createNotebook("Cassaforte")
        val secLocked = orgRepo.createSection(nbLocked.id, "Documenti")
        val docInside = orgRepo.createDocument(secLocked.id, "Pin Carte", CanvasType.INFINITE)

        val nbOpen = orgRepo.createNotebook("Studio")
        val secOpen = orgRepo.createSection(nbOpen.id, "Appunti")
        val docOpen = orgRepo.createDocument(secOpen.id, "Fisica Quantistica", CanvasType.PAGED)

        orgRepo.setNotebookLocked(nbLocked.id, true)
        assertTrue(orgRepo.isDocumentEffectivelyLocked(docInside.id))
        assertFalse(orgRepo.isDocumentEffectivelyLocked(docOpen.id))

        assertTrue(searchRepo.search("Cassaforte").isEmpty())
        assertTrue(searchRepo.search("Pin").isEmpty())
        assertTrue(searchRepo.search("Fisica").any { it.documentId == docOpen.id })

        // Sposta nota aperta dentro il quaderno bloccato -> diventa protetta e sparisce da FTS5
        orgRepo.moveDocumentToSection(docOpen.id, secLocked.id)
        assertTrue(orgRepo.isDocumentEffectivelyLocked(docOpen.id))
        assertTrue(searchRepo.search("Fisica").isEmpty())

        // Sposta di nuovo fuori -> torna trovabile
        orgRepo.moveDocumentToSection(docOpen.id, secOpen.id)
        assertFalse(orgRepo.isDocumentEffectivelyLocked(docOpen.id))
        assertTrue(searchRepo.search("Fisica").any { it.documentId == docOpen.id })
    }

    @Test
    fun backupPreservesLockFlagsButDoesNotExportAppLockToggle() = runTest {
        val nb = orgRepo.createNotebook("Quaderno Privato")
        val sec = orgRepo.createSection(nb.id, "S1")
        val doc = orgRepo.createDocument(sec.id, "Nota Privata", CanvasType.PAGED)
        orgRepo.setNotebookLocked(nb.id, true)
        orgRepo.setDocumentLocked(doc.id, true)
        prefs.setAppLockEnabled(true)

        val out = ByteArrayOutputStream()
        backupManager.createBackup(out, "0.3.0-test", includeAudio = false, password = "4316")
        val bytes = out.toByteArray()

        // Simula nuovo dispositivo con appLockEnabled = false
        prefs.setAppLockEnabled(false)
        orgRepo.deleteNotebook(nb.id)
        orgRepo.emptyTrash()

        backupManager.restoreBackup(
            openInputStream = { ByteArrayInputStream(bytes) },
            password = "4316",
            mode = BackupRestoreMode.REPLACE,
        )

        val restoredNb = orgRepo.notebooks.first().single()
        val restoredDoc = orgRepo.allDocuments().first().single()
        assertTrue(restoredNb.isLocked)
        assertTrue(restoredDoc.isLocked)
        // app_lock_enabled NON deve bloccare il nuovo dispositivo senza biometria
        assertFalse(prefs.appLockEnabled.first())
        // Nota e quaderno ripristinati bloccati devono restare esclusi dalla ricerca FTS5!
        assertTrue(searchRepo.search("Privata").isEmpty())
        assertTrue(searchRepo.search("Privato").isEmpty())
    }

    @Test
    fun multiSourceSearchFiltersAndExcludesLockedAcrossAllSources() = runTest {
        val nb = orgRepo.createNotebook("Università")
        val sec = orgRepo.createSection(nb.id, "Lezioni")
        val doc = orgRepo.createDocument(sec.id, "Analisi Matematica", CanvasType.PAGED)

        orgRepo.indexDocumentBody(doc.id, "teorema bolzano digitato")
        orgRepo.indexDocumentHandwriting(doc.id, "integrale riemann manoscritto")
        orgRepo.indexDocumentOcr(doc.id, "dispensa pdf scansione cauchy")
        orgRepo.indexDocumentTranscript(doc.id, "tr-1", "Lezione 01", "spiegazione orale serie fourier")

        // Tutto trova ogni sorgente
        assertTrue(searchRepo.search("bolzano").any { it.source == OrganizationRepository.SOURCE_TYPED })
        assertTrue(searchRepo.search("riemann").any { it.source == OrganizationRepository.SOURCE_HWR })
        assertTrue(searchRepo.search("cauchy").any { it.source == OrganizationRepository.SOURCE_OCR })
        assertTrue(searchRepo.search("fourier").any { it.source == OrganizationRepository.SOURCE_TRANSCRIPT })

        // Filtri dedicati per sorgente
        assertEquals(1, searchRepo.search("riemann", OrganizationRepository.SOURCE_HWR).size)
        assertTrue(searchRepo.search("riemann", OrganizationRepository.SOURCE_TYPED).isEmpty())
        assertEquals(1, searchRepo.search("cauchy", OrganizationRepository.SOURCE_OCR).size)
        assertEquals(1, searchRepo.search("fourier", OrganizationRepository.SOURCE_TRANSCRIPT).size)
        assertTrue(searchRepo.search("fourier", OrganizationRepository.SOURCE_HWR).isEmpty())

        // Tagging e reindexAll preservano tutte le 4 sorgenti
        val tag = tagRepo.createTag("esame")
        tagRepo.assign(tag.id, TargetType.DOCUMENT, doc.id)
        orgRepo.reindexAll()
        assertEquals(1, searchRepo.search("riemann", OrganizationRepository.SOURCE_HWR).size)
        assertEquals(1, searchRepo.search("cauchy", OrganizationRepository.SOURCE_OCR).size)
        assertEquals(1, searchRepo.search("fourier", OrganizationRepository.SOURCE_TRANSCRIPT).size)

        // Blocco nota -> spariscono TUTTE e 4 le sorgenti (anche se ri-indicizzate!)
        orgRepo.setDocumentLocked(doc.id, true)
        assertTrue(searchRepo.search("bolzano").isEmpty())
        assertTrue(searchRepo.search("riemann").isEmpty())
        assertTrue(searchRepo.search("cauchy").isEmpty())
        assertTrue(searchRepo.search("fourier").isEmpty())

        orgRepo.indexDocumentHandwriting(doc.id, "nuovo manoscritto segreto")
        orgRepo.indexDocumentOcr(doc.id, "nuovo pdf segreto")
        orgRepo.indexDocumentTranscript(doc.id, "tr-1", "Lezione 01", "nuova trascrizione segreta")
        assertTrue(searchRepo.search("segreto").isEmpty())
        assertTrue(searchRepo.search("segreta").isEmpty())
    }
}
