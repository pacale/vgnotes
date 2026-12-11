package com.notebelle.app

import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

// Pen Box (Pre-M4 WP3): preset 1-tap, salvataggio/rimozione, persistenza.
@RunWith(AndroidJUnit4::class)
class PenBoxTest {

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
        val store = DocumentStore(context.filesDir.resolve("penbox-${System.nanoTime()}"))
        // Isolamento: il DataStore è condiviso tra test/run; azzero astucci e preset
        // così ogni test parte dai default (1 astuccio, preset default), non dallo
        // stato persistito da un test precedente (es. multi-astuccio a 16 penne).
        val prefs = com.notebelle.core.data.AppPreferences(context)
        runBlocking {
            prefs.setPenBoxesJson("")
            prefs.setActivePenBoxId("")
            prefs.setPenPresetsJson("")
        }
        vm = EditorViewModel(
            store, orgRepo, VersionRepository(db.versionDao(), context),
            LinkRepository(db.linkDao()), prefs, context,
        )
        val docId = runBlocking {
            val nb = orgRepo.createNotebook("PenBox")
            val sec = orgRepo.createSection(nb.id, "Test")
            orgRepo.createDocument(sec.id, "PenBox", CanvasType.INFINITE).id
        }
        rule.setContent {
            NoteBelleTheme(darkTheme = false) {
                EditorRoute(documentId = docId, onBack = {}, viewModel = vm)
            }
        }
        rule.waitUntil(8_000) { vm.uiState.value.sessionReady }
        if (!vm.uiState.value.focusMode) vm.toggleFocusMode()
        vm.closeSubToolbar()
        rule.waitForIdle()
    }

    @Test
    fun defaultPresetsLoaded() {
        rule.waitUntil(8_000) { vm.uiState.value.penPresets.isNotEmpty() }
        val presets = vm.uiState.value.penPresets
        assertTrue("preset default tra 4 e 8", presets.size in 4..8)
    }

    @Test
    fun applyPresetSetsToolColorSizeOpacity() {
        rule.waitUntil(8_000) { vm.uiState.value.penPresets.isNotEmpty() }
        val preset = vm.uiState.value.penPresets.first { it.brushType == BrushType.HIGHLIGHTER }
        vm.applyPenPreset(preset)
        rule.waitForIdle()
        val s = vm.uiState.value
        val tool = s.tool as? EditorTool.Ink ?: error("tool non Ink")
        assertEquals(BrushType.HIGHLIGHTER, tool.brush)
        assertEquals(preset.colorArgb, s.colorArgb)
        assertEquals(preset.size, s.brushSize, 0.01f)
        assertEquals(preset.opacity, s.brushOpacity, 0.01f)
        // Il tap su un preset NON deve aprire la sottobarra colori/spessore.
        assertTrue("sottobarra aperta dopo applyPreset", !s.subToolbarOpen)
    }

    @Test
    fun saveAndRemovePreset() {
        rule.waitUntil(8_000) { vm.uiState.value.penPresets.isNotEmpty() }
        val count0 = vm.uiState.value.penPresets.size
        vm.setTool(EditorTool.Ink(BrushType.PEN))
        vm.setColor(0xFF00AA88.toInt())
        vm.setBrushSize(7f)
        vm.saveCurrentAsPenPreset("Mio preset")
        rule.waitUntil(5_000) { vm.uiState.value.penPresets.size == count0 + 1 }
        val afterSave = vm.uiState.value.penPresets
        assertEquals(count0 + 1, afterSave.size)
        val added = afterSave.last()
        assertEquals("Mio preset", added.name)
        assertEquals(0xFF00AA88.toInt(), added.colorArgb)
        assertEquals(7f, added.size, 0.01f)
        vm.removePenPreset(added.id)
        rule.waitUntil(5_000) { vm.uiState.value.penPresets.size == count0 }
        assertEquals(count0, vm.uiState.value.penPresets.size)
    }

    // Fase 1: master toggle di visibilità (riapertura garantita), default visibile.
    @Test
    fun penBoxVisibilityToggle() {
        rule.waitUntil(8_000) { vm.uiState.value.penPresets.isNotEmpty() }
        // Stato di partenza noto (altri test possono averlo nascosto per le misure pixel).
        vm.setPenBoxVisible(true)
        rule.waitForIdle()
        assertTrue("penBoxVisible non true dopo set", vm.uiState.value.penBoxVisible)
        vm.togglePenBox()
        rule.waitForIdle()
        assertTrue("toggle non nasconde il Pen Box", !vm.uiState.value.penBoxVisible)
        vm.togglePenBox()
        rule.waitForIdle()
        assertTrue("toggle non riapre il Pen Box", vm.uiState.value.penBoxVisible)
    }

    // Fase 1: 1° tap silenzioso; re-tap sullo slot attivo apre l'editor del preset.
    @Test
    fun reTapActiveSlotOpensPresetEditor() {
        rule.waitUntil(8_000) { vm.uiState.value.penPresets.isNotEmpty() }
        val preset = vm.uiState.value.penPresets.first()
        vm.applyPenPreset(preset)
        rule.waitForIdle()
        assertTrue("1° tap apre la sub-toolbar", !vm.uiState.value.subToolbarOpen)
        assertEquals(null, vm.uiState.value.editingPresetId)
        vm.openPresetEditor(preset.id)
        rule.waitForIdle()
        val s = vm.uiState.value
        assertEquals("editingPresetId non impostato", preset.id, s.editingPresetId)
        assertTrue("re-tap non apre la sub-toolbar", s.subToolbarOpen)
        // Chiudere la sub-toolbar esce dalla modalità editing.
        vm.closeSubToolbar()
        rule.waitForIdle()
        assertEquals(null, vm.uiState.value.editingPresetId)
    }

    // Fase 1: Aggiorna/Rimuovi il preset in editing (usa un preset nuovo, non i default).
    @Test
    fun updateAndRemoveEditingPreset() {
        rule.waitUntil(8_000) { vm.uiState.value.penPresets.isNotEmpty() }
        val count0 = vm.uiState.value.penPresets.size
        vm.saveCurrentAsPenPreset("Temp editor")
        rule.waitForIdle()
        val added = vm.uiState.value.penPresets.last()
        vm.openPresetEditor(added.id)
        rule.waitForIdle()
        vm.setColor(0xFF00AA88.toInt())
        vm.setBrushSize(12f)
        vm.updateEditingPreset()
        rule.waitForIdle()
        val updated = vm.uiState.value.penPresets.first { it.id == added.id }
        assertEquals(0xFF00AA88.toInt(), updated.colorArgb)
        assertEquals(12f, updated.size, 0.01f)
        vm.removeEditingPreset()
        rule.waitForIdle()
        assertTrue("preset in editing non rimosso", vm.uiState.value.penPresets.none { it.id == added.id })
        assertTrue("sub-toolbar non chiusa dopo rimozione", !vm.uiState.value.subToolbarOpen)
        assertEquals(null, vm.uiState.value.editingPresetId)
        assertEquals("conteggio preset non ripristinato", count0, vm.uiState.value.penPresets.size)
    }

    // Fase 1: aggiunta/rimozione 1-tap dalla sub-toolbar (matching preset).
    @Test
    fun addAndRemoveMatchingPresetOneTap() {
        rule.waitUntil(8_000) { vm.uiState.value.penPresets.isNotEmpty() }
        val count0 = vm.uiState.value.penPresets.size
        vm.setTool(EditorTool.Ink(BrushType.PEN))
        vm.setColor(0xFF123456.toInt())
        vm.setBrushSize(9f)
        vm.setBrushOpacity(1f)
        rule.waitForIdle()
        assertEquals("matching inatteso prima dell'aggiunta", null, vm.matchingPreset())
        vm.addCurrentToPenBox()
        rule.waitUntil(3_000) { vm.uiState.value.penPresets.size == count0 + 1 }
        assertEquals(count0 + 1, vm.uiState.value.penPresets.size)
        val match = vm.matchingPreset()
        assertTrue("matching non trovato dopo l'aggiunta", match != null)
        vm.removeMatchingPreset()
        rule.waitUntil(3_000) { vm.uiState.value.penPresets.size == count0 }
        assertEquals(count0, vm.uiState.value.penPresets.size)
    }

    // Fase 1: orientamento e snap persistiti (ripristinati per non alterare altri test).
    @Test
    fun orientationAndSnapSetters() {
        vm.setPenBoxOrientation("V")
        vm.setPenBoxSnap(true)
        rule.waitForIdle()
        assertEquals("V", vm.uiState.value.penBoxOrientation)
        assertTrue("snap non attivato", vm.uiState.value.penBoxSnap)
        vm.setPenBoxOrientation("AUTO")
        vm.setPenBoxSnap(false)
        rule.waitForIdle()
        assertEquals("AUTO", vm.uiState.value.penBoxOrientation)
        assertTrue("snap non disattivato", !vm.uiState.value.penBoxSnap)
    }

    // Modifica istantanea: openPresetEditor attiva il preset; colore/strumento si
    // applicano SUBITO al preset senza conferma; resta attivo e selezionabile.
    @Test
    fun liveEditUpdatesPresetImmediatelyAndKeepsItActive() {
        rule.waitUntil(8_000) { vm.uiState.value.penPresets.isNotEmpty() }
        val count0 = vm.uiState.value.penPresets.size
        vm.saveCurrentAsPenPreset("Live edit test")
        rule.waitForIdle()
        val preset = vm.uiState.value.penPresets.last()
        vm.openPresetEditor(preset.id)
        rule.waitForIdle()
        val s0 = vm.uiState.value
        assertEquals(preset.id, s0.editingPresetId)
        assertTrue("sub-toolbar non aperta in editing", s0.subToolbarOpen)
        assertTrue("preset non attivo dopo openPresetEditor", s0.tool == EditorTool.Ink(preset.brushType))
        vm.setColor(0xFF00AA88.toInt())
        rule.waitForIdle()
        val updated = vm.uiState.value.penPresets.first { it.id == preset.id }
        assertEquals("colore non applicato subito", 0xFF00AA88.toInt(), updated.colorArgb)
        assertEquals(preset.id, vm.uiState.value.editingPresetId)
        vm.setEditingPresetBrush(BrushType.PENCIL)
        rule.waitForIdle()
        val updated2 = vm.uiState.value.penPresets.first { it.id == preset.id }
        assertEquals("strumento non applicato subito", BrushType.PENCIL, updated2.brushType)
        assertEquals(preset.id, vm.uiState.value.editingPresetId)
        assertTrue("preset non attivo dopo cambio strumento", vm.uiState.value.tool == EditorTool.Ink(BrushType.PENCIL))
        vm.closeSubToolbar()
        rule.waitForIdle()
        assertEquals(null, vm.uiState.value.editingPresetId)
        vm.removePenPreset(preset.id)
        rule.waitForIdle()
        assertEquals(count0, vm.uiState.value.penPresets.size)
    }

    // Riordino drag-and-drop: sposta e persiste (poi ripristina).
    @Test
    fun reorderPenPresetMovesAndPersists() {
        rule.waitUntil(8_000) { vm.uiState.value.penPresets.isNotEmpty() }
        val ids0 = vm.uiState.value.penPresets.map { it.id }
        vm.reorderPenPreset(0, 2)
        rule.waitForIdle()
        val ids1 = vm.uiState.value.penPresets.map { it.id }
        assertEquals("riordino non spostato", ids0[0], ids1[2])
        vm.reorderPenPreset(2, 0)
        rule.waitForIdle()
        assertEquals("riordino non ripristinato", ids0, vm.uiState.value.penPresets.map { it.id })
    }

    // Modalità gestione (long-press slot): stato condiviso col canvas, transiente.
    @Test
    fun manageModeToggle() {
        rule.waitUntil(8_000) { vm.uiState.value.penPresets.isNotEmpty() }
        assertFalse("manageMode default non false", vm.uiState.value.penBoxManageMode)
        vm.setPenBoxManageMode(true)
        rule.waitForIdle()
        assertTrue("manageMode non attivata", vm.uiState.value.penBoxManageMode)
        vm.setPenBoxManageMode(false)
        rule.waitForIdle()
        assertFalse("manageMode non disattivata", vm.uiState.value.penBoxManageMode)
    }

    // Regressione: il drag della maniglia deve muovere il box su ENTRAMBI gli assi
    // (prima si muoveva solo in orizzontale per il conflitto drag+tap detector).
    @Test
    fun handleDragMovesBoxOnBothAxes() {
        rule.waitUntil(8_000) { vm.uiState.value.sessionReady }
        vm.setPenBoxVisible(true)
        vm.setPenBoxMinimized(false)
        rule.waitForIdle()
        SystemClock.sleep(300)
        // Posiziona il box al centro così lo swipe resta dentro lo schermo.
        vm.setPenBoxPosition(vm.uiState.value.viewportWidthPx / 2f, vm.uiState.value.viewportHeightPx / 2f)
        rule.waitForIdle()
        SystemClock.sleep(300)
        val handle = rule.onNodeWithContentDescription(rule.activity.getString(com.notebelle.feature.editor.R.string.pen_box_drag))
        val x0 = vm.uiState.value.penBoxX
        val y0 = vm.uiState.value.penBoxY
        handle.performTouchInput {
            swipe(start = center, end = Offset(center.x, center.y - 400f), durationMillis = 300)
        }
        rule.waitForIdle()
        SystemClock.sleep(400)
        val y1 = vm.uiState.value.penBoxY
        assertTrue("drag verticale non ha mosso il box: y0=$y0 y1=$y1", kotlin.math.abs(y1 - y0) > 100f)
        handle.performTouchInput {
            swipe(start = center, end = Offset(center.x - 300f, center.y), durationMillis = 300)
        }
        rule.waitForIdle()
        SystemClock.sleep(400)
        val x1 = vm.uiState.value.penBoxX
        assertTrue("drag orizzontale non ha mosso il box: x0=$x0 x1=$x1", kotlin.math.abs(x1 - x0) > 100f)
    }

    // Libertà di sovrapposizione VOLUTA: il box può stare SOPRA la toolbar (niente
    // area esclusa); unico vincolo = bordi dello schermo (destro incluso).
    @Test
    fun penBoxFreeOverToolbarButClampedToScreen() {
        rule.waitUntil(8_000) { vm.uiState.value.sessionReady }
        vm.setPenBoxVisible(true)
        vm.setPenBoxMinimized(false)
        vm.setToolbarPlacement(com.notebelle.feature.editor.ToolbarPlacement.TOP)
        rule.waitForIdle()
        SystemClock.sleep(300)
        val vw = vm.uiState.value.viewportWidthPx
        val vh = vm.uiState.value.viewportHeightPx
        vm.setPenBoxPosition(vw / 2f, vh / 2f)
        rule.waitForIdle()
        SystemClock.sleep(300)
        val handle = rule.onNodeWithContentDescription(rule.activity.getString(com.notebelle.feature.editor.R.string.pen_box_drag))
        // Spinge verso l'alto SOPRA la toolbar TOP: sovrapposizione consentita,
        // il box deve poter arrivare nella banda della toolbar (y piccola), non
        // essere respinto sotto di essa; clamp solo al bordo schermo (y >= 0).
        handle.performTouchInput {
            swipe(start = center, end = Offset(center.x, center.y - (vh / 2f + 120f)), durationMillis = 300)
        }
        rule.waitForIdle()
        SystemClock.sleep(400)
        val yTop = vm.uiState.value.penBoxY
        assertTrue("box respinto sotto la toolbar (sovrapposizione negata): y=$yTop", yTop >= 0f && yTop < 70f)
        // Spinge verso il bordo destro: il clamp deve tenerlo interamente dentro.
        handle.performTouchInput {
            swipe(start = center, end = Offset(center.x + 1200f, center.y), durationMillis = 300)
        }
        rule.waitForIdle()
        SystemClock.sleep(400)
        val xRight = vm.uiState.value.penBoxX
        assertTrue("box oltre il bordo destro: x=$xRight vw=$vw", xRight >= 0f && xRight <= vw - 100f)
    }

    // Fase 2 (multi-astuccio): migrazione, CRUD, switch, limiti 8×16, nomi ≤16.
    @Test
    fun multiBoxCrudSwitchAndLimits() {
        rule.waitUntil(8_000) { vm.uiState.value.sessionReady }
        rule.waitUntil(8_000) { vm.uiState.value.penBoxes.isNotEmpty() }
        val first = vm.uiState.value.penBoxes.first()
        assertEquals("Astuccio 1", first.name)
        assertTrue("migrazione senza preset", vm.uiState.value.penPresets.isNotEmpty())

        assertTrue(vm.createPenBox("Studio"))
        val second = vm.uiState.value.penBoxes.last()
        assertEquals("Studio", second.name)
        assertEquals(second.id, vm.uiState.value.activePenBoxId)
        assertTrue("nuovo astuccio non vuoto", vm.uiState.value.penPresets.isEmpty())

        vm.setTool(EditorTool.Ink(BrushType.PEN))
        vm.setColor(0xFF112233.toInt())
        assertTrue(vm.addCurrentToPenBox())
        assertEquals(1, vm.uiState.value.penPresets.size)

        vm.setActivePenBox(first.id)
        assertEquals(first.id, vm.uiState.value.activePenBoxId)
        assertTrue("switch non riallinea i preset", vm.uiState.value.penPresets.isNotEmpty())

        vm.renamePenBox(second.id, "NomeLungoCheSuperaIlLimiteDiSedici")
        assertEquals(16, vm.uiState.value.penBoxes.first { it.id == second.id }.name.length)

        assertTrue(vm.deletePenBox(second.id))
        assertEquals(1, vm.uiState.value.penBoxes.size)
        assertFalse("ultimo astuccio eliminabile", vm.deletePenBox(first.id))

        repeat(7) { assertTrue(vm.createPenBox("B$it")) }
        assertEquals(8, vm.uiState.value.penBoxes.size)
        assertFalse("limite 8 astucci non rispettato", vm.createPenBox("Oltre"))

        vm.setActivePenBox(first.id)
        while (vm.uiState.value.penPresets.size < 16) assertTrue(vm.addCurrentToPenBox())
        assertFalse("limite 16 penne non rispettato", vm.addCurrentToPenBox())
    }

    // La sub-toolbar con lo switcher Astucci deve aprirsi ed essere VISIBILE.
    @Test
    fun astucciSwitcherVisibleInSubToolbar() {
        rule.waitUntil(8_000) { vm.uiState.value.sessionReady }
        vm.setPenBoxVisible(true)
        vm.openPenBoxSubToolbar()
        rule.waitForIdle()
        rule.onNodeWithText("Astucci").assertExists()
        rule.onNodeWithText("Astucci").performScrollTo()
        rule.onNodeWithText("Astucci").assertIsDisplayed()
    }

    // WP3c: straightLine memorizzata per preset e riapplicata al tap.
    @Test
    fun presetStraightLineAppliedAndSaved() {
        rule.waitUntil(8_000) { vm.uiState.value.sessionReady }
        vm.setTool(EditorTool.Ink(BrushType.HIGHLIGHTER))
        if (!vm.uiState.value.highlighterStraightLine) vm.toggleHighlighterStraightLine()
        rule.waitForIdle()
        vm.saveCurrentAsPenPreset("Evid dritto")
        rule.waitForIdle()
        val saved = vm.uiState.value.penPresets.last()
        assertTrue("preset non salva straightLine", saved.straightLine)
        vm.toggleHighlighterStraightLine()
        rule.waitForIdle()
        assertTrue(!vm.uiState.value.highlighterStraightLine)
        vm.applyPenPreset(saved)
        rule.waitForIdle()
        assertTrue("apply preset non ripristina straightLine", vm.uiState.value.highlighterStraightLine)
        vm.toggleHighlighterStraightLine()
        vm.saveCurrentAsPenPreset("Evid libero")
        rule.waitForIdle()
        val free = vm.uiState.value.penPresets.last()
        assertTrue(!free.straightLine)
        vm.applyPenPreset(saved)
        vm.applyPenPreset(free)
        rule.waitForIdle()
        assertTrue("preset libero non spegne straightLine", !vm.uiState.value.highlighterStraightLine)
    }

    // Il pulsante/pannello Pen Box apre la sub-toolbar dedicata SENZA toggleare la
    // visibilità dell'astuccio; il toggle visibilità è separato e persiste; chiudendo
    // il pannello l'astuccio resta nello stato scelto.
    @Test
    fun penBoxPanelOpensWithoutTogglingVisibility() {
        rule.waitUntil(8_000) { vm.uiState.value.sessionReady }
        vm.setPenBoxVisible(true)
        rule.waitForIdle()
        vm.togglePenBoxPanel()
        rule.waitForIdle()
        assertTrue("pannello non aperto", vm.uiState.value.penBoxPanelOpen)
        assertTrue("aprire il pannello non deve nascondere l'astuccio", vm.uiState.value.penBoxVisible)
        assertTrue("pannello e sub-toolbar strumento mutuamente esclusive", !vm.uiState.value.subToolbarOpen)
        vm.setPenBoxVisible(false)
        rule.waitForIdle()
        assertTrue("toggle visibilità non applicato", !vm.uiState.value.penBoxVisible)
        vm.closeSubToolbar()
        rule.waitForIdle()
        assertTrue("pannello non chiuso", !vm.uiState.value.penBoxPanelOpen)
        assertTrue("chiudendo il pannello l'astuccio deve restare nascosta", !vm.uiState.value.penBoxVisible)
        vm.setPenBoxVisible(true)
        rule.waitForIdle()
    }
}