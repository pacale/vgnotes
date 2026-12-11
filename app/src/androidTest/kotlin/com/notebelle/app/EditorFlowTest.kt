package com.notebelle.app

import android.graphics.PointF
import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.notebelle.core.data.OrganizationRepository
import com.notebelle.core.data.VersionRepository
import com.notebelle.core.data.db.NoteBelleDatabase
import com.notebelle.core.designsystem.theme.NoteBelleTheme
import com.notebelle.engine.document.DocumentStore
import com.notebelle.feature.editor.EditorRoute
import com.notebelle.feature.editor.EditorViewModel
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EditorFlowTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var storeDir: File
    private lateinit var viewModel: EditorViewModel

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        storeDir = context.filesDir.resolve("test-${System.nanoTime()}")
        val db = Room.inMemoryDatabaseBuilder(context, NoteBelleDatabase::class.java)
            .allowMainThreadQueries()
            .setDriver(BundledSQLiteDriver())
            .addCallback(NoteBelleDatabase.CALLBACK).build()
        val orgRepo = OrganizationRepository(
            db.organizationDao(), db.tagDao(), db.favoriteDao(), db.searchDao(), db.versionDao(), db.linkDao(),
        )
        val versionRepo = VersionRepository(db.versionDao(), context)
        viewModel = EditorViewModel(DocumentStore(storeDir), orgRepo, versionRepo, com.notebelle.core.data.LinkRepository(db.linkDao()), com.notebelle.core.data.AppPreferences(context), context)
        rule.setContent {
            NoteBelleTheme {
                EditorRoute(documentId = "doc", onBack = {}, viewModel = viewModel)
            }
        }
        rule.waitForIdle()
    }

    private fun screenCenter(): PointF {
        val location = IntArray(2)
        rule.activity.window.decorView.getLocationOnScreen(location)
        val root = rule.onRoot().fetchSemanticsNode()
        return PointF(
            location[0] + root.size.width / 2f,
            location[1] + root.size.height / 2f,
        )
    }

    private fun waitStrokeCount(count: Int) {
        rule.waitUntil(8_000) {
            rule.onAllNodesWithText("$count tratti ·", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun horizontalStroke(center: PointF): List<PointF> = listOf(
        PointF(center.x - 150f, center.y),
        PointF(center.x - 50f, center.y - 20f),
        PointF(center.x + 50f, center.y + 20f),
        PointF(center.x + 150f, center.y),
    )

    @Test
    fun stylusStrokeDrawsAndPersists() {
        val center = screenCenter()
        StylusInput.injectStroke(horizontalStroke(center))
        waitStrokeCount(1)
        val journal = File(storeDir, "documents/doc/journal.ndjson")
        assertTrue("journal non scritto", journal.exists() && journal.length() > 0)
    }

    @Test
    fun fingerDoesNotDraw() {
        val center = screenCenter()
        StylusInput.injectStroke(horizontalStroke(center), toolType = MotionEvent.TOOL_TYPE_FINGER)
        SystemClock.sleep(800)
        rule.waitForIdle()
        rule.onNodeWithText("0 tratti ·", substring = true).assertExists()
    }

    @Test
    fun palmWhileWritingDoesNotDrawNorPan() {
        val center = screenCenter()
        StylusInput.injectStylusWithPalm(
            stylusPoints = horizontalStroke(center),
            palmCenter = PointF(center.x + 300f, center.y + 200f),
        )
        waitStrokeCount(1)
        rule.onNodeWithText("100%", substring = true).assertExists()
    }

    @Test
    fun undoAndRedo() {
        val center = screenCenter()
        StylusInput.injectStroke(horizontalStroke(center))
        waitStrokeCount(1)
        rule.onNodeWithContentDescription("Annulla").performClick()
        waitStrokeCount(0)
        rule.onNodeWithContentDescription("Ripristina").performClick()
        waitStrokeCount(1)
    }

    @Test
    fun eraserRemovesStroke() {
        val center = screenCenter()
        StylusInput.injectStroke(horizontalStroke(center))
        waitStrokeCount(1)
        rule.onNodeWithContentDescription("Gomma").performClick()
        rule.waitForIdle()
        // Passando alla gomma la sub-toolbar si nasconde e il canvas si sposta:
        // la posizione schermo del tratto cambia rispetto a quando è stato
        // disegnato. Una gomma ampia + sweep verticale largo la coprono comunque.
        viewModel.setEraserSize(120f)
        rule.waitForIdle()
        StylusInput.injectStroke(
            listOf(
                PointF(center.x, center.y - 160f),
                PointF(center.x, center.y - 80f),
                PointF(center.x, center.y),
                PointF(center.x, center.y + 80f),
                PointF(center.x, center.y + 160f),
            ),
        )
        waitStrokeCount(0)
    }

    @Test
    fun pinchZoomChangesZoomLevel() {
        val center = screenCenter()
        StylusInput.injectPinch(center, startDistance = 120f, endDistance = 480f)
        rule.waitUntil(8_000) {
            rule.onAllNodesWithText("100%", substring = true).fetchSemanticsNodes().isEmpty()
        }
    }

    // Il pan visivo è verificato end-to-end via adb (screenshot diff 44% su swipe reale);
    // qui si asserisce lo stato della camera, perché il frame clock paused della test rule
    // non garantisce il rendering della superficie prima dello screenshot.
    @Test
    fun fingerPanUpdatesCamera() {
        val center = screenCenter()
        val before = viewModel.uiState.value.panX
        StylusInput.injectStroke(
            listOf(
                PointF(center.x + 200f, center.y),
                PointF(center.x + 100f, center.y),
                PointF(center.x, center.y),
                PointF(center.x - 100f, center.y),
                PointF(center.x - 200f, center.y),
            ),
            toolType = MotionEvent.TOOL_TYPE_FINGER,
        )
        rule.waitForIdle()
        val after = viewModel.uiState.value.panX
        assertTrue("pan non aggiornato: before=$before after=$after", after < before - 100f)
    }

    @Test
    fun straightLineRecognitionLeavesNoStroke() {
        val center = screenCenter()
        viewModel.setHoldDelayMs(300)
        rule.waitForIdle()
        val pts = (0..7).map { PointF(center.x - 150f + it * 42f, center.y + (it % 2) * 2f) }
        // Riconoscimento SOLO con punta ferma (hold-to-shape): penna appoggiata,
        // quiete oltre la soglia configurata, poi rilascio.
        rule.mainClock.autoAdvance = false
        StylusInput.injectStrokeWithHold(pts, holdMs = 900L, duringHold = { rule.mainClock.advanceTimeBy(900) })
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        rule.waitUntil(8_000) { viewModel.uiState.value.renderObjects.isNotEmpty() }
        SystemClock.sleep(600)
        rule.waitForIdle()
        // Dopo il riconoscimento non deve restare alcun tratto a mano libera.
        rule.waitUntil(8_000) { viewModel.uiState.value.renderStrokes.isEmpty() }
        assertTrue(
            "tratto originale ancora presente: ${viewModel.uiState.value.renderStrokes.size}",
            viewModel.uiState.value.renderStrokes.isEmpty(),
        )
    }
}
