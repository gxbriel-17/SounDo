package com.gxbriel.soundo.backend

import com.gxbriel.soundo.search.SoundCloudMedia
import com.gxbriel.soundo.search.SoundCloudTranscoding
import com.gxbriel.soundo.search.SoundCloudTranscodingFormat
import java.net.SocketTimeoutException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class DownloadPerformancePolicyTest {
    @Test fun retriesHttp2ResetButNeverAccessDenial() {
        class StreamResetException : java.io.IOException("stream was reset: REFUSED_STREAM")
        assertTrue(HlsSegmentRetry.isTransient(StreamResetException()))
        assertFalse(HlsSegmentRetry.isTransient(HlsHttpException(403)))
        assertFalse(HlsSegmentRetry.isTransient(HlsHttpException(429)))
    }

    @Test fun retriesTransientSegmentOnceAndNeverRateLimits() {
        var attempts = 0
        val result = HlsSegmentRetry.execute(wait = {}) {
            if (++attempts == 1) throw SocketTimeoutException()
            42
        }
        assertEquals(42, result)
        assertEquals(2, attempts)
        attempts = 0
        try {
            HlsSegmentRetry.execute(wait = {}) { attempts++; throw HlsHttpException(429) }
            fail("Expected rate limit")
        } catch (_: HlsHttpException) { }
        assertEquals(1, attempts)
    }

    @Test fun progressIsThrottledButPhaseChangesAreImmediate() {
        var now = 0L
        val gate = ProgressEmissionGate { now }
        val progress = DownloadProgress("track", DownloadPhase.DOWNLOADING, 20)
        assertTrue(gate.shouldEmit(progress))
        now = 20
        assertFalse(gate.shouldEmit(progress.copy(percent = 21)))
        now = 250
        assertTrue(gate.shouldEmit(progress.copy(percent = 21)))
        assertTrue(gate.shouldEmit(progress.copy(phase = DownloadPhase.COMPLETED)))
    }

    @Test fun prefersProgressiveAtEqualQualityAndKeepsHigherQuality() {
        val progressive = SoundCloudTranscoding("https://example.test/p", format = SoundCloudTranscodingFormat("progressive", "audio/mpeg"))
        val hls = SoundCloudTranscoding("https://example.test/h", format = SoundCloudTranscodingFormat("hls", "audio/mp4"))
        assertEquals(progressive, SoundCloudTranscodingSelector.selectBest(SoundCloudMedia(listOf(hls, progressive))))
        val hq = hls.copy(quality = "hq")
        assertEquals(hq, SoundCloudTranscodingSelector.selectBest(SoundCloudMedia(listOf(hq, progressive))))
    }

    @Test fun alternateStreamsExcludeSelectedPreviewsAndDuplicates() {
        val selected = SoundCloudTranscoding("https://example.test/one")
        val alternate = SoundCloudTranscoding("https://example.test/two")
        val preview = SoundCloudTranscoding("https://example.test/preview/three")
        val media = SoundCloudMedia(listOf(selected, alternate, alternate, preview))
        assertEquals(listOf(alternate), SoundCloudTranscodingSelector.alternatives(media, selected, 180_000))
    }
}
