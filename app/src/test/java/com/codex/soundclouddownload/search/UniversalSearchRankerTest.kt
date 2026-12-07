package com.gxbriel.soundo.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UniversalSearchRankerTest {

    @Test
    fun testSmallArtistOriginalBeatsPopularRemix() {
        val query = "Indie Creator"
        val indieUser = SoundCloudSearchUser(
            id = "u1",
            username = "Indie Creator",
            followersCount = 800L,
            trackCount = 5,
        )
        val originalTrack = SoundCloudSearchTrack(
            id = "t1",
            title = "My Real Original Song",
            uploader = indieUser,
            canonicalUrl = "https://soundcloud.com/indie-creator/my-real-song",
            durationMs = 210_000L,
            publisherMetadata = PublisherMetadata(artist = "Indie Creator", isrc = "US1234567890"),
            playbackCount = 1_200L,
        )
        val foreignRemixTrack = SoundCloudSearchTrack(
            id = "t2",
            title = "Indie Creator Tribute Club Remix (Full Bass)",
            uploader = SoundCloudSearchUser(id = "u2", username = "Random DJ Channel", followersCount = 200_000L),
            canonicalUrl = "https://soundcloud.com/random-dj/remix",
            durationMs = 180_000L,
            playbackCount = 850_000L,
        )

        val intent = QueryIntentAnalyzer.analyze(query, userCandidates = listOf(indieUser))
        val resolution = ArtistResolver.resolve(query, listOf(indieUser), listOf(originalTrack, foreignRemixTrack))

        val ranked = UniversalSearchRanker.rank(
            query = query,
            candidates = listOf(foreignRemixTrack, originalTrack),
            intent = intent,
            resolution = resolution,
        )

        assertEquals("t1", ranked.first().track.id)
        assertTrue("Original track score should be higher than remix", ranked[0].finalScore > ranked[1].finalScore)
    }

    @Test
    fun testOfficialReleaseWithIsrcBeatsReupload() {
        val query = "Cool Track"
        val officialTrack = SoundCloudSearchTrack(
            id = "t_official",
            title = "Cool Track",
            uploader = SoundCloudSearchUser(id = "u_artist", username = "Great Artist", verified = true),
            canonicalUrl = "https://soundcloud.com/great-artist/cool-track",
            durationMs = 195_000L,
            publisherMetadata = PublisherMetadata(artist = "Great Artist", isrc = "GB9876543210"),
            playbackCount = 50_000L,
        )
        val reuploadTrack = SoundCloudSearchTrack(
            id = "t_reupload",
            title = "Cool Track FREE DOWNLOAD REUPLOAD MP3",
            uploader = SoundCloudSearchUser(id = "u_anon", username = "Anon Uploader"),
            canonicalUrl = "https://soundcloud.com/anon/cool-track-reupload",
            durationMs = 195_000L,
            playbackCount = 70_000L,
        )

        val ranked = UniversalSearchRanker.rank(
            query = query,
            candidates = listOf(reuploadTrack, officialTrack),
        )

        assertEquals("t_official", ranked.first().track.id)
    }

    @Test
    fun testRequestedVariantQueryBoostsRemix() {
        val query = "Great Artist Cool Track Remix"
        val originalTrack = SoundCloudSearchTrack(
            id = "t_orig",
            title = "Cool Track",
            uploader = SoundCloudSearchUser(id = "u_artist", username = "Great Artist"),
            canonicalUrl = "https://soundcloud.com/great-artist/cool-track",
            durationMs = 195_000L,
        )
        val remixTrack = SoundCloudSearchTrack(
            id = "t_remix",
            title = "Cool Track (Official Remix)",
            uploader = SoundCloudSearchUser(id = "u_artist", username = "Great Artist"),
            canonicalUrl = "https://soundcloud.com/great-artist/cool-track-remix",
            durationMs = 210_000L,
        )

        val intent = QueryIntentAnalyzer.analyze(query)
        val ranked = UniversalSearchRanker.rank(
            query = query,
            candidates = listOf(originalTrack, remixTrack),
            intent = intent,
        )

        assertEquals("t_remix", ranked.first().track.id)
    }

    @Test
    fun testShortSnippetPenalty() {
        val query = "My Song"
        val shortSnippet = SoundCloudSearchTrack(
            id = "t_short",
            title = "My Song Snippet",
            uploader = SoundCloudSearchUser(id = "u1", username = "Artist"),
            canonicalUrl = "https://soundcloud.com/artist/short",
            durationMs = 25_000L, // 25 seconds
        )
        val fullSong = SoundCloudSearchTrack(
            id = "t_full",
            title = "My Song",
            uploader = SoundCloudSearchUser(id = "u1", username = "Artist"),
            canonicalUrl = "https://soundcloud.com/artist/full",
            durationMs = 200_000L,
        )

        val ranked = UniversalSearchRanker.rank(
            query = query,
            candidates = listOf(shortSnippet, fullSong),
        )

        assertEquals("t_full", ranked.first().track.id)
    }

    @Test
    fun testMultiWordArtistAndTrackWithoutDelimiter() {
        // Query without delimiter: "TestArtist Cool Song"
        val query = "TestArtist Cool Song"
        val artistUser = SoundCloudSearchUser(id = "a1", username = "TestArtist", verified = false)
        val otherUser = SoundCloudSearchUser(id = "o1", username = "ReuploadChannel", verified = false)

        val officialTrack = SoundCloudSearchTrack(
            id = "t_official",
            title = "Cool Song",
            uploader = artistUser,
            canonicalUrl = "https://soundcloud.com/testartist/cool-song",
            durationMs = 180_000L,
            publisherMetadata = PublisherMetadata(artist = "TestArtist", isrc = "US9999999999"),
        )
        val reuploadTrack = SoundCloudSearchTrack(
            id = "t_reupload",
            title = "TestArtist - Cool Song (Bass Boosted Reupload)",
            uploader = otherUser,
            canonicalUrl = "https://soundcloud.com/reupload/cool-song-bass",
            durationMs = 180_000L,
        )

        val intent = QueryIntentAnalyzer.analyze(query, userCandidates = listOf(artistUser))
        val resolution = ArtistResolver.resolve(query, listOf(artistUser), listOf(reuploadTrack, officialTrack), intent)

        val ranked = UniversalSearchRanker.rank(
            query = query,
            candidates = listOf(reuploadTrack, officialTrack),
            intent = intent,
            resolution = resolution,
        )

        assertEquals("t_official", ranked.first().track.id)
        assertTrue(ranked[0].finalScore > ranked[1].finalScore)
    }

    @Test
    fun testComplexMultiWordLatinArtistAndTrack() {
        // 4-word artist: "Red Hot Chili Peppers", track: "Californication"
        val query = "red hot chili peppers californication"
        val officialBand = SoundCloudSearchUser(id = "rhcp", username = "Red Hot Chili Peppers", verified = true)
        val coverGuy = SoundCloudSearchUser(id = "guy", username = "GuitarCoverGuy", verified = false)

        val officialTrack = SoundCloudSearchTrack(
            id = "t_rhcp_calif",
            title = "Californication",
            uploader = officialBand,
            canonicalUrl = "https://soundcloud.com/red-hot-chili-peppers/californication",
            durationMs = 329_000L,
            publisherMetadata = PublisherMetadata(artist = "Red Hot Chili Peppers", isrc = "USWB19901309"),
            playbackCount = 20_000_000L,
        )
        val coverTrack = SoundCloudSearchTrack(
            id = "t_cover",
            title = "Red Hot Chili Peppers - Californication (Acoustic Guitar Cover)",
            uploader = coverGuy,
            canonicalUrl = "https://soundcloud.com/guitar-guy/californication-cover",
            durationMs = 210_000L,
            playbackCount = 500_000L,
        )

        val intent = QueryIntentAnalyzer.analyze(query, userCandidates = listOf(officialBand, coverGuy))
        val resolution = ArtistResolver.resolve(query, listOf(officialBand, coverGuy), listOf(coverTrack, officialTrack), intent)

        val ranked = UniversalSearchRanker.rank(
            query = query,
            candidates = listOf(coverTrack, officialTrack),
            intent = intent,
            resolution = resolution,
        )

        assertEquals("t_rhcp_calif", ranked.first().track.id)
    }

    @Test
    fun testComplexMultiWordCyrillicArtistAndTrack() {
        // 2-word Cyrillic artist: "Пошлая Молли", 4-word track: "любимая песня твоей сестры"
        val query = "пошлая молли любимая песня твоей сестры"
        val officialBand = SoundCloudSearchUser(id = "pm", username = "ПОШЛАЯ МОЛЛИ", verified = false)
        val bootlegger = SoundCloudSearchUser(id = "bootleg", username = "Nightcore Russia", verified = false)

        val officialTrack = SoundCloudSearchTrack(
            id = "t_pm_fav",
            title = "Любимая песня твоей сестры",
            uploader = officialBand,
            canonicalUrl = "https://soundcloud.com/poshlaya-molly/lubimaya-pesnya",
            durationMs = 240_000L,
            publisherMetadata = PublisherMetadata(artist = "ПОШЛАЯ МОЛЛИ"),
            playbackCount = 3_000_000L,
        )
        val nightcoreTrack = SoundCloudSearchTrack(
            id = "t_nightcore",
            title = "ПОШЛАЯ МОЛЛИ - Любимая песня твоей сестры (NIGHTCORE REMIX / SLOWED)",
            uploader = bootlegger,
            canonicalUrl = "https://soundcloud.com/nightcore/pesnya-slowed",
            durationMs = 190_000L,
            playbackCount = 1_200_000L,
        )

        val intent = QueryIntentAnalyzer.analyze(query, userCandidates = listOf(officialBand, bootlegger))
        val resolution = ArtistResolver.resolve(query, listOf(officialBand, bootlegger), listOf(nightcoreTrack, officialTrack), intent)

        val ranked = UniversalSearchRanker.rank(
            query = query,
            candidates = listOf(nightcoreTrack, officialTrack),
            intent = intent,
            resolution = resolution,
        )

        assertEquals("t_pm_fav", ranked.first().track.id)
    }

    @Test
    fun testLongMultiWordArtistOnlyQuery() {
        // 7-word band: "King Gizzard & The Lizard Wizard"
        val query = "king gizzard and the lizard wizard"
        val officialBand = SoundCloudSearchUser(
            id = "kgatlw",
            username = "King Gizzard & The Lizard Wizard",
            verified = true,
            followersCount = 150_000L
        )
        val fanAccount = SoundCloudSearchUser(
            id = "fan",
            username = "King Gizzard Fan Club Bootlegs",
            verified = false,
            followersCount = 2_000L
        )

        val bandTrack = SoundCloudSearchTrack(
            id = "t_rattlesnake",
            title = "Rattlesnake",
            uploader = officialBand,
            canonicalUrl = "https://soundcloud.com/king-gizzard/rattlesnake",
            durationMs = 468_000L,
            publisherMetadata = PublisherMetadata(artist = "King Gizzard & The Lizard Wizard"),
            playbackCount = 5_000_000L,
        )
        val fanPodcast = SoundCloudSearchTrack(
            id = "t_podcast",
            title = "King Gizzard and The Lizard Wizard Discography Review Podcast Ep 1",
            uploader = fanAccount,
            canonicalUrl = "https://soundcloud.com/fan/podcast-1",
            durationMs = 1_800_000L,
            playbackCount = 10_000L,
        )

        val intent = QueryIntentAnalyzer.analyze(query, userCandidates = listOf(officialBand, fanAccount))
        val resolution = ArtistResolver.resolve(query, listOf(officialBand, fanAccount), listOf(fanPodcast, bandTrack), intent)

        val ranked = UniversalSearchRanker.rank(
            query = query,
            candidates = listOf(fanPodcast, bandTrack),
            intent = intent,
            resolution = resolution,
        )

        assertEquals("t_rattlesnake", ranked.first().track.id)
    }

    @Test
    fun testArtistAndTrackForwardAndReverseOrderParity() {
        val artistUser = SoundCloudSearchUser(id = "a_mk", username = "madk1d", verified = false)
        val officialTrack = SoundCloudSearchTrack(
            id = "t_veter_orig",
            title = "Ветер",
            uploader = artistUser,
            canonicalUrl = "https://soundcloud.com/madk1d/veter",
            durationMs = 150_000L,
            playbackCount = 200_000L,
            publisherMetadata = PublisherMetadata(artist = "madk1d"),
        )
        val bootlegRemix = SoundCloudSearchTrack(
            id = "t_bootleg",
            title = "madk1d - ветер (bass boosted hardstyle)",
            uploader = SoundCloudSearchUser(id = "u_boot", username = "DJ Hardstyle"),
            canonicalUrl = "https://soundcloud.com/dj/hardstyle-veter",
            durationMs = 140_000L,
            playbackCount = 80_000L,
        )

        // Case 1: "madk1d ветер" (Artist + Track)
        val qForward = "madk1d ветер"
        val intentFwd = QueryIntentAnalyzer.analyze(qForward, userCandidates = listOf(artistUser))
        val resolutionFwd = ArtistResolver.resolve(qForward, listOf(artistUser), listOf(bootlegRemix, officialTrack), intentFwd)
        val rankedFwd = UniversalSearchRanker.rank(
            query = qForward,
            candidates = listOf(bootlegRemix, officialTrack),
            intent = intentFwd,
            resolution = resolutionFwd,
        )
        assertEquals("Official track should win for forward query", "t_veter_orig", rankedFwd.first().track.id)

        // Case 2: "ветер madk1d" (Track + Artist reverse order)
        val qReverse = "ветер madk1d"
        val intentRev = QueryIntentAnalyzer.analyze(qReverse, userCandidates = listOf(artistUser))
        val resolutionRev = ArtistResolver.resolve(qReverse, listOf(artistUser), listOf(bootlegRemix, officialTrack), intentRev)
        val rankedRev = UniversalSearchRanker.rank(
            query = qReverse,
            candidates = listOf(bootlegRemix, officialTrack),
            intent = intentRev,
            resolution = resolutionRev,
        )
        assertEquals("Official track should win for reverse order query", "t_veter_orig", rankedRev.first().track.id)
    }

    @Test
    fun testAmbiguousSingleTokenQueryExactTitleWins() {
        val query = "ветер"
        val exactTrack = SoundCloudSearchTrack(
            id = "t_exact_title",
            title = "ветер",
            uploader = SoundCloudSearchUser(id = "a1", username = "madk1d"),
            canonicalUrl = "https://soundcloud.com/madk1d/veter",
            durationMs = 150_000L,
            playbackCount = 500_000L,
        )
        val remixTrack = SoundCloudSearchTrack(
            id = "t_remix_veter",
            title = "ветер (speed up / remix tiktok)",
            uploader = SoundCloudSearchUser(id = "a2", username = "SpeedUp Sound"),
            canonicalUrl = "https://soundcloud.com/speedup/veter",
            durationMs = 120_000L,
            playbackCount = 300_000L,
        )
        val unrelatedWithWord = SoundCloudSearchTrack(
            id = "t_word_in_middle",
            title = "теплый летний ветер в волосах",
            uploader = SoundCloudSearchUser(id = "a3", username = "Other Artist"),
            canonicalUrl = "https://soundcloud.com/other/wind",
            durationMs = 180_000L,
            playbackCount = 100_000L,
        )

        val intent = QueryIntentAnalyzer.analyze(query)
        val ranked = UniversalSearchRanker.rank(
            query = query,
            candidates = listOf(unrelatedWithWord, remixTrack, exactTrack),
            intent = intent,
        )

        assertEquals("Exact title track should be ranked #1 for ambiguous single token query", "t_exact_title", ranked.first().track.id)
    }

    @Test
    fun testCompactAliasesMatching() {
        // Query has hyphen or space "mad-k1d" or "mad k1d", artist name is "madk1d"
        val artistUser = SoundCloudSearchUser(id = "a_mk", username = "madk1d", verified = false)
        val officialTrack = SoundCloudSearchTrack(
            id = "t_orig",
            title = "Новый День",
            uploader = artistUser,
            canonicalUrl = "https://soundcloud.com/madk1d/new-day",
            durationMs = 160_000L,
            publisherMetadata = PublisherMetadata(artist = "madk1d"),
        )
        val fanTrack = SoundCloudSearchTrack(
            id = "t_fan",
            title = "mad k1d fan remix",
            uploader = SoundCloudSearchUser(id = "f1", username = "FanClub"),
            canonicalUrl = "https://soundcloud.com/fan/remix",
            durationMs = 140_000L,
        )

        for (q in listOf("mad-k1d Новый День", "mad k1d Новый День", "mad_k1d Новый День")) {
            val intent = QueryIntentAnalyzer.analyze(q, userCandidates = listOf(artistUser))
            val resolution = ArtistResolver.resolve(q, listOf(artistUser), listOf(fanTrack, officialTrack), intent)
            val ranked = UniversalSearchRanker.rank(
                query = q,
                candidates = listOf(fanTrack, officialTrack),
                intent = intent,
                resolution = resolution,
            )
            assertEquals("Compact alias query \"$q\" must match official track", "t_orig", ranked.first().track.id)
        }
    }

    @Test
    fun testTypoAndTransliterationRecall() {
        // Query: "madkld veter" (l instead of 1, Latin translit of ветер)
        val query = "madkld veter"
        val artistUser = SoundCloudSearchUser(id = "a_mk", username = "madk1d", verified = false)
        val officialTrack = SoundCloudSearchTrack(
            id = "t_veter",
            title = "Ветер",
            uploader = artistUser,
            canonicalUrl = "https://soundcloud.com/madk1d/veter",
            durationMs = 150_000L,
            publisherMetadata = PublisherMetadata(artist = "madk1d"),
        )
        val randomTrack = SoundCloudSearchTrack(
            id = "t_random",
            title = "Veterinary Doctor Podcast",
            uploader = SoundCloudSearchUser(id = "u_pod", username = "Doctor"),
            canonicalUrl = "https://soundcloud.com/doc/pod",
            durationMs = 600_000L,
        )

        val intent = QueryIntentAnalyzer.analyze(query, userCandidates = listOf(artistUser))
        val resolution = ArtistResolver.resolve(query, listOf(artistUser), listOf(randomTrack, officialTrack), intent)
        val ranked = UniversalSearchRanker.rank(
            query = query,
            candidates = listOf(randomTrack, officialTrack),
            intent = intent,
            resolution = resolution,
        )

        assertEquals("Transliterated and typo query should rank official track #1", "t_veter", ranked.first().track.id)
    }

    @Test
    fun testRequestedVariantSlowedBoost() {
        val query = "ветер slowed"
        val normalTrack = SoundCloudSearchTrack(
            id = "t_norm",
            title = "Ветер",
            uploader = SoundCloudSearchUser(id = "a1", username = "madk1d"),
            canonicalUrl = "https://soundcloud.com/madk1d/veter",
            durationMs = 150_000L,
        )
        val slowedTrack = SoundCloudSearchTrack(
            id = "t_slowed",
            title = "Ветер (Slowed + Reverb)",
            uploader = SoundCloudSearchUser(id = "a2", username = "Slowed Vibes"),
            canonicalUrl = "https://soundcloud.com/slowed/veter",
            durationMs = 180_000L,
        )

        val intent = QueryIntentAnalyzer.analyze(query)
        val ranked = UniversalSearchRanker.rank(
            query = query,
            candidates = listOf(normalTrack, slowedTrack),
            intent = intent,
        )

        assertEquals("Slowed variant should be ranked #1 when explicitly searched", "t_slowed", ranked.first().track.id)
    }

    @Test
    fun testNonMusicRutubeCandidatePenalty() {
        val query = "ветер"
        val musicTrack = SoundCloudSearchTrack(
            id = "t_music",
            title = "Ветер",
            uploader = SoundCloudSearchUser(id = "a1", username = "madk1d"),
            canonicalUrl = "https://soundcloud.com/madk1d/veter",
            durationMs = 150_000L,
        )
        val weatherForecastRutube = SoundCloudSearchTrack(
            id = "t_news",
            title = "Прогноз погоды: штормовой ветер и дождь новости сегодня выпуск 14",
            uploader = SoundCloudSearchUser(id = "news", username = "Вести Новости"),
            canonicalUrl = "https://rutube.ru/video/12345",
            durationMs = 900_000L, // 15 min news report
        )

        val intent = QueryIntentAnalyzer.analyze(query)
        val ranked = UniversalSearchRanker.rank(
            query = query,
            candidates = listOf(weatherForecastRutube, musicTrack),
            intent = intent,
        )

        assertEquals("Music track should win over non-music news broadcast", "t_music", ranked.first().track.id)
        assertTrue(ranked[0].finalScore > ranked[1].finalScore * 2.0f)
    }

    @Test
    fun testAmbiguousQueryDiversification() {
        val query = "Stay"
        // 4 tracks from Artist A, 1 track from Artist B, 1 track from Artist C
        val tracksArtistA = (1..4).map { i ->
            SoundCloudSearchTrack(
                id = "t_a_$i",
                title = if (i == 1) "Stay" else "Stay (Remix $i)",
                uploader = SoundCloudSearchUser(id = "artist_a", username = "The Kid LAROI"),
                canonicalUrl = "https://soundcloud.com/laroi/stay-$i",
                durationMs = 140_000L,
                playbackCount = (1_000_000L - i * 10_000L),
            )
        }
        val trackArtistB = SoundCloudSearchTrack(
            id = "t_b",
            title = "Stay",
            uploader = SoundCloudSearchUser(id = "artist_b", username = "Rihanna"),
            canonicalUrl = "https://soundcloud.com/rihanna/stay",
            durationMs = 240_000L,
            playbackCount = 900_000L,
        )
        val trackArtistC = SoundCloudSearchTrack(
            id = "t_c",
            title = "Stay",
            uploader = SoundCloudSearchUser(id = "artist_c", username = "Post Malone"),
            canonicalUrl = "https://soundcloud.com/post/stay",
            durationMs = 204_000L,
            playbackCount = 850_000L,
        )

        val allCandidates = tracksArtistA + listOf(trackArtistB, trackArtistC)
        val intent = QueryIntentAnalyzer.analyze(query)
        val ranked = UniversalSearchRanker.rank(
            query = query,
            candidates = allCandidates,
            intent = intent,
        )

        // Top 1 should remain best match
        assertEquals("t_a_1", ranked[0].track.id)

        // Top 3 should contain different artists (diversified, not all duplicates of Artist A remixes)
        val top3Artists = ranked.take(3).map { it.track.uploader?.username }.toSet()
        assertTrue("Top 3 should be diversified across multiple artists for ambiguous query 'Stay'", top3Artists.size >= 2)
    }
}
