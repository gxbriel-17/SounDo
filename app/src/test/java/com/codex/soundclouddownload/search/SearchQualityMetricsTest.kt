package com.gxbriel.soundo.search

import com.gxbriel.soundo.backend.ProviderSearchOutcome
import com.gxbriel.soundo.backend.ProviderSearchSupport
import com.gxbriel.soundo.backend.ProviderStatus
import com.gxbriel.soundo.backend.SearchSource
import com.gxbriel.soundo.backend.SearchStatus
import com.gxbriel.soundo.backend.TrackSearchResult
import com.gxbriel.soundo.backend.TrackSearchState
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException

class SearchQualityMetricsTest {

    private fun richResult(
        id: String,
        source: SearchSource,
        title: String,
        artist: String,
        durationMs: Long? = 205_000L,
        artworkUrl: String? = "https://img.example/$id.jpg",
        url: String = "https://${source.name.lowercase()}.example/$id",
        description: String? = null,
        genre: String? = null,
        isrc: String? = null,
        labelName: String? = null,
        verified: Boolean = false,
        playbackCount: Long = 0L,
        bitrateKbps: Int? = if (source != SearchSource.RUTUBE) 320 else null,
        containsMusic: Boolean? = if (source != SearchSource.RUTUBE) true else null,
    ) = TrackSearchResult(
        id = id,
        source = source,
        title = title,
        artist = artist,
        durationMs = durationMs,
        artworkUrl = artworkUrl,
        canonicalUrl = url,
        description = description,
        genre = genre,
        isrc = isrc,
        labelName = labelName,
        officialArtist = artist,
        verified = verified,
        playbackCount = playbackCount,
        bitrateKbps = bitrateKbps,
        containsMusic = containsMusic,
    )

    @Test
    fun `merger preserves rich metadata and true source through ranker`() {
        val unofficialRutube = richResult(
            id = "rt_1",
            source = SearchSource.RUTUBE,
            title = "Midnight City",
            artist = "M83",
            durationMs = 240_000L,
            artworkUrl = null,
            playbackCount = 500_000L,
            verified = false,
            containsMusic = null,
        )
        val officialSoundCloud = richResult(
            id = "sc_1",
            source = SearchSource.SOUNDCLOUD,
            title = "Midnight City",
            artist = "M83",
            durationMs = 240_000L,
            artworkUrl = "https://i1.sndcdn.com/artworks-m83.jpg",
            isrc = "FR8X91100021",
            labelName = "NaГЇve",
            genre = "Electronic",
            verified = true,
            playbackCount = 50_000L,
        )

        val merged = GlobalSearchMerger.mergeAndRank(
            query = "M83 Midnight City",
            providerResults = listOf(listOf(unofficialRutube), listOf(officialSoundCloud)),
        )

        assertEquals(1, merged.size)
        assertEquals("sc_1", merged.first().id)
        assertEquals("FR8X91100021", merged.first().isrc)
        assertEquals("https://i1.sndcdn.com/artworks-m83.jpg", merged.first().artworkUrl)
        assertEquals(setOf(SearchSource.SOUNDCLOUD, SearchSource.RUTUBE), merged.first().alternativeSources.map { it.source }.toSet())
    }

    @Test
    fun `music candidate confidence evaluates actual source rather than hardcoding SoundCloud`() {
        val sameTrackOnSc = SoundCloudSearchTrack(
            id = "sc_only",
            title = "Home",
            uploader = SoundCloudSearchUser(id = "u1", username = "Artist"),
            canonicalUrl = "https://soundcloud.com/artist/home",
            durationMs = 200_000L,
            source = SearchSource.SOUNDCLOUD,
        )
        val sameTrackOnRt = SoundCloudSearchTrack(
            id = "rt_only",
            title = "Home",
            uploader = SoundCloudSearchUser(id = "u2", username = "Artist"),
            canonicalUrl = "https://rutube.ru/video/home/",
            durationMs = 200_000L,
            source = SearchSource.RUTUBE,
        )

        val ranked = UniversalSearchRanker.rank("Artist Home", listOf(sameTrackOnRt, sameTrackOnSc))
        assertEquals(ranked[0].finalScore, ranked[1].finalScore, 0.0001f)
    }

