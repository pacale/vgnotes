package com.notebelle.app

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.notebelle.core.data.FavoriteRepository
import com.notebelle.core.data.OrganizationRepository
import com.notebelle.core.data.SearchRepository
import com.notebelle.core.data.TagRepository
import com.notebelle.core.data.db.NoteBelleDatabase
import com.notebelle.core.designsystem.theme.NoteBelleTheme
import com.notebelle.feature.home.HomeScreen
import com.notebelle.feature.home.HomeViewModel
import com.notebelle.feature.search.SearchScreen
import com.notebelle.feature.search.SearchViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeFlowTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var db: NoteBelleDatabase
    private lateinit var orgRepo: OrganizationRepository
    private lateinit var vm: HomeViewModel
    private var openedDocumentId: String? = null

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
        val tagRepo = TagRepository(db.tagDao(), db.organizationDao(), db.searchDao())
        val favRepo = FavoriteRepository(db.favoriteDao())
        vm = HomeViewModel(orgRepo, tagRepo, favRepo)
        rule.setContent {
            NoteBelleTheme {
                val state by vm.uiState.collectAsStateWithLifecycle()
                HomeScreen(
                    state = state,
                    vm = vm,
                    onOpenDocument = { openedDocumentId = it },
                    onOpenSearch = {},
                    onOpenSettings = {},
                )
            }
        }
        rule.waitForIdle()
    }

    private fun waitText(text: String) {
        rule.waitUntil(8_000) {
            rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun createHierarchyOpenDocumentTrashAndRestore() {
        // Nuovo notebook (crea automaticamente la sezione di default sotto il cofano)
        rule.onNodeWithText("Nuovo notebook").performClick()
        rule.onNodeWithTag("dialog-input").performTextInput("Università")
        rule.onAllNodesWithText("Salva")[0].performClick()
        waitText("Università")

        // Nuovo documento direttamente nel quaderno Università (zero Sezioni nella UI)
        rule.onNodeWithContentDescription("Nuova nota").performClick()
        rule.onNodeWithText("Titolo del documento").performTextInput("Lezione 01")
        rule.onAllNodesWithText("Crea")[0].performClick()
        waitText("Lezione 01")

        // Apri documento
        rule.onNodeWithText("Lezione 01").performClick()
        rule.waitForIdle()
        assertTrue("documento non aperto", openedDocumentId != null)

        // Elimina dal menu del documento
        rule.onNodeWithContentDescription("Azioni documento").performClick()
        rule.onNodeWithText("Elimina").performClick()
        rule.waitForIdle()
        rule.waitUntil(8_000) {
            rule.onAllNodesWithText("Lezione 01").fetchSemanticsNodes().isEmpty()
        }

        // Cestino → ripristina
        rule.onNodeWithText("Cestino").performClick()
        waitText("Lezione 01")
        rule.onNodeWithText("Ripristina").performClick()
        rule.waitForIdle()

        // Torna a Tutte le note: il documento è di nuovo presente
        rule.onNodeWithText("Tutte le note").performClick()
        rule.waitForIdle()
        waitText("Lezione 01")

        // Crea un secondo quaderno, sposta la nota nel nuovo quaderno e verifica "Svuota cestino"
        rule.onNodeWithText("Nuovo notebook").performClick()
        rule.onNodeWithTag("dialog-input").performTextInput("Fisiologia")
        rule.onAllNodesWithText("Salva")[0].performClick()
        waitText("Fisiologia")
        rule.onNodeWithText("Università").performClick()
        rule.waitForIdle()
        waitText("Lezione 01")
        rule.onNodeWithContentDescription("Azioni documento").performClick()
        rule.onNodeWithText("Sposta in quaderno…").performClick()
        rule.onAllNodesWithText("Fisiologia").let { nodes ->
            nodes[nodes.fetchSemanticsNodes().lastIndex].performClick()
        }
        rule.waitUntil(8_000) {
            rule.onAllNodesWithText("Lezione 01").fetchSemanticsNodes().isEmpty()
        }
        rule.onNodeWithText("Fisiologia").performClick()
        waitText("Lezione 01")

        // Elimina e svuota il cestino
        rule.onNodeWithContentDescription("Azioni documento").performClick()
        rule.onNodeWithText("Elimina").performClick()
        rule.waitUntil(8_000) {
            rule.onAllNodesWithText("Lezione 01").fetchSemanticsNodes().isEmpty()
        }
        rule.onNodeWithText("Cestino").performClick()
        waitText("Lezione 01")
        rule.onNodeWithTag("empty-trash-button").performClick()
        waitText("Svuotare il cestino?")
        rule.onAllNodesWithText("Svuota cestino")[1].performClick()
        rule.waitUntil(8_000) {
            vm.uiState.value.trash.isEmpty()
        }
    }
}
