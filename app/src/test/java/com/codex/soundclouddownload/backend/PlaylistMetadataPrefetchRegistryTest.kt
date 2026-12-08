package com.gxbriel.soundo.backend

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class PlaylistMetadataPrefetchRegistryTest {
    @Test
    fun `concurrent requests for same key share one worker and clear completed job`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val registry = PlaylistMetadataPrefetchRegistry<String, String>(maxEntries = 4)
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val executions = AtomicInteger()

        val first = registry.startOrJoin(
            scope = scope,
            key = "track",
            work = {
                executions.incrementAndGet()
                started.complete(Unit)
                release.await()
                "metadata"
            },
            onSuccess = {},
            onFailure = {},
        )
        started.await()
        val second = registry.startOrJoin(
            scope = scope,
            key = "track",
            work = { executions.incrementAndGet(); "duplicate" },
            onSuccess = {},
            onFailure = {},
        )

        assertSame(first, second)
        assertEquals(1, executions.get())
        release.complete(Unit)
        first.join()

        assertEquals("metadata", registry.cached("track"))
        assertEquals(null, registry.inFlight("track"))
        scope.cancel()
    }

    @Test
    fun `failed worker is removed so a later request can retry`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val registry = PlaylistMetadataPrefetchRegistry<String, String>(maxEntries = 4)

        var failureSeen = false
        val failed = registry.startOrJoin(
            scope = scope,
            key = "track",
            work = { error("fixture") },
            onSuccess = {},
            onFailure = { failureSeen = it.message == "fixture" },
        )
        failed.join()
        assertTrue(failureSeen)
        assertEquals(null, registry.inFlight("track"))

        var retryRan = false
        val retry = registry.startOrJoin(
            scope = scope,
            key = "track",
            work = { retryRan = true; "ok" },
            onSuccess = {},
            onFailure = { throw AssertionError("unexpected retry failure", it) },
        )
        retry.join()
        assertTrue(retryRan)
        assertEquals("ok", registry.cached("track"))
        scope.cancel()
    }

    @Test
    fun `cache stays within configured bound and uses LRU eviction`() {
        val registry = PlaylistMetadataPrefetchRegistry<Int, String>(maxEntries = 2)
        registry.cache(1, "one")
        registry.cache(2, "two")
        assertEquals("one", registry.cached(1)) // Make key 2 the least recently used entry.
        registry.cache(3, "three")

        assertEquals("one", registry.cached(1))
        assertEquals(null, registry.cached(2))
        assertEquals("three", registry.cached(3))
        assertFalse(registry.inFlight(1)?.isActive == true)
    }
}
