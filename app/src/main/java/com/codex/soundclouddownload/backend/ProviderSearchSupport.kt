package com.gxbriel.soundo.backend

import android.content.Context
import android.util.LruCache
import com.gxbriel.soundo.backend.hitmo.HitmoProvider
import com.gxbriel.soundo.backend.lmusic.LmusicProvider
import com.gxbriel.soundo.backend.lmusic.LmusicSearchProvider
import com.gxbriel.soundo.backend.muzofond.MuzofondProvider
import com.gxbriel.soundo.backend.muzofond.MuzofondSearchProvider
import com.gxbriel.soundo.backend.zvyki.ZvykiProvider
import com.gxbriel.soundo.backend.zvyki.ZvykiSearchProvider
import com.gxbriel.soundo.search.GlobalSearchMerger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException

internal object ProviderSearchSupport {
    private const val PAGE_CACHE_TTL_MS = 30_000L

    private data class CachedPage(
        val results: List<TrackSearchResult>,
        val savedAtMs: Long,
        val nextUrl: String? = null,
    )

    private val pageCache = LruCache<String, CachedPage>(24)

    private fun cacheKey(source: SearchSource, query: String): String =
        "${source.name}:${query.trim().lowercase()}"

    fun cachePageResults(source: SearchSource, query: String, results: List<TrackSearchResult>, nextUrl: String? = null) {
        if (results.isEmpty()) return
        pageCache.put(cacheKey(source, query), CachedPage(results, System.currentTimeMillis(), nextUrl))
    }

    fun getCachedSlice(
        source: SearchSource,
        query: String,
        offset: Int,
        limit: Int,
    ): ProviderSearchOutcome? {
        if (offset <= 0) return null
        val entry = pageCache.get(cacheKey(source, query)) ?: return null
        if (System.currentTimeMillis() - entry.savedAtMs > PAGE_CACHE_TTL_MS) {
            pageCache.remove(cacheKey(source, query))
            return null
        }
        val slice = entry.results.drop(offset).take(limit)
        if (entry.nextUrl != null && slice.size < limit) return null
        val hasMore = entry.results.size > offset + slice.size || entry.nextUrl != null
        return ProviderSearchOutcome(
            source = source,
            results = slice,
            status = if (slice.isEmpty()) ProviderStatus.EMPTY else ProviderStatus.SUCCESS,
            latencyMs = 0L,
            hasMore = hasMore,
        )
    }

    fun nextPage(source: SearchSource, query: String, offset: Int): Pair<String, List<TrackSearchResult>>? {
        if (offset <= 0) return null
        val entry = pageCache.get(cacheKey(source, query)) ?: return null
        if (System.currentTimeMillis() - entry.savedAtMs > PAGE_CACHE_TTL_MS) return null
        return entry.nextUrl?.let { it to entry.results.drop(offset) }
    }

    /** Accept only a search page on the same HTTPS origin. */
    fun nextSearchUrl(html: String, base: String, source: SearchSource): String? {
        val href = Regex("""href\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        val raw = when (source) {
            SearchSource.HITMO -> href.findAll(html).map { it.groupValues[1] }
                .firstOrNull { it.contains("/search/start/48?") }
            SearchSource.ZVYKI -> {
                val tag = Regex("""<(?:link|a)\b[^>]*\brel\s*=\s*["']next["'][^>]*>""", RegexOption.IGNORE_CASE)
                    .find(html)?.value
                tag?.let { href.find(it)?.groupValues?.get(1) }
            }
            else -> null
        } ?: return null
        return try {
            val origin = java.net.URI(base)
            val next = origin.resolve(raw.replace("&amp;", "&"))
            next.toString().takeIf { next.scheme == "https" && next.host.equals(origin.host, true) &&
                next.userInfo == null && next.port == origin.port && next.path.startsWith("/search/") }
        } catch (_: Exception) { null }
    }

