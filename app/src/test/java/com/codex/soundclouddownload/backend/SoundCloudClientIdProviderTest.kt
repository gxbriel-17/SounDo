package com.gxbriel.soundo.backend

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.coroutines.runBlocking

class SoundCloudClientIdProviderTest {
    @Test
    fun `extracts only the public api client from hydration`() {
        val id = "a".repeat(32)
        val other = "b".repeat(32)
        val page = """<script>window.__sc_hydration = [
            {"hydratable":"user","data":{"id":"$other","description":"a ] bracket"}},
            {"hydratable":"apiClient","data":{"id":"$id","isExpiring":false}}
        ];</script>"""
        assertEquals(setOf(id), SoundCloudClientIdCandidates.fromHydration(page))
    }

    @Test
    fun `ignores malformed or invalid hydration`() {
        assertTrue(SoundCloudClientIdCandidates.fromHydration("window.__sc_hydration = [broken").isEmpty())
        assertTrue(SoundCloudClientIdCandidates.fromHydration(
            """window.__sc_hydration = [{"hydratable":"apiClient","data":{"id":"short"}}];"""
        ).isEmpty())
    }

    @Test
    fun `build config wins`() = runBlocking {
        val cache = FakeCache()
        val discovery = FakeDiscovery("discovered")
        val provider = SoundCloudClientIdProvider(
            cache = cache,
            discovery = discovery,
            buildConfigClientId = { "build-config-id" },
            nowMs = { 1000L },
        )

        val result = provider.getClientId()

        assertEquals("build-config-id", result)
        assertEquals("build-config-id", cache.savedValue)
        assertFalse(discovery.called)
    }

    @Test
    fun `cache wins when build config empty`() = runBlocking {
        val cache = FakeCache(CachedClientId("cached-id", 1000L))
        val discovery = FakeDiscovery("discovered")
        val provider = SoundCloudClientIdProvider(
            cache = cache,
            discovery = discovery,
            buildConfigClientId = { "" },
            nowMs = { 2000L },
        )

        val result = provider.getClientId()

        assertEquals("cached-id", result)
        assertTrue(discovery.called.not())
    }

    @Test
    fun `discovery is used when cache is missing`() = runBlocking {
        val cache = FakeCache()
        val discovery = FakeDiscovery("discovered-id")
        val provider = SoundCloudClientIdProvider(
            cache = cache,
            discovery = discovery,
            buildConfigClientId = { "" },
            nowMs = { 3000L },
        )

        val result = provider.getClientId()

        assertEquals("discovered-id", result)
        assertEquals("discovered-id", cache.savedValue)
        assertTrue(discovery.called)
    }

    @Test
    fun `missing discovery becomes no client id found`() = runBlocking {
        val cache = FakeCache()
        val discovery = FakeDiscovery { throw IllegalStateException("boom") }
        val provider = SoundCloudClientIdProvider(
            cache = cache,
            discovery = discovery,
            buildConfigClientId = { "" },
            nowMs = { 4000L },
        )

        try {
            provider.getClientId()
            throw AssertionError("Expected NoClientIdFound")
        } catch (error: ClientIdError.NoClientIdFound) {
            assertTrue(true)
        }
    }

    @Test
    fun `refreshClientId clears cache and discovers fresh id`() = runBlocking {
        val cache = FakeCache(CachedClientId("stale-client-id", 1000L))
        val discovery = FakeDiscovery("fresh-discovered-id")
        val provider = SoundCloudClientIdProvider(
            cache = cache,
            discovery = discovery,
            buildConfigClientId = { "" },
            nowMs = { 5000L },
        )

        val freshId = provider.refreshClientId()

        assertEquals("fresh-discovered-id", freshId)
        assertEquals("fresh-discovered-id", cache.savedValue)
        assertTrue(discovery.called)
    }
}

private class FakeCache(
    private var cached: CachedClientId? = null,
) : SoundCloudClientIdCache {
    var savedValue: String? = null

    override fun read(): CachedClientId? = cached

    override fun save(value: String, timestampMs: Long) {
        savedValue = value
        cached = CachedClientId(value, timestampMs)
    }

    override fun clear() {
        cached = null
    }
}

private class FakeDiscovery(
    private val valueProvider: () -> String,
) : SoundCloudClientIdDiscovery {
    var called = false

    constructor(value: String) : this({ value })

    override suspend fun discover(): String {
        called = true
        return valueProvider()
    }
}

