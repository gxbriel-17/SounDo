package com.gxbriel.soundo

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Rule
import org.junit.Test

class UiPolish361Test {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun proSheetKeepsCloseAndRestoreAvailable() {
        compose.onNodeWithTag("header_pro_button").performClick()
        compose.onNodeWithTag("pro_dialog").assertIsDisplayed()
        compose.onNodeWithTag("pro_close_button").assertIsDisplayed()
        compose.onNodeWithTag("pro_restore_button").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("pro_close_button").performClick()
    }
}
