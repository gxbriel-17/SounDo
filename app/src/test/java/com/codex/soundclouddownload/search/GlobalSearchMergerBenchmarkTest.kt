package com.gxbriel.soundo.search

import com.gxbriel.soundo.backend.SearchStatus
import com.gxbriel.soundo.backend.SearchSource
import com.gxbriel.soundo.backend.TrackSearchResult
import kotlinx.coroutines.runBlocking
import org.junit.Test

/** Host-JVM diagnostic only; not an Android-device or FPS benchmark. */
class GlobalSearchMergerBenchmarkTest {
    @Test
    fun rankAndProgressiveSearchAt15_100_500Candidates() = runBlocking {
        val sizes = listOf(15, 100, 500)
        for (size in sizes) {
            val candidates = List(size) { index ->
                TrackSearchResult(
                    id = "track-$index",
                    source = SearchSource.entries[index % SearchSource.entries.size],
                    title = "Song title $index",
                    artist = "Artist $index",
                    durationMs = 180_000L + index,
                    artworkUrl = null,
                    canonicalUrl = "https://benchmark.invalid/$index",
                )
            }
            val providers = candidates.chunked((size + 2) / 3).map { batch ->
                suspend { batch }
            }

            repeat(2) {
                GlobalSearchMerger.mergeAndRank("Artist Song", listOf(candidates))
                GlobalSearchMerger.executeProgressiveSearch(
                    query = "Artist Song",
                    providers = providers,
                    perProviderLimit = size,
                    totalLimit = size,
                )
            }

            val rankSamples = LongArray(5)
            val firstSamples = LongArray(5)
            val finalSamples = LongArray(5)
            repeat(5) { sample ->
                val rankStarted = System.nanoTime()
                val ranked = GlobalSearchMerger.mergeAndRank("Artist Song", listOf(candidates))
                rankSamples[sample] = System.nanoTime() - rankStarted
                check(ranked.isNotEmpty())

                val searchStarted = System.nanoTime()
                var firstResultNs: Long? = null
                var finalResultNs: Long? = null
                val result = GlobalSearchMerger.executeProgressiveSearch(
                    query = "Artist Song",
                    providers = providers,
                    perProviderLimit = size,
                    totalLimit = size,
                    onState = { state ->
                        if (state.status == SearchStatus.PARTIAL_RESULTS && firstResultNs == null) {
                            firstResultNs = System.nanoTime() - searchStarted
                        }
                        if (state.status == SearchStatus.RESULTS) {
                            finalResultNs = System.nanoTime() - searchStarted
                        }
                    },
                )
                check(result.results.isNotEmpty())
                firstSamples[sample] = firstResultNs ?: finalResultNs ?: error("No result callback")
                finalSamples[sample] = finalResultNs ?: error("No final result callback")
            }

            println(
                "SEARCH_BENCH hostJVM candidates=$size " +
                    "rankMedianUs=${medianMicros(rankSamples)} " +
                    "firstResultMedianUs=${medianMicros(firstSamples)} " +
                    "finalResultMedianUs=${medianMicros(finalSamples)} samples=5",
            )
        }
    }

    private fun medianMicros(samplesNs: LongArray): Long =
        samplesNs.sorted()[samplesNs.size / 2] / 1_000L
}
