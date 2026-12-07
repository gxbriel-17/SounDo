package com.gxbriel.soundo.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtworkAtmospherePipelineTest {

    @Test
    fun `extractDominantPair returns null on empty or transparent pixels`() {
        assertNull(ArtworkAtmospherePipeline.extractDominantPair(IntArray(0)))
        assertNull(ArtworkAtmospherePipeline.extractDominantPair(intArrayOf(0x00FF0000, 0x1000FF00)))
    }

    @Test
    fun `extractDominantPair picks dominant saturated color over dark noise`() {
        val orange = (0xFF shl 24) or (255 shl 16) or (107 shl 8) or 44
        val darkNoise = (0xFF shl 24) or (10 shl 16) or (10 shl 8) or 12
        val pixels = IntArray(100) { idx -> if (idx < 70) darkNoise else orange }

        val pair = ArtworkAtmospherePipeline.extractDominantPair(pixels)
        assertNotNull(pair)
        val extracted = Color(pair!![0])
        assertTrue("Expected dominant red channel near orange, got ${extracted.red}", extracted.red > 0.8f)
        assertTrue("Expected dominant blue channel low, got ${extracted.blue}", extracted.blue < 0.3f)
    }

    @Test
    fun `clampAtmosphereTone enforces safe alpha bounds for dark and light themes`() {
        val brightWhite = Color(0xFFFFFFFF)
        val darkTone = ArtworkAtmospherePipeline.clampAtmosphereTone(brightWhite, isDarkTheme = true)
        assertEquals(0.42f, darkTone.alpha, 0.01f)
        assertTrue(darkTone.red <= 0.88f)

        val black = Color(0xFF000000)
        val lightTone = ArtworkAtmospherePipeline.clampAtmosphereTone(black, isDarkTheme = false)
        assertEquals(0.24f, lightTone.alpha, 0.01f)
        assertTrue(lightTone.red >= 0.25f)
    }
}
