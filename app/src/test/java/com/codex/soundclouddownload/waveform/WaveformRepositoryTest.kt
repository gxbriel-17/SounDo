package com.gxbriel.soundo.waveform

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WaveformRepositoryTest {

    @Test
    fun parseValidWaveformJsonNormalizesAndDownsamples() {
        val samples = (0 until 1800).joinToString(",") { i ->
            if (i == 450) "140" else "${i % 50}"
        }
        val json = """{"width":1800,"height":140,"samples":[$samples]}"""

        val peaks = WaveformRepository.parseAndDownsampleWaveformJson(json, targetBars = 140)
        assertNotNull(peaks)
        assertEquals(140, peaks!!.size)
        assertTrue(peaks.all { it in 0f..1f })
        assertTrue("Max-preserving downsampling must preserve the 1.0 peak", peaks.any { it >= 0.99f })
    }

    @Test
    fun downsampleMaxPreservingKeepsSharpTransients() {
        val samples = FloatArray(400) { 0.1f }
        samples[123] = 0.95f

        val downsampled = WaveformRepository.downsampleMaxPreserving(samples, targetBars = 100)
        assertEquals(100, downsampled.size)
        assertTrue(downsampled.any { it >= 0.94f })
    }

    @Test
    fun invalidOrOversizeJsonReturnsNull() {
        assertNull(WaveformRepository.parseAndDownsampleWaveformJson(""))
        assertNull(WaveformRepository.parseAndDownsampleWaveformJson("{not json"))
        assertNull(WaveformRepository.parseAndDownsampleWaveformJson("""{"width":10,"height":100}"""))
        assertNull(WaveformRepository.parseAndDownsampleWaveformJson("""{"width":10,"height":100,"samples":[]}"""))
        assertNull(WaveformRepository.parseAndDownsampleWaveformJson("""{"width":10,"height":100,"samples":["bad"]}"""))

        val oversized = "x".repeat(600 * 1024)
        assertNull(WaveformRepository.parseAndDownsampleWaveformJson(oversized))
    }

    @Test
    fun validWaveformUrlRequiresHttps() {
        assertTrue(WaveformRepository.isValidWaveformUrl("https://wave.sndcdn.com/abc_m.json"))
        assertFalse(WaveformRepository.isValidWaveformUrl("http://wave.sndcdn.com/abc_m.json"))
        assertFalse(WaveformRepository.isValidWaveformUrl(""))
        assertFalse(WaveformRepository.isValidWaveformUrl(null))
    }

    @Test
    fun coldMemoryCacheReturnsNull() {
        WaveformRepository.clearMemoryCacheForTests()
        assertNull(WaveformRepository.getCachedSync("non_existent_track_id"))
    }
}
