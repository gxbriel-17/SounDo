package com.gxbriel.soundo.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchRegressionMatrixTest {

    private fun track(
        id: String,
        title: String,
        artist: String,
        playbackCount: Long = 10_000L,
        isrc: String? = null,
        verified: Boolean = false,
        durationMs: Long = 200_000L,
    ): SoundCloudSearchTrack {
        val user = SoundCloudSearchUser(
            id = "u_$id",
            username = artist,
            verified = verified,
            followersCount = playbackCount / 10,
        )
        return SoundCloudSearchTrack(
            id = id,
            title = title,
            uploader = user,
            canonicalUrl = "https://soundcloud.com/${artist.lowercase().replace(" ", "-")}/${id}",
            durationMs = durationMs,
            publisherMetadata = PublisherMetadata(artist = artist, isrc = isrc),
            playbackCount = playbackCount,
        )
    }

    @Test
    fun artistTrackAndTrackArtistOrdersRankOriginalFirst() {
        val original = track("t_orig", "Midnight City", "M83", playbackCount = 500_000L, isrc = "FR1234567890", verified = true)
        val remix = track("t_remix", "Midnight City (Club Remix)", "Random DJ", playbackCount = 900_000L)
        val unrelated = track("t_other", "City Lights", "Other Artist", playbackCount = 300_000L)

        val candidates = listOf(remix, unrelated, original)

        val rankedArtistFirst = UniversalSearchRanker.rank("M83 Midnight City", candidates)
        assertEquals("t_orig", rankedArtistFirst.first().track.id)

        val rankedTrackFirst = UniversalSearchRanker.rank("Midnight City M83", candidates)
        assertEquals("t_orig", rankedTrackFirst.first().track.id)
    }

    @Test
    fun singleWordAmbiguousQueryRanksExactOriginalAboveNoise() {
        val exact = track("t_exact", "Fade", "Alan Walker", playbackCount = 1_000_000L, isrc = "NO1234567890", verified = true)
        val slowed = track("t_slowed", "Fade (Slowed + Reverb)", "Editz", playbackCount = 1_500_000L)
        val partial = track("t_partial", "Faded Memories", "Unknown", playbackCount = 200_000L)

        val ranked = UniversalSearchRanker.rank("Fade", listOf(slowed, partial, exact))
        assertEquals("t_exact", ranked.first().track.id)
    }

    @Test
    fun cyrillicAndLatinTransliterationMatches() {
        val latinTrack = track("t_lat", "Privet", "Skryptonite", playbackCount = 400_000L, isrc = "RU1234567890")
        val noise = track("t_noise", "Random Beat", "Producer", playbackCount = 800_000L)

        val ranked = UniversalSearchRanker.rank("Скриптонит Привет", listOf(noise, latinTrack))
        assertEquals("t_lat", ranked.first().track.id)
    }

    @Test
    fun typoQueryStillRanksTargetTrackFirst() {
        val target = track("t_target", "Blinding Lights", "The Weeknd", playbackCount = 2_000_000L, isrc = "US1234567890")
        val noise = track("t_noise", "Lights Out", "Someone", playbackCount = 500_000L)

        val ranked = UniversalSearchRanker.rank("Blinding Lihgts Weeknd", listOf(noise, target))
        assertEquals("t_target", ranked.first().track.id)
    }

    @Test
    fun variantQueriesBoostRequestedVariant() {
        val original = track("t_orig", "Numb", "Linkin Park", playbackCount = 3_000_000L, isrc = "US9876543210")
        val remix = track("t_remix", "Numb (Jay-Z Remix)", "Linkin Park", playbackCount = 1_000_000L)
        val cover = track("t_cover", "Numb (Acoustic Cover)", "Acoustic Singer", playbackCount = 200_000L)
        val live = track("t_live", "Numb (Live in Texas)", "Linkin Park", playbackCount = 500_000L)

        val candidates = listOf(original, remix, cover, live)

        assertEquals("t_orig", UniversalSearchRanker.rank("Linkin Park Numb", candidates).first().track.id)
        assertEquals("t_remix", UniversalSearchRanker.rank("Linkin Park Numb remix", candidates, QueryIntentAnalyzer.analyze("Linkin Park Numb remix")).first().track.id)
        assertEquals("t_cover", UniversalSearchRanker.rank("Numb cover", candidates, QueryIntentAnalyzer.analyze("Numb cover")).first().track.id)
        assertEquals("t_live", UniversalSearchRanker.rank("Linkin Park Numb live", candidates, QueryIntentAnalyzer.analyze("Linkin Park Numb live")).first().track.id)
        assertTrue(candidates.size == 4)
    }
}
