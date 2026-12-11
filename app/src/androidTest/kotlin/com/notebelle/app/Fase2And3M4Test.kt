package com.notebelle.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.notebelle.core.data.AppPreferences
import com.notebelle.core.data.BookmarkRepository
import com.notebelle.core.data.LinkRepository
import com.notebelle.core.data.OrganizationRepository
import com.notebelle.core.data.SearchRepository
import com.notebelle.core.data.VersionRepository
import com.notebelle.core.data.db.NoteBelleDatabase
import com.notebelle.core.model.ArcMenuAction
import com.notebelle.core.model.BrushType
import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.ShapeKind
import com.notebelle.core.model.StrokePattern
import com.notebelle.engine.document.DocumentStore
import com.notebelle.export.NbDocExporter
import com.notebelle.export.PdfExportMode
import com.notebelle.feature.editor.EditorTool
import com.notebelle.feature.editor.EditorViewModel
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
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
 * Suite di verifica end-to-end su Redmi Pad 2 Pro per:
 * - Fase 2: Segnalibri intra/cross-nota (Room v5), ToolMemory, Stabilizzatore,
 *   Tratti speciali (Stilografica/Tratteggiato/Puntinato), Arc Menu configurabile.
 * - Fase 3: Export PDF vettoriale (Original) & Flattened con integrità PDF originale,
 *   Export PNG, Export/Import .nbdoc, Scanner fotocamera → PDF, OCR ML Kit + FTS5.
 */
@RunWith(AndroidJUnit4::class)
class Fase2And3M4Test {

    private lateinit var tempDir: File
    private lateinit var db: NoteBelleDatabase
    private lateinit var store: DocumentStore
    private lateinit var orgRepo: OrganizationRepository
    private lateinit var searchRepo: SearchRepository
    private lateinit var bookmarkRepo: BookmarkRepository
    private lateinit var vm: EditorViewModel
    private lateinit var sectionId: String

