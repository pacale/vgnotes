package com.notebelle.app

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDColor
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceRGB
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionGoTo
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationTextMarkup
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

// M4b: testo PDF in ricerca (estrazione+cache), pannello link, import annotazioni.
@RunWith(AndroidJUnit4::class)
class PdfTextLinksM4Test {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var vm: EditorViewModel
    private lateinit var docId: String

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, NoteBelleDatabase::class.java)
            .allowMainThreadQueries()
            .setDriver(BundledSQLiteDriver())
            .addCallback(NoteBelleDatabase.CALLBACK).build()
        val orgRepo = OrganizationRepository(
            db.organizationDao(), db.tagDao(), db.favoriteDao(), db.searchDao(), db.versionDao(), db.linkDao(),
        )
        val store = DocumentStore(context.filesDir.resolve("m4b-${System.nanoTime()}"))
        vm = EditorViewModel(
            store, orgRepo, VersionRepository(db.versionDao(), context),
            LinkRepository(db.linkDao()), com.notebelle.core.data.AppPreferences(context), context,
        )
        docId = runBlocking {
            val nb = orgRepo.createNotebook("M4B")
            val sec = orgRepo.createSection(nb.id, "Txt")
            orgRepo.createDocument(sec.id, "M4B", CanvasType.INFINITE).id
        }
        rule.setContent {
            NoteBelleTheme(darkTheme = true) {
                EditorRoute(documentId = docId, onBack = {}, viewModel = vm)
            }
        }
        rule.waitUntil(8_000) { vm.uiState.value.sessionReady }
        rule.waitForIdle()
    }

    private fun samplePdfWithTextHighlightLink(): Uri {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        // pdfbox-android: le risorse (AFM font) si caricano solo dopo init.
        com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(context)
        val doc = PDDocument()
        val page = PDPage(PDRectangle.LETTER)
        doc.addPage(page)
        PDPageContentStream(doc, page).use { cs ->
            cs.beginText()
            cs.setFont(PDType1Font.HELVETICA, 12f)
            cs.newLineAtOffset(50f, 700f)
            cs.showText("mitocondrio cellule energia")
            cs.endText()
        }
        val hl = PDAnnotationTextMarkup("Highlight")
        hl.rectangle = PDRectangle(50f, 690f, 200f, 20f)
        hl.quadPoints = floatArrayOf(50f, 710f, 250f, 710f, 250f, 690f, 50f, 690f)
        hl.color = PDColor(floatArrayOf(1f, 0.9f, 0.2f), PDDeviceRGB.INSTANCE)
        page.annotations.add(hl)
        val link = PDAnnotationLink()
        link.rectangle = PDRectangle(50f, 650f, 100f, 20f)
        val dest = PDPageFitDestination()
        dest.page = page
        val action = PDActionGoTo()
        action.destination = dest
        link.action = action
        page.annotations.add(link)
        val file = java.io.File(context.cacheDir, "m4b-sample-${System.nanoTime()}.pdf")
        doc.save(file)
        doc.close()
        return Uri.fromFile(file)
    }

    private fun pdfPages() = vm.allObjects().filter { it.payload is ObjectPayload.PdfPagePayload }

    @Test
    fun pdfTextExtractedAndSearchableBody() {
        vm.importPdf(samplePdfWithTextHighlightLink())
        rule.waitUntil(8_000) { pdfPages().isNotEmpty() }
        val p = pdfPages().first().payload as ObjectPayload.PdfPagePayload
        rule.waitUntil(8_000) { vm.pdfPageText(p.assetId, p.pageIndex).contains("mitocondrio") }
        assertTrue(vm.pdfPageText(p.assetId, p.pageIndex).contains("mitocondrio"))
    }

    @Test
    fun pdfLinksListedAndAnnotationsImported() {
        vm.importPdf(samplePdfWithTextHighlightLink())
        rule.waitUntil(8_000) { pdfPages().isNotEmpty() }
        // Annotazioni importate: highlight → tratto evidenziatore editabile.
        rule.waitUntil(8_000) {
            vm.allObjects().any {
                it.payload is ObjectPayload.StrokePayload &&
                    (it.payload as ObjectPayload.StrokePayload).stroke.brush.type == BrushType.HIGHLIGHTER
            }
        }
        // Link interno elencato con target pagina.
        rule.waitUntil(8_000) { vm.pdfLinks().isNotEmpty() }
        val links = vm.pdfLinks()
        assertTrue(links.isNotEmpty())
        assertEquals(0, links[0].second.targetPage)
    }
}