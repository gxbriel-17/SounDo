package com.gxbriel.soundo.backend

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object RutubeSearchProvider {
    suspend fun search(query: String, limit: Int = 10): List<TrackSearchResult> =
        searchOutcome(query = query, limit = limit, offset = 0).results

    suspend fun searchOutcome(
        query: String,
        limit: Int = 10,
        offset: Int = 0,
    ): ProviderSearchOutcome = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) {
            return@withContext ProviderSearchOutcome(SearchSource.RUTUBE, emptyList(), ProviderStatus.EMPTY)
        }
        val startedMs = System.currentTimeMillis()
        try {
            val pageSize = 5
            val page = (offset / pageSize) + 1
            val url = Uri.parse("https://rutube.ru/api/search/video/").buildUpon()
                .appendQueryParameter("query", trimmed)
                .appendQueryParameter("limit", pageSize.toString())
                .appendQueryParameter("page", page.toString())
                .build()
                .toString()

            val request = okhttp3.Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", com.gxbriel.soundo.network.SoundoNetworkDispatcher.USER_AGENT)
                .header("Referer", "https://rutube.ru/")
                .build()

            var statusCode = 200
            val bodyString = com.gxbriel.soundo.network.SoundoNetworkDispatcher.directOkHttpClient
                .newCall(request)
                .execute()
                .use { response ->
                    statusCode = response.code
                    if (!response.isSuccessful) "" else response.body?.string().orEmpty()
                }
            val latencyMs = System.currentTimeMillis() - startedMs
            if (statusCode !in 200..299) {
                return@withContext ProviderSearchSupport.httpFailure(SearchSource.RUTUBE, statusCode, latencyMs)
            }
            if (bodyString.isBlank()) {
                return@withContext ProviderSearchOutcome(SearchSource.RUTUBE, emptyList(), ProviderStatus.EMPTY, latencyMs)
            }
            val root = JSONObject(bodyString)
            val hasNext = root.optBoolean("has_next", false)
            val results = root.optJSONArray("results")
                ?: return@withContext ProviderSearchOutcome(SearchSource.RUTUBE, emptyList(), ProviderStatus.EMPTY, latencyMs)
            val mapped = (0 until minOf(results.length(), pageSize)).mapNotNull { i ->
                val item = results.optJSONObject(i) ?: return@mapNotNull null
                val id = item.optString("id")
                val canonical = item.optString("video_url").ifBlank { item.optString("url") }
                    .ifBlank { if (id.isBlank()) "" else "https://rutube.ru/video/$id/" }
                if (canonical.isBlank() || item.optString("title").isBlank()) return@mapNotNull null
                val authorObj = item.optJSONObject("author")
                val author = authorObj?.optString("name").orEmpty()
                    .ifBlank { item.optString("author_name") }
                    .ifBlank { "" }
                val categoryName = item.optJSONObject("category")?.optString("name")?.takeIf { it.isNotBlank() }
                val description = item.optString("description").takeIf { it.isNotBlank() && it != "null" }
                val hits = item.optLong("hits", 0L).coerceAtLeast(0L)
                val isMusicCat = categoryName?.let {
                    it.equals("Музыка", ignoreCase = true) || it.equals("Music", ignoreCase = true)
                }
                TrackSearchResult(
                    id = id.ifBlank { canonical },
                    source = SearchSource.RUTUBE,
                    title = item.optString("title"),
                    artist = author,
                    durationMs = item.optDouble("duration", Double.NaN).takeUnless { it.isNaN() }?.times(1000)?.toLong(),
                    artworkUrl = item.optString("thumbnail_url").ifBlank { null },
                    canonicalUrl = canonical,
                    description = description,
                    genre = categoryName,
                    uploaderName = author.takeIf { it.isNotBlank() },
                    metadataOrigin = "RuTube",
                    category = categoryName,
                    playbackCount = hits,
                    containsMusic = isMusicCat,
                )
            }
            ProviderSearchOutcome(
                source = SearchSource.RUTUBE,
                results = mapped,
                status = if (mapped.isEmpty()) ProviderStatus.EMPTY else ProviderStatus.SUCCESS,
                latencyMs = latencyMs,
                hasMore = hasNext,
            )
        } catch (t: Throwable) {
            ProviderSearchSupport.failureOutcome(SearchSource.RUTUBE, t, System.currentTimeMillis() - startedMs)
        }
    }
}