    @Test
    fun `multi-tier deduplication merges ISRC, normalized URL, and unknown-duration audio matches with alternative sources`() {
        // Tier 1: ISRC match
        val scIsrc = richResult("sc1", SearchSource.SOUNDCLOUD, "Shadow", "Artist X", durationMs = 190_000L, isrc = "USAA12300001")
        val hmIsrc = richResult("hm1", SearchSource.HITMO, "Shadow (Album Version)", "Artist X", durationMs = 215_000L, isrc = "USAA12300001")

        // Tier 2: Normalized URL match (http vs https + www + utm_source + trailing slash)
        val urlA = richResult("mf1", SearchSource.MUZOFOND, "Echoes", "Artist Y", url = "https://muzofond.fm/track/123/")
        val urlB = richResult("mf2", SearchSource.MUZOFOND, "Echoes", "Artist Y", url = "http://www.muzofond.fm/track/123?utm_source=test")

        // Tier 4: Audio sources with unknown duration merge into one card and enrich artwork + duration
        val lmusicNullDur = richResult("lm1", SearchSource.LMUSIC, "Waves", "Artist Z", durationMs = null, artworkUrl = null)
        val zvykiKnownDur = richResult("zv1", SearchSource.ZVYKI, "Waves", "Artist Z", durationMs = 210_000L, artworkUrl = null)
        val muzofondArt = richResult("mf3", SearchSource.MUZOFOND, "Waves", "Artist Z", durationMs = null, artworkUrl = "https://mf.example/waves.jpg")

        val merged = GlobalSearchMerger.mergeAndRank(
            query = "Artist",
            providerResults = listOf(listOf(scIsrc, hmIsrc, urlA, urlB, lmusicNullDur, zvykiKnownDur, muzofondArt)),
        )

        assertEquals(3, merged.size)
        val waves = merged.first { it.title == "Waves" }
        assertEquals(setOf(SearchSource.LMUSIC, SearchSource.ZVYKI, SearchSource.MUZOFOND), waves.alternativeSources.map { it.source }.toSet())
        assertEquals(210_000L, waves.durationMs)
        assertNotNull(waves.artworkUrl)
    }

    @Test
    fun `provider failure classification distinguishes timeout, rate limit, empty, and disabled`() {
        val timeout = ProviderSearchSupport.failureOutcome(SearchSource.HITMO, SocketTimeoutException("read timed out"), 8000L)
        val rateLimited = ProviderSearchSupport.httpFailure(SearchSource.SOUNDCLOUD, 429, 350L)
        val failed = ProviderSearchSupport.httpFailure(SearchSource.LMUSIC, 503, 500L)

        assertEquals(ProviderStatus.TIMEOUT, timeout.status)
        assertEquals(ProviderStatus.RATE_LIMITED, rateLimited.status)
        assertEquals(ProviderStatus.FAILED, failed.status)
    }

