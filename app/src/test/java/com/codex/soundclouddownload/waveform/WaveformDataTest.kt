package com.gxbriel.soundo.waveform

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WaveformDataTest {
    @Test
    fun parsesAndNormalizesSamplesWithMaxPreservingBuckets() {
        val parsed = WaveformData.parse("""{"height":10,"samples":[0,1,2,3,4,5,6,7,8,10]}""", 24)

        assertEquals(24, parsed?.size)
        assertEquals(1f, parsed?.maxOrNull())
        assertTrue(parsed!!.all { it in 0f..1f })
    }

    @Test
    fun keepsTransientPeaksWhenDownsampling() {
        val source = FloatArray(240) { if (it == 55) 0.96f else 0.1f }
        val reduced = WaveformData.resampleMax(source, 24)

        assertEquals(0.96f, reduced?.maxOrNull())
    }

    @Test
    fun rejectsMalformedNegativeAndOversizePayloads() {
        assertNull(WaveformData.parse("not-json"))
        assertNull(WaveformData.parse("""{"height":1,"samples":[1,-1]}"""))
        assertNull(WaveformData.parse("x".repeat(WaveformData.MAX_JSON_BYTES + 1)))
    }

    @Test
    fun rejectsUnboundedSampleArraysAndInvalidTargetSize() {
        assertNull(WaveformData.resampleMax(FloatArray(32_769), 144))
        assertNull(WaveformData.resampleMax(floatArrayOf(1f), 1))
        assertEquals(0.8f, WaveformData.resampleMax(floatArrayOf(0.2f, 0.8f), 24)!!.maxOrNull())
    }
}
