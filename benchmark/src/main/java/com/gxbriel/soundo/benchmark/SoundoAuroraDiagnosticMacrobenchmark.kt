package com.gxbriel.soundo.benchmark

import android.os.SystemClock
import android.os.Trace
import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val TARGET_PACKAGE = "com.gxbriel.soundo.benchmark"
private const val DISABLE_AURORA_EXTRA = "com.gxbriel.soundo.benchmark.extra.DISABLE_AURORA"
private const val UI_TIMEOUT_MS = 5_000L
private const val TAB_TRANSITION_SETTLE_MS = 270L
private const val ITERATIONS = 5

@RunWith(AndroidJUnit4::class)
class SoundoAuroraDiagnosticMacrobenchmark {
    @get:Rule
    val benchmarkRule = MacrobenchmarkRule()

    private val device: UiDevice
        get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    @Test
    fun primaryTabTransitionsWithAuroraEnabled() = measureTabTransitions(disableAurora = false)

    @Test
    fun primaryTabTransitionsWithAuroraDisabled() = measureTabTransitions(disableAurora = true)

    private fun measureTabTransitions(disableAurora: Boolean) = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = CompilationMode.Partial(BaselineProfileMode.Require),
        // The benchmark-only Aurora flag is passed through a fresh launch intent in setupBlock.
        // WARM keeps that prepared Activity alive for the measured tab transitions.
        startupMode = StartupMode.WARM,
        iterations = ITERATIONS,
        setupBlock = {
            pressHome()
            // A fresh Activity makes the launch intent's benchmark-only Aurora flag deterministic.
            device.executeShellCommand("am force-stop $TARGET_PACKAGE")
            device.denyPersonalAudioAccess()
            val launchIntent = checkNotNull(
                InstrumentationRegistry.getInstrumentation().targetContext.packageManager
                    .getLaunchIntentForPackage(TARGET_PACKAGE),
            ) { "Benchmark app launch intent not found" }
            if (disableAurora) launchIntent.putExtra(DISABLE_AURORA_EXTRA, true)
            startActivityAndWait(launchIntent)
            device.denyAudioPermissionDialogIfShown()
            check(device.wait(Until.hasObject(By.pkg(TARGET_PACKAGE)), UI_TIMEOUT_MS))
            check(device.wait(Until.hasObject(By.desc("Трек, исполнитель или ссылка")), UI_TIMEOUT_MS) ||
                device.wait(Until.hasObject(By.desc("Track, artist or link")), UI_TIMEOUT_MS)) {
                "Home screen did not become ready before measuring tab transitions"
            }
        },
    ) {
        traced("SounDo:TabToLibrary") {
            clickNavigationItem(russian = "Библиотека", english = "Library")
        }
        traced("SounDo:TabToHome") {
            clickNavigationItem(russian = "Главная", english = "Home")
        }
    }

    private inline fun <T> traced(label: String, block: () -> T): T {
        Trace.beginSection(label)
        return try {
            block()
        } finally {
            Trace.endSection()
        }
    }

    private fun clickNavigationItem(russian: String, english: String) {
        val index = if (english == "Library") 1 else 0
        val item = device.wait(Until.findObject(By.desc("nav_tab_$index")), UI_TIMEOUT_MS)
            ?: device.wait(Until.findObject(By.res(TARGET_PACKAGE, "nav_tab_$index")), UI_TIMEOUT_MS)
            ?: device.wait(Until.findObject(By.desc(russian)), UI_TIMEOUT_MS)
            ?: device.wait(Until.findObject(By.text(russian)), UI_TIMEOUT_MS)
            ?: device.wait(Until.findObject(By.desc(english)), UI_TIMEOUT_MS)
            ?: device.wait(Until.findObject(By.text(english)), UI_TIMEOUT_MS)
        checkNotNull(item) { "Navigation item not found: nav_tab_$index ($russian / $english)" }.click()
        // Aurora keeps producing frames while enabled, so waitForIdle() times out only in that
        // variant and makes the A/B measurement windows incomparable. Bound both windows to the
        // longest tab tween (220 ms) plus two 60 Hz frames instead.
        SystemClock.sleep(TAB_TRANSITION_SETTLE_MS)
    }
}
