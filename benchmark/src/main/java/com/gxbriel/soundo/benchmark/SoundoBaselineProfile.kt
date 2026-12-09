package com.gxbriel.soundo.benchmark

import androidx.benchmark.macro.junit4.BaselineProfileRule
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
private const val UI_TIMEOUT_MS = 5_000L

@RunWith(AndroidJUnit4::class)
class SoundoBaselineProfile {
    @get:Rule
    val baselineProfileRule = BaselineProfileRule()

    private val device: UiDevice
        get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    @Test
    fun startupAndPrimaryTabs() = baselineProfileRule.collect(
        packageName = TARGET_PACKAGE,
        includeInStartupProfile = true,
        profileBlock = {
            device.denyPersonalAudioAccess()
            pressHome()
            startActivityAndWait()
            device.waitForIdle(UI_TIMEOUT_MS)
            device.denyRuntimePermissionDialogsIfShown()
            check(device.wait(Until.hasObject(By.pkg(TARGET_PACKAGE)), UI_TIMEOUT_MS))
            clickNavigationItem(russian = "Библиотека", english = "Library")
            clickNavigationItem(russian = "Главная", english = "Home")
        },
    )

    private fun clickNavigationItem(russian: String, english: String) {
        val item: UiObject2? = listOf(
            By.desc(russian),
            By.text(russian),
            By.desc(english),
            By.text(english),
        ).firstNotNullOfOrNull { selector ->
            device.wait(Until.findObject(selector), UI_TIMEOUT_MS)
        }
        checkNotNull(item) { "Navigation item not found: $russian / $english" }.click()
        device.waitForIdle(UI_TIMEOUT_MS)
    }

}
