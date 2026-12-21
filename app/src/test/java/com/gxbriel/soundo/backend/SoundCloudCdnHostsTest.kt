package com.gxbriel.soundo.backend

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

class SoundCloudCdnHostsTest {
    @Test fun concurrentFailuresShareOneDirectProbe() = runBlocking {
        val routes = SoundCloudCdnRoutePolicy()
        val calls = AtomicInteger()
        val url = "https://cf-hls-media.sndcdn.com/segment"
        (0 until 8).map {
            async {
                runCatching {
                    routes.directAttempt<String>(url, { true }) {
                        calls.incrementAndGet()
                        delay(30)
                        throw IOException("network")
                    }
                }
            }
        }.awaitAll()
        assertTrue(calls.get() == 1)
        assertFalse(routes.shouldTryDirect(url, true))
        routes.networkChanged("new-network")
        assertTrue(routes.shouldTryDirect(url, true))
    }

    @Test fun acceptsHttpsMediaHosts() {
        assertTrue(SoundCloudCdnHosts.allowsDirectFastPath("https://playback.media-streaming.soundcloud.cloud/track/playlist.m3u8"))
        assertTrue(SoundCloudCdnHosts.allowsDirectFastPath("https://cf-hls-media.sndcdn.com/segment?token=example"))
    }

    @Test fun rejectsOtherHostsAndInsecureOrMalformedUrls() {
        listOf(
            "https://soundcloud.com/track",
            "https://cf-hls-media.sndcdn.com.example.org/segment",
            "https://sndcdn.com@example.org/segment",
            "https://user@cf-hls-media.sndcdn.com/segment",
            "https://cf-hls-media.sndcdn.com:8443/segment",
            "http://cf-hls-media.sndcdn.com/segment",
            "not a url",
        ).forEach { assertFalse(it, SoundCloudCdnHosts.allowsDirectFastPath(it)) }
    }

    @Test fun cooldownIsPerHostAndExpires() {
        var now = 1_000L
        val routes = SoundCloudCdnRoutePolicy { now }
        val manifest = "https://playback.media-streaming.soundcloud.cloud/playlist.m3u8"
        val segment = "https://cf-hls-media.sndcdn.com/segment"
        assertTrue(routes.shouldTryDirect(manifest, true))
        routes.recordFailure(manifest)
        assertFalse(routes.shouldTryDirect(manifest, true))
        assertTrue(routes.shouldTryDirect(segment, true))
        assertFalse(routes.shouldTryDirect(segment, false))
        now += 600_000L
        assertTrue(routes.shouldTryDirect(manifest, true))
    }

}
