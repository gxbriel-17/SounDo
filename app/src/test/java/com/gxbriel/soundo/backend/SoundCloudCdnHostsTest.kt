package com.gxbriel.soundo.backend

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundCloudCdnHostsTest {
    @Test fun acceptsHttpsMediaHosts() {
        assertTrue(SoundCloudCdnHosts.allowsDirectFastPath("https://playback.media-streaming.soundcloud.cloud/track/playlist.m3u8"))
        assertTrue(SoundCloudCdnHosts.allowsDirectFastPath("https://cf-hls-media.sndcdn.com/segment?token=example"))
    }

    @Test fun rejectsOtherHostsAndInsecureOrMalformedUrls() {
        listOf(
            "https://soundcloud.com/track",
            "https://cf-hls-media.sndcdn.com.example.org/segment",
            "https://sndcdn.com@example.org/segment",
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

    @Test fun retriesNetworkAndForbiddenErrorsOnly() {
        val routes = SoundCloudCdnRoutePolicy()
        assertTrue(routes.shouldFallback(null))
        assertTrue(routes.shouldFallback(403))
        assertFalse(routes.shouldFallback(404))
        assertFalse(routes.shouldFallback(429))
    }
}