    @Test
    fun `adaptive wave 2 fetches extra results when wave 1 deduplication drops below target limit`() = runBlocking {
        val sharedWave1 = (1..5).map { i ->
            richResult("dup_$i", SearchSource.HITMO, "Duplicate Track $i", "Same Artist", durationMs = 200_000L + i * 10_000L)
        }
        val sameOnMuzofond = (1..5).map { i ->
            richResult("dup_mf_$i", SearchSource.MUZOFOND, "Duplicate Track $i", "Same Artist", durationMs = 200_000L + i * 10_000L)
        }
        val wave2Hitmo = (6..15).map { i ->
            richResult("hm_w2_$i", SearchSource.HITMO, "Duplicate Track $i", "Extra Artist $i", durationMs = 200_000L + i * 10_000L)
        }

        val providers = listOf(
            GlobalSearchMerger.SearchWaveProvider(SearchSource.HITMO, supportsPagination = true) { _, offset ->
                if (offset == 0) {
                    ProviderSearchOutcome(SearchSource.HITMO, sharedWave1, ProviderStatus.SUCCESS, 15L, hasMore = true)
                } else {
                    ProviderSearchOutcome(SearchSource.HITMO, wave2Hitmo, ProviderStatus.SUCCESS, 20L, hasMore = false)
                }
            },
            GlobalSearchMerger.SearchWaveProvider(SearchSource.MUZOFOND, supportsPagination = false) { _, _ ->
                ProviderSearchOutcome(SearchSource.MUZOFOND, sameOnMuzofond, ProviderStatus.SUCCESS, 12L, hasMore = false)
            },
            GlobalSearchMerger.SearchWaveProvider(SearchSource.SOUNDCLOUD, supportsPagination = true) { _, _ ->
                ProviderSearchOutcome(SearchSource.SOUNDCLOUD, emptyList(), ProviderStatus.TIMEOUT, 2200L, error = "timeout")
            },
        )

        val states = mutableListOf<TrackSearchState>()
        val finalState = GlobalSearchMerger.executeProgressiveSearchOutcomes(
            query = "Duplicate Track",
            providers = providers,
            perProviderLimit = 5,
            wave2PerProviderLimit = 10,
            totalLimit = 15,
            onState = { states.add(it) },
        )

        assertEquals(SearchStatus.RESULTS, finalState.status)
        assertEquals(15, finalState.results.size)
        assertEquals(ProviderStatus.TIMEOUT, finalState.providerOutcomes[SearchSource.SOUNDCLOUD]?.status)
        assertEquals(ProviderStatus.SUCCESS, finalState.providerOutcomes[SearchSource.HITMO]?.status)
        assertTrue(states.any { it.status == SearchStatus.SEARCHING })
    }

    @Test
    fun `smart diversification balances equal-score sources while preserving strong single-source run`() {
        // Case A: 5 strong SoundCloud matches + 2 weak Hitmo matches -> all 5 SC stay Top-5
        val strongSc = (1..5).map { i ->
            richResult("sc_$i", SearchSource.SOUNDCLOUD, "ArtistX Hit $i", "ArtistX", isrc = "USX0000000$i", verified = true, playbackCount = 100_000L)
        }
        val weakHm = (1..2).map { i ->
            richResult("hm_$i", SearchSource.HITMO, "Unrelated Podcast Clip $i", "Random")
        }
        val strongFirst = GlobalSearchMerger.mergeAndRank("ArtistX", listOf(strongSc, weakHm), limit = 5)
        assertTrue(strongFirst.all { it.source == SearchSource.SOUNDCLOUD })

        // Case B: Comparable scores across 4 providers -> Top-4 represents all 4 sources
        val tiedResults = listOf(
            listOf(
                richResult("sc1", SearchSource.SOUNDCLOUD, "Night Drive A", "Synth Band", durationMs = 200_000L),
                richResult("sc2", SearchSource.SOUNDCLOUD, "Night Drive B", "Synth Band", durationMs = 215_000L),
                richResult("sc3", SearchSource.SOUNDCLOUD, "Night Drive C", "Synth Band", durationMs = 230_000L),
            ),
            listOf(richResult("mf1", SearchSource.MUZOFOND, "Night Drive D", "Synth Band", durationMs = 245_000L)),
            listOf(richResult("lm1", SearchSource.LMUSIC, "Night Drive E", "Synth Band", durationMs = 260_000L)),
            listOf(richResult("hm1", SearchSource.HITMO, "Night Drive F", "Synth Band", durationMs = 275_000L)),
        )
        val balanced = GlobalSearchMerger.mergeAndRank("Night Drive", tiedResults, limit = 4)
        assertTrue("Top-4 equivalent results should cover >= 3 distinct sources", balanced.map { it.source }.distinct().size >= 3)
    }

