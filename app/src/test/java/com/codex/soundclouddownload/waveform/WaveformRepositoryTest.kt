package com.gxbriel.soundo.waveform

import org.junit.Assert.assertFalse
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import java.util.concurrent.atomic.AtomicInteger

class WaveformRepositoryTest {
    @Test
    fun acceptsOnlyHttpsSoundCloudJsonWaveformEndpoints() {
        assertTrue(WaveformRepository.isAllowedUrl("https://wave.sndcdn.com/abc_m.json"))
        assertTrue(WaveformRepository.isAllowedUrl("https://wis.sndcdn.com/abc_m.json?token=value"))
        assertFalse(WaveformRepository.isAllowedUrl("http://wave.sndcdn.com/abc_m.json"))
        assertFalse(WaveformRepository.isAllowedUrl("https://example.com/abc_m.json"))
        assertFalse(WaveformRepository.isAllowedUrl("https://wave.sndcdn.com/abc.png"))
        assertFalse(WaveformRepository.isAllowedUrl("https://wave.sndcdn.com.evil.example/abc.json"))
        assertFalse(WaveformRepository.isAllowedUrl("file:///tmp/abc.json"))
    }

    @Test
    fun coalescesConcurrentFetchesAndReturnsDefensiveCopies() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val calls = AtomicInteger()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val cache = WaveformSessionCache(4, { _, _ ->
            calls.incrementAndGet()
            started.complete(Unit)
            release.await()
            floatArrayOf(0.2f, 0.8f)
        }, scope)

        val first = async { cache.get("track", "url", 24) }
        withTimeout(1_000) { started.await() }
        val second = async { cache.get("track", "url", 24) }
        yield()
        release.complete(Unit)

        val firstPeaks = first.await()!!
        val secondPeaks = second.await()!!
        assertEquals(1, calls.get())
        assertArrayEquals(floatArrayOf(0.2f, 0.8f), firstPeaks, 0f)
        assertArrayEquals(floatArrayOf(0.2f, 0.8f), cache.peek("track")!!, 0f)
        firstPeaks[0] = 1f
        assertArrayEquals(floatArrayOf(0.2f, 0.8f), cache.get("track", "url", 24)!!, 0f)
        assertArrayEquals(floatArrayOf(0.2f, 0.8f), secondPeaks, 0f)
        scope.cancel()
    }

    @Test
    fun memoryCacheEvictsLeastRecentlyUsedEntry() = runBlocking {
        val calls = AtomicInteger()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val cache = WaveformSessionCache(2, { url, _ ->
            calls.incrementAndGet()
            floatArrayOf(url.length.toFloat())
        }, scope)

        cache.get("a", "a", 24)
        cache.get("b", "bb", 24)
        cache.get("a", "a", 24) // Refresh a's recency.
        cache.get("c", "ccc", 24) // Evicts b.
        cache.get("a", "a", 24)
        cache.get("b", "bb", 24)

        assertEquals(4, calls.get())
        scope.cancel()
    }

    @Test
    fun cancelledNonCooperativeFetchCannotReplaceNewerCacheEntry() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val cache = WaveformSessionCache(2, { url, _ ->
            if (url == "old") {
                started.complete(Unit)
                kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { release.await() }
                floatArrayOf(0.1f)
            } else floatArrayOf(0.9f)
        }, scope)
        try {
            val waiter = async { cache.get("track", "old", 24) }
            withTimeout(2_000) { started.await() }
            val oldFetch = scope.coroutineContext[kotlinx.coroutines.Job]!!.children.single()
            waiter.cancel()
            waiter.join()
            cache.get("track", "new", 24)
            release.complete(Unit)
            withTimeout(2_000) { oldFetch.join() }
            assertArrayEquals(floatArrayOf(0.9f), cache.peek("track")!!, 0f)
        } finally {
            release.complete(Unit)
            scope.cancel()
        }
    }

    @Test
    fun cancellingLastWaiterCancelsStaleRequest() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val cancelled = CompletableDeferred<Unit>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val cache = WaveformSessionCache(2, { _, _ ->
            started.complete(Unit)
            try {
                CompletableDeferred<FloatArray?>().await()
            } catch (cancel: CancellationException) {
                cancelled.complete(Unit)
                throw cancel
            }
        }, scope)

        val waiter = async { cache.get("track", "url", 24) }
        withTimeout(1_000) { started.await() }
        waiter.cancel()
        withTimeout(1_000) { cancelled.await() }
        scope.cancel()
    }
}
