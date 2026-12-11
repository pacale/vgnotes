package com.notebelle.app

import android.graphics.Bitmap
import android.os.SystemClock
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
import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.Template
import com.notebelle.engine.document.DocumentStore
import com.notebelle.feature.editor.EditorRoute
import com.notebelle.feature.editor.EditorViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

// Verifica il rendering delle tele a pagine (Pre-M4 WP1): fogli A4 bianchi su
// fondo neutro, pattern della carta nel foglio, pulsante '+' per aggiungere pagine.
@RunWith(AndroidJUnit4::class)
class PagedCanvasTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var vm: EditorViewModel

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
        val store = DocumentStore(context.filesDir.resolve("paged-${System.nanoTime()}"))
        vm = EditorViewModel(
            store, orgRepo, VersionRepository(db.versionDao(), context),
            LinkRepository(db.linkDao()), com.notebelle.core.data.AppPreferences(context), context,
        )
        val docId = runBlocking {
            val nb = orgRepo.createNotebook("Paged")
            val sec = orgRepo.createSection(nb.id, "Check")
            orgRepo.createDocument(sec.id, "Paged", CanvasType.PAGED, Template.RULED).id
        }
        rule.setContent {
            NoteBelleTheme(darkTheme = true) {
                EditorRoute(documentId = docId, onBack = {}, viewModel = vm)
            }
        }
        rule.waitUntil(8_000) { vm.uiState.value.sessionReady }
        if (!vm.uiState.value.focusMode) vm.toggleFocusMode()
        vm.closeSubToolbar()
        rule.waitForIdle()
    }

    private fun shot(): Bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()

    private fun density() = rule.activity.resources.displayMetrics.density

    private fun dev(a: Int, b: Int) = maxOf(
        kotlin.math.abs(((a shr 16) and 0xFF) - ((b shr 16) and 0xFF)),
        kotlin.math.abs(((a shr 8) and 0xFF) - ((b shr 8) and 0xFF)),
        kotlin.math.abs((a and 0xFF) - (b and 0xFF)),
    )

    @Test
    fun pagedCanvasRendersWhitePageOnNeutralBackground() {
        rule.waitForIdle()
        SystemClock.sleep(800)
        assertTrue("tipo tela non PAGED", vm.uiState.value.canvasType == CanvasType.PAGED)
        assertTrue("pageCount atteso >= 1", vm.uiState.value.pageCount >= 1)
        val b = shot()
        // Vista PAGED centrata: la colonna pagine occupa ~90% della larghezza, il
        // fondo neutro è ai bordi estremi. Pixel relativi alla dimensione reale dello
        // screenshot → robusto sia in landscape sia in portrait.
        val cy = b.height / 3
        val inside = b.getPixel(b.width / 2, cy)
        val outside = b.getPixel(b.width - 20, cy)
        b.recycle()
        val insideLum = ((inside shr 16) and 0xFF) + ((inside shr 8) and 0xFF) + (inside and 0xFF)
        val outsideLum = ((outside shr 16) and 0xFF) + ((outside shr 8) and 0xFF) + (outside and 0xFF)
        assertTrue("foglio non bianco: inside=$insideLum outside=$outsideLum", insideLum > outsideLum + 150)
    }

    @Test
    fun addPageIncreasesPageCount() {
        rule.waitForIdle()
        val before = vm.uiState.value.pageCount
        vm.addPage()
        rule.waitForIdle()
        SystemClock.sleep(400)
        val after = vm.uiState.value.pageCount
        assertTrue("addPage non incrementa: before=$before after=$after", after > before)
    }

    @Test
    fun paperColorChangeAndUndo() {
        rule.waitForIdle()
        assertTrue("default non WHITE", vm.uiState.value.paperColor == com.notebelle.core.model.PaperColor.WHITE)
        vm.setPaperColor(com.notebelle.core.model.PaperColor.DARK)
        rule.waitForIdle()
        SystemClock.sleep(400)
        assertTrue("paperColor non DARK", vm.uiState.value.paperColor == com.notebelle.core.model.PaperColor.DARK)
        // Undo ripristina il colore precedente (WHITE).
        vm.undo()
        rule.waitForIdle()
        SystemClock.sleep(400)
        assertTrue("undo non ripristina WHITE", vm.uiState.value.paperColor == com.notebelle.core.model.PaperColor.WHITE)
        // Redo torna a DARK.
        vm.redo()
        rule.waitForIdle()
        SystemClock.sleep(400)
        assertTrue("redo non torna a DARK", vm.uiState.value.paperColor == com.notebelle.core.model.PaperColor.DARK)
    }

    @Test
    fun pagedViewStaysCenteredWhileScrolling() {
        rule.waitForIdle()
        SystemClock.sleep(400)
        val s0 = vm.uiState.value
        val setup = s0.pageSetup ?: error("pageSetup null")
        fun centeredPanX(s: com.notebelle.feature.editor.EditorUiState) =
            s.viewportWidthPx / 2f - (setup.width / 2f) * s.zoom * density()
        assertTrue("vista non centrata all'apertura: panX=${s0.panX} atteso=${centeredPanX(s0)}", kotlin.math.abs(s0.panX - centeredPanX(s0)) < 2f)
        // Gesto con pan orizzontale (+300) e verticale (-200): la colonna pagine
        // resta centrata (niente drift orizzontale), lo scroll verticale avviene.
        vm.onGesture(1280f, 800f, 300f, -200f, 1f)
        rule.waitForIdle()
        val s1 = vm.uiState.value
        assertTrue("drift orizzontale dopo pan: panX=${s1.panX} atteso=${centeredPanX(s1)}", kotlin.math.abs(s1.panX - centeredPanX(s1)) < 2f)
        assertTrue("scroll verticale non avvenuto: panY0=${s0.panY} panY1=${s1.panY}", s1.panY < s0.panY)
    }

    @Test
    fun gridLayoutAllowsHorizontalPan() {
        rule.waitForIdle()
        vm.setPageLayoutMode(com.notebelle.core.model.PageLayoutMode.GRID)
        rule.waitForIdle()
        SystemClock.sleep(400)
        assertTrue("layout non GRID", vm.uiState.value.pageLayoutMode == com.notebelle.core.model.PageLayoutMode.GRID)
        val panX0 = vm.uiState.value.panX
        // Pan orizzontale: con layout Griglia la vista si muove (niente blocco).
        vm.onGesture(1280f, 800f, -300f, 0f, 1f)
        rule.waitForIdle()
        val panX1 = vm.uiState.value.panX
        assertTrue("pan orizzontale bloccato in GRID: panX0=$panX0 panX1=$panX1", kotlin.math.abs(panX1 - panX0) > 50f)
        // Undo ripristina il layout Verticale.
        vm.undo()
        rule.waitForIdle()
        assertTrue("undo non ripristina VERTICAL", vm.uiState.value.pageLayoutMode == com.notebelle.core.model.PageLayoutMode.VERTICAL)
    }

    @Test
    fun gridPanIsBoundedAndColumnsSelectable() {
        rule.waitForIdle()
        vm.setPageLayoutMode(com.notebelle.core.model.PageLayoutMode.GRID)
        vm.setGridColumns(3)
        rule.waitForIdle()
        SystemClock.sleep(400)
        assertTrue("colonne non 3", vm.uiState.value.gridColumns == 3)
        // Pan orizzontale estremo: deve essere limitato all'area pagine (margine
        // 40dp * density 2 = 80px), non deriva all'infinito.
        vm.onGesture(1280f, 800f, 100000f, 0f, 1f)
        rule.waitForIdle()
        val panX = vm.uiState.value.panX
        assertTrue("pan non limitato: panX=$panX", panX <= 81f)
        // Undo ripristina le colonne adattive (0).
        vm.undo()
        rule.waitForIdle()
        assertTrue("undo non ripristina colonne 0", vm.uiState.value.gridColumns == 0)
    }

    @Test
    fun verticalZoomInAllowsHorizontalPan() {
        rule.waitForIdle()
        // VERTICAL di default: a zoom normale la pagina è centrata; con zoom-in
        // forte la pagina diventa più larga del viewport e il pan orizzontale
        // deve funzionare (entro i bordi della pagina).
        vm.onGesture(1280f, 800f, 0f, 0f, 3f)
        rule.waitForIdle()
        val panX0 = vm.uiState.value.panX
        vm.onGesture(1280f, 800f, -200f, 0f, 1f)
        rule.waitForIdle()
        val panX1 = vm.uiState.value.panX
        assertTrue("pan orizzontale bloccato a zoom-in: $panX0 -> $panX1", kotlin.math.abs(panX1 - panX0) > 50f)
    }

    @Test
    fun gridHorizontalPanReachesAllColumnsWithTrailingPage() {
        rule.waitForIdle()
        vm.setPageLayoutMode(com.notebelle.core.model.PageLayoutMode.GRID)
        vm.setGridColumns(3)
        // pageCount non multiplo di 3 (pagina bianca in coda): contentBounds deve
        // comunque considerare la riga piena di 3 colonne (fix pan orizzontale).
        vm.addPage()
        vm.addPage()
        rule.waitForIdle()
        SystemClock.sleep(400)
        // Zoom-in: la riga di 3 pagine diventa molto più larga del viewport.
        vm.onGesture(1280f, 800f, 0f, 0f, 2f)
        rule.waitForIdle()
        // Pan orizzontale estremo verso destra: deve raggiungere l'ultima colonna.
        vm.onGesture(1280f, 800f, -20000f, 0f, 1f)
        rule.waitForIdle()
        val panX = vm.uiState.value.panX
        assertTrue("pan orizzontale non raggiunge le colonne con pagina in coda: panX=$panX", panX < -1000f)
    }

    @Test
    fun isInsidePageBlocksOutsidePoints() {
        rule.waitForIdle()
        // VERTICAL: dentro il primo foglio OK; fuori colonna / oltre le pagine NO.
        assertTrue("punto dentro pagina non valido", vm.isInsidePage(100f, 100f))
        assertFalse("punto a destra della colonna valido", vm.isInsidePage(5000f, 100f))
        assertFalse("punto oltre le pagine valido", vm.isInsidePage(100f, 100000f))
    }

    @Test
    fun inkIsClippedAtPageEdge() {
        rule.waitForIdle()
        SystemClock.sleep(400)
        val setup = vm.uiState.value.pageSetup ?: error("pageSetup null")
        vm.setColor(0xFFE8A33D.toInt())
        vm.setBrushOpacity(0.5f)
        vm.setBrushSize(20f)
        // Tratto che attraversa il bordo destro del primo foglio: da dentro (x=width-100)
        // a fuori (x=width+200). La parte fuori deve essere clipperata (fondo neutro).
        val y = 200f
        vm.addStraightHighlighter(setup.width - 100f, y, setup.width + 200f, y)
        rule.waitForIdle()
        SystemClock.sleep(800)
        val s = vm.uiState.value
        val k = s.zoom * density()
        val screenY = (y * k + s.panY).toInt()
        val insideX = ((setup.width - 30f) * k + s.panX).toInt()
        val outsideX = ((setup.width + 20f) * k + s.panX).toInt()
        val b = shot()
        val inside = b.getPixel(insideX, screenY)
        val outside = b.getPixel(outsideX, screenY)
        b.recycle()
        fun lum(c: Int) = ((c shr 16) and 0xFF) + ((c shr 8) and 0xFF) + (c and 0xFF)
        // Fuori dal foglio deve restare il fondo neutro 0xFF303034 (somma ≈ 148).
        assertTrue(
            "inchiostro non clipperato fuori pagina: outside=${Integer.toHexString(outside)} lum=${lum(outside)}",
            kotlin.math.abs(lum(outside) - 148) < 45,
        )
        // Dentro il foglio il tratto è presente (diverso dal fondo neutro).
        assertTrue("tratto non disegnato dentro pagina", kotlin.math.abs(lum(inside) - lum(outside)) > 40)
    }

    @Test
    fun writingDoesNotCreatePagesWhenAutoAddOff() {
        rule.waitForIdle()
        vm.setAutoAddPage(false)
        rule.waitForIdle()
        SystemClock.sleep(400)
        assertFalse("autoAddPage non OFF", vm.uiState.value.autoAddPage)
        val before = vm.uiState.value.pageCount
        val setup = vm.uiState.value.pageSetup ?: error("pageSetup null")
        // Scrivi sull'ultima pagina (vicino al bordo in basso): NON deve creare pagine.
        val lastPageTop = (before - 1) * (setup.height + setup.gap)
        vm.addStraightHighlighter(100f, lastPageTop + 100f, 500f, lastPageTop + setup.height - 10f)
        rule.waitForIdle()
        SystemClock.sleep(400)
        val after = vm.uiState.value.pageCount
        assertTrue("scrivendo ha creato una pagina (autoAdd OFF): before=$before after=$after", after <= before)
        // Il pulsante manuale invece aggiunge.
        vm.addPage()
        rule.waitForIdle()
        SystemClock.sleep(400)
        assertTrue("addPage manuale non incrementa", vm.uiState.value.pageCount > after)
    }

    @Test
    fun autoAddOnGrowsPagesWithContent() {
        rule.waitForIdle()
        vm.setAutoAddPage(true)
        rule.waitForIdle()
        SystemClock.sleep(300)
        val before = vm.uiState.value.pageCount
        val setup = vm.uiState.value.pageSetup ?: error("pageSetup null")
        // Contenuto oltre l'ultima pagina: con autoAdd ON il conteggio cresce.
        val beyond = before * (setup.height + setup.gap) + 200f
        vm.addStraightHighlighter(100f, beyond, 500f, beyond + 100f)
        rule.waitForIdle()
        SystemClock.sleep(400)
        assertTrue("autoAdd ON non cresce col contenuto", vm.uiState.value.pageCount > before)
        vm.setAutoAddPage(false)
        rule.waitForIdle()
    }

    // Regressione crash: un tratto entro il raggio pennello dal bordo prima veniva
    // svuotato dal filtro inset → StrokeData "must have at least one point". Ora
    // niente eliminazione punti (clipping grafico esatto): il tratto si committa.
    @Test
    fun strokeNearPageEdgeDoesNotCrashAndCommits() {
        rule.waitForIdle()
        vm.setAutoAddPage(false)
        rule.waitForIdle()
        SystemClock.sleep(300)
        val setup = vm.uiState.value.pageSetup ?: error("pageSetup null")
        val before = vm.uiState.value.strokeCount
        vm.setBrushSize(20f)
        vm.addStraightHighlighter(setup.width - 5f, 200f, setup.width - 2f, 400f)
        rule.waitForIdle()
        SystemClock.sleep(300)
        assertTrue("tratto vicino al bordo non committato", vm.uiState.value.strokeCount > before)
    }

    @Test
    fun switchingVerticalToGridRelocatesPage2ContentAndUndoRestoresBoth() {
        rule.waitForIdle()
        val setup = vm.uiState.value.pageSetup ?: error("pageSetup null")
        // Tratto sulla seconda pagina (index 1) in modalità VERTICAL: x∈[100,300], y sulla pagina 2.
        val page2Y = setup.height + setup.gap + 150f
        vm.addStraightHighlighter(100f, page2Y, 300f, page2Y)
        rule.waitUntil(8_000) { vm.allObjects().isNotEmpty() }
        val beforeBounds = vm.allObjects().first().transformedBounds()
        assertTrue(beforeBounds.minX < setup.width)
        assertTrue(beforeBounds.minY > setup.height)

        // Passa a GRID: la pagina 2 si sposta nella seconda colonna (x > setup.width, y < setup.height)
        // e il tratto deve seguirla sulla stessa pagina.
        vm.setPageLayoutMode(com.notebelle.core.model.PageLayoutMode.GRID)
        rule.waitForIdle()
        SystemClock.sleep(300)
        val gridBounds = vm.allObjects().first().transformedBounds()
        assertTrue("tratto non spostato sulla colonna 2 in GRID: $gridBounds", gridBounds.minX > setup.width)
        assertTrue("tratto rimasto in riga 2 invece di riga 1 in GRID: $gridBounds", gridBounds.minY < setup.height)

        // Un singolo Undo ripristina sia VERTICAL sia la posizione originale del tratto su pagina 2.
        vm.undo()
        rule.waitForIdle()
        SystemClock.sleep(300)
        assertTrue(vm.uiState.value.pageLayoutMode == com.notebelle.core.model.PageLayoutMode.VERTICAL)
        val undoneBounds = vm.allObjects().first().transformedBounds()
        assertTrue(kotlin.math.abs(undoneBounds.minX - beforeBounds.minX) < 1f)
        assertTrue(kotlin.math.abs(undoneBounds.minY - beforeBounds.minY) < 1f)
    }
}