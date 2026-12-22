package com.gxbriel.soundo.backend

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.ConcurrentLinkedQueue

class OrderedDownloadWindowTest {
    @Test fun stalledFirstDownloadBoundsSchedulingAndPreservesOrder() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val started = ConcurrentLinkedQueue<Int>()
        val consumed = mutableListOf<Int>()
        val job = async {
            orderedDownloadWindow(
                count = 12,
                window = 3,
                fetch = { index ->
                    started.add(index)
                    if (index == 0) gate.await()
                    index
                },
                consume = { consumed.add(it) },
            )
        }
        try {
            withTimeout(5_000) { while (started.size < 3) delay(10) }
            delay(50)
            assertEquals(setOf(0, 1, 2), started.toSet())
            assertEquals(emptyList<Int>(), consumed)
        } finally {
            gate.complete(Unit)
        }
        job.await()
        assertEquals((0 until 12).toList(), consumed)
    }

    @Test fun failedDownloadCancelsOtherInFlightWork() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val stopped = CompletableDeferred<Unit>()
        val result = runCatching {
            orderedDownloadWindow<Int>(
                count = 4,
                window = 2,
                fetch = { index ->
                    if (index == 0) {
                        started.complete(Unit)
                        try { awaitCancellation() } finally { stopped.complete(Unit) }
                    } else {
                        started.await()
                        error("segment failed")
                    }
                },
                consume = { error("No incomplete output should be consumed") },
            )
        }
        assertTrue(result.isFailure)
        assertTrue(stopped.isCompleted)
    }
}
