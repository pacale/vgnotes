package com.notebelle.benchmark

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.ExperimentalMacrobenchmarkApi
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * M8: Macrobenchmark Cold/Warm Start sul Redmi Pad 2 Pro.
 * Verifica il budget `docs/02-architettura.md` §3.4: Cold start -> Home interattiva < 2 s
 * confrontando CompilationMode.None() vs Baseline Profile compilato (speed-profile via ART).
 *
 * Nota HyperOS: HyperOS/MIUI droppa i broadcast verso processi fermi (`ProfileInstallReceiver`),
 * quindi `run-benchmarks.ps1` applica il Baseline Profile embedded (`assets/dexopt/baseline.prof`)
 * con `cmd package compile -m speed-profile -f com.vgnotes.app` prima di eseguire
 * `a_startupColdBaselineProfile` / `b_startupWarmBaselineProfile` in `CompilationMode.Ignore()`,
 * e solo in coda esegue `z_startupColdNoCompilation` (che resetta lo stato ART con None()).
 */
@OptIn(ExperimentalMacrobenchmarkApi::class)
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@LargeTest
class StartupBenchmark {

    @get:Rule
    val benchmarkRule = MacrobenchmarkRule()

    @Test
    fun a_startupColdBaselineProfile() = measureStartup(
        compilationMode = CompilationMode.Ignore(),
        startupMode = StartupMode.COLD,
    )

    @Test
    fun b_startupWarmBaselineProfile() = measureStartup(
        compilationMode = CompilationMode.Ignore(),
        startupMode = StartupMode.WARM,
    )

    @Test
    fun z_startupColdNoCompilation() = measureStartup(
        compilationMode = CompilationMode.None(),
        startupMode = StartupMode.COLD,
    )

    private fun measureStartup(
        compilationMode: CompilationMode,
        startupMode: StartupMode,
    ) {
        benchmarkRule.measureRepeated(
            packageName = BaselineProfileGenerator.PACKAGE_NAME,
            metrics = listOf(StartupTimingMetric()),
            compilationMode = compilationMode,
            startupMode = startupMode,
            iterations = 5,
            setupBlock = {
                pressHome()
            },
        ) {
            startActivityAndWait()
            device.wait(Until.hasObject(By.text("Nuovo notebook")), 10_000)
        }
    }
}

