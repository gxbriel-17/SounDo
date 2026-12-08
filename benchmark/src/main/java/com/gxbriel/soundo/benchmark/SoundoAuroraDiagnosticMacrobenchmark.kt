package com.gxbriel.soundo.benchmark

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
        startupMode = StartupMode.COLD,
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
        val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
        val resourceName = if (english == "Library") "library" else "home_tab"
        val resourceId = targetContext.resources.getIdentifier(resourceName, "string", TARGET_PACKAGE)
        val localizedLabel = if (resourceId != 0) targetContext.getString(resourceId) else russian
        val selectors = listOf(
            By.desc(russian),
            By.text(russian),
            By.desc(localizedLabel),
            By.text(localizedLabel),
            By.desc(english),
            By.text(english),
        )
        val item: UiObject2? = selectors.firstNotNullOfOrNull { selector ->
            device.wait(Until.findObject(selector), UI_TIMEOUT_MS)
        }
        checkNotNull(item) { "Navigation item not found: $russian / $english" }.click()
        device.waitForIdle(UI_TIMEOUT_MS)
    }
}
