package com.gxbriel.soundo.waveform

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WaveformDecodeCoverageTest {
    @Test fun acceptsCompleteAndShortAudio() {
        assertTrue(WaveformDecodeCoverage.isComplete(10_000_000, 110_250, 11_025))
        assertTrue(WaveformDecodeCoverage.isComplete(200_000, 2_205, 11_025))
    }

    @Test fun rejectsEmptyAndTruncatedAudio() {
        assertFalse(WaveformDecodeCoverage.isComplete(200_000, 0, 11_025))
        assertFalse(WaveformDecodeCoverage.isComplete(10_000_000, 22_050, 11_025))
        assertFalse(WaveformDecodeCoverage.isComplete(20_000, 1, 11_025))
        assertFalse(WaveformDecodeCoverage.isComplete(200_000, 1_000, 11_025))
        assertFalse(WaveformDecodeCoverage.isComplete(2_000_000, 110_250, 11_025))
    }
    @Test fun fragmentedDurationUsesTheFinalSampleTimestamp() {
        assertEquals(205_705_578L, waveformDecodeDurationUs(10_008_000L, 205_705_578L))
        assertEquals(10_008_000L, waveformDecodeDurationUs(10_008_000L, -1L))
        assertEquals(10_008_000L, waveformDecodeDurationUs(10_008_000L, 9_990_000L))
    }
}
