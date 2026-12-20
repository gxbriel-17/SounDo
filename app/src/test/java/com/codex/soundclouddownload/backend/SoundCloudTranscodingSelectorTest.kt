package com.gxbriel.soundo.backend

import com.gxbriel.soundo.search.SoundCloudMedia
import com.gxbriel.soundo.search.SoundCloudSearchTrack
import com.gxbriel.soundo.search.SoundCloudTranscoding
import com.gxbriel.soundo.search.SoundCloudTranscodingFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundCloudTranscodingSelectorTest {
    private fun stream(protocol: String, url: String) = SoundCloudTranscoding(
        url = url, format = SoundCloudTranscodingFormat(protocol, "audio/mp4")
    )

    @Test fun `only supported encrypted HLS is offered and dispatched as HLS`() {
        val encrypted = stream("cbc-encrypted-hls", "encrypted")
        val unsupported = stream("ctr-encrypted-hls", "unsupported")
        val clear = stream("hls", "clear")
        assertEquals(clear, SoundCloudTranscodingSelector.selectBest(SoundCloudMedia(listOf(encrypted, clear))))
        assertEquals(encrypted, SoundCloudTranscodingSelector.selectBest(SoundCloudMedia(listOf(encrypted))))
        assertTrue(SoundCloudTranscodingSelector.isHls(encrypted))
        assertNull(SoundCloudTranscodingSelector.selectBest(SoundCloudMedia(listOf(unsupported))))
        assertNull(SoundCloudTranscodingSelector.selectMatching(SoundCloudMedia(listOf(unsupported, clear)), "unsupported"))
        val track = SoundCloudSearchTrack(
            id = "test", title = "test", canonicalUrl = "https://soundcloud.com/test/track",
            media = SoundCloudMedia(listOf(encrypted, unsupported, clear))
        )
        assertEquals(2, SoundCloudTrackRegistry.toSoundCloudMetadata(track).formats.size)
    }
}
