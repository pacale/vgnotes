package com.notebelle.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.notebelle.core.data.OrganizationRepository
import com.notebelle.core.data.VersionRepository
import com.notebelle.core.data.db.NoteBelleDatabase
import com.notebelle.core.model.BrushSpec
import com.notebelle.core.model.BrushType
import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.InkToolType
import com.notebelle.core.model.StrokeData
import com.notebelle.core.model.StrokePoint
import com.notebelle.engine.document.DocumentStore
import com.notebelle.engine.ink.InkStrokeBridge
import com.notebelle.feature.editor.EditorViewModel
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EditorVersionTest {

    private lateinit var storeDir: File
    private lateinit var db: NoteBelleDatabase
    private lateinit var versionRepo: VersionRepository
    private lateinit var vm: EditorViewModel

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        storeDir = context.filesDir.resolve("version-test-${System.nanoTime()}")
        db = Room.inMemoryDatabaseBuilder(context, NoteBelleDatabase::class.java)
            .allowMainThreadQueries().build()
        val orgRepo = OrganizationRepository(
            db.organizationDao(), db.tagDao(), db.favoriteDao(), db.searchDao(), db.versionDao(), db.linkDao(),
        )
        versionRepo = VersionRepository(db.versionDao(), context)
        vm = EditorViewModel(DocumentStore(storeDir), orgRepo, versionRepo, com.notebelle.core.data.LinkRepository(db.linkDao()), com.notebelle.core.data.AppPreferences(context), context)
    }

    private fun inkStroke(id: String, y: Float) = InkStrokeBridge.toInkStroke(
        StrokeData(
            id = id,
            brush = BrushSpec(BrushType.PEN, 0xFF000000.toInt(), 3f),
            points = (0 until 5).map { StrokePoint(it * 10f, y, it * 8L, 0.5f) },
            toolType = InkToolType.STYLUS,
        ),
    )

    private fun waitUntil(timeoutMs: Long = 8_000, condition: () -> Boolean) {
        val start = System.currentTimeMillis()
        while (!condition()) {
            if (System.currentTimeMillis() - start > timeoutMs) {
                throw AssertionError("Timeout waiting for condition")
            }
            Thread.sleep(50)
        }
    }

    @Test
    fun restoreVersionIsNotDestructive() {
        vm.open("doc")
        waitUntil { vm.uiState.value.documentId == "doc" }
        vm.onStrokesFinished(listOf(inkStroke("a", 10f)))
        waitUntil { vm.uiState.value.strokeCount == 1 }

        vm.saveManualVersion("v1")
        waitUntil { runBlocking { versionRepo.versions("doc").first() }.size == 1 }
        val v1 = runBlocking { versionRepo.versions("doc").first() }.first()

        vm.onStrokesFinished(listOf(inkStroke("b", 100f)))
        waitUntil { vm.uiState.value.strokeCount == 2 }

        vm.restoreVersion(v1.id)
        waitUntil { vm.uiState.value.strokeCount == 1 }

        val versions = runBlocking { versionRepo.versions("doc").first() }
        assertEquals(2, versions.size)
        assertTrue("snapshot pre-ripristino mancante", versions.any { it.label == "Pre-ripristino" })
        vm.onExit()
    }

    @Test
    fun canvasConversionPreservesStrokesAndIsUndoable() {
        vm.open("doc")
        waitUntil { vm.uiState.value.documentId == "doc" }
        vm.onStrokesFinished(listOf(inkStroke("a", 10f), inkStroke("b", 2000f)))
        waitUntil { vm.uiState.value.strokeCount == 2 }

        vm.convertCanvas(CanvasType.PAGED)
        waitUntil { vm.uiState.value.canvasType == CanvasType.PAGED }
        assertEquals(2, vm.uiState.value.strokeCount)

        vm.undo()
        waitUntil { vm.uiState.value.canvasType == CanvasType.INFINITE }
        assertEquals(2, vm.uiState.value.strokeCount)
        vm.onExit()
    }
}
