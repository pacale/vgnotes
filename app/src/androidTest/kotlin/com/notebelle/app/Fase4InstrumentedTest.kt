package com.notebelle.app

import android.net.Uri
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.notebelle.core.data.AppPreferences
import com.notebelle.core.data.BookmarkRepository
import com.notebelle.core.data.FavoriteRepository
import com.notebelle.core.data.LinkRepository
import com.notebelle.core.data.OrganizationRepository
import com.notebelle.core.data.TagRepository
import com.notebelle.core.data.VersionRepository
import com.notebelle.core.data.db.NoteBelleDatabase
import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.PageSetup
import com.notebelle.core.model.ShapeKind
import com.notebelle.core.model.Template
import com.notebelle.engine.document.DocumentStore
import com.notebelle.export.NbDocExporter
import com.notebelle.feature.editor.EditorTool
import com.notebelle.feature.editor.EditorViewModel
import com.notebelle.feature.editor.SelectMode
import com.notebelle.feature.home.HomeImportSummary
import com.notebelle.feature.home.HomeViewModel
import com.notebelle.feature.library.LibraryStore
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Suite di verifica end-to-end su Redmi Pad 2 Pro per la Fase 4:
 * - Step 4A: PDF fit-to-page su nota PAGED + pagina bianca in coda,
 *   forme estese DIAMOND/POLYLINE + riempimento + tratteggio, nuovi template/planner.
 * - Step 4B: Librerie personali .vglib + STEM pack + .excalidrawlib v2 + Salva/Inserisci.
 * - Step 4C: Import offline StarNote (.note) con integrità PDF SHA-256 su PdfManager reale
 *   + Import .vgdoc dalla Home.
 */
@RunWith(AndroidJUnit4::class)
class Fase4InstrumentedTest {

    private lateinit var tempDir: File
    private lateinit var db: NoteBelleDatabase
    private lateinit var store: DocumentStore
    private lateinit var orgRepo: OrganizationRepository
    private lateinit var tagRepo: TagRepository
    private lateinit var favRepo: FavoriteRepository
    private lateinit var vm: EditorViewModel
    private lateinit var sectionId: String

