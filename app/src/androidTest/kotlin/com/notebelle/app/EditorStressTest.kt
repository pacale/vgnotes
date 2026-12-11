package com.notebelle.app

import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.notebelle.core.data.OrganizationRepository
import com.notebelle.core.data.VersionRepository
import com.notebelle.core.data.db.NoteBelleDatabase
import com.notebelle.core.designsystem.theme.NoteBelleTheme
import com.notebelle.core.model.BrushSpec
import com.notebelle.core.model.BrushType
import com.notebelle.core.model.InkToolType
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.SceneObject
import com.notebelle.core.model.StrokeData
import com.notebelle.core.model.StrokePoint
import com.notebelle.engine.document.DocumentStore
import com.notebelle.feature.editor.EditorRoute
import com.notebelle.feature.editor.EditorViewModel
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EditorStressTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun openDocumentWith5000Strokes() {
        val dir = InstrumentationRegistry.getInstrumentation().targetContext.filesDir
            .resolve("stress-${System.nanoTime()}")
        val store = DocumentStore(dir)
        val session = store.open("stress")
        var counter = 0
        repeat(50) {
            val batch = (0 until 100).map {
                val x = (counter % 100) * 30f
                val y = (counter / 100) * 30f
                val id = "s${counter++}"
                SceneObject(
                    id = id,
                    payload = ObjectPayload.StrokePayload(
                        StrokeData(
                            id = id,
                            brush = BrushSpec(BrushType.PEN, 0xFF1B5FAA.toInt(), 3f),
                            points = (0 until 20).map { i ->
                                StrokePoint(x + i * 2f, y + i, i * 8L, 0.5f)
                            },
                            toolType = InkToolType.STYLUS,
                        ),
                    ),
                )
            }
            session.add(batch)
        }
        session.close()

        val openStart = SystemClock.elapsedRealtime()
        val probe = store.open("stress")
        val openMs = SystemClock.elapsedRealtime() - openStart
        probe.close()
        Log.i("M1-STRESS", "store.open da solo: $openMs ms")

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, NoteBelleDatabase::class.java)
            .allowMainThreadQueries()
            .setDriver(BundledSQLiteDriver())
            .addCallback(NoteBelleDatabase.CALLBACK).build()
        val orgRepo = OrganizationRepository(
            db.organizationDao(), db.tagDao(), db.favoriteDao(), db.searchDao(), db.versionDao(), db.linkDao(),
        )
        val versionRepo = VersionRepository(db.versionDao(), context)
        val viewModel = EditorViewModel(store, orgRepo, versionRepo, com.notebelle.core.data.LinkRepository(db.linkDao()), com.notebelle.core.data.AppPreferences(context), context)
        val start = SystemClock.elapsedRealtime()
        rule.setContent {
            NoteBelleTheme {
                EditorRoute(documentId = "stress", onBack = {}, viewModel = viewModel)
            }
        }
        rule.waitUntil(15_000) {
            rule.onAllNodesWithText("5000 tratti", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        val elapsed = SystemClock.elapsedRealtime() - start
        Log.i("M1-STRESS", "Apertura documento 5000 tratti sul dispositivo: $elapsed ms")
        println("M1-STRESS: open 5000 strokes on device = $elapsed ms")
        assertTrue("apertura troppo lenta: $elapsed ms", elapsed < 5_000)
        rule.onRoot().fetchSemanticsNode()
    }
}
