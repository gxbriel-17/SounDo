package com.gxbriel.soundo.library

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Test

class PendingLibraryQueueTest {
    @Test fun latestActionWins() = runBlocking {
        val pending = PendingLibraryQueue()
        val gate = CompletableDeferred<Unit>()
        val results = mutableListOf<String>()
        pending.launch(this) { gate.await(); results += "old" }
        yield()
        pending.launch(this) { results += "new" }
        gate.complete(Unit)
        yield()
        assertEquals(listOf("new"), results)
        pending.cancel()
    }

    @Test fun changingLibraryCancelsPendingAction() = runBlocking {
        val pending = PendingLibraryQueue()
        val gate = CompletableDeferred<Unit>()
        val results = mutableListOf<String>()
        pending.launch(this) { gate.await(); results += "stale" }
        yield()
        pending.cancel()
        gate.complete(Unit)
        yield()
        assertEquals(emptyList<String>(), results)
    }
}
