package com.gxbriel.soundo.backend

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class PlaylistMetadataPrefetchRegistryTest {
    @Test
    fun `prefetch requires current active generation`() {
        assertTrue(canStartPlaylistPrefetch(2, 2, paused = false, cancelled = false))
        assertFalse(canStartPlaylistPrefetch(1, 2, paused = false, cancelled = false))
        assertFalse(canStartPlaylistPrefetch(2, 2, paused = true, cancelled = false))
        assertFalse(canStartPlaylistPrefetch(2, 2, paused = false, cancelled = true))
    }

    @Test
    fun `cancelled noncooperative worker cannot publish over replacement`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val registry = PlaylistMetadataPrefetchRegistry<String, String>(maxEntries = 4)
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val old = registry.startOrJoin(scope, "track", work = {
            withContext(NonCancellable) {
                started.complete(Unit)
                release.await()
            }
            "old"
        }, onSuccess = { throw AssertionError("stale callback") }, onFailure = {})
        started.await()
        registry.cancelAllAndClear()
        val replacement = registry.startOrJoin(scope, "track", work = { "new" }, onSuccess = {}, onFailure = {})
        replacement.join()
        release.complete(Unit)
        old.join()
        assertEquals("new", registry.cached("track"))
        scope.cancel()
    }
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

    @Test
    fun `new session cancellation clears stale cache and stops old prefetch`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val registry = PlaylistMetadataPrefetchRegistry<String, String>(maxEntries = 4)
        val started = CompletableDeferred<Unit>()
        val job = registry.startOrJoin(
            scope = scope,
            key = "old-session-track",
            work = { started.complete(Unit); CompletableDeferred<String>().await() },
            onSuccess = {},
            onFailure = {},
        )
        started.await()
        registry.cache("old-cache", "stale")

        registry.cancelAllAndClear()
        job.join()

        assertEquals(null, registry.cached("old-cache"))
        assertEquals(null, registry.inFlight("old-session-track"))
        assertFalse(job.isActive)
        scope.cancel()
    }

    @Test
    fun `current track wait is bounded and old worker stops before retry starts`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val registry = PlaylistMetadataPrefetchRegistry<String, String>(maxEntries = 4)
        val started = CompletableDeferred<Unit>()
        val activeWorkers = AtomicInteger()
        val oldJob = registry.startOrJoin(
            scope = scope,
            key = "track",
            work = {
                activeWorkers.incrementAndGet()
                started.complete(Unit)
                try { CompletableDeferred<String>().await() } finally { activeWorkers.decrementAndGet() }
            },
            onSuccess = {},
            onFailure = {},
        )
        started.await()

        val result = registry.awaitOrCancel("track", waitMs = 25, cancelWaitMs = 250)
        assertEquals(PrefetchAwaitResult.CANCELLED, result)
        oldJob.join()
        assertEquals(0, activeWorkers.get())

        val retry = registry.startOrJoin(
            scope = scope,
            key = "track",
            work = { activeWorkers.incrementAndGet(); try { "retry" } finally { activeWorkers.decrementAndGet() } },
            onSuccess = {},
            onFailure = { throw AssertionError("unexpected retry failure", it) },
        )
        retry.join()
        assertEquals("retry", registry.cached("track"))
        assertEquals(0, activeWorkers.get())
        scope.cancel()
    }

    @Test
    fun `cancelling worker retains slot until stopped and cannot publish late result`() = runBlocking {
        val registry = PlaylistMetadataPrefetchRegistry<String, String>(1)
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var published = false
        val worker = registry.startOrJoin(this, "track", work = {
            started.complete(Unit)
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { release.await() }
            "late"
        }, onSuccess = { published = true }, onFailure = { published = true })
        started.await()
        try {
            val result = registry.awaitOrCancel("track", waitMs = 10, cancelWaitMs = 20)
            assertEquals(PrefetchAwaitResult.STILL_RUNNING, result)
            assertSame(worker, registry.inFlight("track"))
            assertSame(worker, registry.startOrJoin(this, "track", { "duplicate" }, {}, {}))
        } finally {
            release.complete(Unit)
            worker.join()
        }
        assertFalse(published)
        assertEquals(null, registry.cached("track"))
        assertEquals(null, registry.inFlight("track"))
    }
}