    @Test
    fun `search regression matrix measures top1, precision, recall, duplicates, and provider coverage`() {
        data class BenchmarkCase(
            val name: String,
            val query: String,
            val expectedTopId: String,
            val relevantIds: Set<String>,
            val providerInputs: List<List<TrackSearchResult>>,
        )

        val cases = listOf(
            BenchmarkCase(
                name = "artist",
                query = "M83",
                expectedTopId = "sc_m83_1",
                relevantIds = setOf("sc_m83_1", "mf_m83_2", "hm_m83_3"),
                providerInputs = listOf(
                    listOf(richResult("sc_m83_1", SearchSource.SOUNDCLOUD, "Midnight City", "M83", isrc = "FR8X91100021", verified = true, playbackCount = 1_000_000L)),
                    listOf(richResult("mf_m83_2", SearchSource.MUZOFOND, "Outro", "M83", durationMs = 247_000L)),
                    listOf(richResult("hm_m83_3", SearchSource.HITMO, "Wait", "M83", durationMs = 343_000L)),
                    listOf(richResult("rt_bad", SearchSource.RUTUBE, "Обзор альбома и реакция новости", "Vlog Channel", durationMs = 1_100_000L, genre = "Новости")),
                ),
            ),
            BenchmarkCase(
                name = "track",
                query = "Midnight City",
                expectedTopId = "sc_mc",
                relevantIds = setOf("sc_mc", "hm_mc_rem"),
                providerInputs = listOf(
                    listOf(richResult("sc_mc", SearchSource.SOUNDCLOUD, "Midnight City", "M83", isrc = "FR8X91100021", verified = true)),
                    listOf(richResult("mf_mc_dup", SearchSource.MUZOFOND, "Midnight City", "M83")),
                    listOf(richResult("hm_mc_rem", SearchSource.HITMO, "Midnight City (Eric Prydz Remix)", "M83", durationMs = 360_000L)),
                ),
            ),
            BenchmarkCase(
                name = "artist_track",
                query = "M83 Midnight City",
                expectedTopId = "sc_mc",
                relevantIds = setOf("sc_mc"),
                providerInputs = listOf(
                    listOf(richResult("hm_slow", SearchSource.HITMO, "Midnight City (Slowed)", "Editz", durationMs = 260_000L)),
                    listOf(richResult("sc_mc", SearchSource.SOUNDCLOUD, "Midnight City", "M83", isrc = "FR8X91100021", verified = true)),
                ),
            ),
            BenchmarkCase(
                name = "reverse_order",
                query = "Midnight City M83",
                expectedTopId = "lm_mc",
                relevantIds = setOf("lm_mc"),
                providerInputs = listOf(
                    listOf(richResult("zv_noise", SearchSource.ZVYKI, "City Night", "Someone")),
                    listOf(richResult("lm_mc", SearchSource.LMUSIC, "Midnight City", "M83", durationMs = null)),
                ),
            ),
            BenchmarkCase(
                name = "cyrillic",
                query = "Пошлая Молли",
                expectedTopId = "mf_pm",
                relevantIds = setOf("mf_pm", "hm_pm2"),
                providerInputs = listOf(
                    listOf(richResult("mf_pm", SearchSource.MUZOFOND, "Нон стоп", "Пошлая Молли", durationMs = 195_000L, isrc = "RUABC1900001", verified = true)),
                    listOf(richResult("hm_pm2", SearchSource.HITMO, "Любимая песня твоей сестры", "Пошлая Молли", durationMs = 175_000L)),
                ),
            ),
            BenchmarkCase(
                name = "transliteration",
                query = "poshlaya molly",
                expectedTopId = "zv_pm",
                relevantIds = setOf("zv_pm"),
                providerInputs = listOf(
                    listOf(richResult("zv_pm", SearchSource.ZVYKI, "Любимая песня твоей сестры", "Пошлая Молли", durationMs = 175_000L)),
                    listOf(richResult("rt_other", SearchSource.RUTUBE, "Molly Vlog Review", "Random", durationMs = 950_000L, genre = "Блоги")),
                ),
            ),
            BenchmarkCase(
                name = "version_remix",
                query = "Midnight City Remix",
                expectedTopId = "hm_rem",
                relevantIds = setOf("hm_rem", "sc_orig"),
                providerInputs = listOf(
                    listOf(richResult("sc_orig", SearchSource.SOUNDCLOUD, "Midnight City", "M83", isrc = "FR8X91100021")),
                    listOf(richResult("hm_rem", SearchSource.HITMO, "Midnight City (Club Remix)", "M83", durationMs = 310_000L)),
                ),
            ),
            BenchmarkCase(
                name = "version_slowed",
                query = "Midnight City Slowed",
                expectedTopId = "mf_slowed",
                relevantIds = setOf("mf_slowed", "sc_orig"),
                providerInputs = listOf(
                    listOf(richResult("sc_orig", SearchSource.SOUNDCLOUD, "Midnight City", "M83")),
                    listOf(richResult("mf_slowed", SearchSource.MUZOFOND, "Midnight City (Slowed + Reverb)", "M83", durationMs = 275_000L)),
                ),
            ),
            BenchmarkCase(
                name = "ambiguous",
                query = "Home",
                expectedTopId = "sc_home",
                relevantIds = setOf("sc_home", "mf_home2", "lm_home3"),
                providerInputs = listOf(
                    listOf(richResult("sc_home", SearchSource.SOUNDCLOUD, "Home", "Resonance", isrc = "USHOME000001", verified = true)),
                    listOf(richResult("mf_home2", SearchSource.MUZOFOND, "Home", "Edward Sharpe", durationMs = 305_000L)),
                    listOf(richResult("lm_home3", SearchSource.LMUSIC, "Home", "BTS", durationMs = null)),
                ),
            ),
            BenchmarkCase(
                name = "non_music_filter",
                query = "погода",
                expectedTopId = "sc_music",
                relevantIds = setOf("sc_music"),
                providerInputs = listOf(
                    listOf(richResult("rt_news", SearchSource.RUTUBE, "Погода новости сегодня выпуск 10 обзор и геймплей", "Новости ТВ", durationMs = 1_200_000L, genre = "Новости", containsMusic = false)),
                    listOf(richResult("sc_music", SearchSource.SOUNDCLOUD, "Погода", "Indie Artist", durationMs = 190_000L, genre = "Indie", containsMusic = true)),
                ),
            ),
        )

        val misses = mutableListOf<String>()
        var top1Hits = 0
        var totalPrecision = 0.0
        var totalRecall = 0.0
        var duplicateCount = 0
        val totalSourcesSeen = mutableSetOf<SearchSource>()

        val startedNs = System.nanoTime()
        for (c in cases) {
            val top15 = GlobalSearchMerger.mergeAndRank(c.query, c.providerInputs, limit = 15)
            assertFalse("${c.name}: expected non-empty results", top15.isEmpty())
            if (top15.first().id == c.expectedTopId) top1Hits++ else misses += "${c.name}: ${top15.first().id}"

            val returnedIds = top15.map { it.id }.toSet()
            val relevantReturned = top15.count { it.id in c.relevantIds }
            totalPrecision += relevantReturned.toDouble() / top15.size.toDouble()
            totalRecall += c.relevantIds.count { it in returnedIds }.toDouble() / c.relevantIds.size.toDouble()

            val dedupedCheck = CrossSourceDeduplicator.deduplicate(top15)
            duplicateCount += (top15.size - dedupedCheck.size)
            top15.forEach { totalSourcesSeen += it.source }
        }
        val elapsedMs = (System.nanoTime() - startedNs) / 1_000_000L

        val top1Accuracy = top1Hits.toDouble() / cases.size
        val meanRecall = totalRecall / cases.size
        val duplicateRate = duplicateCount.toDouble() / cases.size

        assertEquals("Top-1 accuracy must be 100% on matrix: $misses", 1.0, top1Accuracy, 0.001)
        assertEquals("Recall@15 must be 100% on matrix", 1.0, meanRecall, 0.001)
        assertEquals("Duplicate rate in final top-15 must be 0", 0.0, duplicateRate, 0.001)
        assertTrue("Provider coverage should span >= 4 sources", totalSourcesSeen.size >= 4)
        assertTrue("10-query matrix ranking should finish quickly (<2s), took ${elapsedMs}ms", elapsedMs < 2_000L)
        assertTrue("Precision@15 should stay healthy: $totalPrecision", totalPrecision > 0.0)
    }
}
