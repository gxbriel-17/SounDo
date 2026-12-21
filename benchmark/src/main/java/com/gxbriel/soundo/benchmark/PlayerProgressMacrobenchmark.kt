package com.gxbriel.soundo.benchmark

import android.app.KeyguardManager
import android.os.SystemClock
import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val TARGET_PACKAGE = "com.gxbriel.soundo.benchmark"
private const val DISABLE_AURORA_EXTRA = "com.gxbriel.soundo.benchmark.extra.DISABLE_AURORA"
private const val ACTION_PREPARE_BENCHMARK = "com.gxbriel.soundo.benchmark.action.PREPARE_PLAYER_BENCHMARK"
private const val ACTION_START_FIXTURE = "com.gxbriel.soundo.benchmark.action.START_PLAYER_FIXTURE"
private const val ACTION_CLEAR_FIXTURE = "com.gxbriel.soundo.benchmark.action.CLEAR_PLAYER_FIXTURE"
private const val ACTION_BEGIN_WINDOW = "com.gxbriel.soundo.benchmark.action.BEGIN_PLAYER_WINDOW"
private const val ACTION_END_WINDOW = "com.gxbriel.soundo.benchmark.action.END_PLAYER_WINDOW"
private const val UI_TIMEOUT_MS = 20_000L
private const val MEASURED_WINDOW_MS = 15_000L
private const val TRANSITION_WINDOW_MS = 1_200L
private const val ITERATIONS = 5

@RunWith(AndroidJUnit4::class)
class PlayerProgressMacrobenchmark {
    @get:Rule
    val benchmarkRule = MacrobenchmarkRule()

    private val device: UiDevice
        get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    private var originalStayAwakeSetting: String? = null

    @Before
    fun keepDisplayAwakeDuringBenchmark() {
        originalStayAwakeSetting = device.executeShellCommand(
            "settings get global stay_on_while_plugged_in",
        ).trim()
        device.executeShellCommand("settings put global stay_on_while_plugged_in 3")
    }

    @After
    fun clearBenchmarkFixture() {
        runCatching { sendAction(ACTION_CLEAR_FIXTURE) }
        runCatching {
            val setting = originalStayAwakeSetting
            if (setting.isNullOrBlank() || setting == "null") {
                device.executeShellCommand("settings delete global stay_on_while_plugged_in")
            } else {
                device.executeShellCommand("settings put global stay_on_while_plugged_in $setting")
            }
        }
    }

    @Test
    fun expandedPlayerProgressUpdatesWithSyntheticLocalAudio() = measurePlayerScenario(startExpanded = true) {
        val beginResult = sendAction(ACTION_BEGIN_WINDOW)
        check(beginResult.contains("result=1")) { "Could not begin app-process trace window: $beginResult" }
        try {
            SystemClock.sleep(MEASURED_WINDOW_MS)
        } finally {
            val endResult = sendAction(ACTION_END_WINDOW)
            check(endResult.contains("result=1")) { "Could not end app-process trace window: $endResult" }
        }
    }

    @Test
    fun miniToFullPlayerTransition() = measurePlayerScenario(startExpanded = false) {
        clickFixtureTitle()
        // Include the complete spring and settling frames; the assertion below is not a timing metric.
        SystemClock.sleep(TRANSITION_WINDOW_MS)
        check(findCollapseButton() != null) { "Expanded player did not become visible" }
    }

    @Test
    fun fullToMiniPlayerTransition() = measurePlayerScenario(startExpanded = true) {
        checkNotNull(findCollapseButton()) { "Expanded player collapse button missing" }.click()
        SystemClock.sleep(TRANSITION_WINDOW_MS)
        val collapsed = device.wait(Until.gone(By.desc("�������� �����")), UI_TIMEOUT_MS) &&
            device.wait(Until.gone(By.desc("Collapse player")), UI_TIMEOUT_MS)
        check(collapsed) { "Expanded player remained visible after collapse" }
        check(device.findObject(By.text(BenchmarkFixtureLabels.TITLE)) != null) {
            "Mini-player track title missing after collapse"
        }
    }

    private fun measurePlayerScenario(startExpanded: Boolean, measure: () -> Unit) = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = CompilationMode.Partial(BaselineProfileMode.Require),
        startupMode = StartupMode.WARM,
        iterations = ITERATIONS,
        setupBlock = {
            device.wakeUp()
            val keyguardManager = InstrumentationRegistry.getInstrumentation().targetContext
                .getSystemService(KeyguardManager::class.java)
            check(!keyguardManager.isKeyguardLocked) {
                "Unlock the selected test device manually before running the player benchmark"
            }
            pressHome()
            device.executeShellCommand("am force-stop $TARGET_PACKAGE")
            device.denyPersonalAudioAccess()
            device.executeShellCommand("pm revoke $TARGET_PACKAGE android.permission.POST_NOTIFICATIONS")
            device.executeShellCommand("pm set-permission-flags $TARGET_PACKAGE android.permission.POST_NOTIFICATIONS user-set user-fixed")
            val prepareResult = sendAction(ACTION_PREPARE_BENCHMARK)
            check(prepareResult.contains("result=1")) { "Could not prepare isolated benchmark permission state: $prepareResult" }
            val launchIntent = checkNotNull(
                InstrumentationRegistry.getInstrumentation().targetContext.packageManager
                    .getLaunchIntentForPackage(TARGET_PACKAGE),
            ) { "Benchmark app launch intent not found" }
            launchIntent.putExtra(DISABLE_AURORA_EXTRA, true)
            startActivityAndWait(launchIntent)
            val homeReady = device.wait(Until.hasObject(By.desc("Трек, исполнитель или ссылка")), UI_TIMEOUT_MS) ||
                device.wait(Until.hasObject(By.desc("Track, artist or link")), UI_TIMEOUT_MS)
            check(homeReady) { "SounDo home screen did not become ready after benchmark launch" }

            val startResult = sendAction(ACTION_START_FIXTURE)
            check(startResult.contains("result=1")) { "Synthetic player fixture failed to start: $startResult" }
            check(device.wait(Until.hasObject(By.text(BenchmarkFixtureLabels.TITLE)), UI_TIMEOUT_MS)) {
                "Synthetic track title was not published by the player"
            }
            if (startExpanded) {
                clickFixtureTitle()
                val expandedReady = device.wait(Until.hasObject(By.desc("Свернуть плеер")), UI_TIMEOUT_MS) ||
                    device.wait(Until.hasObject(By.desc("Collapse player")), UI_TIMEOUT_MS)
                check(expandedReady) { "Expanded player did not become visible in setup" }
            }
            // Settle the starting state outside the measured interval.
            SystemClock.sleep(TRANSITION_WINDOW_MS)
            check((findCollapseButton() != null) == startExpanded) {
                "Unexpected initial player presentation"
            }
        },
    ) {
        measure()
    }

    private fun clickFixtureTitle() {
        checkNotNull(device.findObject(By.text(BenchmarkFixtureLabels.TITLE))) {
            "Synthetic track title missing"
        }.click()
    }

    private fun findCollapseButton() = device.findObject(By.desc("Свернуть плеер"))
        ?: device.findObject(By.desc("Collapse player"))

    private fun sendAction(action: String): String = device.executeShellCommand(
        "am broadcast --receiver-foreground -n $TARGET_PACKAGE/com.gxbriel.soundo.benchmark.BenchmarkPlayerReceiver -a $action",
    )
}

private object BenchmarkFixtureLabels {
    const val TITLE = "SounDo benchmark fixture"
}
