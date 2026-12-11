package com.notebelle.app

import android.graphics.Bitmap
import android.graphics.PointF
import android.net.Uri
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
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
import com.notebelle.feature.editor.EditorTool
import com.notebelle.feature.editor.EditorViewModel
import com.notebelle.feature.editor.EraserMode
import com.notebelle.feature.editor.SelectMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

// Gruppo 7: ricolor della selezione, opzioni contestuali, marquee della freccia,
// colori ricordati per strumento, picker custom e gomma che non elimina le foto.
// I tratti si creano via VM (addRulerStroke, sincrono): l'inject di input a freddo
// può andare perso mentre l'activity è in launch. Le letture usano allObjects()
// (scena sincrona), non renderObjects/renderStrokes (culling async).
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class SelectionColorGroup7Test {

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
        val store = DocumentStore(context.filesDir.resolve("g7-${System.nanoTime()}"))
        vm = EditorViewModel(
            store, orgRepo, VersionRepository(db.versionDao(), context),
            LinkRepository(db.linkDao()), com.notebelle.core.data.AppPreferences(context), context,
        )
        docId = runBlocking {
            val nb = orgRepo.createNotebook("G7")
            val sec = orgRepo.createSection(nb.id, "Sel")
            orgRepo.createDocument(sec.id, "G7", CanvasType.INFINITE).id
        }
        rule.setContent {
            NoteBelleTheme(darkTheme = true) {
                EditorRoute(documentId = docId, onBack = {}, viewModel = vm)
            }
        }
        rule.waitUntil(8_000) { vm.uiState.value.sessionReady }
        // I tratti di test sono rettilinei: con il riconoscimento attivo diventano
        // forme LINE e non esiste uno StrokePayload da selezionare/ricolorare.
        if (vm.uiState.value.shapeRecognitionEnabled) vm.toggleShapeRecognition()
        if (!vm.uiState.value.focusMode) vm.toggleFocusMode()
        // Pen Box flottante: la posizione è persistita dai test precedenti e può
        // coprire la zona di inject assorbendo il DOWN (canvas non pulito).
        vm.setPenBoxVisible(false)
        vm.closeSubToolbar()
        rule.waitForIdle()
    }

    private fun strokes() = vm.allObjects().filter { it.payload is ObjectPayload.StrokePayload }

    private fun strokeOf(id: String) =
        vm.allObjects().first { it.id == id }.payload as ObjectPayload.StrokePayload

    // y in coord schermo: in focus mode a zoom 1 mondo = schermo/2.
    private fun strokeAtScreen(y: Float, brush: BrushType, color: Int, size: Float, opacity: Float): String {
        vm.setTool(EditorTool.Ink(brush))
        vm.setColor(color)
        vm.setBrushSize(size)
        vm.setBrushOpacity(opacity)
        vm.closeSubToolbar()
        rule.waitForIdle()
        val before = strokes().map { it.id }.toSet()
        vm.addRulerStroke(300f, y / 2f, 700f, y / 2f)
        rule.waitForIdle()
        return strokes().first { it.id !in before }.id
    }

    private fun addImageAtScreen(cx: Float, cy: Float): String {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = java.io.File(context.cacheDir, "g7-img-${System.nanoTime()}.png")
        Bitmap.createBitmap(200, 150, Bitmap.Config.ARGB_8888).apply {
            eraseColor(0xFF336699.toInt())
            file.outputStream().use { compress(Bitmap.CompressFormat.PNG, 100, it) }
            recycle()
        }
        vm.addImage(Uri.fromFile(file), cx / 2f, cy / 2f)
        rule.waitUntil(8_000) {
            vm.allObjects().any { it.payload is ObjectPayload.ImagePayload }
        }
        rule.waitForIdle()
        return vm.allObjects().first { it.payload is ObjectPayload.ImagePayload }.id
    }

    private fun selectTool() {
        vm.setTool(EditorTool.Select)
        vm.setSelectMode(SelectMode.ARROW)
        vm.closeSubToolbar()
        rule.waitForIdle()
    }

    @Test
    fun a_toolColorsRememberedPerTool() {
        val red = 0xFFD32F2F.toInt()
        val green = 0xFF0B8043.toInt()
        vm.setTool(EditorTool.Ink(BrushType.PEN))
        vm.setColor(red)
        vm.setTool(EditorTool.Ink(BrushType.PENCIL))
        vm.setColor(green)
        rule.waitForIdle()
        assertEquals(red, vm.uiState.value.toolColorArgb[BrushType.PEN])
        assertEquals(green, vm.uiState.value.toolColorArgb[BrushType.PENCIL])
        assertEquals(green, vm.uiState.value.colorArgb)
        vm.setTool(EditorTool.Ink(BrushType.PEN))
        rule.waitForIdle()
        assertEquals(red, vm.uiState.value.colorArgb)
    }

    @Test
    fun b_customPickerHexAppliesColor() {
        vm.setTool(EditorTool.Ink(BrushType.PEN))
        // setTool apre già la sub-toolbar: chiudo e riapro per essere deterministico.
        vm.closeSubToolbar()
        rule.waitForIdle()
        vm.toggleSubToolbar()
        rule.waitForIdle()
        rule.onNodeWithTag("color-picker-open").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("color-hex").performTextReplacement("FF00FF")
        rule.onNodeWithText("Applica").performClick()
        rule.waitForIdle()
        assertEquals(0xFFFF00FF.toInt(), vm.uiState.value.colorArgb)
    }

    @Test
    fun c_recolorSelectionPreservesOpacitySizeAndUndo() {
        val hl = strokeAtScreen(600f, BrushType.HIGHLIGHTER, 0xFFE8A33D.toInt(), 28f, 0.4f)
        val pencil = strokeAtScreen(900f, BrushType.PENCIL, 0xFF434343.toInt(), 12f, 1f)
        val hlBefore = strokeOf(hl).stroke.brush
        val pencilBefore = strokeOf(pencil).stroke.brush
        vm.selectInRect(com.notebelle.core.model.Bounds(200f, 200f, 800f, 500f))
        rule.waitForIdle()
        assertEquals(setOf(hl, pencil), vm.uiState.value.selection)
        vm.recolorSelection(0xFF00FF00.toInt())
        rule.waitForIdle()
        val hlAfter = strokeOf(hl).stroke.brush
        val pencilAfter = strokeOf(pencil).stroke.brush
        assertEquals(0x00FF00, hlAfter.colorArgb and 0x00FFFFFF)
        assertEquals(0x00FF00, pencilAfter.colorArgb and 0x00FFFFFF)
        // Alpha (opacità) e spessore invariati: solo RGB sostituite.
        assertEquals(hlBefore.colorArgb and 0xFF000000.toInt(), hlAfter.colorArgb and 0xFF000000.toInt())
        assertEquals(hlBefore.opacity, hlAfter.opacity, 0f)
        assertEquals(hlBefore.size, hlAfter.size, 0f)
        assertEquals(pencilBefore.opacity, pencilAfter.opacity, 0f)
        assertEquals(pencilBefore.size, pencilAfter.size, 0f)
        vm.undo()
        rule.waitForIdle()
        assertEquals(hlBefore.colorArgb, strokeOf(hl).stroke.brush.colorArgb)
        assertEquals(pencilBefore.colorArgb, strokeOf(pencil).stroke.brush.colorArgb)
    }

    @Test
    fun d_selectionBarShowsOnlyUsableOptions() {
        val stroke = strokeAtScreen(600f, BrushType.PEN, 0xFF1B5FAA.toInt(), 4f, 1f)
        val image = addImageAtScreen(1000f, 1100f)
        // La SelectionBar è visibile solo fuori dal focus mode.
        if (vm.uiState.value.focusMode) vm.toggleFocusMode()
        rule.waitForIdle()
        vm.select(stroke)
        rule.waitForIdle()
        rule.onNodeWithText("Colore").assertExists()
        rule.onNodeWithText("Modifica").assertDoesNotExist()
        vm.select(image)
        rule.waitForIdle()
        rule.onNodeWithText("Colore").assertDoesNotExist()
        rule.onNodeWithText("Modifica").assertDoesNotExist()
        rule.onNodeWithText("Elimina").assertExists()
        // Sciogli solo se esiste un gruppo nella selezione.
        vm.selectInRect(com.notebelle.core.model.Bounds(0f, 0f, 2000f, 2000f))
        rule.waitForIdle()
        rule.onNodeWithText("Raggruppa").assertExists()
        rule.onNodeWithText("Sciogli").assertDoesNotExist()
        vm.groupSelection()
        rule.waitForIdle()
        rule.onNodeWithText("Sciogli").assertExists()
    }

    @Test
    fun e_eraserNeverDeletesImageButSelectionDeleteDoes() {
        val image = addImageAtScreen(1000f, 800f)
        val stroke = strokeAtScreen(800f, BrushType.PEN, 0xFF1B5FAA.toInt(), 4f, 1f)
        vm.setTool(EditorTool.Eraser)
        vm.setEraserMode(EraserMode.STROKE)
        vm.closeSubToolbar()
        rule.waitForIdle()
        // Gomma STROKE passata sulla foto (e sul tratto sopra): via VM, deterministico.
        vm.onErasePoint(450f, 400f)
        vm.onErasePoint(550f, 400f)
        vm.onEraseEnd()
        rule.waitForIdle()
        assertTrue(vm.allObjects().any { it.id == image })
        assertFalse(vm.allObjects().any { it.id == stroke })
        // Anche la gomma a lazo che circonda la foto non la elimina.
        vm.setEraserMode(EraserMode.LASSO)
        rule.waitForIdle()
        vm.eraseByLasso(
            listOf(
                Pair(350f, 300f), Pair(650f, 300f), Pair(650f, 500f),
                Pair(350f, 500f), Pair(350f, 300f),
            ),
        )
        rule.waitForIdle()
        assertTrue(vm.allObjects().any { it.id == image })
        // La foto si elimina solo selezionandola e premendo Elimina.
        vm.select(image)
        rule.waitForIdle()
        vm.deleteSelection()
        rule.waitForIdle()
        assertFalse(vm.allObjects().any { it.id == image })
    }

    @Test
    fun f_arrowTapOnObjectStillSelects() {
        val a = strokeAtScreen(600f, BrushType.PEN, 0xFF1B5FAA.toInt(), 4f, 1f)
        selectTool()
        StylusInput.injectStroke(listOf(PointF(1000f, 600f), PointF(1000f, 600f)), toolType = MotionEvent.TOOL_TYPE_FINGER)
        rule.waitForIdle()
        assertEquals(setOf(a), vm.uiState.value.selection)
    }

    @Test
    fun g_arrowDragOnEmptyMakesRectSelectionAndTapClears() {
        val a = strokeAtScreen(600f, BrushType.PEN, 0xFF1B5FAA.toInt(), 4f, 1f)
        val b = strokeAtScreen(1200f, BrushType.PEN, 0xFFD32F2F.toInt(), 4f, 1f)
        selectTool()
        // Drag con lo stilo sul vuoto che copre solo il primo tratto (coord schermo).
        // (Col dito sul vuoto in modalità Freccia si fa pan della tela.)
        StylusInput.injectStroke(
            listOf(PointF(400f, 400f), PointF(900f, 650f), PointF(1500f, 900f), PointF(1500f, 900f)),
            toolType = MotionEvent.TOOL_TYPE_STYLUS,
        )
        rule.waitForIdle()
        assertEquals(setOf(a), vm.uiState.value.selection)
        // Drag con lo stilo che copre entrambi: la selezione viene sostituita.
        StylusInput.injectStroke(
            listOf(PointF(300f, 300f), PointF(1200f, 800f), PointF(2200f, 1400f), PointF(2200f, 1400f)),
            toolType = MotionEvent.TOOL_TYPE_STYLUS,
        )
        rule.waitForIdle()
        assertEquals(setOf(a, b), vm.uiState.value.selection)
        // Tap sul vuoto senza drag: deseleziona (anche col dito).
        StylusInput.injectStroke(listOf(PointF(2400f, 1500f), PointF(2400f, 1500f)), toolType = MotionEvent.TOOL_TYPE_FINGER)
        rule.waitForIdle()
        assertTrue(vm.uiState.value.selection.isEmpty())
    }
}