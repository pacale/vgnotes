package com.notebelle.benchmark

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.ExperimentalMacrobenchmarkApi
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * M8: Macrobenchmark fluidità frame (FrameTimingMetric) nell'Editor durante pan/scroll
 * su tela con Baseline Profile compilato (speed-profile ART).
 */
@OptIn(ExperimentalMacrobenchmarkApi::class)
@RunWith(AndroidJUnit4::class)
@LargeTest
class EditorFrameBenchmark {

    @get:Rule
    val benchmarkRule = MacrobenchmarkRule()

    @Test
    fun editorPanFluidityBaselineProfile() {
        benchmarkRule.measureRepeated(
            packageName = BaselineProfileGenerator.PACKAGE_NAME,
            metrics = listOf(FrameTimingMetric()),
            compilationMode = CompilationMode.Ignore(),
            startupMode = StartupMode.WARM,
            iterations = 5,
            setupBlock = {
                pressHome()
                startActivityAndWait()
                BaselineProfileGenerator.ensureAndOpenBenchmarkDoc(device)
            },
        ) {
            val w = device.displayWidth
            val h = device.displayHeight
            val cx = w / 2
            val cy = h / 2
            // 4 pan continui sulla tela per raccogliere FrameTiming (P50/P90/P95/P99).
            device.drag(cx + 350, cy, cx - 350, cy, 30)
            device.drag(cx - 350, cy, cx + 350, cy, 30)
            device.drag(cx, cy + 240, cx, cy - 240, 30)
            device.drag(cx, cy - 240, cx, cy + 240, 30)
            device.waitForIdle()
        }
    }
}
