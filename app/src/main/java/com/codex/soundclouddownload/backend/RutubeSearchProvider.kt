package com.gxbriel.soundo.backend

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object RutubeSearchProvider {
    suspend fun search(query: String, limit: Int = 10): List<TrackSearchResult> = withContext(Dispatchers.IO) {
        val url = Uri.parse("https://rutube.ru/api/search/video/").buildUpon()
            .appendQueryParameter("query", query)
            .appendQueryParameter("limit", limit.coerceIn(1, 10).toString())
            .build()
            .toString()

        val request = okhttp3.Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", com.gxbriel.soundo.network.SoundoNetworkDispatcher.USER_AGENT)
            .header("Referer", "https://rutube.ru/")
            .build()

        val bodyString = com.gxbriel.soundo.network.SoundoNetworkDispatcher.directOkHttpClient
            .newCall(request)
            .execute()
            .use { response ->
                if (!response.isSuccessful) return@withContext emptyList()
                response.body?.string().orEmpty()
            }

        if (bodyString.isBlank()) return@withContext emptyList()
        val root = JSONObject(bodyString)
        val results = root.optJSONArray("results") ?: return@withContext emptyList()
        (0 until minOf(results.length(), limit)).mapNotNull { i ->
            val item = results.optJSONObject(i) ?: return@mapNotNull null
            val id = item.optString("id")
            val canonical = item.optString("video_url").ifBlank { item.optString("url") }.ifBlank { if (id.isBlank()) "" else "https://rutube.ru/video/$id/" }
            if (canonical.isBlank()) return@mapNotNull null
            val author = item.optJSONObject("author")?.optString("name").orEmpty().ifBlank { item.optString("author_name") }.ifBlank { "RuTube" }
            TrackSearchResult(
                id = id.ifBlank { canonical },
                source = SearchSource.RUTUBE,
                title = item.optString("title").ifBlank { "RuTube video" },
                artist = author,
                durationMs = item.optDouble("duration", Double.NaN).takeUnless { it.isNaN() }?.times(1000)?.toLong(),
                artworkUrl = item.optString("thumbnail_url").ifBlank { null },
                canonicalUrl = canonical,
            )
        }
    }
}
