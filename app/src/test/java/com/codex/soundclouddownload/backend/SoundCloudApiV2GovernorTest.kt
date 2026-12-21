package com.gxbriel.soundo.backend

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class SoundCloudApiV2GovernorTest {

    @Test
    fun `diagnostic host strips request paths and authorization parameters`() {
        assertEquals(
            "api-v2.soundcloud.com",
            SoundCloudApiV2RequestGovernor.diagnosticHost("https://api-v2.soundcloud.com/media/123?track_authorization=secret"),
        )
        assertEquals("unknown", SoundCloudApiV2RequestGovernor.diagnosticHost("secret?token=value"))
    }

    @Test
    fun `non api-v2 host bypasses rate limiting`() = runBlocking {
        var clock = 1000L
        val governor = SoundCloudApiV2RequestGovernor(
            clock = { clock },
        )

        var executed = 0
        repeat(10) {
            governor.execute("https://cf-hls-media.sndcdn.com/stream/segment_$it.ts") {
                executed++
            }
        }

        assertEquals(10, executed)
        // Check that governor state is still full burst capacity because CDN didn't consume tokens
        assertEquals(5.0, governor.getAvailableTokens(), 0.01)
    }

    @Test
    fun `burst capacity allows up to 5 rapid requests`() = runBlocking {
        var clock = 1000L
        val governor = SoundCloudApiV2RequestGovernor(
            clock = { clock },
        )

        var executed = 0
        repeat(5) {
            governor.execute("https://api-v2.soundcloud.com/tracks/123$it") {
                executed++
            }
        }

        assertEquals(5, executed)
        assertEquals(0.0, governor.getAvailableTokens(), 0.01)
    }

    @Test
    fun `token bucket refills based on monotonic clock`() = runBlocking {
        var clock = 1000L
        val governor = SoundCloudApiV2RequestGovernor(
            clock = { clock },
        )

        // Consume 5 tokens
        repeat(5) {
            governor.execute("https://api-v2.soundcloud.com/tracks/123$it") {}
        }
        assertEquals(0.0, governor.getAvailableTokens(), 0.01)

        // Advance clock by 4000ms -> should refill 2 tokens (2000ms each)
        clock += 4000L
        assertEquals(2.0, governor.getAvailableTokens(), 0.01)
    }

    @Test
    fun `http 429 triggers cooldown and conservative refill rate`() = runBlocking {
        var clock = 1000L
        val governor = SoundCloudApiV2RequestGovernor(
            clock = { clock },
        )

        governor.onHttp429("45") // Retry-After: 45 seconds

        assertTrue(governor.isRateLimited())
        assertTrue(governor.remainingCooldownMs in 40_000L..50_000L)
        assertEquals(3000L, governor.getRefillIntervalMs())
    }

    @Test
    fun `http 429 exponential backoff fallback on consecutive 429s`() = runBlocking {
        var clock = 1000L
        val governor = SoundCloudApiV2RequestGovernor(
            clock = { clock },
        )

        // First 429 without header: ~60s (with +/-10% jitter: 54s - 66s)
        governor.onHttp429(null)
        val firstCooldown = governor.remainingCooldownMs
        assertTrue("firstCooldown was $firstCooldown", firstCooldown in 53_000L..67_000L)

        // Second 429: ~120s (108s - 132s)
        governor.onHttp429(null)
        val secondCooldown = governor.remainingCooldownMs
        assertTrue("secondCooldown was $secondCooldown", secondCooldown in 107_000L..133_000L)

        // Third 429: ~300s (270s - 330s)
        governor.onHttp429(null)
        val thirdCooldown = governor.remainingCooldownMs
        assertTrue("thirdCooldown was $thirdCooldown", thirdCooldown in 269_000L..331_000L)
    }

    @Test
    fun `anti-starvation policy serves background after 5 consecutive interactive grants`() = runBlocking {
        var clock = 1000L
        val governor = SoundCloudApiV2RequestGovernor(
            clock = { clock },
        )

        // Perform 5 interactive requests
        repeat(5) {
            governor.execute("https://api-v2.soundcloud.com/search?q=test$it", SoundCloudRequestPriority.INTERACTIVE) {}
        }

        // 6th request is background
        var backgroundExecuted = false
        clock += 2000L
        governor.execute("https://api-v2.soundcloud.com/tracks/123", SoundCloudRequestPriority.BACKGROUND) {
            backgroundExecuted = true
        }

        assertTrue(backgroundExecuted)
    }

    @Test
    fun `single-flight client_id refresh mutex prevents duplicate discoveries`() = runBlocking {
        val discoveryCount = AtomicInteger(0)
        val discovery = object : SoundCloudClientIdDiscovery {
            override suspend fun discover(): String {
                discoveryCount.incrementAndGet()
                delay(50) // simulate network work
                return "discovered-id"
            }
        }

        val cache = object : SoundCloudClientIdCache {
            private var cached: CachedClientId? = null
            override fun read(): CachedClientId? = cached
            override fun save(value: String, timestampMs: Long) {
                cached = CachedClientId(value, timestampMs)
            }
            override fun clear() {
                cached = null
            }
        }

        val provider = SoundCloudClientIdProvider(
            cache = cache,
            discovery = discovery,
            buildConfigClientId = { "" },
            nowMs = { 1000L },
        )

        // Launch 10 concurrent refreshes
        val results = (1..10).map {
            async { provider.refreshClientId() }
        }.awaitAll()

        assertEquals(1, discoveryCount.get())
        results.forEach { assertEquals("discovered-id", it) }
    }
}
