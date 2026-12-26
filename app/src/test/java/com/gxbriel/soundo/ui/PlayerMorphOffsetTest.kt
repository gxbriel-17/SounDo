package com.gxbriel.soundo.ui

import androidx.compose.runtime.MonotonicFrameClock
import com.gxbriel.soundo.ui.components.PlayerMorphOffset
import com.gxbriel.soundo.ui.components.PlayerSettleGeneration
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerMorphOffsetTest {
    private class TestFrameClock : MonotonicFrameClock {
        private val frames = Channel<Long>(Channel.UNLIMITED)
        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R = onFrame(frames.receive())
        fun sendFrame(timeNanos: Long) { frames.trySend(timeNanos) }
    }

    @Test fun dragOffsetChangesImmediatelyAndKeepsReversal() {
        val offset = PlayerMorphOffset(500f)
        offset.drag(-8f, 0f, 500f)
        assertEquals(492f, offset.value, 0f)
        offset.drag(-12f, 0f, 500f)
        offset.drag(5f, 0f, 500f)
        assertEquals(485f, offset.value, 0f)
    }

    @Test fun dragOffsetPreservesOverdragResistanceAndAnchors() {
        val offset = PlayerMorphOffset(10f)
        offset.drag(-50f, 0f, 500f)
        assertEquals(-10f, offset.value, 0f)
        offset.drag(1000f, 0f, 500f)
        assertEquals(500f, offset.value, 0f)
    }

    @Test fun dragCancelsActiveSettleAndNextSettleCompletes() = runBlocking {
        val offset = PlayerMorphOffset(500f)
        val clock = TestFrameClock()
        withContext(clock) {
            val framePump = launch {
                var frame = 0L
                while (true) {
                    delay(16)
                    frame += 16_000_000L
                    clock.sendFrame(frame)
                }
            }
            try {
                val oldSettle = launch(start = CoroutineStart.UNDISPATCHED) { offset.settle(0f) }
                delay(20)
                assertEquals(true, offset.isRunning)
                offset.drag(-20f, 0f, 500f)
                oldSettle.join()
                assertTrue(oldSettle.isCancelled)
                assertEquals(false, offset.isRunning)
                assertEquals(480f, offset.value, 0f)

                val nextSettle = launch { offset.settle(0f) }
                nextSettle.join()
                assertEquals(0f, offset.value, 0f)
                assertEquals(false, offset.isRunning)
            } finally {
                framePump.cancelAndJoin()
            }
        }
    }

    @Test fun interruptedSettleCannotClearNewDrag() = runBlocking {
        val generations = PlayerSettleGeneration()
        val old = generations.next()
        var dragging = true
        val settle = launch(start = CoroutineStart.UNDISPATCHED) {
            try { awaitCancellation() } finally {
                if (generations.isCurrent(old)) dragging = false
            }
        }
        generations.next()
        settle.cancel()
        settle.join()
        assertTrue(dragging)
        assertFalse(generations.isCurrent(old))
    }

}
