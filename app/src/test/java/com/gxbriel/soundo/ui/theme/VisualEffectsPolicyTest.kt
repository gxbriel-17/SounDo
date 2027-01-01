package com.gxbriel.soundo.ui.theme

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VisualEffectsPolicyTest {
    @Test
    fun `default policy enables all visual effects`() {
        val policy = VisualEffectsPolicy()
        assertFalse(policy.performanceMode)
        assertTrue(policy.animatedAuroraEnabled)
        assertTrue(policy.shimmerEnabled)
        assertTrue(policy.artworkAtmosphereEnabled)
    }

    @Test
    fun `performance mode disables decorative effects`() {
        val policy = VisualEffectsPolicy(performanceMode = true)
        assertTrue(policy.performanceMode)
        assertFalse(policy.animatedAuroraEnabled)
        assertFalse(policy.shimmerEnabled)
        assertFalse(policy.artworkAtmosphereEnabled)
    }
}