    @Before
    fun setUp() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        PDFBoxResourceLoader.init(ctx.applicationContext)
        tempDir = File(ctx.cacheDir, "fase23_test_${System.currentTimeMillis()}").apply { mkdirs() }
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
        searchRepo = SearchRepository(db.searchDao())
        val versionRepo = VersionRepository(db.versionDao(), ctx)
        val linkRepo = LinkRepository(db.linkDao())
        bookmarkRepo = BookmarkRepository(db.bookmarkDao())
        val prefs = AppPreferences(ctx)
        vm = EditorViewModel(store, orgRepo, versionRepo, linkRepo, prefs, ctx, bookmarkRepo)
        sectionId = runBlocking {
            val nb = orgRepo.createNotebook("TestVG")
            orgRepo.createSection(nb.id, "Main").id
        }
    }

    @After
    fun tearDown() {
        vm.onExit()
        db.close()
        tempDir.deleteRecursively()
    }

    private suspend fun openFreshDoc(title: String, canvasType: CanvasType = CanvasType.INFINITE): String {
        val docId = orgRepo.createDocument(sectionId, title, canvasType).id
        vm.open(docId)
        vm.onViewportChanged(1200, 800, 2f)
        repeat(80) {
            if (vm.uiState.value.sessionReady && vm.uiState.value.documentId == docId) return docId
            delay(25)
        }
        return docId
    }

    @Test
    fun fase2BookmarksIntraAndCrossNoteAndJump() = runBlocking {
        val docA = openFreshDoc("Nota Alpha")
        vm.jumpToWorld(320f, 480f, targetZoom = 1.5f)
        vm.addBookmarkAtCurrentView("Teorema 1", 0xFFD32F2F.toInt())
        repeat(60) {
            if (vm.bookmarks.value.isNotEmpty()) return@repeat
            delay(25)
        }
        val bmA = vm.bookmarks.value.firstOrNull()
        assertNotNull("Segnalibro in Nota Alpha non creato", bmA)
        assertEquals("Teorema 1", bmA!!.title)
        assertEquals(320f, bmA.worldX, 2f)
        assertEquals(480f, bmA.worldY, 2f)
        assertEquals(1.5f, bmA.zoom, 0.05f)

        // Crea segnalibro in una seconda nota e verifica cross-nota in allBookmarks
        val docB = openFreshDoc("Nota Beta")
        vm.jumpToWorld(900f, 120f, targetZoom = 2.0f)
        vm.addBookmarkAtCurrentView("Esempio 2")
        repeat(60) {
            if (vm.allBookmarks.value.size >= 2) return@repeat
            delay(25)
        }
        assertEquals(1, vm.bookmarks.value.size)
        assertEquals(2, vm.allBookmarks.value.size)
        assertTrue(vm.allBookmarks.value.any { it.documentId == docA && it.title == "Teorema 1" })
        assertTrue(vm.allBookmarks.value.any { it.documentId == docB && it.title == "Esempio 2" })

        // Jump intra-pagina ripristina centro vista e zoom
        vm.jumpToWorld(0f, 0f, targetZoom = 1.0f)
        vm.jumpToBookmark(vm.bookmarks.value.first())
        val (cx, cy) = vm.currentViewportWorldCenter()
        assertEquals(900f, cx, 3f)
        assertEquals(120f, cy, 3f)
        assertEquals(2.0f, vm.uiState.value.zoom, 0.05f)
    }

    @Test
    fun fase2ToolMemoryPatternsStabilizerAndArcMenu() = runBlocking {
        openFreshDoc("Nota Pennelli")

        // Penna rossa stilografica 7px
        vm.setTool(EditorTool.Ink(BrushType.PEN))
        vm.setColor(0xFFD32F2F.toInt())
        vm.setBrushSize(7f)
        vm.setStrokePattern(StrokePattern.FOUNTAIN)
        vm.setStabilizerStrength(0.6f)

        // Matita verde tratteggiata 3px
        vm.setTool(EditorTool.Ink(BrushType.PENCIL))
        vm.setColor(0xFF0B8043.toInt())
        vm.setBrushSize(3f)
        vm.setStrokePattern(StrokePattern.DASHED)

        // Tornando a Penna, tutti i parametri sono ricordati
        vm.setTool(EditorTool.Ink(BrushType.PEN))
        assertEquals(0xFFD32F2F.toInt(), vm.uiState.value.colorArgb)
        assertEquals(7f, vm.uiState.value.brushSize, 0.01f)
        assertEquals(StrokePattern.FOUNTAIN, vm.uiState.value.strokePattern)
        assertEquals(0.6f, vm.uiState.value.stabilizerStrength, 0.01f)

        // Arc Menu toggle + personalizzazione
        vm.setArcMenuActions(listOf(ArcMenuAction.PEN, ArcMenuAction.BOOKMARKS, ArcMenuAction.ERASER, ArcMenuAction.UNDO))
        assertEquals(4, vm.uiState.value.arcMenuActions.size)
        vm.toggleArcMenu()
        assertTrue(vm.uiState.value.arcMenuOpen)
        vm.closeArcMenu()
        assertTrue(!vm.uiState.value.arcMenuOpen)
    }

    @Test
    fun fase3ExportPdfVectorFlattenedPngNbDocPreservesOriginalPdfAsset() = runBlocking {
        val docId = openFreshDoc("Nota Export PDF")

        // 1. Crea un PDF sorgente pulito a 1 pagina e salvalo come asset nel documento
        val srcPdfBytes = createMinimalPdfBytes()
        val srcAssetId = store.assets.save(docId, srcPdfBytes, "pdf")
        val srcAssetFile = store.assets.file(docId, srcAssetId)
        val shaBefore = sha256(srcAssetFile.readBytes())

        // Inserisci testo + forma
        vm.addTextAt(80f, 120f, "Titolo Esportazione VGnotes")
        vm.addShape(ShapeKind.RECT, 60f, 200f, 240f, 320f)
        delay(100)

        // 2. Export PDF Vettoriale (Original)
        val vecOut = ByteArrayOutputStream()
        val vecRes = vm.exportPdfToStream(vecOut, PdfExportMode.ORIGINAL_VECTOR)
        assertNotNull(vecRes)
        val vecBytes = vecOut.toByteArray()
        assertTrue("PDF vettoriale vuoto", vecBytes.size > 200)
        assertEquals("%PDF", String(vecBytes, 0, 4, Charsets.US_ASCII))
        PDDocument.load(ByteArrayInputStream(vecBytes)).use { doc ->
            assertTrue("PDF vettoriale deve avere almeno 1 pagina", doc.numberOfPages >= 1)
        }

        // 3. Export PDF Flattened
        val flatOut = ByteArrayOutputStream()
        val flatRes = vm.exportPdfToStream(flatOut, PdfExportMode.FLATTENED)
        assertNotNull(flatRes)
        val flatBytes = flatOut.toByteArray()
        assertTrue("PDF flattened vuoto", flatBytes.size > 200)
        assertEquals("%PDF", String(flatBytes, 0, 4, Charsets.US_ASCII))

        // 4. Export PNG
        val pngOut = ByteArrayOutputStream()
        val pngRes = vm.exportPngToStream(pngOut)
        assertNotNull(pngRes)
        val pngBytes = pngOut.toByteArray()
        assertTrue("PNG vuoto", pngBytes.size > 100)
        assertEquals(0x89.toByte(), pngBytes[0])
        assertEquals(0x50.toByte(), pngBytes[1])

        // 5. Export & Import .nbdoc
        val nbOut = ByteArrayOutputStream()
        val nbRes = vm.exportNbDocToStream(nbOut)
        assertNotNull(nbRes)
        val imported = NbDocExporter.importNbDoc(
            ByteArrayInputStream(nbOut.toByteArray()),
            targetDocumentId = "imported-doc",
            assets = store.assets,
        )
        assertEquals("Nota Export PDF", imported.title)
        assertTrue(imported.scene.objects.size >= 2)

        // 6. Integrità assoluta dell'asset PDF originale su disco
        val shaAfter = sha256(srcAssetFile.readBytes())
        assertEquals("L'asset PDF originale non deve mai essere alterato", shaBefore, shaAfter)
    }

    @Test
    fun fase3ScannerBitmapToPdfAndMlKitOcrIndexesForFts5Search() = runBlocking {
        val docId = openFreshDoc("Nota Scansione OCR")

        // Genera una "fotografia" ad alto contrasto con testo stampatello leggibile da ML Kit
        val scanBmp = Bitmap.createBitmap(1200, 1600, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(scanBmp)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 74f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText("VGNOTES SCANNER", 120f, 360f, paint)
        canvas.drawText("FISICA QUANTISTICA", 120f, 500f, paint)

        try {
            val pagesAdded = vm.importScannedBitmaps(listOf(scanBmp))
            assertEquals("Lo scanner deve inserire 1 pagina PDF", 1, pagesAdded)

            // Esegue OCR on-device (ML Kit) e verifica indicizzazione FTS5
            val chars = vm.runOcrSync()
            assertTrue("ML Kit OCR deve riconoscere testo dalla scansione (chars=$chars)", chars > 5)

            val hits = searchRepo.search("QUANTISTICA")
            assertTrue("La ricerca FTS5 deve trovare la nota scansionata via OCR", hits.any { it.documentId == docId })
        } finally {
            if (!scanBmp.isRecycled) scanBmp.recycle()
        }
    }

    private fun createMinimalPdfBytes(): ByteArray {
        val doc = PDDocument()
        try {
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.setNonStrokingColor(245, 245, 250)
                cs.addRect(0f, 0f, PDRectangle.A4.width, PDRectangle.A4.height)
                cs.fill()
            }
            val baos = ByteArrayOutputStream()
            doc.save(baos)
            return baos.toByteArray()
        } finally {
            doc.close()
        }
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
