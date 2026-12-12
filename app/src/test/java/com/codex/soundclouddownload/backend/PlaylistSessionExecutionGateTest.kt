package com.gxbriel.soundo.backend

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class PlaylistSessionExecutionGateTest {
    @Test
    fun `second run waits until cancelled first run cleanup has fully exited`() = runBlocking {
        val gate = PlaylistSessionExecutionGate()
        val activeRuns = AtomicInteger()
        val maxActiveRuns = AtomicInteger()
        val firstStarted = CompletableDeferred<Unit>()
        val firstCleanupStarted = CompletableDeferred<Unit>()
        val allowFirstCleanupToExit = CompletableDeferred<Unit>()
        val secondStarted = CompletableDeferred<Unit>()

        val first = launch {
            gate.runExclusive {
                val active = activeRuns.incrementAndGet()
                maxActiveRuns.updateAndGet { maxOf(it, active) }
                firstStarted.complete(Unit)
                try {
                    awaitCancellation()
                } finally {
                    withContext(NonCancellable) {
                        firstCleanupStarted.complete(Unit)
                        allowFirstCleanupToExit.await()
                        activeRuns.decrementAndGet()
                    }
                }
            }
        }
        firstStarted.await()

        val second = async {
            gate.runExclusive {
                secondStarted.complete(Unit)
                val active = activeRuns.incrementAndGet()
                maxActiveRuns.updateAndGet { maxOf(it, active) }
                try { "restarted" } finally { activeRuns.decrementAndGet() }
            }
        }

        assertFalse("second run must not overlap the first", secondStarted.isCompleted)
        assertEquals(1, activeRuns.get())
        first.cancel()
        firstCleanupStarted.await()
        assertFalse("second run must wait for cancellation cleanup", secondStarted.isCompleted)
        assertEquals(1, activeRuns.get())

        allowFirstCleanupToExit.complete(Unit)
        first.cancelAndJoin()
        assertEquals("restarted", second.await())
        assertTrue(secondStarted.isCompleted)
        assertEquals(1, maxActiveRuns.get())
        assertEquals(0, activeRuns.get())
    }
}
