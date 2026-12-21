package com.gxbriel.soundo.benchmark

import android.os.Trace
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import androidx.test.platform.app.InstrumentationRegistry
import android.os.SystemClock
import android.util.Log
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

private const val TARGET_PACKAGE = "com.gxbriel.soundo.benchmark"
private const val UI_TIMEOUT_MS = 5_000L
private const val APP_READY_TIMEOUT_MS = 20_000L
private const val ITERATIONS = 5

@RunWith(AndroidJUnit4::class)
class SoundoMacrobenchmark {
    @get:Rule
    val benchmarkRule = MacrobenchmarkRule()

    private val device: UiDevice
        get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    @Test
    fun coldStartupWithoutBaselineProfile() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(StartupTimingMetric()),
        compilationMode = CompilationMode.None(),
        startupMode = StartupMode.COLD,
        iterations = ITERATIONS,
        setupBlock = {
            device.denyPersonalAudioAccess()
            pressHome()
        },
    ) {
        startActivityAndWait()
    }

    @Test
    fun coldStartupWithBaselineProfile() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(StartupTimingMetric()),
        compilationMode = CompilationMode.Partial(BaselineProfileMode.Require),
        startupMode = StartupMode.COLD,
        iterations = ITERATIONS,
        setupBlock = {
            device.denyPersonalAudioAccess()
            pressHome()
        },
    ) {
        startActivityAndWait()
    }

    @Test
    fun coldStartupToSearchAction() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(StartupTimingMetric(), FrameTimingMetric()),
        compilationMode = CompilationMode.None(),
        startupMode = StartupMode.COLD,
        iterations = ITERATIONS,
        setupBlock = {
            device.denyPersonalAudioAccess()
            pressHome()
        },
    ) {
        val launchStartedAt = SystemClock.elapsedRealtimeNanos()
        startActivityAndWait()
        device.denyRuntimePermissionDialogsIfShown()
        val searchCapsule = checkNotNull(findSearchCapsule()) { "Search capsule not found after cold startup" }
        searchCapsule.click()
        device.waitForIdle(UI_TIMEOUT_MS)
        check(device.hasAnyText("Найди", "Find your sound")) {
            "Search did not become interactive after cold startup"
        }
        val launchToActionMs = (SystemClock.elapsedRealtimeNanos() - launchStartedAt) / 1_000_000L
        Log.i("SounDoStartupBenchmark", "scenario=cold_to_search_action launch_to_action_ms=$launchToActionMs")
    }

    @Test
    fun primaryTabTransitionsWithoutBaselineProfile() = measureTabTransitions(
        compilationMode = CompilationMode.None(),
    )

    @Test
    fun primaryTabTransitionsWithBaselineProfile() = measureTabTransitions(
        compilationMode = CompilationMode.Partial(BaselineProfileMode.Require),
    )

    @Test
    fun settingsSheetTransitionsWithBaselineProfile() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = CompilationMode.Partial(BaselineProfileMode.Require),
        startupMode = StartupMode.WARM,
        iterations = ITERATIONS,
        setupBlock = {
            pressHome()
            device.denyPersonalAudioAccess()
            startActivityAndWait()
            device.denyRuntimePermissionDialogsIfShown()
            waitForApp()
        },
    ) {
        val settingsBtn = checkNotNull(findSettingsButton()) { "Settings button not found" }
        traced("SounDo:SettingsOpen") {
            settingsBtn.click()
            device.waitForIdle(UI_TIMEOUT_MS)
        }
        traced("SounDo:SettingsClose") {
            device.pressBack()
            device.waitForIdle(UI_TIMEOUT_MS)
        }
    }

    @Test
    fun searchFocusKeepsIdlePosition() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = CompilationMode.None(),
        startupMode = StartupMode.WARM,
        iterations = ITERATIONS,
        setupBlock = {
            device.executeShellCommand("am force-stop $TARGET_PACKAGE")
            device.denyPersonalAudioAccess()
            startActivityAndWait()
            device.denyRuntimePermissionDialogsIfShown()
            waitForApp()
        },
    ) {
        val searchCapsule = checkNotNull(findSearchCapsule()) { "Search capsule not found before tap" }
        val topBeforeTap = searchCapsule.visibleBounds.top
        searchCapsule.click()
        device.waitForIdle(UI_TIMEOUT_MS)
        val searchCapsuleAfterTap = checkNotNull(findSearchCapsule()) { "Search capsule not found after tap" }
        val maxAllowedMovePx = (device.displayHeight * 0.02f).toInt()
        check(abs(searchCapsuleAfterTap.visibleBounds.top - topBeforeTap) <= maxAllowedMovePx) {
            "Search capsule moved vertically after focus: before=$topBeforeTap after=${searchCapsuleAfterTap.visibleBounds.top} allowed=$maxAllowedMovePx"
        }
        check(device.hasAnyText("Найди", "Find your sound")) {
            "Search focus unexpectedly left the idle home state"
        }
        device.pressBack()
        device.waitForIdle(UI_TIMEOUT_MS)
        val searchCapsuleAfterImeDismiss = checkNotNull(findSearchCapsule()) {
            "Search capsule disappeared after dismissing the keyboard"
        }
        check(abs(searchCapsuleAfterImeDismiss.visibleBounds.top - topBeforeTap) <= maxAllowedMovePx) {
            "Search capsule did not return to its original position after keyboard dismissal: " +
                "before=$topBeforeTap after=${searchCapsuleAfterImeDismiss.visibleBounds.top} allowed=$maxAllowedMovePx"
        }
    }

    private fun measureTabTransitions(compilationMode: CompilationMode) = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = compilationMode,
        startupMode = StartupMode.WARM,
        iterations = ITERATIONS,
        setupBlock = {
            pressHome()
            device.denyPersonalAudioAccess()
            startActivityAndWait()
            device.denyRuntimePermissionDialogsIfShown()
            waitForApp()
        },
    ) {
        traced("SounDo:TabToLibrary") {
            clickNavigationItem(russian = "Библиотека", english = "Library")
        }
        traced("SounDo:TabToHome") {
            clickNavigationItem(russian = "Главная", english = "Home")
        }
    }

    private fun waitForApp() {
        check(device.wait(Until.hasObject(By.pkg(TARGET_PACKAGE)), APP_READY_TIMEOUT_MS)) {
            "Benchmark target app $TARGET_PACKAGE did not become visible within ${APP_READY_TIMEOUT_MS}ms"
        }
    }

    private fun findSearchCapsule(): UiObject2? = device.findObject(By.desc("Трек, исполнитель или ссылка"))
        ?: device.findObject(By.desc("Track, artist or link"))
        ?: device.findObject(By.res(TARGET_PACKAGE, "soundo_input_field"))

    private fun findSettingsButton(): UiObject2? = device.findObject(By.desc("Настройки"))
        ?: device.findObject(By.desc("Settings"))

    private inline fun <T> traced(label: String, block: () -> T): T {
        Trace.beginSection(label)
        return try {
            block()
        } finally {
            Trace.endSection()
        }
    }

    private fun UiDevice.hasAnyText(vararg values: String): Boolean = values.any { value ->
        findObject(By.textContains(value)) != null
    }

    private fun clickNavigationItem(russian: String, english: String) {
        val index = if (english == "Library") 1 else 0
        val taggedItem = device.wait(
            Until.findObject(By.res(TARGET_PACKAGE, "nav_tab_$index")),
            UI_TIMEOUT_MS,
        )
        if (taggedItem != null) {
            clickNavigationItem(taggedItem)
            device.dismissAudioLibraryRationaleIfShown()
            device.waitForIdle(UI_TIMEOUT_MS)
            return
        }
        val targetContext = InstrumentationRegistry.getInstrumentation()
            .targetContext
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
        clickNavigationItem(checkNotNull(item) { "Navigation item not found: nav_tab_$index ($russian / $english)" })
        device.dismissAudioLibraryRationaleIfShown()
        device.waitForIdle(UI_TIMEOUT_MS)
    }

    private fun clickNavigationItem(item: UiObject2) {
        runCatching { item.click() }.onFailure { clickAtVisibleCenter(item, it) }
    }

    private fun clickAtVisibleCenter(item: UiObject2, originalFailure: Throwable) {
        val bounds = runCatching { item.visibleBounds }.getOrNull()
        if (bounds == null || bounds.isEmpty) throw originalFailure
        device.click(bounds.centerX(), bounds.centerY())
    }
}
