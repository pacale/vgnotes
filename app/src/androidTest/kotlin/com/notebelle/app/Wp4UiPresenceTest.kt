package com.notebelle.app

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

// Verifica di PRESENZA delle funzionalità WP4/settings nell'app installata:
// voce "Impostazioni generali" nel menu locale, pulsante "Penna avanzate" (Tune)
// nella sub-toolbar e relativo sheet.
@RunWith(AndroidJUnit4::class)
class Wp4UiPresenceTest {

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
        val store = DocumentStore(context.filesDir.resolve("presence-${System.nanoTime()}"))
        vm = EditorViewModel(
            store, orgRepo, VersionRepository(db.versionDao(), context),
            LinkRepository(db.linkDao()), com.notebelle.core.data.AppPreferences(context), context,
        )
        val docId = runBlocking {
            val nb = orgRepo.createNotebook("Presence")
            val sec = orgRepo.createSection(nb.id, "UI")
            orgRepo.createDocument(sec.id, "Presence", CanvasType.INFINITE).id
        }
        rule.setContent {
            NoteBelleTheme(darkTheme = true) {
                EditorRoute(documentId = docId, onBack = {}, viewModel = vm)
            }
        }
        rule.waitUntil(8_000) { vm.uiState.value.sessionReady }
        if (vm.uiState.value.focusMode) vm.toggleFocusMode()
        rule.waitForIdle()
    }

    @Test
    fun localMenuHasGlobalSettingsEntry() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        rule.onNodeWithContentDescription(ctx.getString(com.notebelle.feature.editor.R.string.editor_menu))
            .performClick()
        rule.waitForIdle()
        rule.onNodeWithText(ctx.getString(com.notebelle.feature.editor.R.string.editor_global_settings))
            .assertExists()
    }

    @Test
    fun subToolbarHasAdvancedPenSheet() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        vm.setTool(EditorTool.Ink(BrushType.PEN))
        rule.waitForIdle()
        val tune = rule.onNodeWithContentDescription(ctx.getString(com.notebelle.feature.editor.R.string.pen_advanced_title))
        tune.assertExists()
        tune.performScrollTo()
        tune.performClick()
        rule.waitForIdle()
        // Lo sheet mostra il pannello condiviso (fallback velocità).
        rule.onNodeWithText(ctx.getString(com.notebelle.feature.settings.R.string.settings_velocity_fallback))
            .assertExists()
    }
}