    fun sliceOutcome(
        source: SearchSource,
        query: String,
        allResults: List<TrackSearchResult>,
        offset: Int,
        limit: Int,
        latencyMs: Long,
        cacheAll: Boolean = true,
        nextUrl: String? = null,
    ): ProviderSearchOutcome {
        if (cacheAll && offset == 0 && allResults.isNotEmpty()) {
            cachePageResults(source, query, allResults, nextUrl)
        }
        val slice = if (offset > 0) allResults.drop(offset).take(limit) else allResults.take(limit)
        val hasMore = allResults.size > offset + slice.size || nextUrl != null
        return ProviderSearchOutcome(
            source = source,
            results = slice,
            status = if (slice.isEmpty()) ProviderStatus.EMPTY else ProviderStatus.SUCCESS,
            latencyMs = latencyMs,
            hasMore = hasMore,
        )
    }

    fun httpFailure(source: SearchSource, statusCode: Int, latencyMs: Long): ProviderSearchOutcome {
        val status = when (statusCode) {
            429 -> ProviderStatus.RATE_LIMITED
            408, 504 -> ProviderStatus.TIMEOUT
            else -> ProviderStatus.FAILED
        }
        return ProviderSearchOutcome(
            source = source,
            results = emptyList(),
            status = status,
            latencyMs = latencyMs,
            error = "HTTP $statusCode",
        )
    }

    fun failureOutcome(source: SearchSource, t: Throwable, latencyMs: Long): ProviderSearchOutcome {
        if (t is CancellationException || t is InterruptedException) throw t
        val msg = t.message.orEmpty()
        val status = when {
            t is SocketTimeoutException ||
                t is InterruptedIOException ||
                t is TimeoutCancellationException ||
                msg.contains("timeout", ignoreCase = true) ||
                msg.contains("timed out", ignoreCase = true) -> ProviderStatus.TIMEOUT
            msg.contains("429") || msg.contains("rate limit", ignoreCase = true) -> ProviderStatus.RATE_LIMITED
            else -> ProviderStatus.FAILED
        }
        return ProviderSearchOutcome(
            source = source,
            results = emptyList(),
            status = status,
            latencyMs = latencyMs,
            error = DownloadDiagnostics.failureSummary(t),
        )
    }

    inline fun executeCachedHtmlSearch(
        source: SearchSource,
        enabled: Boolean,
        query: String,
        limit: Int,
        offset: Int,
        cooldownUntilMs: Long,
        onSuccess: () -> Unit,
        onFailure: (statusCode: Int) -> Unit,
        fetchAndMap: (trimmedQuery: String) -> Pair<Int, List<TrackSearchResult>>,
    ): ProviderSearchOutcome {
        if (!enabled) return ProviderSearchOutcome(source, emptyList(), ProviderStatus.DISABLED)
        val trimmed = query.trim()
        if (trimmed.isBlank()) return ProviderSearchOutcome(source, emptyList(), ProviderStatus.EMPTY)
        val effectiveLimit = limit.coerceIn(1, 20)
        getCachedSlice(source, trimmed, offset, effectiveLimit)?.let { return it }
        if (offset > 0) return ProviderSearchOutcome(source, status = ProviderStatus.EMPTY)
        if (System.currentTimeMillis() < cooldownUntilMs) {
            return ProviderSearchOutcome(source, emptyList(), ProviderStatus.FAILED, error = "circuit cooldown")
        }
        val startedMs = System.currentTimeMillis()
        return try {
            val (statusCode, mappedAll) = fetchAndMap(trimmed)
            val latencyMs = System.currentTimeMillis() - startedMs
            if (statusCode !in 200..299) {
                onFailure(statusCode)
                httpFailure(source, statusCode, latencyMs)
            } else {
                onSuccess()
                sliceOutcome(source, trimmed, mappedAll, offset, effectiveLimit, latencyMs)
            }
        } catch (t: Throwable) {
            val latencyMs = System.currentTimeMillis() - startedMs
            val outcome = failureOutcome(source, t, latencyMs)
            onFailure(0)
            outcome
        }
    }

