package com.notebelle.app

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.notebelle.core.data.OrganizationRepository
import com.notebelle.core.data.SearchRepository
import com.notebelle.core.data.db.NoteBelleDatabase
import com.notebelle.core.designsystem.theme.NoteBelleTheme
import com.notebelle.core.model.CanvasType
import com.notebelle.feature.search.SearchScreen
import com.notebelle.feature.search.SearchViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SearchFlowTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var db: NoteBelleDatabase
    private lateinit var searchVm: SearchViewModel

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, NoteBelleDatabase::class.java)
            .allowMainThreadQueries()
            .setDriver(BundledSQLiteDriver())
            .addCallback(NoteBelleDatabase.CALLBACK).build()
        val orgRepo = OrganizationRepository(
            db.organizationDao(), db.tagDao(), db.favoriteDao(), db.searchDao(), db.versionDao(), db.linkDao(),
        )
        runBlocking {
            val notebook = orgRepo.createNotebook("Lavoro")
            val section = orgRepo.createSection(notebook.id, "Progetti")
            orgRepo.createDocument(section.id, "Piano marketing", CanvasType.INFINITE)
        }
        val store = com.notebelle.engine.document.DocumentStore(java.io.File(context.cacheDir, "search_flow_test"))
        searchVm = SearchViewModel(SearchRepository(db.searchDao()), store)
        rule.setContent {
            NoteBelleTheme {
                val state by searchVm.uiState.collectAsStateWithLifecycle()
                SearchScreen(
                    state = state,
                    onQueryChange = searchVm::onQueryChange,
                    onFilterChange = searchVm::onFilterChange,
                    onResultClick = {},
                    onBack = {},
                )
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun searchFindsCreatedDocument() {
        rule.onNodeWithText("Cerca titoli, tag, testo…").performTextInput("marketing")
        rule.waitUntil(8_000) {
            rule.onAllNodesWithText("Piano marketing").fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(1, searchVm.uiState.value.results.size)
    }

    @Test
    fun searchNoResultsForUnknownTerm() {
        rule.onNodeWithText("Cerca titoli, tag, testo…").performTextInput("inesistente")
        rule.waitUntil(8_000) {
            val state = searchVm.uiState.value
            state.query.isNotBlank() && !state.searching && state.results.isEmpty()
        }
        assertEquals(0, searchVm.uiState.value.results.size)
    }

    @Test
    fun searchPreservesIndexedBodyAcrossRenameTagAndRestoreAndHandlesQuotes() = runBlocking {
        val orgRepo = OrganizationRepository(
            db.organizationDao(), db.tagDao(), db.favoriteDao(), db.searchDao(), db.versionDao(), db.linkDao(),
        )
        val tagRepo = com.notebelle.core.data.TagRepository(db.tagDao(), db.organizationDao(), db.searchDao())
        val searchRepo = SearchRepository(db.searchDao())

        val nb = orgRepo.createNotebook("Scienze")
        val sec = orgRepo.createSection(nb.id, "Biologia")
        val doc = orgRepo.createDocument(sec.id, "Appunti cellula", CanvasType.INFINITE)
        orgRepo.indexDocumentBody(doc.id, "ribosoma sintesi proteica")

        assertEquals(1, searchRepo.search("ribosoma").size)

        // Rinomina documento: il body indicizzato deve restare intatto.
        orgRepo.renameDocument(doc.id, "Appunti cellula aggiornati")
        assertEquals(1, searchRepo.search("ribosoma").size)

        // Assegna un tag: il body indicizzato deve restare intatto.
        val tag = tagRepo.createTag("esame")
        tagRepo.assign(tag.id, com.notebelle.core.model.TargetType.DOCUMENT, doc.id)
        assertEquals(1, searchRepo.search("ribosoma").size)
        assertEquals(1, searchRepo.search("esame").size)

        // Elimina l'intero notebook e poi ripristina SOLO il documento:
        // deve ripristinare automaticamente anche sezione e notebook padre.
        orgRepo.deleteNotebook(nb.id)
        orgRepo.restoreDocument(doc.id)
        assertEquals(null, db.organizationDao().section(sec.id)?.deletedAt)
        assertEquals(null, db.organizationDao().notebook(nb.id)?.deletedAt)

        // Query con sole virgolette: non deve lanciare SQLiteException.
        assertEquals(0, searchRepo.search("\"\"").size)
    }
}
