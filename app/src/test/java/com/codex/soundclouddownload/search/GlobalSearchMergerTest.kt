package com.gxbriel.soundo.search

import com.gxbriel.soundo.backend.SearchSource
import com.gxbriel.soundo.backend.TrackSearchResult
import kotlinx.coroutines.CancellationException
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
}