    fun buildWaveProviders(
        context: Context,
        query: String,
    ): List<GlobalSearchMerger.SearchWaveProvider> = listOf(
        GlobalSearchMerger.SearchWaveProvider(SearchSource.MUZOFOND) { limit, offset ->
            MuzofondSearchProvider.searchOutcome(query, limit = limit, offset = offset)
        },
        GlobalSearchMerger.SearchWaveProvider(SearchSource.LMUSIC) { limit, offset ->
            LmusicSearchProvider.searchOutcome(query, limit = limit, offset = offset)
        },
        GlobalSearchMerger.SearchWaveProvider(SearchSource.ZVYKI) { limit, offset ->
            ZvykiSearchProvider.searchOutcome(query, limit = limit, offset = offset)
        },
        GlobalSearchMerger.SearchWaveProvider(SearchSource.HITMO) { limit, offset ->
            HitmoSearchProvider.searchOutcome(query, limit = limit, offset = offset)
        },
        GlobalSearchMerger.SearchWaveProvider(SearchSource.SOUNDCLOUD) { limit, offset ->
            SoundCloudSearchProvider.searchOutcome(context, query, limit = limit, offset = offset)
        },
        GlobalSearchMerger.SearchWaveProvider(SearchSource.RUTUBE) { limit, offset ->
            RutubeSearchProvider.searchOutcome(query, limit = limit, offset = offset)
        },
    )

    suspend fun fetchMetadataForSearchResult(
        context: Context,
        result: TrackSearchResult,
    ): SoundCloudMetadata {
        // Search catalogs supply a direct download URL. Retain it across permission
        // recreation, including when the catalog has no public track page.
        val direct = result.downloadUrl
        val directMetadata = if (direct != null) when (result.source) {
            SearchSource.HITMO -> com.gxbriel.soundo.backend.hitmo.HitmoTrack(
                result.id, result.title, result.artist, result.durationMs, result.artworkUrl, direct, result.canonicalUrl).toSoundCloudMetadata()
            SearchSource.MUZOFOND -> com.gxbriel.soundo.backend.muzofond.MuzofondTrack(
                result.id, result.title, result.artist, result.durationMs, result.artworkUrl, direct, result.canonicalUrl).toSoundCloudMetadata()
            SearchSource.LMUSIC -> com.gxbriel.soundo.backend.lmusic.LmusicTrack(
                result.id, result.title, result.artist, result.durationMs, result.artworkUrl, direct, result.canonicalUrl).toSoundCloudMetadata()
            SearchSource.ZVYKI -> com.gxbriel.soundo.backend.zvyki.ZvykiTrack(
                result.id, result.title, result.artist, result.durationMs, direct, result.canonicalUrl).toSoundCloudMetadata()
            else -> null
        } else null
        if (directMetadata != null) return directMetadata
        val resolvedMeta = when {
            result.source == SearchSource.RUTUBE ||
                result.canonicalUrl.contains("rutube.ru", ignoreCase = true) ||
                RutubeProvider.isRutubeUrl(result.canonicalUrl) ->
                RutubeProvider.fetchMetadata(context, result.canonicalUrl)
            result.source == SearchSource.HITMO || HitmoProvider.isHitmoUrl(result.canonicalUrl) ->
                HitmoProvider.fetchMetadata(context, result.canonicalUrl)
            result.source == SearchSource.MUZOFOND || MuzofondProvider.isMuzofondUrl(result.canonicalUrl) ->
                MuzofondProvider.fetchMetadata(context, result.canonicalUrl)
            result.source == SearchSource.LMUSIC || LmusicProvider.isLmusicUrl(result.canonicalUrl) ->
                LmusicProvider.fetchMetadata(context, result.canonicalUrl)
            result.source == SearchSource.ZVYKI || ZvykiProvider.isZvykiUrl(result.canonicalUrl) ->
                ZvykiProvider.fetchMetadata(context, result.canonicalUrl)
            else -> SoundCloudProvider.fetchMetadata(context, result.canonicalUrl)
        }
        return resolvedMeta.copy(
            durationSeconds = DownloadIntegrity.expectedDurationSeconds(
                providerSeconds = resolvedMeta.durationSeconds,
                catalogMs = result.durationMs,
            ),
        )
    }
}
