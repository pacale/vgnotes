package com.notebelle.app

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.notebelle.core.data.LinkRepository
import com.notebelle.core.data.OrganizationRepository
import com.notebelle.core.data.VersionRepository
import com.notebelle.core.data.db.NoteBelleDatabase
import com.notebelle.core.designsystem.theme.NoteBelleTheme
import com.notebelle.core.model.BrushType
import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.ObjectPayload
import com.notebelle.engine.document.DocumentStore
import com.notebelle.feature.editor.EditorRoute
import com.notebelle.feature.editor.EditorViewModel
import com.notebelle.feature.editor.buildGoogleTranslateIntent
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Selezione testo nativo su pagine PDF digitali (Opzione A):
 * estrazione parole + bbox, selezione a lungo tocco, estensione maniglie,
 * Copia in clipboard, Evidenzia (tratto evidenziatore editabile) e Intent Google Traduttore.
 */
@RunWith(AndroidJUnit4::class)
class PdfTextSelectM4Test {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var db: NoteBelleDatabase
    private lateinit var vm: EditorViewModel
    private lateinit var docId: String

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, NoteBelleDatabase::class.java)
            .allowMainThreadQueries()
            .setDriver(BundledSQLiteDriver())
            .addCallback(NoteBelleDatabase.CALLBACK).build()
        val orgRepo = OrganizationRepository(
            db.organizationDao(), db.tagDao(), db.favoriteDao(), db.searchDao(), db.versionDao(), db.linkDao(),
        )
        val store = DocumentStore(context.filesDir.resolve("pdfsel-${System.nanoTime()}"))
        vm = EditorViewModel(
            store, orgRepo, VersionRepository(db.versionDao(), context),
            LinkRepository(db.linkDao()), com.notebelle.core.data.AppPreferences(context), context,
        )
        docId = runBlocking {
            val nb = orgRepo.createNotebook("PDFSel")
            val sec = orgRepo.createSection(nb.id, "Text")
            orgRepo.createDocument(sec.id, "PDFSel", CanvasType.INFINITE).id
        }
        rule.setContent {
            NoteBelleTheme(darkTheme = true) {
                EditorRoute(documentId = docId, onBack = {}, viewModel = vm)
            }
        }
        rule.waitUntil(8_000) { vm.uiState.value.sessionReady }
        if (vm.uiState.value.focusMode) vm.toggleFocusMode()
        vm.setPenBoxVisible(false)
        rule.waitForIdle()
    }

    @After
    fun tearDown() {
        vm.onExit()
        SystemClock.sleep(400)
        db.close()
    }

    private fun sampleDigitalPdf(): Uri {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(context)
        val doc = PDDocument()
        val page = PDPage(PDRectangle.LETTER)
        doc.addPage(page)
        PDPageContentStream(doc, page).use { cs ->
            cs.beginText()
            cs.setFont(PDType1Font.HELVETICA, 18f)
            cs.newLineAtOffset(60f, 680f)
            cs.showText("mitocondrio energia cellulare")
            cs.newLineAtOffset(0f, -32f)
            cs.showText("fotosintesi clorofilliana")
            cs.endText()
        }
        val file = java.io.File(context.cacheDir, "pdf-select-${System.nanoTime()}.pdf")
        doc.save(file)
        doc.close()
        return Uri.fromFile(file)
    }

    @Test
    fun selectExpandCopyHighlightAndTranslatePdfText() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        vm.importPdf(sampleDigitalPdf())
        rule.waitUntil(8_000) {
            vm.allObjects().any { it.payload is ObjectPayload.PdfPagePayload }
        }
        val pageObj = vm.allObjects().first { it.payload is ObjectPayload.PdfPagePayload }
        val payload = pageObj.payload as ObjectPayload.PdfPagePayload
        // In LETTER (612x792), y=680 PDF (bottom-up) corrisponde a worldY ~ 792-680 = 112.
        val firstWordX = pageObj.transform.tx + 95f
        val firstWordY = pageObj.transform.ty + (payload.height - 680f)
        vm.startPdfTextSelectionAt(firstWordX, firstWordY)
        rule.waitUntil(8_000) { vm.uiState.value.pdfTextSelection != null }

        val sel1 = vm.uiState.value.pdfTextSelection!!
        assertTrue("attese almeno 5 parole estratte: ${sel1.words.map { it.text }}", sel1.words.size >= 5)
        assertTrue("prima parola non selezionata: ${sel1.selectedText}", sel1.selectedText.contains("mitocondrio", ignoreCase = true))

        // Estende la selezione fino all'ultima parola della prima riga ("cellulare").
        val lastLine1 = sel1.words.first { it.text.contains("cellulare", ignoreCase = true) }
        vm.updatePdfTextSelectionHandle(isStartHandle = false, worldX = lastLine1.centerX, worldY = lastLine1.centerY)
        rule.waitForIdle()
        val expanded = vm.uiState.value.pdfTextSelection!!.selectedText
        assertTrue("selezione estesa incompleta: $expanded", expanded.contains("mitocondrio") && expanded.contains("cellulare"))

        // Verifica la barra flottante: Copia, Evidenzia, Traduci presenti.
        rule.onNodeWithTag("pdf-text-selection-bar").assertExists()
        rule.onNodeWithTag("pdf-text-translate").assertExists()
        rule.onNodeWithTag("pdf-text-copy").performClick()
        rule.waitForIdle()
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val copied = cm.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
        assertTrue("clipboard non contiene il testo copiato: $copied", copied.contains("mitocondrio") && copied.contains("cellulare"))
        assertNull(vm.uiState.value.pdfTextSelection)

        // Riseleziona ed evidenzia -> crea un tratto evidenziatore editabile sulla pagina PDF.
        vm.startPdfTextSelectionAt(firstWordX, firstWordY)
        rule.waitUntil(8_000) { vm.uiState.value.pdfTextSelection != null }
        rule.onNodeWithTag("pdf-text-highlight").performClick()
        rule.waitUntil(8_000) {
            vm.allObjects().any {
                it.payload is ObjectPayload.StrokePayload &&
                    (it.payload as ObjectPayload.StrokePayload).stroke.brush.type == BrushType.HIGHLIGHTER
            }
        }
        assertNull(vm.uiState.value.pdfTextSelection)

        // Verifica Intent Google Traduttore (ACTION_PROCESS_TEXT o fallback web valido).
        val translateIntent = buildGoogleTranslateIntent(context, "mitocondrio energia")
        assertNotNull(translateIntent)
        val validAction = translateIntent.action == Intent.ACTION_PROCESS_TEXT ||
            translateIntent.action == Intent.ACTION_VIEW
        assertTrue("azione intent non valida: ${translateIntent.action}", validAction)
        if (translateIntent.action == Intent.ACTION_PROCESS_TEXT) {
            assertEquals("mitocondrio energia", translateIntent.getStringExtra(Intent.EXTRA_PROCESS_TEXT))
        } else {
            assertTrue(translateIntent.dataString.orEmpty().contains("translate.google.com"))
        }
    }
}
