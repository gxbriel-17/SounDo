package com.gxbriel.soundo.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class SoundoPlayerSeekMathTest {

    @Test
    fun `computeSeekRatio clamps to 0f and 1f and handles invalid width or offset`() {
        assertEquals(0f, computeSeekRatio(-20f, 200), 0.0001f)
        assertEquals(0.5f, computeSeekRatio(100f, 200), 0.0001f)
        assertEquals(1f, computeSeekRatio(250f, 200), 0.0001f)
        assertEquals(0f, computeSeekRatio(100f, 0), 0.0001f)
        assertEquals(0f, computeSeekRatio(100f, -10), 0.0001f)
        assertEquals(0f, computeSeekRatio(Float.NaN, 200), 0.0001f)
        assertEquals(0f, computeSeekRatio(Float.POSITIVE_INFINITY, 200), 0.0001f)
    }

    @Test
    fun `computeSeekPositionMs converts ratio to ms and guards invalid inputs`() {
        assertEquals(0L, computeSeekPositionMs(0f, 180_000L))
        assertEquals(90_000L, computeSeekPositionMs(0.5f, 180_000L))
        assertEquals(180_000L, computeSeekPositionMs(1f, 180_000L))
        assertEquals(0L, computeSeekPositionMs(-0.2f, 180_000L))
        assertEquals(180_000L, computeSeekPositionMs(1.5f, 180_000L))
        assertEquals(0L, computeSeekPositionMs(0.5f, 0L))
        assertEquals(0L, computeSeekPositionMs(0.5f, -5_000L))
        assertEquals(0L, computeSeekPositionMs(Float.NaN, 180_000L))
    }
}
