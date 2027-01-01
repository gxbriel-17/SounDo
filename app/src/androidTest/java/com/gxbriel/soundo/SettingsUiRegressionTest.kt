package com.gxbriel.soundo

import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import android.os.Build
import android.view.WindowInsetsController
import android.view.inspector.WindowInspector

class SettingsUiRegressionTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun performanceModeSwitchPersistsWithoutClosingSettings() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val original = runBlocking { SettingsRepository.performanceMode(context).first() }
        try {
            runBlocking { SettingsRepository.setPerformanceMode(context, false) }
            compose.onNodeWithTag("settings_button").performClick()
            val toggle = compose.onNodeWithTag("settings_performance_mode")
            toggle.performScrollTo().assertIsOff().performClick()
            compose.waitUntil(5000) { runBlocking { SettingsRepository.performanceMode(context).first() } }
            compose.waitForIdle()
            toggle.assertIsOn()
            toggle.performClick()
            compose.waitUntil(5000) { !runBlocking { SettingsRepository.performanceMode(context).first() } }
            compose.waitForIdle()
            toggle.assertIsOff()
        } finally {
            runBlocking { SettingsRepository.setPerformanceMode(context, original) }
        }
    }

    @Test fun openSettingsWindowUpdatesSystemIconContrastWithTheme() {
        if (Build.VERSION.SDK_INT < 30) return
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val originalTheme = runBlocking { SettingsRepository.theme(context).first() }
        try {
            compose.onNodeWithTag("settings_button").performClick()
            listOf(1 to true, 0 to false, 2 to true).forEach { (index, darkIcons) ->
                compose.onNodeWithTag("settings_theme_$index").performScrollTo().performClick()
                var windows = "not inspected"
                try {
                    compose.waitUntil(5000) {
                    windows = WindowInspector.getGlobalWindowViews().joinToString { view ->
                        "${view.javaClass.simpleName}:focus=${view.hasWindowFocus()},attached=${view.isAttachedToWindow},appearance=${view.windowInsetsController?.systemBarsAppearance}"
                    }
                    // Headless windows may be unfocused; both visible app windows must follow the theme.
                    val appearances = WindowInspector.getGlobalWindowViews()
                        .filter { it.isAttachedToWindow && it.visibility == android.view.View.VISIBLE }
                        .mapNotNull { it.windowInsetsController?.systemBarsAppearance }
                    appearances.isNotEmpty() && appearances.all { appearance ->
                        (appearance and WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS != 0) == darkIcons
                    }
                    }
                } catch (failure: Throwable) {
                    throw AssertionError("Theme index=$index, expected dark icons=$darkIcons; $windows", failure)
                }
            }
        } finally {
            runBlocking { SettingsRepository.setTheme(context, originalTheme) }
        }
    }

    @Test fun languageSwitchUpdatesRealResourcesAndStorageRemainsReachableAfterRecreation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val originalLanguage = runBlocking { SettingsRepository.language(context).first() }
        try {
            compose.onNodeWithTag("settings_button").performClick()
            compose.onNodeWithTag("settings_language_1").performScrollTo().performClick()
            waitForLanguage("en")
            compose.onNodeWithTag("settings_language_1").assertIsSelected()
            compose.onNodeWithTag("settings_storage_cleanup").performScrollTo().assertIsDisplayed().performClick()
            compose.onNodeWithText("Delete all downloaded music?").assertIsDisplayed()
            compose.onNodeWithText("Cancel").performClick()

            compose.onNodeWithTag("settings_language_0").performScrollTo().performClick()
            waitForLanguage("ru")
            compose.activityRule.scenario.recreate()
            waitForLanguage("ru")
            compose.onNodeWithTag("settings_language_0").performScrollTo().assertIsSelected()
            compose.onNodeWithTag("settings_storage_cleanup").performScrollTo().assertIsDisplayed()
            assertEquals("ru", runBlocking { SettingsRepository.language(context).first() })
        } finally {
            runBlocking { SettingsRepository.setLanguage(context, originalLanguage) }
        }
    }

    private fun waitForLanguage(language: String) {
        compose.waitUntil(15000) {
            runCatching { compose.activity.resources.configuration.locales[0].language == language }.getOrDefault(false)
        }
    }
}
