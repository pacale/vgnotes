package com.notebelle.app

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.notebelle.core.data.AppPreferences
import com.notebelle.core.data.LinkRepository
import com.notebelle.core.data.OrganizationRepository
import com.notebelle.core.data.VersionRepository
import com.notebelle.core.data.db.NoteBelleDatabase
import com.notebelle.core.designsystem.theme.NoteBelleTheme
import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.ShapeKind
import com.notebelle.core.model.TextAlignment
import com.notebelle.engine.document.DocumentStore
import com.notebelle.engine.document.ObjectGeometry
import com.notebelle.feature.editor.EditorRoute
import com.notebelle.feature.editor.EditorTool
import com.notebelle.feature.editor.EditorViewModel
import com.notebelle.feature.editor.TextLayoutHelper
import com.notebelle.feature.editor.ToolbarPlacement
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TextEditorTest {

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
        val store = DocumentStore(context.filesDir.resolve("text-editor-${System.nanoTime()}"))
        vm = EditorViewModel(
            store, orgRepo, VersionRepository(db.versionDao(), context),
            LinkRepository(db.linkDao()), AppPreferences(context), context,
        )
        docId = runBlocking {
            val nb = orgRepo.createNotebook("Testi")
            val sec = orgRepo.createSection(nb.id, "Check")
            orgRepo.createDocument(sec.id, "Testo", CanvasType.INFINITE).id
        }
        vm.open(docId)
        vm.onViewportChanged(1280, 800, 2f)
        rule.waitUntil(8_000) { vm.uiState.value.sessionReady }
    }

    @Test
    fun sideHandleResizeReflowsWithoutDistortingTransform() {
        val origX = 100f
        val origY = 120f
        vm.addTextAt(
            worldX = origX,
            worldY = origY,
            text = "Parola uno parola due parola tre parola quattro parola cinque",
            fontSize = 22f,
            boxWidth = 140f,
        )
        rule.waitUntil(8_000) { vm.allObjects().size == 1 }
        val initial = vm.allObjects().single()
        val p0 = initial.payload as ObjectPayload.TextPayload
        assertEquals(140f, p0.width, 1f)
        assertTrue("testo multiriga atteso con width=140: h=${p0.height}", p0.height > 40f)

        // Allarga col lato destro E: deve fare reflow riducendo l'altezza senza scalare il font né la matrice.
        vm.select(initial.id)
        vm.beginTransform()
        vm.previewTextSideResize(isLeftEdge = false, worldX = origX + 460f, worldY = origY)
        vm.commitTransform()
        rule.waitUntil(8_000) {
            (vm.allObjects().single().payload as ObjectPayload.TextPayload).width > 400f
        }
        val widened = vm.allObjects().single()
        val pw = widened.payload as ObjectPayload.TextPayload
        assertEquals(22f, pw.fontSize, 0.1f)
        assertEquals(1f, widened.transform.a, 0.001f)
        assertEquals(1f, widened.transform.d, 0.001f)
        assertEquals(origX, widened.transform.tx, 0.1f)
        assertTrue("altezza deve diminuire al reflow: ${p0.height} -> ${pw.height}", pw.height < p0.height)

        // Stringe col lato sinistro W: il bordo destro resta ancorato, tx si sposta a destra.
        val rightEdge = widened.transform.tx + pw.width
        vm.select(widened.id)
        vm.beginTransform()
        vm.previewTextSideResize(isLeftEdge = true, worldX = rightEdge - 200f, worldY = origY)
        vm.commitTransform()
        rule.waitUntil(8_000) {
            (vm.allObjects().single().payload as ObjectPayload.TextPayload).width < 250f
        }
        val leftResized = vm.allObjects().single()
        val pl = leftResized.payload as ObjectPayload.TextPayload
        assertEquals(rightEdge, leftResized.transform.tx + pl.width, 1f)
        assertEquals(22f, pl.fontSize, 0.1f)
        assertEquals(1f, leftResized.transform.a, 0.001f)
        assertEquals(1f, leftResized.transform.d, 0.001f)

        // Undo ripristina in un passo la larghezza precedente.
        vm.undo()
        rule.waitUntil(8_000) {
            (vm.allObjects().single().payload as ObjectPayload.TextPayload).width > 400f
        }
        vm.undo()
        rule.waitUntil(8_000) {
            (vm.allObjects().single().payload as ObjectPayload.TextPayload).width < 150f
        }
    }

    @Test
    fun cornerHandleResizeScalesFontProportionallyWithoutDistortion() {
        vm.addTextAt(
            worldX = 100f,
            worldY = 100f,
            text = "Test scalatura angolo",
            fontSize = 20f,
            boxWidth = 200f,
        )
        rule.waitUntil(8_000) { vm.allObjects().size == 1 }
        val initial = vm.allObjects().single()
        val byId = mapOf(initial.id to initial)
        val b = ObjectGeometry.boundsOf(initial, byId)

        vm.select(initial.id)
        vm.beginTransform()
        vm.previewTextCornerResize(
            anchorWorldX = b.minX,
            anchorWorldY = b.minY,
            cornerWorldX = b.maxX,
            cornerWorldY = b.maxY,
            curWorldX = b.minX + 2f * (b.maxX - b.minX),
            curWorldY = b.minY + 2f * (b.maxY - b.minY),
            isLeftCorner = false,
            isTopCorner = false,
        )
        vm.commitTransform()
        rule.waitUntil(8_000) {
            (vm.allObjects().single().payload as ObjectPayload.TextPayload).fontSize > 30f
        }
        val scaled = vm.allObjects().single()
        val ps = scaled.payload as ObjectPayload.TextPayload
        assertEquals(40f, ps.fontSize, 0.5f)
        assertEquals(400f, ps.width, 4f)
        assertEquals(1f, scaled.transform.a, 0.001f)
        assertEquals(1f, scaled.transform.d, 0.001f)
        assertEquals(b.minX, scaled.transform.tx, 0.5f)
        assertEquals(b.minY, scaled.transform.ty, 0.5f)

        vm.undo()
        rule.waitUntil(8_000) {
            (vm.allObjects().single().payload as ObjectPayload.TextPayload).fontSize < 25f
        }
    }

    @Test
    fun formattingUpdateAndBlankDeleteWorkAndUndo() {
        vm.addTextAt(
            worldX = 50f,
            worldY = 60f,
            text = "Nota formattata",
            fontSize = 24f,
            colorArgb = 0xFF1B5FAA.toInt(),
            bold = true,
            italic = true,
            underline = true,
            alignment = TextAlignment.CENTER,
            boxWidth = 300f,
        )
        rule.waitUntil(8_000) { vm.allObjects().size == 1 }
        val obj = vm.allObjects().single()
        val p = obj.payload as ObjectPayload.TextPayload
        assertTrue(p.bold && p.italic && p.underline)
        assertEquals(TextAlignment.CENTER, p.alignment)
        assertEquals(300f, p.width, 0.5f)

        vm.updateText(obj.id, "Nuovo testo breve", alignment = TextAlignment.RIGHT)
        rule.waitUntil(8_000) {
            (vm.allObjects().single().payload as ObjectPayload.TextPayload).text == "Nuovo testo breve"
        }
        val updated = vm.allObjects().single().payload as ObjectPayload.TextPayload
        assertEquals(TextAlignment.RIGHT, updated.alignment)
        assertEquals(300f, updated.width, 0.5f)
        assertTrue(updated.bold && updated.italic && updated.underline)

        // Svuotare il testo elimina la casella (niente oggetti vuoti fantasma).
        vm.updateText(obj.id, "   ")
        rule.waitUntil(8_000) { vm.allObjects().isEmpty() }

        // Undo ripristina la casella eliminata.
        vm.undo()
        rule.waitUntil(8_000) { vm.allObjects().size == 1 }
        assertEquals("Nuovo testo breve", (vm.allObjects().single().payload as ObjectPayload.TextPayload).text)
    }

    @Test
    fun hitTestTextObjectFindsExistingTextAndIgnoresShapes() {
        vm.addShape(ShapeKind.RECT, 50f, 50f, 200f, 150f)
        vm.addTextAt(worldX = 300f, worldY = 300f, text = "Testo cliccabile", boxWidth = 220f)
        vm.addTextAt(worldX = 300f, worldY = 500f, text = "Testo bloccato", boxWidth = 220f)
        rule.waitUntil(8_000) { vm.allObjects().size == 3 }

        val unlockedText = vm.allObjects().first {
            (it.payload as? ObjectPayload.TextPayload)?.text == "Testo cliccabile"
        }
        val lockedText = vm.allObjects().first {
            (it.payload as? ObjectPayload.TextPayload)?.text == "Testo bloccato"
        }
        vm.setObjectLocked(lockedText.id, true)
        rule.waitUntil(8_000) { vm.allObjects().first { it.id == lockedText.id }.locked }

        assertEquals(unlockedText.id, vm.hitTestTextObject(330f, 312f))
        assertNull(vm.hitTestTextObject(100f, 100f))
        assertNull(vm.hitTestTextObject(330f, 512f))
    }

    @Test
    fun textToolSubToolbarRendersWithoutCrashInTopAndLeftPlacement() {
        rule.setContent {
            NoteBelleTheme {
                EditorRoute(documentId = docId, onBack = {}, viewModel = vm)
            }
        }
        rule.waitForIdle()
        vm.setToolbarPlacement(ToolbarPlacement.TOP)
        vm.setTool(EditorTool.Text)
        rule.waitForIdle()
        assertTrue(vm.uiState.value.subToolbarOpen)

        vm.setToolbarPlacement(ToolbarPlacement.LEFT)
        rule.waitForIdle()
        assertTrue(vm.uiState.value.tool == EditorTool.Text)

        vm.setToolbarPlacement(ToolbarPlacement.TOP)
        rule.waitForIdle()
    }

    @Test
    fun moveAndRotateSingleTextBoxCommitsWithoutVibration() {
        vm.addShape(ShapeKind.RECT, 250f, 500f, 350f, 560f)
        vm.addTextAt(worldX = 100f, worldY = 120f, text = "Casella mobile", boxWidth = 100f)
        rule.waitUntil(8_000) { vm.allObjects().size == 2 }
        val textObj = vm.allObjects().first { it.payload is ObjectPayload.TextPayload }

        // Simula drag continuo vicino a una guida Smart a x=250: deve restare
        // agganciato stabilmente senza oscillare e poi staccarsi al movimento successivo.
        vm.select(textObj.id)
        vm.beginTransform()
        vm.previewMove(148f, 0f)
        assertEquals(250f, vm.uiState.value.selectionBounds!!.minX, 0.5f)
        vm.previewMove(149f, 0f)
        assertEquals(250f, vm.uiState.value.selectionBounds!!.minX, 0.5f)
        vm.previewMove(220f, 30f)
        assertEquals(320f, vm.uiState.value.selectionBounds!!.minX, 0.5f)
        vm.commitTransform()

        rule.waitUntil(8_000) {
            kotlin.math.abs(vm.allObjects().first { it.id == textObj.id }.transform.tx - 320f) < 1f
        }
        val moved = vm.allObjects().first { it.id == textObj.id }
        assertEquals(320f, moved.transform.tx, 0.5f)
        assertEquals(150f, moved.transform.ty, 0.5f)

        vm.undo()
        rule.waitUntil(8_000) {
            kotlin.math.abs(vm.allObjects().first { it.id == textObj.id }.transform.tx - 100f) < 1f
        }

        // Anche la rotazione di una singola casella di testo deve essere committata.
        val center = (vm.uiState.value.selectionBounds!!).let {
            (it.minX + it.maxX) / 2f to (it.minY + it.maxY) / 2f
        }
        vm.beginTransform()
        vm.previewRotate(center.first, center.second, 0.5f)
        vm.commitTransform()
        rule.waitUntil(8_000) {
            kotlin.math.abs(vm.allObjects().first { it.id == textObj.id }.transform.b) > 0.2f
        }
    }

    @Test
    fun rightAlignedTextStaysAlignedInsideWideBox() {
        vm.addTextAt(
            worldX = 40f,
            worldY = 60f,
            text = "A",
            fontSize = 22f,
            alignment = TextAlignment.RIGHT,
            boxWidth = 300f,
        )
        rule.waitUntil(8_000) { vm.allObjects().size == 1 }
        val p1 = vm.allObjects().single().payload as ObjectPayload.TextPayload
        assertEquals(300f, p1.width, 0.5f)
        assertEquals(TextAlignment.RIGHT, p1.alignment)

        val layout = TextLayoutHelper.buildLayout(
            text = p1.text,
            fontSize = p1.fontSize,
            colorArgb = p1.colorArgb,
            width = p1.width,
            alignment = p1.alignment,
        )
        assertTrue(
            "testo allineato a destra deve toccare il bordo destro del box: lineRight=${layout.getLineRight(0)}",
            layout.getLineRight(0) > 290f,
        )

        vm.updateText(vm.allObjects().single().id, "B", alignment = TextAlignment.RIGHT)
        rule.waitUntil(8_000) {
            (vm.allObjects().single().payload as ObjectPayload.TextPayload).text == "B"
        }
        val p2 = vm.allObjects().single().payload as ObjectPayload.TextPayload
        assertEquals(300f, p2.width, 0.5f)
        assertEquals(TextAlignment.RIGHT, p2.alignment)
    }

    @Test
    fun newTextUsesUpdatedSubToolbarSettingsOnCanvasTap() {
        rule.setContent {
            NoteBelleTheme {
                EditorRoute(documentId = docId, onBack = {}, viewModel = vm)
            }
        }
        rule.waitUntil(8_000) { vm.uiState.value.sessionReady }
        rule.runOnUiThread {
            if (vm.uiState.value.focusMode) vm.toggleFocusMode()
            vm.setToolbarPlacement(ToolbarPlacement.TOP)
            vm.setPenBoxVisible(false)
        }
        rule.waitForIdle()

        // Apri lo strumento Testo DOPO la prima composizione: il pointerInput(Unit)
        // sul canvas non deve catturare le lambda iniziali stantie.
        rule.runOnUiThread {
            vm.setTool(EditorTool.Text)
        }
        rule.waitForIdle()

        // Verifica rimozione dell'hint testuale dalla sub-toolbar compatta.
        rule.onNodeWithText("Tocca un punto vuoto", substring = true).assertDoesNotExist()

        // Modifica dimensione, colore e stili nella sub-toolbar prima di creare il testo.
        rule.runOnUiThread {
            vm.setTextFontSize(36f)
            vm.setTextColor(0xFFD32F2F.toInt())
        }
        rule.onNodeWithContentDescription("Grassetto").performClick()
        rule.onNodeWithContentDescription("Corsivo").performClick()
        rule.onNodeWithContentDescription("Sottolineato").performClick()
        rule.onNodeWithContentDescription("Centra").performClick()
        rule.waitForIdle()

        // Tap reale sul canvas: deve aprire InlineTextEditor con le impostazioni aggiornate.
        rule.onNodeWithTag("ink-canvas").performTouchInput {
            click(Offset(600f, 500f))
        }
        rule.waitUntil(8_000) {
            rule.onAllNodesWithTag("inline-text-field").fetchSemanticsNodes().isNotEmpty()
        }

        rule.onNodeWithTag("inline-text-field").performTextInput("Stile 36")
        rule.onNodeWithText("Fine").performClick()

        rule.waitUntil(8_000) { vm.allObjects().size == 1 }
        val payload = vm.allObjects().single().payload as ObjectPayload.TextPayload
        assertEquals("Stile 36", payload.text)
        assertEquals(36f, payload.fontSize, 0.5f)
        assertEquals(0xFFD32F2F.toInt(), payload.colorArgb)
        assertTrue(payload.bold)
        assertTrue(payload.italic)
        assertTrue(payload.underline)
        assertEquals(TextAlignment.CENTER, payload.alignment)
    }
}
