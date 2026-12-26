package com.gxbriel.soundo.ui

import com.gxbriel.soundo.ui.components.PlayerDragEvent
import com.gxbriel.soundo.ui.components.PlayerDragEvents
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerDragEventsTest {
    @Test fun preservesStopBetweenCoalescedDeltas() = runBlocking {
        val events = PlayerDragEvents()
        events.delta(-10f)
        events.delta(-20f)
        events.stop(-500f)
        events.delta(4f)
        events.delta(6f)
        events.stop(100f)
        assertEquals(
            listOf(PlayerDragEvent.Delta(-30f), PlayerDragEvent.Stop(-500f),
                PlayerDragEvent.Delta(10f), PlayerDragEvent.Stop(100f)),
            events.receive(),
        )
    }

    @Test fun ignoresZeroAndNonFiniteDeltasAndSanitizesVelocity() = runBlocking {
        val events = PlayerDragEvents()
        events.delta(0f)
        events.delta(Float.NaN)
        events.delta(Float.POSITIVE_INFINITY)
        events.delta(-12f)
        events.stop(Float.NaN)
        assertEquals(
            listOf(PlayerDragEvent.Delta(-12f), PlayerDragEvent.Stop(0f)),
            events.receive(),
        )
    }

    @Test fun coalescesMixedSignDeltasWithoutDroppingDisplacement() = runBlocking {
        val events = PlayerDragEvents()
        events.delta(-15f)
        events.delta(5f)
        events.delta(-2.5f)
        assertEquals(
            listOf(PlayerDragEvent.Delta(-12.5f)),
            events.receive(),
        )
    }
}
