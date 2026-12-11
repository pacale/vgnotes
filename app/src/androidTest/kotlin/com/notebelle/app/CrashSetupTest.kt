package com.notebelle.app

import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.notebelle.core.model.BrushSpec
import com.notebelle.core.model.BrushType
import com.notebelle.core.model.InkToolType
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.SceneObject
import com.notebelle.core.model.StrokeData
import com.notebelle.core.model.StrokePoint
import com.notebelle.engine.document.DocumentStore
import org.junit.Test
import org.junit.runner.RunWith

// Prepara il documento "demo" reale con 5000 tratti nel journal NON compattato,
// poi termina senza close(): simula un crash. La verifica avviene riaprendo l'app.
@RunWith(AndroidJUnit4::class)
class CrashSetupTest {

    @Test
    fun prepareUncompactedStressDocument() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = DocumentStore(context.filesDir.resolve("store"))
        val session = store.open("demo")
        val existing = session.scene.value.objects.size
        var counter = 0
        val start = SystemClock.elapsedRealtime()
        repeat(50) {
            val batch = (0 until 100).map {
                val x = (counter % 100) * 30f
                val y = (counter / 100) * 30f
                val id = "crash-${counter++}"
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
        val elapsed = SystemClock.elapsedRealtime() - start
        Log.i("M1-CRASH", "demo preparato: esistenti=$existing aggiunti=5000 scrittura=${elapsed}ms")
        // Nessun close/compact: il journal resta l'unica fonte per il replay.
    }
}
