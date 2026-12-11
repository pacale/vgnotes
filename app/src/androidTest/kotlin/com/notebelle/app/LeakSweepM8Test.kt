package com.notebelle.app

import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import leakcanary.LeakAssertions
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * M8: LeakCanary sweep automatico su dispositivo reale.
 * Esercita cicli completi di navigazione Home <-> Editor (3x), Ricerca, Impostazioni
 * e ricreazione dell'Activity, verificando 0 leak trattenuti.
 */
@RunWith(AndroidJUnit4::class)
class LeakSweepM8Test {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private fun waitText(text: String, timeoutMs: Long = 10_000) {
        rule.waitUntil(timeoutMs) {
            rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun navigationAndEditorCyclesHaveZeroLeaks() {
        waitText("Nuovo notebook")
        val docName = "LeakDoc_${System.currentTimeMillis() % 100000}"

        // Crea documento di test direttamente dalla Home (Opzione B: zero Sezioni in UI).
        rule.onNodeWithContentDescription("Nuova nota").performClick()
        rule.onNodeWithText("Titolo del documento").performTextInput(docName)
        rule.onAllNodesWithText("Crea")[0].performClick()
        waitText(docName)

        // 3 cicli completi Home -> Editor -> Home: verifica rilascio di EditorViewModel,
        // InkCanvas, DryLayerCache, ObjectLayerCache, ObjectRenderer e DocumentSession.
        repeat(3) {
            rule.onAllNodesWithText(docName)[0].performClick()
            rule.waitForIdle()
            SystemClock.sleep(600)
            rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            waitText("Nuovo notebook")
            rule.waitForIdle()
        }

        // Ciclo Ricerca -> Home.
        rule.onNodeWithContentDescription("Cerca ovunque").performClick()
        rule.waitForIdle()
        SystemClock.sleep(300)
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        waitText("Nuovo notebook")

        // Ciclo Impostazioni -> Home.
        rule.onNodeWithContentDescription("Impostazioni").performClick()
        rule.waitForIdle()
        SystemClock.sleep(300)
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        waitText("Nuovo notebook")

        // Pulizia: elimina il documento temporaneo LeakDoc_* dalla Home così i test
        // non lasciano note residue visibili sul dispositivo reale.
        if (rule.onAllNodesWithText(docName).fetchSemanticsNodes().isNotEmpty()) {
            rule.onAllNodesWithText(docName)[0].performClick()
            rule.waitForIdle()
            SystemClock.sleep(400)
            rule.onNodeWithContentDescription("Menu documento").performClick()
            rule.waitForIdle()
            rule.onNodeWithText("Elimina documento").performScrollTo().performClick()
            waitText("Nuovo notebook")
            rule.waitForIdle()
        }

        // Attende completamento animazioni/cleanup e controlla leak.
        SystemClock.sleep(800)
        rule.waitForIdle()
        LeakAssertions.assertNoLeaks("NavigationEditorSweep")
    }
}

/**
 * M8: Verifica assenza di leak alla ricreazione e chiusura di MainActivity e
 * su cicli multipli di ComponentActivity con EditorRoute + InkCanvas + InProgressStrokesView
 * (regressione diretta della catena HardwareBufferRenderer -> InProgressShapesView -> ComponentActivity).
 */
@RunWith(AndroidJUnit4::class)
class ActivityLeakM8Test {

    @Test
    fun mainActivityRecreateAndCloseHasZeroLeaks() {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        SystemClock.sleep(1_200)
        scenario.recreate()
        SystemClock.sleep(1_200)
        scenario.close()
        SystemClock.sleep(800)
        LeakAssertions.assertNoLeaks("MainActivityRecreateClose")
    }

    @Test
    fun componentActivityWithEditorInkMultipleCyclesHasZeroLeaks() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val rootDir = java.io.File(context.filesDir, "m8-ink-leak-${System.nanoTime()}")
        try {
            repeat(3) { idx ->
                val db = androidx.room.Room.inMemoryDatabaseBuilder(
                    context,
                    com.notebelle.core.data.db.NoteBelleDatabase::class.java,
                )
                    .allowMainThreadQueries()
                    .setDriver(androidx.sqlite.driver.bundled.BundledSQLiteDriver())
                    .addCallback(com.notebelle.core.data.db.NoteBelleDatabase.CALLBACK)
                    .build()
                val orgRepo = com.notebelle.core.data.OrganizationRepository(
                    db.organizationDao(), db.tagDao(), db.favoriteDao(), db.searchDao(), db.versionDao(), db.linkDao(),
                )
                val store = com.notebelle.engine.document.DocumentStore(rootDir)
                val vm = com.notebelle.feature.editor.EditorViewModel(
                    store,
                    orgRepo,
                    com.notebelle.core.data.VersionRepository(db.versionDao(), context),
                    com.notebelle.core.data.LinkRepository(db.linkDao()),
                    com.notebelle.core.data.AppPreferences(context),
                    context,
                )
                val docId = kotlinx.coroutines.runBlocking {
                    val nb = orgRepo.createNotebook("InkLeak$idx")
                    val sec = orgRepo.createSection(nb.id, "S")
                    orgRepo.createDocument(sec.id, "D$idx", com.notebelle.core.model.CanvasType.INFINITE).id
                }
                val scenario = ActivityScenario.launch(androidx.activity.ComponentActivity::class.java)
                scenario.onActivity { activity ->
                    activity.setContent {
                        com.notebelle.core.designsystem.theme.NoteBelleTheme(darkTheme = true) {
                            com.notebelle.feature.editor.EditorRoute(
                                documentId = docId,
                                onBack = {},
                                viewModel = vm,
                            )
                        }
                    }
                }
                val deadline = SystemClock.uptimeMillis() + 8_000
                while (SystemClock.uptimeMillis() < deadline && !vm.uiState.value.sessionReady) {
                    SystemClock.sleep(50)
                }
                // Inietta un tratto reale su InProgressStrokesView per attivare HardwareBufferRenderer.
                StylusInput.injectStroke(
                    listOf(
                        android.graphics.PointF(700f, 700f),
                        android.graphics.PointF(1100f, 720f),
                        android.graphics.PointF(1400f, 760f),
                    ),
                )
                SystemClock.sleep(500)
                scenario.close()
                vm.onExit()
                // Attende il completamento di exitScope.launch (touchDocument/snapshot) prima di chiudere il DB Room.
                SystemClock.sleep(500)
                db.close()
            }
            System.gc()
            SystemClock.sleep(600)
            LeakAssertions.assertNoLeaks("EditorComponentActivityInk3x")
        } finally {
            rootDir.deleteRecursively()
        }
    }
}
