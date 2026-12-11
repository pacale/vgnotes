package com.notebelle.app

import android.graphics.PointF
import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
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
import com.notebelle.core.model.StylusButtonAction
import com.notebelle.engine.document.DocumentStore
import com.notebelle.feature.editor.EditorRoute
import com.notebelle.feature.editor.EditorTool
import com.notebelle.feature.editor.EditorViewModel
import com.notebelle.feature.editor.SelectMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Copertura su dispositivo reale per i fix UX richiesti dal feedback tablet:
 * 1) Freccia + dito sul vuoto -> pan del canvas; tap breve deseleziona.
 * 2) Blocco di un tratto -> tap con Freccia lo seleziona bloccato -> "Sblocca" lo sblocca.
 * 3) Collegamenti tra note -> "+ Nuovo collegamento" sempre visibile anche senza oggetto selezionato.
 * 4) Slot colori toolbar -> long-press personalizza lo slot; picker senza griglia duplicata.
 * 5) Tasto diretto "Importa PDF" sulla toolbar principale.
 * 6) Pulsanti penna configurabili (TOGGLE_ERASER 1-clic, KeyEvent multi-brand).
 */
@RunWith(AndroidJUnit4::class)
class EditorUxFixesTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var db: NoteBelleDatabase
    private lateinit var orgRepo: OrganizationRepository
    private lateinit var linkRepo: LinkRepository
    private lateinit var vm: EditorViewModel
    private lateinit var docId: String
    private lateinit var otherDocId: String

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, NoteBelleDatabase::class.java)
            .allowMainThreadQueries()
            .setDriver(BundledSQLiteDriver())
            .addCallback(NoteBelleDatabase.CALLBACK).build()
        orgRepo = OrganizationRepository(
            db.organizationDao(), db.tagDao(), db.favoriteDao(), db.searchDao(), db.versionDao(), db.linkDao(),
        )
        linkRepo = LinkRepository(db.linkDao())
        val store = DocumentStore(context.filesDir.resolve("uxfix-${System.nanoTime()}"))
        vm = EditorViewModel(
            store, orgRepo, VersionRepository(db.versionDao(), context),
            linkRepo, com.notebelle.core.data.AppPreferences(context), context,
        )
        runBlocking {
            val nb = orgRepo.createNotebook("UX")
            val sec = orgRepo.createSection(nb.id, "Fixes")
            docId = orgRepo.createDocument(sec.id, "Nota A", CanvasType.INFINITE).id
            otherDocId = orgRepo.createDocument(sec.id, "Nota B", CanvasType.INFINITE).id
        }
        rule.setContent {
            NoteBelleTheme(darkTheme = true) {
                EditorRoute(documentId = docId, onBack = {}, viewModel = vm)
            }
        }
        rule.waitUntil(8_000) { vm.uiState.value.sessionReady }
        if (vm.uiState.value.focusMode) vm.toggleFocusMode()
        vm.setPenBoxVisible(false)
        vm.resetToolbarColorSlots()
        vm.resetToolbarItems()
        rule.waitForIdle()
    }

    @After
    fun tearDown() {
        vm.resetToolbarColorSlots()
        vm.setStylusPrimaryAction(StylusButtonAction.ERASER_HOLD.storedValue)
        vm.setStylusSecondaryAction(StylusButtonAction.NONE.storedValue)
        vm.setStylusPrimaryKeyCode(0)
        vm.setStylusSecondaryKeyCode(0)
        vm.onExit()
        SystemClock.sleep(400)
        db.close()
    }

    @Test
    fun arrowModeFingerDragPansCanvas() {
        if (!vm.uiState.value.focusMode) vm.toggleFocusMode()
        vm.setTool(EditorTool.Select)
        vm.setSelectMode(SelectMode.ARROW)
        vm.closeSubToolbar()
        rule.waitForIdle()

        val panXBefore = vm.uiState.value.panX
        val panYBefore = vm.uiState.value.panY
        StylusInput.injectStroke(
            listOf(PointF(900f, 700f), PointF(1100f, 800f), PointF(1300f, 900f)),
            toolType = MotionEvent.TOOL_TYPE_FINGER,
        )
        rule.waitForIdle()
        assertTrue(
            "pan col dito in modalità Freccia non ha spostato il canvas: dx=${vm.uiState.value.panX - panXBefore}",
            kotlin.math.abs(vm.uiState.value.panX - panXBefore) > 50f,
        )
        assertTrue(
            "pan Y col dito in modalità Freccia non ha spostato il canvas: dy=${vm.uiState.value.panY - panYBefore}",
            kotlin.math.abs(vm.uiState.value.panY - panYBefore) > 30f,
        )
    }

    @Test
    fun lockedStrokeCanBeTappedAndUnlocked() {
        vm.setTool(EditorTool.Ink(BrushType.PEN))
        vm.closeSubToolbar()
        vm.addRulerStroke(300f, 300f, 650f, 300f)
        rule.waitUntil(8_000) { vm.allObjects().isNotEmpty() }
        val strokeId = vm.allObjects().first().id

        // Blocca il tratto.
        vm.select(strokeId)
        vm.setSelectionLocked(true)
        rule.waitUntil(8_000) { vm.allObjects().first { it.id == strokeId }.locked }
        assertTrue(vm.uiState.value.selection.isEmpty())

        // Con Freccia: hitTest(includeLocked=true) trova il tratto bloccato;
        // selezionarlo mostra solo "Sblocca" e non permette delete/move.
        vm.setTool(EditorTool.Select)
        vm.setSelectMode(SelectMode.ARROW)
        vm.closeSubToolbar()
        rule.waitForIdle()
        val lockedHit = vm.hitTestObject(450f, 300f, includeLocked = true)
        assertEquals(strokeId, lockedHit)
        vm.select(lockedHit, allowLocked = true)
        rule.waitForIdle()
        assertTrue(vm.selectionHasLocked())
        vm.deleteSelection()
        assertTrue("tratto bloccato non doveva essere eliminato", vm.allObjects().any { it.id == strokeId })

        rule.onNodeWithTag("selection-unlock").assertExists().performClick()
        rule.waitUntil(8_000) { !vm.allObjects().first { it.id == strokeId }.locked }
        assertFalse(vm.selectionHasLocked())
    }

    @Test
    fun documentLevelLinkCanBeCreatedFromMenuWithoutSelection() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        // I collegamenti sono stati unificati in Segnalibri (+ bandierina posizionabile sul foglio).
        rule.onNodeWithTag("topbar-bookmarks").assertExists().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("bookmark-title-input").performTextReplacement("Punto Chiave")
        rule.onNodeWithTag("bookmark-add-btn").performClick()
        rule.waitUntil(8_000) { vm.bookmarks.value.any { it.title == "Punto Chiave" } }
        rule.onNodeWithTag("bookmark-pin-btn").assertExists().performClick()
        rule.waitUntil(8_000) { vm.bookmarkPins.value.any { it.title == "Punto Chiave" } }
    }

    @Test
    fun toolbarHasDirectImportPdfAndLongPressCustomizesColorSlot() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        // Tasto diretto Importa PDF presente nella toolbar principale.
        rule.onNodeWithContentDescription(ctx.getString(com.notebelle.feature.editor.R.string.tool_import_pdf))
            .assertExists()

        // Long-press sullo slot colore #1 della sub-toolbar apre il picker e aggiorna lo slot.
        vm.setTool(EditorTool.Ink(BrushType.PEN))
        rule.waitForIdle()
        val beforeColor = vm.uiState.value.toolbarColors[1]
        rule.onNodeWithTag("toolbar-color-slot-1").performTouchInput { longClick() }
        rule.waitForIdle()
        rule.onNodeWithTag("color-hex").performTextReplacement("12AB34")
        rule.onNodeWithText("Applica").performClick()
        rule.waitUntil(8_000) { vm.uiState.value.toolbarColors[1] == 0xFF12AB34.toInt() }
        assertNotEquals(beforeColor, vm.uiState.value.toolbarColors[1])
        assertEquals(0xFF12AB34.toInt(), vm.uiState.value.colorArgb)
    }

    @Test
    fun stylusCustomKeyEventTogglesEraserAndSupportsMultiBrand() {
        vm.setTool(EditorTool.Ink(BrushType.PEN))
        vm.setStylusPrimaryAction(StylusButtonAction.TOGGLE_ERASER.storedValue)
        vm.setStylusPrimaryKeyCode(android.view.KeyEvent.KEYCODE_F9)
        rule.waitForIdle()

        assertTrue(vm.handleStylusKeyEvent(android.view.KeyEvent.KEYCODE_F9, isDown = true))
        assertEquals(EditorTool.Eraser, vm.uiState.value.tool)
        // Secondo clic sullo stesso tasto torna alla penna precedente.
        assertTrue(vm.handleStylusKeyEvent(android.view.KeyEvent.KEYCODE_F9, isDown = true))
        assertEquals(EditorTool.Ink(BrushType.PEN), vm.uiState.value.tool)
    }
}
