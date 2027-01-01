package com.gxbriel.soundo

import com.gxbriel.soundo.ui.theme.UiVisualProfile
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UiVisualProfileTest {
    @Test fun standardRetainsDecorativeEffects() {
        val profile = UiVisualProfile.fromPerformanceMode(false)
        assertTrue(profile.dynamicBackground)
        assertTrue(profile.artworkAtmosphere)
    }

    @Test fun performanceDisablesDecorativeEffects() {
        val profile = UiVisualProfile.fromPerformanceMode(true)
        assertFalse(profile.dynamicBackground)
        assertFalse(profile.artworkAtmosphere)
    }
}
