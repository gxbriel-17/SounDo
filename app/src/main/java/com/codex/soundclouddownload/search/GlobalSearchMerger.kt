package com.gxbriel.soundo.search

import com.gxbriel.soundo.backend.ProviderSearchOutcome
import com.gxbriel.soundo.backend.ProviderStatus
import com.gxbriel.soundo.backend.SearchSource
import com.gxbriel.soundo.backend.SearchStatus
import com.gxbriel.soundo.backend.TrackSearchResult
import com.gxbriel.soundo.backend.TrackSearchState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

object GlobalSearchMerger {
    data class ProviderOutcome(val results: List<TrackSearchResult>, val failed: Boolean)
    data class SearchWaveProvider(
        val source: SearchSource,
        val supportsPagination: Boolean = true,
        val fetch: suspend (limit: Int, offset: Int) -> ProviderSearchOutcome,
    )

    suspend fun runProviderSafely(block: suspend () -> List<TrackSearchResult>): ProviderOutcome = try {
        ProviderOutcome(block(), false)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        ProviderOutcome(emptyList(), true)
    }

    /** Compatibility entry point for existing callers and offline benchmarks. */
    suspend fun executeProgressiveSearch(
        query: String,
        providers: List<suspend () -> List<TrackSearchResult>>,
        perProviderLimit: Int = 5,
        totalLimit: Int = 15,
        onState: (TrackSearchState) -> Unit = {},
    ): TrackSearchState = coroutineScope {
        onState(TrackSearchState(query, SearchStatus.SEARCHING))
        val channel = Channel<Result<ProviderOutcome>>(providers.size.coerceAtLeast(1))
        providers.forEach { provider -> launch {
            val outcome = try { Result.success(runProviderSafely(provider)) }
                catch (e: CancellationException) { Result.failure(e) }
            channel.send(outcome)
        } }
        val completed = mutableListOf<ProviderOutcome>()
        var rows = emptyList<TrackSearchResult>()
        repeat(providers.size) { index ->
            completed += channel.receive().getOrThrow()
            rows = withContext(Dispatchers.Default) {
                mergeAndRank(query, completed.map { it.results.take(perProviderLimit) }, totalLimit)
            }
            if (index < providers.lastIndex && rows.isNotEmpty())
                onState(TrackSearchState(query, SearchStatus.PARTIAL_RESULTS, rows))
        }
        val status = when {
            rows.isNotEmpty() -> SearchStatus.RESULTS
            completed.isNotEmpty() && completed.all { it.failed } -> SearchStatus.ERROR
            else -> SearchStatus.EMPTY
        }
        TrackSearchState(query, status, rows).also(onState)
    }

