package com.gxbriel.soundo.search

import com.gxbriel.soundo.backend.SearchSource
import com.gxbriel.soundo.backend.SearchStatus
import com.gxbriel.soundo.backend.TrackSearchResult
import com.gxbriel.soundo.backend.TrackSearchState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlobalSearchMergerTest {

    private fun item(
        id: String,
        source: SearchSource,
        title: String,
        artist: String,
        durationMs: Long? = 200_000L,
        url: String = "https://${source.name.lowercase()}.example/$id",
    ) = TrackSearchResult(
        id = id,
        source = source,
        title = title,
        artist = artist,
        durationMs = durationMs,
        artworkUrl = null,
        canonicalUrl = url,
    )

    @Test
    fun strongResultFromLastSourceBeatsWeakResultFromFirstSource() {
        val weakHitmo = item("h1", SearchSource.HITMO, "Fade (Slowed Bass Edit)", "Unknown DJ")
        val exactRutube = item("r1", SearchSource.RUTUBE, "Fade", "Alan Walker")

        val merged = GlobalSearchMerger.mergeAndRank(
            query = "Alan Walker Fade",
            providerResults = listOf(listOf(weakHitmo), emptyList(), listOf(exactRutube)),
        )

        assertEquals("r1", merged.first().id)
    }

    @Test
    fun orderOfProvidersDoesNotChangeTopResult() {
        val exactSc = item("s1", SearchSource.SOUNDCLOUD, "Midnight City", "M83")
        val weakHm = item("h1", SearchSource.HITMO, "Midnight City Remix", "Random")

        val order1 = GlobalSearchMerger.mergeAndRank("M83 Midnight City", listOf(listOf(weakHm), listOf(exactSc)))
        val order2 = GlobalSearchMerger.mergeAndRank("M83 Midnight City", listOf(listOf(exactSc), listOf(weakHm)))

        assertEquals(order1.first().title, order2.first().title)
        assertEquals("Midnight City", order1.first().title)
    }

    @Test
    fun crossSourceDuplicatesWithDifferentUrlsAreDeduplicated() {
        val hm = item("h1", SearchSource.HITMO, "Numb", "Linkin Park", durationMs = 187_000L, url = "https://hitmo.example/1")
        val sc = item("s1", SearchSource.SOUNDCLOUD, "Numb", "Linkin Park", durationMs = 188_000L, url = "https://soundcloud.com/lp/numb")

        val merged = GlobalSearchMerger.mergeAndRank(
            query = "Linkin Park Numb",
            providerResults = listOf(listOf(hm), listOf(sc)),
        )

        assertEquals(1, merged.size)
    }

    @Test
    fun dedupDurationBoundaryIsInclusive() {
        val first = item("a", SearchSource.HITMO, "Song", "Artist", 180_000L)
        val boundary = item("b", SearchSource.SOUNDCLOUD, "Song", "Artist", 185_000L)
        val outside = item("c", SearchSource.RUTUBE, "Song", "Artist", 185_001L)
        assertEquals(1, GlobalSearchMerger.mergeAndRank("Artist Song", listOf(listOf(first, boundary))).size)
        assertEquals(2, GlobalSearchMerger.mergeAndRank("Artist Song", listOf(listOf(first, outside))).size)
    }

    @Test
    fun durationDeduplicationRemainsAcceptedOnlyAndNonTransitive() {
        val first = item("first", SearchSource.HITMO, "Song", "Artist", 180_000L)
        val nearFirst = item("near-first", SearchSource.SOUNDCLOUD, "Song", "Artist", 185_000L)
        val nearRejected = item("near-rejected", SearchSource.RUTUBE, "Song", "Artist", 190_000L)

        val merged = GlobalSearchMerger.mergeAndRank(
            query = "Artist Song",
            providerResults = listOf(listOf(first, nearFirst, nearRejected)),
        )

        // The middle candidate is rejected against the first. It must not become a
        // comparison anchor that also removes the third candidate.
        assertEquals(listOf("first", "near-rejected"), merged.map { it.id })
    }

    @Test
    fun progressiveCallbacksRemainOnCallingThread() = runBlocking {
        val callingThread = Thread.currentThread()
        val states = mutableListOf<TrackSearchState>()
        val finalState = GlobalSearchMerger.executeProgressiveSearch(
            query = "Artist Song",
            providers = listOf(
                { listOf(item("a", SearchSource.HITMO, "Song", "Artist")) },
                { delay(25); listOf(item("b", SearchSource.RUTUBE, "Other", "Artist")) },
            ),
            onState = {
                assertTrue(Thread.currentThread() === callingThread)
                states.add(it)
            },
        )
        assertEquals(SearchStatus.SEARCHING, states.first().status)
        assertEquals(finalState, states.last())
    }

    @Test
    fun distinctVersionsAreNotCollapsed() {
        val orig = item("1", SearchSource.SOUNDCLOUD, "Numb", "Linkin Park", durationMs = 187_000L)
        val remix = item("2", SearchSource.HITMO, "Numb (Club Remix)", "Linkin Park", durationMs = 210_000L)
        val live = item("3", SearchSource.RUTUBE, "Numb (Live)", "Linkin Park", durationMs = 195_000L)

        val merged = GlobalSearchMerger.mergeAndRank(
            query = "Linkin Park Numb",
            providerResults = listOf(listOf(orig), listOf(remix), listOf(live)),
        )

        assertEquals(3, merged.size)
    }

    @Test
    fun runProviderSafelyDistinguishesFailureAndRethrowsCancellation() = runBlocking {
        val ok = GlobalSearchMerger.runProviderSafely { emptyList() }
        assertFalse(ok.failed)

        val err = GlobalSearchMerger.runProviderSafely { throw RuntimeException("network timeout") }
        assertTrue(err.failed)

        var cancelled = false
        try {
            GlobalSearchMerger.runProviderSafely { throw CancellationException("cancelled") }
        } catch (_: CancellationException) {
            cancelled = true
        }
        assertTrue(cancelled)
    }

    @Test
    fun unknownDurationTracksWithDifferentUrlsAreNotCollapsed() {
        val t1 = item("1", SearchSource.HITMO, "Numb", "Linkin Park", durationMs = null, url = "https://hitmo.example/1")
        val t2 = item("2", SearchSource.RUTUBE, "Numb", "Linkin Park", durationMs = 0L, url = "https://rutube.example/2")

        val merged = GlobalSearchMerger.mergeAndRank(
            query = "Linkin Park Numb",
            providerResults = listOf(listOf(t1), listOf(t2)),
        )

        assertEquals(2, merged.size)
    }

    @Test
    fun duplicateIdsAcrossDifferentSourcesArePreservedWhenDifferentTracks() {
        val hm = item("100", SearchSource.HITMO, "Alpha", "Artist A", durationMs = 180_000L)
        val sc = item("100", SearchSource.SOUNDCLOUD, "Beta", "Artist B", durationMs = 210_000L)

        val merged = GlobalSearchMerger.mergeAndRank(
            query = "Alpha",
            providerResults = listOf(listOf(hm), listOf(sc)),
        )

        assertEquals(2, merged.size)
    }

    @Test
    fun universalRankerDistinctByCanonicalUrlKeepsHighestScoredCandidate() {
        val url = "https://soundcloud.com/artist/song"
        val weak = SoundCloudSearchTrack(
            id = "weak",
            title = "Song Cover Edit",
            uploader = SoundCloudSearchUser(id = "u1", username = "Random"),
            canonicalUrl = url,
            playbackCount = 100L,
        )
        val strong = SoundCloudSearchTrack(
            id = "strong",
            title = "Song",
            uploader = SoundCloudSearchUser(id = "u2", username = "Artist", verified = true),
            canonicalUrl = url,
            publisherMetadata = PublisherMetadata(artist = "Artist", isrc = "US1234567890"),
            playbackCount = 1_000_000L,
        )

        val ranked = UniversalSearchRanker.rank("Artist Song", listOf(weak, strong))
        assertEquals(1, ranked.size)
        assertEquals("strong", ranked.first().track.id)
    }

    @Test
    fun progressiveSearchEmitsPartialThenFinalAndHandlesFailuresAndCancellation() = runBlocking {
        val states = mutableListOf<TrackSearchState>()
        val finalOk = GlobalSearchMerger.executeProgressiveSearch(
            query = "Alan Walker Fade",
            providers = listOf(
                { delay(10); listOf(item("h1", SearchSource.HITMO, "Fade (Remix)", "DJ")) },
                { delay(30); throw RuntimeException("SC down") },
                { delay(50); listOf(item("r1", SearchSource.RUTUBE, "Fade", "Alan Walker")) },
            ),
            onState = { states.add(it) },
        )

        assertEquals(SearchStatus.SEARCHING, states.first().status)
        assertTrue(states.any { it.status == SearchStatus.PARTIAL_RESULTS })
        assertEquals(SearchStatus.RESULTS, finalOk.status)
        assertEquals("r1", finalOk.results.first().id)

        val allFailed = GlobalSearchMerger.executeProgressiveSearch(
            query = "test",
            providers = listOf(
                { throw RuntimeException("err1") },
                { throw RuntimeException("err2") },
            ),
        )
        assertEquals(SearchStatus.ERROR, allFailed.status)

        val allEmpty = GlobalSearchMerger.executeProgressiveSearch(
            query = "test",
            providers = listOf(
                { emptyList() },
                { throw RuntimeException("err2") },
            ),
        )
        assertEquals(SearchStatus.EMPTY, allEmpty.status)

        val job = launch {
            GlobalSearchMerger.executeProgressiveSearch(
                query = "cancel",
                providers = listOf({ delay(5000); emptyList() }),
            )
        }
        delay(20)
        job.cancel()
        job.join()
        assertTrue(job.isCancelled)
    }
}
