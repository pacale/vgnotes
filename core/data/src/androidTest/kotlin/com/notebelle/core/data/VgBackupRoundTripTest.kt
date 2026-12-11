package com.notebelle.core.data

import android.content.Context
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.notebelle.core.data.backup.VgBackupManager
import com.notebelle.core.data.db.NoteBelleDatabase
import com.notebelle.core.model.BackupInspectResult
import com.notebelle.core.model.BackupRestoreMode
import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.Scene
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

@RunWith(AndroidJUnit4::class)
class VgBackupRoundTripTest {

    private lateinit var context: Context
    private lateinit var db: NoteBelleDatabase
    private lateinit var orgRepo: OrganizationRepository
    private lateinit var prefs: AppPreferences
    private lateinit var docStore: DocumentStore
    private lateinit var backupManager: VgBackupManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        // Pulizia sandbox dedicata a com.notebelle.core.data.test
        listOf("store", "covers", "vg_libraries", "asr_models").forEach {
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
        listOf("store", "covers", "vg_libraries", "asr_models").forEach {
            File(context.filesDir, it).deleteRecursively()
        }
    }

    @Test
    fun encryptedBackupInspectAndReplaceRestoreExcludesAsrModels() = runTest {
        val nb = orgRepo.createNotebook("Analisi Matematica")
        val sec = orgRepo.createSection(nb.id, "Lezioni")
        val doc = orgRepo.createDocument(sec.id, "Integrali", CanvasType.PAGED)
        docStore.saveInitialScene(Scene(documentId = doc.id, canvasType = CanvasType.PAGED))

        // Crea cover, libreria, audio e un modello ASR locale che NON deve mai essere toccato o esportato
        val coverFile = File(context.filesDir, "covers/${doc.id}.png").apply {
            parentFile?.mkdirs(); writeBytes(byteArrayOf(1, 2, 3, 4))
        }
        val libFile = File(context.filesDir, "vg_libraries/fisica.vglib").apply {
            parentFile?.mkdirs(); writeText("{\"items\":[]}")
        }
        val audioFile = File(context.filesDir, "store/documents/${doc.id}/audio/rec1.m4a").apply {
            parentFile?.mkdirs(); writeBytes(ByteArray(1024) { 7 })
        }
        val asrModelFile = File(context.filesDir, "asr_models/parakeet_ultra/encoder.onnx").apply {
            parentFile?.mkdirs(); writeText("keep-me-forever")
        }

        prefs.setThemeMode("DARK")

        // 1. Crea backup cifrato SENZA audio
        val encryptedNoAudio = ByteArrayOutputStream()
        val manifestNoAudio = backupManager.createBackup(
            outputStream = encryptedNoAudio,
            appVersion = "0.3.0-test",
            includeAudio = false,
            password = "vg-password-123",
        )
        assertEquals(1, manifestNoAudio.notebookCount)
        assertEquals(1, manifestNoAudio.documentCount)
        assertEquals(0, manifestNoAudio.audioTrackCount)
        assertFalse(manifestNoAudio.includeAudio)
        val archiveBytes = encryptedNoAudio.toByteArray()

        // 2. Inspect senza password -> PasswordRequired
        val req = backupManager.inspectBackup({ ByteArrayInputStream(archiveBytes) }, password = null)
        assertTrue(req is BackupInspectResult.PasswordRequired)

        // 3. Inspect con password errata -> WrongPassword
        val wrong = backupManager.inspectBackup({ ByteArrayInputStream(archiveBytes) }, password = "wrong")
        assertTrue(wrong is BackupInspectResult.WrongPassword)

        // 4. Inspect con password corretta -> Ready
        val ready = backupManager.inspectBackup({ ByteArrayInputStream(archiveBytes) }, password = "vg-password-123")
        assertTrue(ready is BackupInspectResult.Ready)
        assertEquals(1, (ready as BackupInspectResult.Ready).manifest.documentCount)
        assertTrue(ready.encrypted)

        // 5. Cancella i dati locali (tranne asr_models), cambia tema e aggiungi una nota temporanea
        orgRepo.deleteNotebook(nb.id)
        orgRepo.emptyTrash()
        coverFile.delete()
        libFile.delete()
        audioFile.delete()
        val extraNb = orgRepo.createNotebook("Temporaneo")
        val extraSec = orgRepo.createSection(extraNb.id, "Temp")
        orgRepo.createDocument(extraSec.id, "Nota da sostituire", CanvasType.INFINITE)
        prefs.setThemeMode("LIGHT")

        // 6. Ripristino REPLACE
        val summary = backupManager.restoreBackup(
            openInputStream = { ByteArrayInputStream(archiveBytes) },
            password = "vg-password-123",
            mode = BackupRestoreMode.REPLACE,
        )
        assertEquals(1, summary.notebooksRestored)
        assertEquals(1, summary.documentsRestored)
        assertTrue(summary.preferencesRestored)

        // Verifica stato ripristinato
        val restoredNotebooks = orgRepo.notebooks.first()
        assertEquals(1, restoredNotebooks.size)
        assertEquals("Analisi Matematica", restoredNotebooks.first().title)
        assertEquals("DARK", prefs.themeMode.first())
        assertTrue(coverFile.exists())
        assertTrue(libFile.exists())
        assertFalse("Audio non incluso non deve esistere", audioFile.exists())
        assertTrue("I modelli ASR locali non devono mai essere eliminati!", asrModelFile.exists())
        assertEquals("keep-me-forever", asrModelFile.readText())
    }

