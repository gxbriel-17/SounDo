package com.gxbriel.soundo.waveform

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class BoundedDecodeRunnerTest {
    @Test fun cancelledBlockingDecodeDoesNotCreateAnotherWorker() = runBlocking {
        val executor = ThreadPoolExecutor(0, 1, 30, TimeUnit.SECONDS, SynchronousQueue())
        val runner = BoundedDecodeRunner(executor)
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val cleanups = AtomicInteger()
        try {
            val first = launch(start = CoroutineStart.UNDISPATCHED) {
                runner.run<String>(onCancel = { cleanups.incrementAndGet() }) {
                    entered.countDown()
                    // Simulate native I/O that ignores thread interruption.
                    while (release.count > 0) {
                        try { release.await(1, TimeUnit.SECONDS) } catch (_: InterruptedException) { }
                    }
                    "old"
                }
            }
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            first.cancelAndJoin()
            assertTrue(cleanups.get() == 1)
            assertNull(runner.run { "new" })
            assertTrue(executor.poolSize <= 1)
        } finally {
            release.countDown()
            executor.shutdownNow()
            executor.awaitTermination(5, TimeUnit.SECONDS)
        }
    }
}
