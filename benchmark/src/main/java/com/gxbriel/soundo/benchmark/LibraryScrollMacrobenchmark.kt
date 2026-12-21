package com.gxbriel.soundo.benchmark

import android.app.KeyguardManager
import android.os.SystemClock
import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val PACKAGE = "com.gxbriel.soundo.benchmark"
private const val RECEIVER = "$PACKAGE/com.gxbriel.soundo.benchmark.BenchmarkPlayerReceiver"
private const val ACTION_PREFIX = "com.gxbriel.soundo.benchmark.action."
private const val FIXTURE_LABEL = "SounDo scroll fixture"
private const val TIMEOUT_MS = 20_000L

/** Process-cold and warmed library flings, using only benchmark-private files and Room rows. */
@RunWith(AndroidJUnit4::class)
class LibraryScrollMacrobenchmark {
    @get:Rule
    val benchmarkRule = MacrobenchmarkRule()

    private val device: UiDevice
        get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    private var startedPlayback = false

    @After
    fun cleanup() {
        if (startedPlayback) {
            check(sendAction("CLEAR_PLAYER_FIXTURE").contains("result=1"))
            startedPlayback = false
        }
        check(sendAction("CLEAR_LIBRARY_FIXTURE").contains("result=1"))
    }

    @Test
    fun coldLibraryFirstFlings() = measureLibrary(warm = false, playback = false)

    @Test
    fun warmLibraryFlings() = measureLibrary(warm = true, playback = false)

    @Test
    fun warmLibraryFlingsDuringPlayback() = measureLibrary(warm = true, playback = true)

    private fun measureLibrary(warm: Boolean, playback: Boolean) = benchmarkRule.measureRepeated(
        packageName = PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = CompilationMode.Partial(BaselineProfileMode.Require),
        startupMode = StartupMode.WARM,
        iterations = 5,
        setupBlock = {
            device.wakeUp()
            val keyguard = InstrumentationRegistry.getInstrumentation().targetContext
                .getSystemService(KeyguardManager::class.java)
            check(!keyguard.isKeyguardLocked) { "Unlock the benchmark device first" }
            pressHome()
            check(sendAction("PREPARE_LIBRARY_FIXTURE").contains("result=1")) {
                "Could not prepare isolated library fixture"
            }
            device.executeShellCommand("am force-stop $PACKAGE")
            val intent = checkNotNull(
                InstrumentationRegistry.getInstrumentation().targetContext.packageManager
                    .getLaunchIntentForPackage(PACKAGE),
            )
            intent.putExtra("com.gxbriel.soundo.benchmark.extra.DISABLE_AURORA", true)
            startActivityAndWait(intent)
            val libraryTab = device.wait(Until.findObject(By.res("nav_tab_1")), TIMEOUT_MS)
                ?: device.findObject(By.desc("Библиотека"))
                ?: device.findObject(By.text("Библиотека"))
                ?: device.findObject(By.desc("Library"))
                ?: device.findObject(By.text("Library"))
            checkNotNull(libraryTab) { "Library navigation tab not found" }.click()
            check(device.wait(Until.hasObject(By.textContains(FIXTURE_LABEL)), TIMEOUT_MS)) {
                "Synthetic library rows did not appear"
            }
            if (playback) {
                check(sendAction("START_PLAYER_FIXTURE").contains("result=1"))
                startedPlayback = true
            }
            if (warm) {
                flingLibrary()
                SystemClock.sleep(500)
            }
        },
    ) {
        flingLibrary()
        SystemClock.sleep(500)
    }

    private fun flingLibrary() {
        val list = device.findObjects(By.scrollable(true))
            .filter { it.applicationPackage == PACKAGE }
            .maxByOrNull { it.visibleBounds.height() }
        val bounds = checkNotNull(list) { "Scrollable library not found" }.visibleBounds
        check(bounds.height() > 100 && bounds.width() > 50)
        val x = bounds.centerX()
        val top = bounds.top + bounds.height() / 5
        val bottom = bounds.bottom - bounds.height() / 5
        repeat(2) {
            check(device.swipe(x, bottom, x, top, 20))
            SystemClock.sleep(350)
        }
        repeat(2) {
            check(device.swipe(x, top, x, bottom, 20))
            SystemClock.sleep(350)
        }
    }

    private fun sendAction(action: String): String = device.executeShellCommand(
        "am broadcast --receiver-foreground -n $RECEIVER -a $ACTION_PREFIX$action",
    )
}