    suspend fun executeProgressiveSearchOutcomes(
        query: String,
        providers: List<SearchWaveProvider>,
        perProviderLimit: Int = 5,
        wave2PerProviderLimit: Int = 10,
        totalLimit: Int = 15,
        onState: (TrackSearchState) -> Unit = {},
    ): TrackSearchState = coroutineScope {
        if (providers.isEmpty()) {
            return@coroutineScope TrackSearchState(query, SearchStatus.EMPTY).also(onState)
        }
        val searchStarted = System.nanoTime()
        val outcomes = LinkedHashMap<SearchSource, ProviderSearchOutcome>(providers.size)
        for (p in providers) {
            outcomes[p.source] = ProviderSearchOutcome(p.source, status = ProviderStatus.SEARCHING)
        }
        val collected = LinkedHashMap<SearchSource, MutableList<TrackSearchResult>>(providers.size)
        onState(
            TrackSearchState(
                query = query,
                status = SearchStatus.SEARCHING,
                soundCloudLoading = providers.any { it.source == SearchSource.SOUNDCLOUD },
                providerOutcomes = outcomes.toMap(),
            ),
        )
        suspend fun wave(active: List<SearchWaveProvider>, offset: Int, limit: Int, budgetMs: Long) {
            val channel = Channel<Result<ProviderSearchOutcome>>(active.size.coerceAtLeast(1))
            active.forEach { provider ->
                launch {
                    val started = System.nanoTime()
                    val result = try {
                        val value = withTimeoutOrNull(budgetMs) { provider.fetch(limit, offset) }
                            ?: ProviderSearchOutcome(
                                source = provider.source,
                                status = ProviderStatus.TIMEOUT,
                                latencyMs = (System.nanoTime() - started) / 1_000_000,
                                error = "timeout",
                            )
                        Result.success(value)
                    } catch (e: CancellationException) {
                        Result.failure(e)
                    } catch (e: Exception) {
                        Result.success(
                            ProviderSearchOutcome(
                                source = provider.source,
                                status = ProviderStatus.FAILED,
                                latencyMs = (System.nanoTime() - started) / 1_000_000,
                                error = e.message ?: e.javaClass.simpleName,
                            ),
                        )
                    }
                    channel.send(result)
                }
            }
            repeat(active.size) { index ->
                val outcome = channel.receive().getOrThrow()
                if (offset == 0) {
                    outcomes[outcome.source] = outcome
                    collected[outcome.source] = outcome.results.take(limit).toMutableList()
                } else if (outcome.status == ProviderStatus.SUCCESS && outcome.results.isNotEmpty()) {
                    val mergedList = collected.getOrPut(outcome.source) { mutableListOf() }
                    val existingKeys = mergedList.mapTo(HashSet()) { "${it.source.name}:${it.id}" }
                    for (r in outcome.results) {
                        if (existingKeys.add("${r.source.name}:${r.id}")) mergedList.add(r)
                    }
                    val prev = outcomes[outcome.source]
                    outcomes[outcome.source] = outcome.copy(
                        results = mergedList.toList(),
                        latencyMs = (prev?.latencyMs ?: 0L) + outcome.latencyMs,
                    )
                } else if (offset > 0) {
                    val previous = outcomes[outcome.source]
                    if (previous != null) outcomes[outcome.source] = outcome.copy(
                        results = collected[outcome.source].orEmpty().toList(),
                        latencyMs = previous.latencyMs + outcome.latencyMs,
                    )
                }
                val rows = withContext(Dispatchers.Default) {
                    mergeAndRank(query, collected.values.toList(), totalLimit)
                }
                if (index < active.lastIndex && (rows.isNotEmpty() || offset == 0)) {
                    onState(
                        TrackSearchState(
                            query = query,
                            status = if (rows.isNotEmpty()) SearchStatus.PARTIAL_RESULTS else SearchStatus.SEARCHING,
                            results = rows,
                            soundCloudLoading = outcomes[SearchSource.SOUNDCLOUD]?.status == ProviderStatus.SEARCHING,
                            providerOutcomes = outcomes.toMap(),
                        ),
                    )
                }
            }
        }
        wave(providers, 0, perProviderLimit, 18_000)
        var rows = withContext(Dispatchers.Default) {
            mergeAndRank(query, collected.values.toList(), totalLimit)
        }
        // Wave 2 adaptive fetch only when deduplication left fewer than totalLimit unique results.
        if (rows.size < totalLimit) {
            val next = providers.filter {
                it.supportsPagination &&
                    outcomes[it.source]?.status == ProviderStatus.SUCCESS &&
                    outcomes[it.source]?.hasMore == true
            }
            if (next.isNotEmpty()) {
                if (rows.isNotEmpty()) {
                    onState(
                        TrackSearchState(
                            query = query,
                            status = SearchStatus.PARTIAL_RESULTS,
                            results = rows,
                            providerOutcomes = outcomes.toMap(),
                        ),
                    )
                }
                wave(next, perProviderLimit, wave2PerProviderLimit, 6_000)
                rows = withContext(Dispatchers.Default) {
                    mergeAndRank(query, collected.values.toList(), totalLimit)
                }
            }
        }
        val allGroups = withContext(Dispatchers.Default) {
            mergeAndRank(query, collected.toSortedMap(compareBy { it.ordinal }).values.toList())
        }
        rows = allGroups.take(totalLimit.coerceAtLeast(0))
        val finalOutcomes = outcomes.mapValues { (source, outcome) ->
            val candidates = collected[source].orEmpty().distinctBy { it.id }
            val primaryCount = allGroups.count { it.source == source }
            val represented = allGroups.sumOf { group -> group.alternativeSources.count { it.source == source } }
            outcome.copy(candidateCount = candidates.size, uniqueCount = primaryCount,
                duplicateCount = (represented - primaryCount).coerceAtLeast(0))
        }
        if (com.gxbriel.soundo.BuildConfig.DEBUG) {
            val quality = SearchQuality.evaluate(rows, { false }, 0,
                collected.values.sumOf { it.size }, (System.nanoTime() - searchStarted) / 1_000_000)
            com.gxbriel.soundo.backend.AppLogger.d("SearchV4",
                "candidates=${quality.candidatesBefore} groups=${allGroups.size} shown=${rows.size} " +
                    "coverage=${quality.providerCoverage} missingDuration=${quality.missingDurationRate} " +
                    "incompleteMetadata=${quality.incompleteMetadataRate} latencyMs=${quality.latencyMs}")
        }
        val failed = setOf(ProviderStatus.FAILED, ProviderStatus.TIMEOUT, ProviderStatus.RATE_LIMITED, ProviderStatus.DISABLED, ProviderStatus.CANCELLED)
        val status = when {
            rows.isNotEmpty() -> SearchStatus.RESULTS
            outcomes.isNotEmpty() && outcomes.values.all { it.status in failed } -> SearchStatus.ERROR
            else -> SearchStatus.EMPTY
        }
        TrackSearchState(query, status, rows, soundCloudLoading = false, providerOutcomes = finalOutcomes).also(onState)
    }

    fun mergeAndRank(
        query: String,
        providerResults: List<List<TrackSearchResult>>,
        limit: Int = Int.MAX_VALUE,
    ): List<TrackSearchResult> {
        val allItems = providerResults.flatten().filter { it.title.isNotBlank() && it.canonicalUrl.isNotBlank() }
        if (allItems.isEmpty()) return emptyList()

        val candidates = SearchCandidate.fromResults(allItems)
        val intent = QueryIntentAnalyzer.analyze(query)
        val ranked = CandidateRanker.rank(query, candidates, intent, CandidateArtistResolver.resolve(query, candidates))
        val deduplicated = CrossSourceDeduplicator.deduplicate(
            results = ranked.map { it.track.result },
            durationToleranceMs = 5_000L,
            preferAudioSourceSwap = false,
        )
        return if (limit < deduplicated.size) deduplicated.take(limit.coerceAtLeast(0)) else deduplicated
    }
}
