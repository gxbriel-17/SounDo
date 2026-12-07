package com.gxbriel.soundo.search

import com.gxbriel.soundo.backend.SearchStatus
import com.gxbriel.soundo.backend.TrackSearchResult
import com.gxbriel.soundo.backend.TrackSearchState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs

typealias ProviderSearchOutcome = GlobalSearchMerger.ProviderOutcome

/**
 * Pure, testable global search merger and deduplicator across all providers.
 *
 * Ranks combined candidates by relevance using [UniversalSearchRanker] regardless of
 * source order, and conservatively deduplicates confident cross-source matches without
 * collapsing distinct versions (remix, live, cover, etc.).
 */
object GlobalSearchMerger {

    private const val DURATION_TOLERANCE_MS = 5_000L

    data class ProviderOutcome(
        val results: List<TrackSearchResult>,
        val failed: Boolean,
    )

    suspend fun runProviderSafely(block: suspend () -> List<TrackSearchResult>): ProviderOutcome {
        return try {
            ProviderOutcome(results = block(), failed = false)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            ProviderOutcome(results = emptyList(), failed = true)
        }
    }

    /**
     * Runs [providers] concurrently and emits progressive [TrackSearchState] updates
     * (`SEARCHING` -> `PARTIAL_RESULTS` -> `RESULTS`/`EMPTY`/`ERROR`) as each provider completes.
     */
    suspend fun executeProgressiveSearch(
        query: String,
        providers: List<suspend () -> List<TrackSearchResult>>,
        perProviderLimit: Int = 5,
        totalLimit: Int = 15,
        onState: (TrackSearchState) -> Unit = {},
    ): TrackSearchState {
        if (providers.isEmpty()) {
            val emptyState = TrackSearchState(query = query, status = SearchStatus.EMPTY)
            onState(emptyState)
            return emptyState
        }

        onState(TrackSearchState(query = query, status = SearchStatus.SEARCHING))

        return coroutineScope {
            val channel = Channel<ProviderOutcome>(providers.size)
            for (provider in providers) {
                launch {
                    channel.send(runProviderSafely(provider))
                }
            }

            val completed = ArrayList<ProviderOutcome>(providers.size)
            var latestMerged: List<TrackSearchResult> = emptyList()

            repeat(providers.size) { index ->
                completed.add(channel.receive())
                latestMerged = mergeAndRank(
                    query = query,
                    providerResults = completed.map { it.results.take(perProviderLimit) },
                    limit = totalLimit,
                )
                val isLast = index == providers.size - 1
                if (!isLast && latestMerged.isNotEmpty()) {
                    onState(
                        TrackSearchState(
                            query = query,
                            status = SearchStatus.PARTIAL_RESULTS,
                            results = latestMerged,
                        ),
                    )
                }
            }

            val finalStatus = when {
                latestMerged.isNotEmpty() -> SearchStatus.RESULTS
                completed.all { it.failed } -> SearchStatus.ERROR
                else -> SearchStatus.EMPTY
            }
            val finalState = TrackSearchState(
                query = query,
                status = finalStatus,
                results = latestMerged,
            )
            onState(finalState)
            finalState
        }
    }

    fun mergeAndRank(
        query: String,
        providerResults: List<List<TrackSearchResult>>,
        limit: Int = Int.MAX_VALUE,
    ): List<TrackSearchResult> {
        val allItems = providerResults.flatten()
        if (allItems.isEmpty()) return emptyList()

        // Map each TrackSearchResult to a SoundCloudSearchTrack for global ranking,
        // using a unique synthetic key so identical URLs/IDs across sources don't collide before dedup.
        val keyToItem = LinkedHashMap<String, TrackSearchResult>(allItems.size)
        val mappedTracks = allItems.mapIndexed { index, item ->
            val syntheticId = "${index}_${item.source.name}_${item.id}"
            keyToItem[syntheticId] = item
            SoundCloudSearchTrack(
                id = syntheticId,
                title = item.title,
                uploader = SoundCloudSearchUser(
                    id = "u_$syntheticId",
                    username = item.artist,
                ),
                canonicalUrl = item.canonicalUrl,
                durationMs = item.durationMs ?: 0L,
                publisherMetadata = PublisherMetadata(artist = item.artist),
            )
        }

        val intent = QueryIntentAnalyzer.analyze(query)
        val ranked = UniversalSearchRanker.rank(
            query = query,
            candidates = mappedTracks,
            intent = intent,
        )

        val accepted = ArrayList<TrackSearchResult>(ranked.size)
        val seenUrls = HashSet<String>(ranked.size)

        for (scored in ranked) {
            val item = keyToItem[scored.track.id] ?: continue
            val urlKey = item.canonicalUrl.trim()
            if (urlKey.isNotEmpty() && !seenUrls.add(urlKey)) {
                continue
            }
            if (isConfidentDuplicate(item, accepted)) {
                continue
            }
            accepted.add(item)
        }

        return if (limit < accepted.size) accepted.take(limit) else accepted
    }

    private fun isConfidentDuplicate(
        candidate: TrackSearchResult,
        accepted: List<TrackSearchResult>,
    ): Boolean {
        val candTitle = TextNormalizer.normalizeForComparison(candidate.title)
        val candArtist = TextNormalizer.normalizeForComparison(candidate.artist)
        if (candTitle.isBlank() || candArtist.isBlank()) return false

        val candVariants = VariantClassifier.detectVariants(candidate.title).map { it.category }.toSet()

        for (existing in accepted) {
            if (TextNormalizer.normalizeForComparison(existing.title) != candTitle) continue
            if (TextNormalizer.normalizeForComparison(existing.artist) != candArtist) continue
            if (VariantClassifier.detectVariants(existing.title).map { it.category }.toSet() != candVariants) continue

            val d1 = candidate.durationMs
            val d2 = existing.durationMs
            if (d1 == null || d2 == null || d1 <= 0L || d2 <= 0L) {
                continue
            }
            if (abs(d1 - d2) > DURATION_TOLERANCE_MS) {
                continue
            }
            return true
        }
        return false
    }
}