    @Test
    fun plaintextBackupWithAudioAndMergePreservesLocalNotes() = runTest {
        val nb1 = orgRepo.createNotebook("Quaderno Backup")
        val sec1 = orgRepo.createSection(nb1.id, "Sez 1")
        val doc1 = orgRepo.createDocument(sec1.id, "Lezione 1", CanvasType.PAGED)
        docStore.saveInitialScene(Scene(documentId = doc1.id, canvasType = CanvasType.PAGED))
        val audioFile = File(context.filesDir, "store/documents/${doc1.id}/audio/lezione1.m4a").apply {
            parentFile?.mkdirs(); writeBytes(ByteArray(2048) { 9 })
        }

        // Backup in chiaro CON audio
        val plainBuf = ByteArrayOutputStream()
        val manifest = backupManager.createBackup(
            outputStream = plainBuf,
            appVersion = "0.3.0-test",
            includeAudio = true,
            password = null,
        )
        assertTrue(manifest.includeAudio)
        assertEquals(1, manifest.audioTrackCount)
        assertTrue(manifest.audioBytes >= 2048L)
        val archiveBytes = plainBuf.toByteArray()

        // Rimuove doc1 e crea un nuovo quaderno locale nb2
        orgRepo.deleteNotebook(nb1.id)
        orgRepo.emptyTrash()
        audioFile.delete()

        val nb2 = orgRepo.createNotebook("Quaderno Locale Nuovo")
        val sec2 = orgRepo.createSection(nb2.id, "Sez 2")
        orgRepo.createDocument(sec2.id, "Nota Locale", CanvasType.INFINITE)

        // Ripristino MERGE: devono coesistere ENTRAMBI i quaderni + file audio ripristinato!
        val summary = backupManager.restoreBackup(
            openInputStream = { ByteArrayInputStream(archiveBytes) },
            password = null,
            mode = BackupRestoreMode.MERGE,
        )
        assertEquals(1, summary.documentsRestored)
        assertEquals(1, summary.audioFilesRestored)
        assertTrue(audioFile.exists())
        assertEquals(2048L, audioFile.length())

        val notebooksAfterMerge = orgRepo.notebooks.first().map { it.title }.toSet()
        assertEquals(setOf("Quaderno Backup", "Quaderno Locale Nuovo"), notebooksAfterMerge)
    }

