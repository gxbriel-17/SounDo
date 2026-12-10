package com.gxbriel.soundo.backend

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class ConflatedProgressDispatcherTest {
    @Test
    fun `slow observer receives first and latest progress without one delivery per tick`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val observerStarted = CountDownLatch(1)
        val releaseObserver = CountDownLatch(1)
        val observed = java.util.Collections.synchronizedList(mutableListOf<Int>())
        val dispatcher = ConflatedProgressDispatcher(scope) { value: Int ->
            if (value == 1) {
                observerStarted.countDown()
                releaseObserver.await()
            }
            observed += value
        }

        dispatcher.emit(1)
        assertTrue(observerStarted.await(1, TimeUnit.SECONDS))
        (2..100).forEach(dispatcher::emit)
        releaseObserver.countDown()
        dispatcher.closeAndJoin()
        observed += 101 // Terminal state is published only after the buffered progress has drained.

        assertEquals(listOf(1, 100, 101), observed)
        scope.cancel()
    }
}
