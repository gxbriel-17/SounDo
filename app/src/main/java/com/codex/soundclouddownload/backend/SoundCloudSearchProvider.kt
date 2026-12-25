package com.gxbriel.soundo.backend

import android.content.Context
import com.gxbriel.soundo.backend.AppLogger
import com.gxbriel.soundo.network.NetworkErrorClassifier
import com.gxbriel.soundo.network.NetworkRouteManager
import com.gxbriel.soundo.network.RouteCacheManager
import com.gxbriel.soundo.network.SoundCloudCapability
import com.gxbriel.soundo.network.SoundCloudProbe
import com.gxbriel.soundo.network.SoundCloudProfileRepository
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import org.json.JSONObject

import com.gxbriel.soundo.search.SoundCloudSearchEngine

object SoundCloudSearchProvider {
    private const val TAG = "MusicSearchProvider"
    private const val FALLBACK_BUDGET_MS = 15_000L

    /**
     * Runs an adaptive search query through the ByeDPI route pool using SoundCloud Search V2.
     *
     * If the top strategy produces a network/DPI failure, the candidate pool
     * is traversed within FALLBACK_BUDGET_MS (15s) until one succeeds or all candidates
     * in this slice are exhausted. Tested candidate fingerprints are persisted so a subsequent
     * retry resumes testing the next candidate batch.
     *
     * Content errors (e.g. 403, 429) are NOT retried — they are surfaced immediately.
     */
    suspend fun search(
        context: Context,
        query: String,
        limit: Int = 10,
        offset: Int = 0,
    ): List<TrackSearchResult> = withContext(Dispatchers.IO) {
        val profileId = NetworkRouteManager.getCurrentProfileId(context)
        val repo = SoundCloudProfileRepository.getInstance(context)
        val orderedPool = NetworkRouteManager.buildOrderedPool(
            context = context,
            capability = SoundCloudCapability.SEARCH,
            skipTested = true,
        )
        val tried = mutableSetOf<String>()
        var lastError: Throwable? = null
        var triedDirect = false
        val deadline = System.currentTimeMillis() + FALLBACK_BUDGET_MS

        AppLogger.i(TAG, "SC_ROUTE_OPERATION type=SEARCH pool_size=${orderedPool.size} queryPresent=${query.isNotBlank()}")

        for (strategy in orderedPool) {
            if (strategy.id in tried) continue
            if (System.currentTimeMillis() > deadline) {
                AppLogger.w(TAG, "SC_ROUTE_BUDGET_EXHAUSTED during search elapsed > ${FALLBACK_BUDGET_MS}ms")
                break
            }
            tried += strategy.id
            repo.markFingerprintTested(profileId, strategy.fingerprint)

            AppLogger.i(TAG, "SC_ROUTE_ATTEMPT route=${DownloadDiagnostics.safeLabel(strategy.id)} fingerprintPresent=${strategy.fingerprint.isNotBlank()}")
            val route = try {
                NetworkRouteManager.activateRouteForStrategy(context, strategy.id)
            } catch (e: Throwable) {
                if (e is CancellationException || e is InterruptedException) throw e
                AppLogger.w(TAG, "SC_ROUTE_FAIL route=${DownloadDiagnostics.safeLabel(strategy.id)} failure=${DownloadDiagnostics.failureSummary(e)}")
                lastError = e
                null
            }
            if (route == null) {
                // A broken local proxy runtime affects every strategy using that engine.
                // Try the ordinary direct transport once before spending the whole budget.
                if (!triedDirect) {
                    triedDirect = true
                    try {
                        return@withContext executeSearch(context, query, limit, null, offset)
                    } catch (t: Throwable) {
                        if (t is CancellationException || t is InterruptedException) throw t
                        lastError = t
                    }
                }
                continue
            }

            // Lightweight probe for unproven candidates to avoid slow hanging network requests
            val isPreferred = strategy.id == RouteCacheManager.getLastWorkingStrategy(context)
            val hasPriorSuccess = (repo.getProfile(profileId).records[strategy.id]?.successCount ?: 0) > 0
            if (!isPreferred && !hasPriorSuccess) {
                val probeTimeout = if (strategy.usesAuto) 3500L else 2200L
                val probe = SoundCloudProbe.probeSoundCloudTls(strategy.id, route.proxyUrl, timeoutMs = probeTimeout)
                if (!probe.isTransportSuccess) {
                    RouteCacheManager.recordFailure(context, strategy.id, SoundCloudCapability.SEARCH)
                    AppLogger.i(TAG, "SC_ROUTE_FAIL route=${DownloadDiagnostics.safeLabel(strategy.id)} probeFailed=${probe.error != null} failure=${probe.error?.let { DownloadDiagnostics.failureSummary(it) } ?: "unknown"}")
                    lastError = probe.error ?: SoundCloudException(SoundCloudError.Extraction("Вариант подключения не прошёл проверку"))
                    continue
                }
            }

            val startOpTime = System.currentTimeMillis()
            try {
                val results = executeSearch(context, query, limit, route.proxyUrl, offset)
                val opDuration = System.currentTimeMillis() - startOpTime
                RouteCacheManager.recordSuccess(
                    context = context,
                    strategyId = strategy.id,
                    latencyMs = opDuration,
                    capability = SoundCloudCapability.SEARCH,
                )
                AppLogger.i(TAG, "SC_ROUTE_SUCCESS route=${DownloadDiagnostics.safeLabel(strategy.id)} latency=${opDuration}ms results=${results.size}")
                AppLogger.i(TAG, "SC_ROUTE_SAVE_VALIDATED route=${DownloadDiagnostics.safeLabel(strategy.id)} profileValidated=true")
                return@withContext results
            } catch (t: Throwable) {
                if (t is CancellationException || t is InterruptedException) throw t
                if (NetworkErrorClassifier.isContentError(t)) {
                    AppLogger.i(TAG, "SC_ROUTE_CONTENT_ERROR no_fallback route=${DownloadDiagnostics.safeLabel(strategy.id)} failure=${DownloadDiagnostics.failureSummary(t)}")
                    throw t
                }
                if (!com.gxbriel.soundo.network.NetworkRetryPolicy.shouldTryAnotherRoute(t)) throw t
                val opDuration = System.currentTimeMillis() - startOpTime
                RouteCacheManager.recordFailure(context, strategy.id, SoundCloudCapability.SEARCH)
                AppLogger.i(
                    TAG,
                    "SC_ROUTE_FAIL route=${DownloadDiagnostics.safeLabel(strategy.id)} latency=${opDuration}ms type=${NetworkErrorClassifier.classify(t).name} failure=${DownloadDiagnostics.failureSummary(t)}"
                )
                lastError = t
            }
        }

        AppLogger.i(TAG, "SC_ROUTE_POOL_EXHAUSTED tried=${tried.size}")
        throw lastError
            ?: SoundCloudException(SoundCloudError.Extraction("Не удалось подключиться. Нажмите «Повторить», чтобы продолжить поиск подключения."))
    }

