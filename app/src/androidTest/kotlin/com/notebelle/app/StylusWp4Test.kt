package com.notebelle.app

import android.graphics.Bitmap
import android.graphics.PointF
import android.os.SystemClock
import android.view.MotionEvent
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
import com.notebelle.engine.document.DocumentStore
import com.notebelle.feature.editor.EditorRoute
import com.notebelle.feature.editor.EditorTool
import com.notebelle.feature.editor.EditorViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

// WP4: coda-gomma (retro penna / primary button) senza cambiare strumento, e
// cursore hover della dimensione reale.
@RunWith(AndroidJUnit4::class)
class StylusWp4Test {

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
        val store = DocumentStore(context.filesDir.resolve("wp4-${System.nanoTime()}"))
        vm = EditorViewModel(
            store, orgRepo, VersionRepository(db.versionDao(), context),
            LinkRepository(db.linkDao()), com.notebelle.core.data.AppPreferences(context), context,
        )
        val docId = runBlocking {
            val nb = orgRepo.createNotebook("WP4")
            val sec = orgRepo.createSection(nb.id, "Stylus")
            orgRepo.createDocument(sec.id, "Stylus", CanvasType.INFINITE).id
        }
        rule.setContent {
            NoteBelleTheme(darkTheme = true) {
                EditorRoute(documentId = docId, onBack = {}, viewModel = vm)
            }
        }
        rule.waitUntil(8_000) { vm.uiState.value.sessionReady }
        if (!vm.uiState.value.focusMode) vm.toggleFocusMode()
        vm.setPenBoxVisible(false)
        vm.closeSubToolbar()
        rule.waitForIdle()
    }

    private fun shot(): Bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()

    private fun dev(a: Int, b: Int) = maxOf(
        kotlin.math.abs(((a shr 16) and 0xFF) - ((b shr 16) and 0xFF)),
        kotlin.math.abs(((a shr 8) and 0xFF) - ((b shr 8) and 0xFF)),
        kotlin.math.abs((a and 0xFF) - (b and 0xFF)),
    )

    // WP4b coda-gomma: retro della penna (TOOL_TYPE_ERASER) → gomma temporanea senza
    // cambiare strumento. (Primary button rinviato a WP4e mapping.)
    @Test
    fun eraserTailErasesWithoutChangingTool() {
        vm.setTool(EditorTool.Ink(BrushType.PEN))
        vm.setColor(0xFFE8A33D.toInt())
        rule.waitForIdle()
        StylusInput.injectStroke(listOf(PointF(900f, 800f), PointF(1600f, 800f)))
        SystemClock.sleep(900); rule.waitForIdle()
        val before = vm.allObjects().size
        assertTrue("tratto non committato", before >= 1)
        StylusInput.injectStroke(
            listOf(PointF(900f, 800f), PointF(1200f, 800f), PointF(1600f, 800f)),
            toolType = MotionEvent.TOOL_TYPE_ERASER,
        )
        SystemClock.sleep(900); rule.waitForIdle()
        assertTrue("coda-gomma non ha cancellato", vm.allObjects().size < before)
        assertTrue("coda-gomma ha cambiato strumento", vm.uiState.value.tool is EditorTool.Ink)
    }

    // WP4e: primary button → coda-gomma temporanea (hover col button precede contatto).
    @Test
    fun eraserTailViaPrimaryButton() {
        vm.setTool(EditorTool.Ink(BrushType.PEN))
        vm.setColor(0xFFE8A33D.toInt())
        rule.waitForIdle()
        StylusInput.injectStroke(listOf(PointF(900f, 800f), PointF(1600f, 800f)))
        SystemClock.sleep(900); rule.waitForIdle()
        val before = vm.allObjects().size
        assertTrue("tratto non committato", before >= 1)
        StylusInput.injectHover(
            listOf(PointF(900f, 800f), PointF(900f, 800f)),
            exit = false, buttonState = MotionEvent.BUTTON_STYLUS_PRIMARY,
        )
        StylusInput.injectStroke(
            listOf(PointF(900f, 800f), PointF(1200f, 800f), PointF(1600f, 800f)),
            buttonState = MotionEvent.BUTTON_STYLUS_PRIMARY,
        )
        StylusInput.injectHover(listOf(PointF(1600f, 800f)), exit = true)
        SystemClock.sleep(900); rule.waitForIdle()
        assertTrue("primary button non ha attivato la gomma", vm.allObjects().size < before)
        assertTrue("primary button ha cambiato strumento", vm.uiState.value.tool is EditorTool.Ink)
    }

    @Test
    fun hoverCursorShowsRealSize() {
        vm.setTool(EditorTool.Ink(BrushType.PEN))
        vm.setBrushSize(20f)
        rule.waitForIdle()
        val paper = shot().getPixel(400, 400)
        StylusInput.injectHover(listOf(PointF(1280f, 800f), PointF(1280f, 800f)), exit = false)
        rule.waitForIdle(); SystemClock.sleep(300)
        val b = shot()
        // radius = 20/2 * zoom(1) * density(2) = 20px → anello a ~20px dal centro.
        val ring = b.getPixel(1300, 800)
        b.recycle()
        StylusInput.injectHover(listOf(PointF(1280f, 800f)), exit = true)
        assertTrue("cursore hover non visibile: ring=$ring paper=$paper", dev(ring, paper) > 20)
    }

    // B3: primary button premuto direttamente su ACTION_DOWN (senza hover precedente)
    // deve comunque attivare la coda-gomma nel pass Initial senza disegnare.
    @Test
    fun eraserTailViaPrimaryButtonWithoutPriorHover() {
        vm.setTool(EditorTool.Ink(BrushType.PEN))
        vm.setColor(0xFFE8A33D.toInt())
        rule.waitForIdle()
        StylusInput.injectStroke(listOf(PointF(900f, 800f), PointF(1600f, 800f)))
        SystemClock.sleep(900); rule.waitForIdle()
        val before = vm.allObjects().size
        assertTrue("tratto non committato", before >= 1)
        StylusInput.injectStroke(
            listOf(PointF(900f, 800f), PointF(1200f, 800f), PointF(1600f, 800f)),
            buttonState = MotionEvent.BUTTON_STYLUS_PRIMARY,
        )
        SystemClock.sleep(900); rule.waitForIdle()
        assertTrue("primary button su ACTION_DOWN diretto non ha cancellato", vm.allObjects().size < before)
        assertTrue("primary button ha cambiato strumento", vm.uiState.value.tool is EditorTool.Ink)
    }

    // B2: hover con TOOL_TYPE_ERASER deve mostrare il cursore della gomma (raggio costante a schermo,
    // non moltiplicato per zoom).
    @Test
    fun hoverCursorVisibleForEraserTailAndConstantAcrossZoom() {
        vm.setTool(EditorTool.Ink(BrushType.PEN))
        vm.setBrushSize(4f)
        vm.setEraserSize(30f)
        // Zoom 2x: raggio gomma resta 30/2 * density(2) = 30px (NON 60px).
        vm.onGesture(centroidX = 1280f, centroidY = 800f, panX = 0f, panY = 0f, zoomFactor = 2f)
        rule.waitForIdle()
        val paper = shot().getPixel(400, 400)
        StylusInput.injectHover(
            listOf(PointF(1280f, 800f), PointF(1280f, 800f)),
            exit = false,
            toolType = MotionEvent.TOOL_TYPE_ERASER,
            pressure = 0f,
        )
        rule.waitForIdle(); SystemClock.sleep(300)
        val b = shot()
        // Anello atteso a 30px dal centro (1310, 800), NON a 60px (1340, 800).
        val ringExpected = b.getPixel(1310, 800)
        val ringZoomedWrong = b.getPixel(1340, 800)
        b.recycle()
        StylusInput.injectHover(
            listOf(PointF(1280f, 800f)),
            exit = true,
            toolType = MotionEvent.TOOL_TYPE_ERASER,
            pressure = 0f,
        )
        assertTrue("cursore hover coda-gomma non visibile a 30px", dev(ringExpected, paper) > 20)
        assertTrue("cursore hover gomma scalato per zoom (anello errato a 60px)", dev(ringZoomedWrong, paper) <= 10)
    }

    // B1: dopo un tratto con pressione reale, un hover con pressure=0 non deve mai
    // azzerare stylusHasPressure.
    @Test
    fun stylusCapabilitiesPersistAcrossZeroPressureHover() {
        vm.setTool(EditorTool.Ink(BrushType.PEN))
        rule.waitForIdle()
        StylusInput.injectStroke(listOf(PointF(900f, 700f), PointF(1200f, 700f)))
        rule.waitForIdle()
        assertTrue("pressione stilo non rilevata al tratto", vm.uiState.value.stylusHasPressure)
        StylusInput.injectHover(
            listOf(PointF(1200f, 700f), PointF(1250f, 700f)),
            exit = true,
            pressure = 0f,
        )
        rule.waitForIdle()
        assertTrue("hover a pressione 0 ha resettato stylusHasPressure", vm.uiState.value.stylusHasPressure)
    }
}