    @Test
    fun verifyRealUserBackupFileIfProvided() = runTest {
        val args = androidx.test.platform.app.InstrumentationRegistry.getArguments()
        val path = args.getString("realBackupPath") ?: return@runTest
        val pw = args.getString("realBackupPw") ?: return@runTest
        val file = File(path)
        assertTrue("File backup reale non trovato: $path", file.exists() && file.length() > 0L)

        // 1. Verifica che richieda password
        val req = backupManager.inspectBackup({ file.inputStream() }, password = null)
        assertTrue("Atteso PasswordRequired, ottenuto $req", req is BackupInspectResult.PasswordRequired)

        // 2. Verifica che una password errata venga rifiutata subito
        val wrong = backupManager.inspectBackup({ file.inputStream() }, password = "wrong-pw-0000")
        assertTrue("Atteso WrongPassword, ottenuto $wrong", wrong is BackupInspectResult.WrongPassword)

        // 3. Verifica anteprima con password reale
        val ready = backupManager.inspectBackup({ file.inputStream() }, password = pw)
        assertTrue("Atteso Ready con password reale, ottenuto $ready", ready is BackupInspectResult.Ready)
        val manifest = (ready as BackupInspectResult.Ready).manifest
        assertTrue(ready.encrypted)
        android.util.Log.i(
            "VgBackupVerify",
            "MANIFEST OK: notebooks=${manifest.notebookCount}, sections=${manifest.sectionCount}, " +
                "docs=${manifest.documentCount}, audioTracks=${manifest.audioTrackCount}, " +
                "audioBytes=${manifest.audioBytes}, libs=${manifest.libraryFileCount}, " +
                "covers=${manifest.coverFileCount}, files=${manifest.totalFiles}, " +
                "uncompressedBytes=${manifest.totalUncompressedBytes}",
        )

        // 4. Ripristino REPLACE completo in sandbox isolata + decodifica di OGNI scena ripristinata
        val replaceSummary = backupManager.restoreBackup(
            openInputStream = { file.inputStream() },
            password = pw,
            mode = BackupRestoreMode.REPLACE,
        )
        assertEquals(manifest.notebookCount, replaceSummary.notebooksRestored)
        assertEquals(manifest.documentCount, replaceSummary.documentsRestored)
        val restoredDocs = orgRepo.allDocuments().first()
        assertEquals(manifest.documentCount, restoredDocs.size)
        var totalObjects = 0
        restoredDocs.forEach { d ->
            val scene = docStore.readScene(d.id)
            assertEquals(d.id, scene.documentId)
            totalObjects += scene.objects.size
        }
        android.util.Log.i(
            "VgBackupVerify",
            "REPLACE OK: ${restoredDocs.size} docs decoded cleanly, totalSceneObjects=$totalObjects, " +
                "filesRestored=${replaceSummary.filesRestored}, audioRestored=${replaceSummary.audioFilesRestored}",
        )

        // 5. Ripristino MERGE sopra una nota extra locale
        val extraNb = orgRepo.createNotebook("Nota Extra Pre-Merge")
        val extraSec = orgRepo.createSection(extraNb.id, "S1")
        orgRepo.createDocument(extraSec.id, "Extra Locale", CanvasType.INFINITE)
        backupManager.restoreBackup(
            openInputStream = { file.inputStream() },
            password = pw,
            mode = BackupRestoreMode.MERGE,
        )
        val afterMergeDocs = orgRepo.allDocuments().first()
        assertEquals(manifest.documentCount + 1, afterMergeDocs.size)
        assertTrue(afterMergeDocs.any { it.title == "Extra Locale" })
        android.util.Log.i("VgBackupVerify", "MERGE OK: totalDocsAfterMerge=${afterMergeDocs.size}")
    }
}
