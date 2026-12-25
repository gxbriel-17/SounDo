package com.gxbriel.soundo.search

import com.gxbriel.soundo.backend.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class SearchV4RegressionTest {
    private fun row(id: String, source: SearchSource, title: String = "Midnight City",
        artist: String = "M83", duration: Long? = 220_000, isrc: String? = null) =
        TrackSearchResult(id, source, title, artist, duration, null,
            "https://${source.name.lowercase()}.example/track/$id", isrc = isrc)

    @Test fun distinctVersionsRemainSeparate() {
        val rows = listOf("", " (Remix)", " (Slowed)", " (Live)", " (Acoustic)").mapIndexed { i, suffix ->
            row("$i", SearchSource.HITMO, "Midnight City$suffix")
        }
        assertEquals(5, GlobalSearchMerger.mergeAndRank("Midnight City", listOf(rows)).size)
    }

    @Test fun conflictingIsrcDoesNotMergeThroughUnknown() {
        val a = row("a", SearchSource.HITMO)
        val b = row("b", SearchSource.MUZOFOND, isrc = "FR-ABC-12-34567")
        val c = row("c", SearchSource.LMUSIC, isrc = "USABC1234567")
        assertEquals(2, CrossSourceDeduplicator.deduplicate(listOf(a, b, c)).size)
    }

    @Test fun normalizedIsrcAndAlternativesSurvive() {
        val a = row("a", SearchSource.HITMO, isrc = "FR-ABC-12-34567")
        val b = row("b", SearchSource.MUZOFOND, duration = null, isrc = "FRABC1234567")
        val group = CrossSourceDeduplicator.deduplicate(listOf(a, b)).single()
        assertEquals(2, group.alternativeSources.size)
        val selected = group.withSelectedSource(group.alternativeSources.last())
        assertEquals(b.canonicalUrl, selected.canonicalUrl)
        assertEquals(b.id, selected.id)
        assertEquals(b.source, selected.source)
    }

    @Test fun unknownDurationRequiresMatchingIdentity() {
        val a = row("a", SearchSource.HITMO, duration = null)
        val b = row("b", SearchSource.LMUSIC, duration = null)
        val c = row("c", SearchSource.ZVYKI, artist = "Other")
        assertEquals(2, CrossSourceDeduplicator.deduplicate(listOf(a, b, c)).size)
    }

    @Test fun numberedTracksAreNotDuplicates() {
        val rows = (1..5).map { row("$it", SearchSource.HITMO, "Artist Hit $it") }
        assertEquals(5, CrossSourceDeduplicator.deduplicate(rows).size)
    }

    @Test fun rankingIndependentOfProviderOrder() {
        val a = row("a", SearchSource.HITMO)
        val b = row("b", SearchSource.SOUNDCLOUD, "Midnight City (Remix)")
        val c = row("c", SearchSource.RUTUBE, "Midnight City", "M83", isrc = "FRABC1234567")
        val first = GlobalSearchMerger.mergeAndRank("M83 Midnight City", listOf(listOf(a), listOf(b), listOf(c)))
        val second = GlobalSearchMerger.mergeAndRank("M83 Midnight City", listOf(listOf(c), listOf(b), listOf(a)))
        assertEquals(first.map { it.id }, second.map { it.id })
    }

    @Test fun requestedRemixBeatsOriginal() {
        val original = row("original", SearchSource.SOUNDCLOUD)
        val remix = row("remix", SearchSource.RUTUBE, "Midnight City (Remix)")
        assertEquals("remix", GlobalSearchMerger.mergeAndRank("Midnight City Remix", listOf(listOf(original, remix))).first().id)
    }

    @Test fun exactMatchBeatsPopularUnrelated() {
        val exact = row("exact", SearchSource.RUTUBE, "Numb", "Linkin Park")
        val popular = row("popular", SearchSource.SOUNDCLOUD, "Unrelated", "Other").copy(playbackCount = 100_000_000)
        assertEquals("exact", GlobalSearchMerger.mergeAndRank("Linkin Park Numb", listOf(listOf(popular, exact))).first().id)
    }

    @Test fun sourceNeutralMusicConfidence() {
        val scores = SearchSource.values().map { MusicCandidateConfidence.evaluate("Artist - Song (Official Video)", "Artist", 200_000, it).score }
        assertEquals(1, scores.distinct().size)
        val news = MusicCandidateConfidence.evaluate("Новости: выпуск 10", "Новости ТВ", 1_200_000, SearchSource.RUTUBE)
        assertFalse(news.isConfidentMusic)
    }

    @Test fun cancellationPropagatesWithoutHanging() = runBlocking {
        val provider = GlobalSearchMerger.SearchWaveProvider(SearchSource.HITMO) { _, _ -> throw CancellationException("cancel") }
        var cancelled = false
        try {
            withTimeout(1_000) { GlobalSearchMerger.executeProgressiveSearchOutcomes("q", listOf(provider)) }
        } catch (_: CancellationException) { cancelled = true }
        assertTrue(cancelled)
    }

    @Test fun qualityMetricsUseLabels() {
        val a = row("a", SearchSource.HITMO)
        val b = row("b", SearchSource.LMUSIC, "Other")
        val metrics = SearchQuality.evaluate(listOf(a, b), { it.id == "a" }, 1, 2, 45)
        assertEquals(0.2, metrics.precisionAt5, 0.0001)
        assertEquals(1.0, metrics.recallAt15, 0.0001)
        assertEquals(2, metrics.providerCoverage)
        assertTrue(metrics.top1Correct)
    }

    @Test fun errorIsDistinctFromEmpty() = runBlocking {
        val failed = GlobalSearchMerger.SearchWaveProvider(SearchSource.HITMO) { _, _ ->
            ProviderSearchOutcome(SearchSource.HITMO, status = ProviderStatus.RATE_LIMITED)
        }
        assertEquals(SearchStatus.ERROR, GlobalSearchMerger.executeProgressiveSearchOutcomes("q", listOf(failed)).status)
        val empty = GlobalSearchMerger.SearchWaveProvider(SearchSource.HITMO) { _, _ ->
            ProviderSearchOutcome(SearchSource.HITMO, status = ProviderStatus.EMPTY)
        }
        assertEquals(SearchStatus.EMPTY, GlobalSearchMerger.executeProgressiveSearchOutcomes("q", listOf(empty)).status)
    }
    @Test fun acousticIsSeparateFromOriginal() {
        val a = row("a", SearchSource.HITMO, "Numb")
        val b = row("b", SearchSource.MUZOFOND, "Numb Acoustic")
        assertEquals(2, CrossSourceDeduplicator.deduplicate(listOf(a, b)).size)
        assertEquals("b", GlobalSearchMerger.mergeAndRank("Numb Acoustic", listOf(listOf(a, b))).first().id)
    }

    @Test fun transliteratedUnknownDurationCanMatch() {
        val a = row("a", SearchSource.HITMO, "\u041d\u043e\u043d \u0441\u0442\u043e\u043f",
            "\u041f\u043e\u0448\u043b\u0430\u044f \u041c\u043e\u043b\u043b\u0438", null)
        val b = row("b", SearchSource.MUZOFOND, "Non stop", "Poshlaya Molly", null)
        assertEquals(1, CrossSourceDeduplicator.deduplicate(listOf(a, b)).size)
    }
}