    @Before
    fun setUp() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        PDFBoxResourceLoader.init(ctx.applicationContext)
        tempDir = File(ctx.cacheDir, "fase4_test_${System.currentTimeMillis()}").apply { mkdirs() }
        db = Room.inMemoryDatabaseBuilder(ctx, NoteBelleDatabase::class.java)
            .allowMainThreadQueries()
            .setDriver(BundledSQLiteDriver())
            .addCallback(NoteBelleDatabase.CALLBACK)
            .build()
        store = DocumentStore(tempDir)
        orgRepo = OrganizationRepository(
            db.organizationDao(),
            db.tagDao(),
            db.favoriteDao(),
            db.searchDao(),
            db.versionDao(),
            db.linkDao(),
        )
        tagRepo = TagRepository(db.tagDao(), db.organizationDao(), db.searchDao())
        favRepo = FavoriteRepository(db.favoriteDao())
        val versionRepo = VersionRepository(db.versionDao(), ctx)
        val linkRepo = LinkRepository(db.linkDao())
        val bookmarkRepo = BookmarkRepository(db.bookmarkDao())
        val prefs = AppPreferences(ctx)
        vm = EditorViewModel(store, orgRepo, versionRepo, linkRepo, prefs, ctx, bookmarkRepo)
        sectionId = runBlocking {
            val nb = orgRepo.createNotebook("TestFase4")
            orgRepo.createSection(nb.id, "Main").id
        }
    }

    @After
    fun tearDown() {
        vm.onExit()
        db.close()
        tempDir.deleteRecursively()
    }

    private suspend fun openFreshDoc(title: String, canvasType: CanvasType): String {
        val docId = orgRepo.createDocument(sectionId, title, canvasType).id
        vm.open(docId)
        vm.onViewportChanged(1200, 800, 2f)
        repeat(80) {
            if (vm.uiState.value.sessionReady && vm.uiState.value.documentId == docId) return docId
            delay(25)
        }
        return docId
    }

    private fun createTwoPagePdfBytes(): ByteArray {
        val baos = ByteArrayOutputStream()
        PDDocument().use { doc ->
            repeat(2) {
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.setStrokingColor(0.1f, 0.3f, 0.7f)
                    cs.setLineWidth(2f)
                    cs.addRect(50f, 50f, 200f, 100f)
                    cs.stroke()
                }
            }
            doc.save(baos)
        }
        return baos.toByteArray()
    }

    @Test
    fun fase4PdfFitToPageOnPagedNoteWithTrailingBlankPage() = runBlocking {
        val docId = openFreshDoc("Dispensa PDF", CanvasType.PAGED)
        val pdfFile = File(tempDir, "sample_2p.pdf").apply { writeBytes(createTwoPagePdfBytes()) }

        vm.importPdf(Uri.fromFile(pdfFile))
        repeat(160) {
            val objs = vm.allObjects()
            if (objs.count { it.payload is ObjectPayload.PdfPagePayload } == 2 && vm.uiState.value.pageCount >= 3) {
                return@repeat
            }
            delay(50)
        }

        val pdfPages = vm.allObjects().filter { it.payload is ObjectPayload.PdfPagePayload }
        assertEquals("Devono essere presenti 2 pagine PDF", 2, pdfPages.size)
        assertTrue("Deve esserci almeno 1 pagina bianca in coda (pageCount >= 3)", vm.uiState.value.pageCount >= 3)

        val setup = PageSetup()
        val firstPayload = pdfPages.first().payload as ObjectPayload.PdfPagePayload
        assertTrue("La pagina PDF deve riempire la larghezza/altezza pagina", firstPayload.width >= setup.width * 0.95f || firstPayload.height >= setup.height * 0.95f)
    }

    @Test
    fun fase4LandscapePdfAdaptsPageSetupAndHasNoTrailingBlankPage() = runBlocking {
        openFreshDoc("Slide Orizzontali", CanvasType.PAGED)
        val baos = ByteArrayOutputStream()
        PDDocument().use { doc ->
            repeat(2) {
                // Pagina orizzontale (A4 landscape 842x595)
                val page = PDPage(PDRectangle(842f, 595f))
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.setStrokingColor(0.1f, 0.3f, 0.7f)
                    cs.setLineWidth(2f)
                    cs.addRect(40f, 40f, 700f, 450f)
                    cs.stroke()
                }
            }
            doc.save(baos)
        }
        val landscapeFile = File(tempDir, "slides_landscape_2p.pdf").apply { writeBytes(baos.toByteArray()) }

        vm.importPdf(Uri.fromFile(landscapeFile))
        repeat(160) {
            val objs = vm.allObjects()
            if (objs.count { it.payload is ObjectPayload.PdfPagePayload } == 2) {
                delay(150)
                return@repeat
            }
            delay(50)
        }

        val pdfPages = vm.allObjects().filter { it.payload is ObjectPayload.PdfPagePayload }
        assertEquals("Devono essere presenti 2 pagine PDF orizzontali", 2, pdfPages.size)
        val setup = requireNotNull(vm.uiState.value.pageSetup)
        assertTrue("PageSetup deve adattarsi in orizzontale (width=${setup.width}, height=${setup.height})", setup.width > setup.height)
        assertEquals("Nessuna pagina bianca automatica alla fine per PDF orizzontali", 2, vm.uiState.value.pageCount)
    }

    @Test
    fun fase4ExtendedShapesFillDashedAndPlanners() = runBlocking {
        openFreshDoc("Forme e Planner", CanvasType.PAGED)
        vm.toggleShapeFill()
        vm.toggleShapeDashed()
        vm.addShape(ShapeKind.DIAMOND, 100f, 100f, 260f, 220f)
        vm.addShape(ShapeKind.POLYLINE, 300f, 100f, 460f, 220f)
        repeat(60) {
            if (vm.allObjects().size >= 2) return@repeat
            delay(25)
        }

        val shapes = vm.allObjects().mapNotNull { it.payload as? ObjectPayload.ShapePayload }
        assertTrue("Deve esistere il ROMBO pieno e tratteggiato", shapes.any { it.kind == ShapeKind.DIAMOND && it.fillColorArgb != null && it.dashed })
        assertTrue("Deve esistere la POLILINEA", shapes.any { it.kind == ShapeKind.POLYLINE })

        // Applica i nuovi sfondi procedurali (ISOMETRIC, STAFF)
        for (bg in listOf(Template.ISOMETRIC, Template.STAFF)) {
            vm.applyBackground(bg)
            repeat(60) {
                if (vm.uiState.value.template == bg) return@repeat
                delay(25)
            }
            assertEquals(bg, vm.uiState.value.template)
        }

        // Inserisce i 3 nuovi Planner (preset oggetti) e verifica che generino oggetti
        for (planner in listOf(Template.PLANNER_DAILY, Template.PLANNER_WEEKLY, Template.PLANNER_MONTHLY)) {
            val before = vm.allObjects().size
            vm.insertPreset(planner)
            repeat(60) {
                if (vm.allObjects().size > before) return@repeat
                delay(25)
            }
            assertTrue("Il preset $planner deve inserire oggetti sul canvas", vm.allObjects().size > before)
        }
    }

    @Test
    fun fase4LibrariesVgLibStemAndSaveInsert() = runBlocking {
        val docId = openFreshDoc("Test Librerie", CanvasType.INFINITE)
        vm.refreshLibrary()
        repeat(80) {
            if (vm.libraryItems.value.size >= 6) return@repeat
            delay(25)
        }
        val initialItems = vm.libraryItems.value
        assertTrue("Il pacchetto STEM precaricato deve contenere almeno 6 elementi", initialItems.size >= 6)

        // Inserisce un elemento STEM sul canvas e verifica passaggio automatico alla freccia
        val stemItem = initialItems.first()
        vm.insertLibraryItem(stemItem)
        repeat(80) {
            if (vm.uiState.value.selection.isNotEmpty()) return@repeat
            delay(25)
        }
        assertTrue("L'elemento libreria inserito deve essere selezionato", vm.uiState.value.selection.isNotEmpty())
        assertEquals("L'inserimento dalla libreria deve attivare lo strumento selezione", EditorTool.Select, vm.uiState.value.tool)
        assertEquals("L'inserimento dalla libreria deve attivare la modalità freccia", SelectMode.ARROW, vm.uiState.value.selectMode)
        val firstInsertedIds = vm.uiState.value.selection

        // Inserisce di nuovo lo stesso elemento e verifica nuovi UUID distinti
        vm.insertLibraryItem(stemItem)
        repeat(80) {
            if (vm.uiState.value.selection != firstInsertedIds && vm.uiState.value.selection.isNotEmpty()) return@repeat
            delay(25)
        }
        assertTrue("I nuovi UUID devono essere distinti", (firstInsertedIds intersect vm.uiState.value.selection).isEmpty())

        // Round-trip .vglib in store isolato
        val libDir = File(tempDir, "vglib_isolated").apply { mkdirs() }
        val libStore = LibraryStore(libDir)
        val vgLibFile = File(tempDir, "stem_pack.vglib")
        vgLibFile.outputStream().use { out -> libStore.exportVgLib(libStore.listItems().take(2), out) }
        assertTrue("Il file .vglib deve essere generato", vgLibFile.length() > 0)
        val imported = vgLibFile.inputStream().use { libStore.importVgLib(it) }
        assertEquals(2, imported.size)
        assertNotNull(store.open(docId).scene.value)
    }

    @Test
    fun fase4StarNoteAndVgDocImportOnRealPdfManager() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val homeVm = HomeViewModel(orgRepo, tagRepo, favRepo, store, ctx)

        val pdfBytes = createTwoPagePdfBytes()
        val expectedSha = sha256(pdfBytes)
        val noteFile = File(tempDir, "lezione_starnote.note")
        ZipOutputStream(noteFile.outputStream()).use { zos ->
            zos.putNextEntry(ZipEntry("slides.pdf"))
            zos.write(pdfBytes)
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("page0_#points.txt"))
            zos.write("#points color=#1B5FAA size=4 brush=PEN\n20,30,0.6\n120,80,0.8\n".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("meta.json"))
            zos.write("""{"title":"Lezione StarNote Reale","pages":[{"texts":[{"text":"Appunti Android","x":40,"y":40}]}]}""".toByteArray())
            zos.closeEntry()
        }

        val latch = CountDownLatch(1)
        var summary: HomeImportSummary? = null
        homeVm.importExternalNoteFile(Uri.fromFile(noteFile), "fallback.note") {
            summary = it
            latch.countDown()
        }
        assertTrue("Timeout import StarNote", latch.await(15, TimeUnit.SECONDS))
        val res = requireNotNull(summary)
        assertNotNull("Document ID deve essere creato", res.documentId)
        assertEquals("Lezione StarNote Reale", res.title)

        val importedScene = store.open(res.documentId!!).scene.value
        assertEquals("2 pagine PDF + 1 pagina bianca in coda", 3, importedScene.pageCount)
        val pdfObjs = importedScene.objects.filter { it.payload is ObjectPayload.PdfPagePayload }
        assertEquals(2, pdfObjs.size)
        val pdfAssetId = (pdfObjs.first().payload as ObjectPayload.PdfPagePayload).assetId
        assertEquals("Il PDF importato da StarNote deve avere SHA-256 identico", expectedSha, sha256(store.assets.read(res.documentId!!, pdfAssetId)!!))
        assertTrue(importedScene.objects.any { it.payload is ObjectPayload.StrokePayload })
        assertTrue(importedScene.objects.any { it.payload is ObjectPayload.TextPayload })

        // Esporta la nota in .vgdoc e re-importala dalla Home
        val vgDocFile = File(tempDir, "roundtrip.vgdoc")
        vgDocFile.outputStream().use { out ->
            NbDocExporter.exportNbDoc(importedScene, "Nota VGdoc Export", store.assets, out)
        }
        val vgLatch = CountDownLatch(1)
        var vgSummary: HomeImportSummary? = null
        homeVm.importExternalNoteFile(Uri.fromFile(vgDocFile), "roundtrip.vgdoc") {
            vgSummary = it
            vgLatch.countDown()
        }
        assertTrue("Timeout import .vgdoc", vgLatch.await(15, TimeUnit.SECONDS))
        val vgRes = requireNotNull(vgSummary)
        assertNotNull(vgRes.documentId)
        assertEquals("Nota VGdoc Export", vgRes.title)
        assertEquals(importedScene.objects.size, vgRes.objectCount)
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
