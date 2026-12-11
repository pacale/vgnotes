package com.notebelle.engine.document

import kotlin.system.measureTimeMillis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DocumentStoreStressTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun openDocumentWith5000Strokes() {
        val store = DocumentStore(tmp.root)
        val session = store.open("stress")
        var counter = 0
        repeat(50) {
            val batch = (0 until 100).map {
                Fixtures.obj("s${counter++}", x = (counter % 100) * 30f, y = (counter / 100) * 30f, pointCount = 20)
            }
            session.add(batch)
        }
        session.close()

        var reopened: DocumentSession? = null
        val elapsed = measureTimeMillis { reopened = store.open("stress") }
        assertEquals(5000, reopened!!.scene.value.objects.size)
        println("STRESS: open 5000 strokes (JVM) = $elapsed ms")
        assertTrue("open took $elapsed ms (JVM reference budget 2000 ms)", elapsed < 2000)
        reopened!!.close()
    }
}