    suspend fun searchOutcome(
        context: Context,
        query: String,
        limit: Int = 5,
        offset: Int = 0,
    ): ProviderSearchOutcome = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) {
            return@withContext ProviderSearchOutcome(SearchSource.SOUNDCLOUD, emptyList(), ProviderStatus.EMPTY)
        }
        val effectiveLimit = limit.coerceIn(1, 20)
        ProviderSearchSupport.getCachedSlice(SearchSource.SOUNDCLOUD, trimmed, offset, effectiveLimit)?.let {
            return@withContext it
        }
        val startedMs = System.currentTimeMillis()
        try {
            // Fetch a slightly deeper first wave so Wave 2 pagination can fill dedup gaps instantaneously
            val fetchLimit = if (offset == 0) maxOf(effectiveLimit * 3, 15) else effectiveLimit
            val allResults = search(context, trimmed, fetchLimit, offset)
            val latencyMs = System.currentTimeMillis() - startedMs
            ProviderSearchSupport.sliceOutcome(
                source = SearchSource.SOUNDCLOUD,
                query = trimmed,
                allResults = allResults,
                offset = offset,
                limit = effectiveLimit,
                latencyMs = latencyMs,
                cacheAll = offset == 0,
            ).let { outcome ->
                // SoundCloud API v2 can still have more tracks beyond offset+fetchLimit
                outcome.copy(hasMore = outcome.hasMore || allResults.size >= fetchLimit)
            }
        } catch (t: Throwable) {
            ProviderSearchSupport.failureOutcome(SearchSource.SOUNDCLOUD, t, System.currentTimeMillis() - startedMs)
        }
    }

    private suspend fun executeSearch(
        context: Context,
        query: String,
        limit: Int,
        proxyUrl: String?,
        offset: Int = 0,
    ): List<TrackSearchResult> {
        return SoundCloudSearchEngine.search(context, query, limit, proxyUrl, offset)
    }
}
