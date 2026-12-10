package com.gxbriel.soundo.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerProgressProjectionTest {
    @Test
    fun `pending seek target is shown until player position catches up`() {
        assertEquals(
            PlayerPositionProjection(positionMs = 10_000L, pendingTargetMs = 10_000L),
            projectPlayerPosition(1_500L, 10_000L, 2_000L, 1_000L),
        )
        assertEquals(
            PlayerPositionProjection(positionMs = 9_500L, pendingTargetMs = -1L),
            projectPlayerPosition(9_500L, 10_000L, 2_000L, 1_000L),
        )
    }

    @Test
    fun `expired seek target is discarded and raw position is clamped`() {
        assertEquals(
            PlayerPositionProjection(positionMs = 0L, pendingTargetMs = -1L),
            projectPlayerPosition(-10L, 10_000L, 2_000L, 2_000L),
        )
        assertEquals(
            PlayerPositionProjection(positionMs = 5_000L, pendingTargetMs = -1L),
            projectPlayerPosition(5_000L, -1L, 2_000L, 1_000L),
        )
    }
}
