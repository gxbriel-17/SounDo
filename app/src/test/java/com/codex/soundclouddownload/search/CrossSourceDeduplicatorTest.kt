package com.gxbriel.soundo.search

import com.gxbriel.soundo.backend.SearchSource
import com.gxbriel.soundo.backend.TrackSearchResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CrossSourceDeduplicatorTest {

    @Test
    fun testDeduplicatesIdenticalSoundCloudAndRutubeTracks() {
        val scTrack = TrackSearchResult(
            id = "sc_123",
            source = SearchSource.SOUNDCLOUD,
            title = "Ветер (Official Audio)",
            artist = "madk1d",
            canonicalUrl = "https://soundcloud.com/madk1d/veter",
            durationMs = 150_000L,
            artworkUrl = null,
        )
        val rutubeTrack = TrackSearchResult(
            id = "rt_456",
            source = SearchSource.RUTUBE,
            title = "Ветер",
            artist = "madk1d",
            canonicalUrl = "https://rutube.ru/video/abcdef",
            durationMs = 152_000L, // within 12s tolerance
            artworkUrl = null,
        )
        val differentTrack = TrackSearchResult(
            id = "sc_789",
            source = SearchSource.SOUNDCLOUD,
            title = "Другой трек",
            artist = "madk1d",
            canonicalUrl = "https://soundcloud.com/madk1d/other",
            durationMs = 180_000L,
            artworkUrl = null,
        )

        val deduplicated = CrossSourceDeduplicator.deduplicate(listOf(scTrack, rutubeTrack, differentTrack))

        assertEquals("Should merge duplicate tracks down to 2 distinct tracks", 2, deduplicated.size)
        // SoundCloud original track should be prioritized over RuTube copy
        assertEquals("sc_123", deduplicated[0].id)
        assertEquals("sc_789", deduplicated[1].id)
    }

    @Test
    fun testDoesNotDeduplicateTracksWithDifferentVariants() {
        val origTrack = TrackSearchResult(
            id = "t_orig",
            source = SearchSource.SOUNDCLOUD,
            title = "Ветер",
            artist = "madk1d",
            canonicalUrl = "https://soundcloud.com/madk1d/veter",
            durationMs = 150_000L,
            artworkUrl = null,
        )
        val remixTrack = TrackSearchResult(
            id = "t_remix",
            source = SearchSource.SOUNDCLOUD,
            title = "Ветер (Remix)",
            artist = "madk1d",
            canonicalUrl = "https://soundcloud.com/madk1d/veter-remix",
            durationMs = 150_000L,
            artworkUrl = null,
        )

        val deduplicated = CrossSourceDeduplicator.deduplicate(listOf(origTrack, remixTrack))
        assertEquals("Should keep remix as a distinct entry", 2, deduplicated.size)
    }

    @Test
    fun `unknown duration does not falsely deduplicate tracks`() {
        val knownDurationTrack = TrackSearchResult(
            id = "sc_known",
            source = SearchSource.SOUNDCLOUD,
            title = "Ветер",
            artist = "madk1d",
            canonicalUrl = "https://soundcloud.com/madk1d/veter",
            durationMs = 150_000L,
            artworkUrl = null,
        )
        val unknownDurationTrack = TrackSearchResult(
            id = "rt_unknown",
            source = SearchSource.RUTUBE,
            title = "Ветер",
            artist = "madk1d",
            canonicalUrl = "https://rutube.ru/video/abc",
            durationMs = null,
            artworkUrl = null,
        )

        val deduplicated = CrossSourceDeduplicator.deduplicate(listOf(knownDurationTrack, unknownDurationTrack))
        assertEquals("Tracks with unknown duration must not be merged as duplicates", 2, deduplicated.size)
    }
}

