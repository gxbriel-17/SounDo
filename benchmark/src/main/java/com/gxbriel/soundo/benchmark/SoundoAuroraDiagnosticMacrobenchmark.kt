package com.gxbriel.soundo.benchmark

import android.graphics.Point
import android.os.Trace
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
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
private const val TAB_TRANSITION_SETTLE_MS = 400L
private const val ITERATIONS = 5

@RunWith(AndroidJUnit4::class)
class SoundoAuroraDiagnosticMacrobenchmark {
    @get:Rule
    val benchmarkRule = MacrobenchmarkRule()

    private val device: UiDevice
        get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val navigationCenters = arrayOfNulls<Point>(2)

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
            device.denyRuntimePermissionDialogsIfShown()
            check(device.wait(Until.hasObject(By.pkg(TARGET_PACKAGE)), UI_TIMEOUT_MS))
            check(device.wait(Until.hasObject(By.res(TARGET_PACKAGE, "soundo_input_field")), UI_TIMEOUT_MS) ||
                device.wait(Until.hasObject(By.desc("Трек, исполнитель или ссылка")), UI_TIMEOUT_MS) ||
                device.wait(Until.hasObject(By.desc("Track, artist or link")), UI_TIMEOUT_MS)) {
                "Home screen did not become ready before measuring tab transitions"
            }
            cacheNavigationCenter(index = 0, russian = "Главная", english = "Home")
            cacheNavigationCenter(index = 1, russian = "Библиотека", english = "Library")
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
        val point = checkNotNull(navigationCenters[index]) {
            "Navigation center not cached: nav_tab_$index ($russian / $english)"
        }
        injectTap(point)
        // The app has a continuous aurora animation, so global UI idleness never occurs.
        // Wait only through the tab transition that this benchmark is measuring.
        SystemClock.sleep(TAB_TRANSITION_SETTLE_MS)
        device.dismissAudioLibraryRationaleIfShown()
    }

    private fun cacheNavigationCenter(index: Int, russian: String, english: String) {
        val item = device.wait(Until.findObject(By.res(TARGET_PACKAGE, "nav_tab_$index")), UI_TIMEOUT_MS)
            ?: device.wait(Until.findObject(By.desc(russian)), UI_TIMEOUT_MS)
            ?: device.wait(Until.findObject(By.text(russian)), UI_TIMEOUT_MS)
            ?: device.wait(Until.findObject(By.desc(english)), UI_TIMEOUT_MS)
            ?: device.wait(Until.findObject(By.text(english)), UI_TIMEOUT_MS)
        checkNotNull(item) {
            val visibleNodes = device.findObjects(By.pkg(TARGET_PACKAGE))
                .take(60)
                .joinToString { "${it.resourceName}|${it.contentDescription}" }
            "Navigation item not found: nav_tab_$index ($russian / $english); nodes=$visibleNodes"
        }
        val bounds = item.visibleBounds
        check(bounds.width() > 0 && bounds.height() > 0) { "Navigation item is not visible: nav_tab_$index" }
        navigationCenters[index] = Point(bounds.centerX(), bounds.centerY())
    }

    private fun injectTap(point: Point) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val automation = instrumentation.uiAutomation
        val downTime = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(
            downTime,
            downTime,
            MotionEvent.ACTION_DOWN,
            point.x.toFloat(),
            point.y.toFloat(),
            0,
        ).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
        val up = MotionEvent.obtain(
            downTime,
            downTime + 16,
            MotionEvent.ACTION_UP,
            point.x.toFloat(),
            point.y.toFloat(),
            0,
        ).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
        try {
            check(automation.injectInputEvent(down, true)) { "Unable to inject navigation touch down" }
            check(automation.injectInputEvent(up, true)) { "Unable to inject navigation touch up" }
        } finally {
            down.recycle()
            up.recycle()
        }
    }
}
