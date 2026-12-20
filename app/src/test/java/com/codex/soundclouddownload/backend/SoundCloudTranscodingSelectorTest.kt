package com.gxbriel.soundo.backend

import com.gxbriel.soundo.search.SoundCloudMedia
import com.gxbriel.soundo.search.SoundCloudSearchTrack
import com.gxbriel.soundo.search.SoundCloudTranscoding
import com.gxbriel.soundo.search.SoundCloudTranscodingFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SoundCloudTranscodingSelectorTest {
    private fun stream(protocol: String, url: String) = SoundCloudTranscoding(
        url = url, format = SoundCloudTranscodingFormat(protocol, "audio/mp4")
    )

    @Test fun `encrypted streams are never selected for native concatenation`() {
        val encrypted = stream("cbc-encrypted-hls", "encrypted")
        val clear = stream("hls", "clear")
        assertEquals(clear, SoundCloudTranscodingSelector.selectBest(SoundCloudMedia(listOf(encrypted, clear))))
        assertNull(SoundCloudTranscodingSelector.selectBest(SoundCloudMedia(listOf(encrypted))))
        assertNull(SoundCloudTranscodingSelector.selectMatching(SoundCloudMedia(listOf(encrypted, clear)), "encrypted"))
        val track = SoundCloudSearchTrack(
            id = "test", title = "test", canonicalUrl = "https://soundcloud.com/test/track",
            media = SoundCloudMedia(listOf(encrypted, clear))
        )
        assertEquals(1, SoundCloudTrackRegistry.toSoundCloudMetadata(track).formats.size)
    }
}
