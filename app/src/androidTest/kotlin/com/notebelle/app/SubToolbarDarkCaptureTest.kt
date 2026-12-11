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
import com.notebelle.core.model.BrushType
import com.notebelle.core.model.CanvasType
import com.notebelle.engine.document.DocumentStore
import com.notebelle.feature.editor.EditorRoute
import com.notebelle.feature.editor.EditorTool
import com.notebelle.feature.editor.EditorViewModel
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

// Cattura il fondale delle sub-toolbar (Ink + pannello Astucci) in TEMA SCURO,
// per verifica visiva dell'uniformità col contenitore principale.
@RunWith(AndroidJUnit4::class)
class SubToolbarDarkCaptureTest {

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
        val store = DocumentStore(context.filesDir.resolve("subbardark-${System.nanoTime()}"))
        vm = EditorViewModel(
            store, orgRepo, VersionRepository(db.versionDao(), context),
            LinkRepository(db.linkDao()), com.notebelle.core.data.AppPreferences(context), context,
        )
        val docId = runBlocking {
            val nb = orgRepo.createNotebook("SubBarDark")
            val sec = orgRepo.createSection(nb.id, "Check")
            orgRepo.createDocument(sec.id, "SubBar", CanvasType.INFINITE).id
        }
        rule.setContent {
            NoteBelleTheme(darkTheme = true) {
                EditorRoute(documentId = docId, onBack = {}, viewModel = vm)
            }
        }
        rule.waitUntil(8_000) { vm.uiState.value.sessionReady }
        if (vm.uiState.value.focusMode) vm.toggleFocusMode()
        vm.setPenBoxVisible(true)
        vm.closeSubToolbar()
        rule.waitForIdle()
    }

    private fun shot(): Bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()

    private fun save(bmp: Bitmap, name: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        FileOutputStream(File(context.filesDir, "vis_$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun captureSubToolbarBackgroundsDark() {
        vm.setTool(EditorTool.Ink(BrushType.PEN))
        rule.waitForIdle(); SystemClock.sleep(600)
        save(shot(), "subbar_ink_dark")
        vm.openPenBoxSubToolbar()
        rule.waitForIdle(); SystemClock.sleep(600)
        save(shot(), "subbar_penbox_dark")
    }
}
