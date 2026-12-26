package com.gxbriel.soundo.waveform

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WaveformGenerationPermitTest {
    @Test fun deadlineIncludesQueueAndDoesNotReleaseAnUnownedPermit() = runBlocking {
        val semaphore = Semaphore(1, acquiredPermits = 1)
        val result = withWaveformGenerationPermit(semaphore, 30) { "unexpected" }
        assertNull(result)
        assertEquals(0, semaphore.availablePermits)
        semaphore.release()
        assertEquals(1, semaphore.availablePermits)
    }

    @Test fun timeoutDuringDecodeReleasesPermit() = runBlocking {
        val semaphore = Semaphore(1)
        val entered = CompletableDeferred<Unit>()
        val result = withWaveformGenerationPermit(semaphore, 100) {
            entered.complete(Unit)
            awaitCancellation()
        }
        assertTrue(entered.isCompleted)
        assertNull(result)
        assertEquals(1, semaphore.availablePermits)
    }

    @Test fun callerCancellationReleasesPermit() = runBlocking {
        val semaphore = Semaphore(1)
        val entered = CompletableDeferred<Unit>()
        val work = async {
            withWaveformGenerationPermit(semaphore, 10_000) {
                entered.complete(Unit)
                awaitCancellation()
            }
        }
        withTimeout(5_000) { entered.await() }
        work.cancel()
        work.join()
        assertEquals(1, semaphore.availablePermits)
    }
}
