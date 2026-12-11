package com.notebelle.benchmark

import android.graphics.Point
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * M8: Generatore Baseline Profile + Startup Profile su Redmi Pad 2 Pro.
 * Copre i percorsi caldi critici: avvio Home, navigazione sezioni, Impostazioni,
 * Ricerca, creazione/apertura documento nell'Editor, disegno e pan/zoom su tela.
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun generate() {
        rule.collect(
            packageName = PACKAGE_NAME,
            includeInStartupProfile = true,
        ) {
            pressHome()
            startActivityAndWait()

            // Attende Home interattiva (Room + Compose caricati).
            device.wait(Until.hasObject(By.text("Nuovo notebook")), 10_000)

            // Naviga le sezioni principali della NavigationRail.
            listOf("Preferiti", "Recenti", "Tag", "Cestino", "Notebook").forEach { tab ->
                device.findObject(By.text(tab))?.click()
                device.waitForIdle()
            }

            // Impostazioni → indietro.
            device.findObject(By.desc("Impostazioni"))?.click()
            device.wait(Until.hasObject(By.text("Impostazioni")), 5_000)
            device.pressBack()
            device.wait(Until.hasObject(By.text("Nuovo notebook")), 5_000)

            // Ricerca → indietro.
            device.findObject(By.desc("Cerca ovunque"))?.click()
            device.waitForIdle()
            device.pressBack()
            device.wait(Until.hasObject(By.text("Nuovo notebook")), 5_000)

            // Assicura esistenza di un documento di benchmark e aprilo nell'Editor.
            ensureAndOpenBenchmarkDoc(device)

            // Percorso caldo nell'Editor: pan/disegno sulla tela e rientro in Home.
            val cx = device.displayWidth / 2
            val cy = device.displayHeight / 2
            device.drag(cx - 250, cy, cx + 250, cy + 80, 20)
            device.waitForIdle()
            device.drag(cx + 200, cy - 100, cx - 200, cy + 120, 20)
            device.waitForIdle()

            // Torna in Home per profilare anche la chiusura pulita dell'editor.
            device.pressBack()
            device.wait(Until.hasObject(By.text("Nuovo notebook")), 5_000)
        }
    }

    companion object {
        const val PACKAGE_NAME = "com.vgnotes.app"
        const val BENCH_DOC_TITLE = "BenchNoteM8"

        internal fun ensureAndOpenBenchmarkDoc(device: UiDevice) {
            device.wait(Until.hasObject(By.text("Nuovo notebook")), 10_000)
            val existing = device.findObject(By.text(BENCH_DOC_TITLE))
            if (existing != null) {
                existing.click()
                device.wait(Until.gone(By.text("Nuovo notebook")), 8_000)
                device.waitForIdle()
                return
            }

            // Crea notebook se necessario.
            if (device.findObject(By.text("Nuova sezione")) == null) {
                device.findObject(By.text("Nuovo notebook"))?.click()
                device.wait(Until.hasObject(By.res("dialog-input")), 5_000)
                device.findObject(By.res("dialog-input"))?.text = "BenchNB"
                device.findObject(By.text("Salva"))?.click()
                device.wait(Until.hasObject(By.text("Nuova sezione")), 5_000)
            }

            // Crea sezione se il FAB "+ Nuova nota" non è ancora visibile.
            if (device.findObject(By.desc("Nuova nota")) == null) {
                device.findObject(By.text("Nuova sezione"))?.click()
                device.wait(Until.hasObject(By.res("dialog-input")), 5_000)
                device.findObject(By.res("dialog-input"))?.text = "BenchSec"
                device.findObject(By.text("Salva"))?.click()
                device.wait(Until.hasObject(By.desc("Nuova nota")), 5_000)
            }

            // Crea documento BenchNoteM8.
            device.findObject(By.desc("Nuova nota"))?.click()
            device.wait(Until.hasObject(By.text("Crea")), 5_000)
            device.findObject(By.text("Titolo del documento"))?.let { field ->
                field.click()
                field.text = BENCH_DOC_TITLE
            }
            device.findObject(By.text("Crea"))?.click()
            device.wait(Until.hasObject(By.text(BENCH_DOC_TITLE)), 8_000)

            device.findObject(By.text(BENCH_DOC_TITLE))?.click()
            device.wait(Until.gone(By.text("Nuovo notebook")), 8_000)
            device.waitForIdle()
            // Breve pausa di assestamento per sessionReady + primo render.
            device.swipe(arrayOf(Point(10, 10)), 1)
            device.waitForIdle()
        }
    }
}
