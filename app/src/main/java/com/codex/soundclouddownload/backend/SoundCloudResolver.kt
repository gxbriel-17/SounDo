package com.gxbriel.soundo.backend

import android.content.Context
import com.gxbriel.soundo.network.ActiveRoute
import com.gxbriel.soundo.search.SoundCloudSearchTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.TimeUnit

data class SoundCloudPlaylistResolveResult(
    val title: String,
    val entries: List<SoundCloudPlaylistEntry>,
    val artworkUrl: String? = null,
    val author: String? = null,
)

private fun publicPageHydration(html: String): JSONArray {
    val marker = Regex("""window\.__sc_hydration\s*=\s*""").find(html)
        ?: error("SoundCloud page has no public playlist metadata")
    return JSONTokener(html.substring(marker.range.last + 1)).nextValue() as? JSONArray
        ?: error("Invalid SoundCloud page metadata")
}

internal fun parsePublicPlaylistPage(html: String, url: String): JSONObject {
    val page = url.toHttpUrlOrNull() ?: error("Invalid SoundCloud playlist URL")
    val hydration = publicPageHydration(html)
    return (0 until hydration.length()).asSequence()
        .mapNotNull { hydration.optJSONObject(it) }
        .filter { it.optString("hydratable") == "playlist" }
        .mapNotNull { it.optJSONObject("data") }
        .firstOrNull {
            val permalink = it.optString("permalink_url").toHttpUrlOrNull()
            permalink != null && permalink.host == "soundcloud.com" &&
                permalink.encodedPath.trimEnd('/') == page.encodedPath.trimEnd('/')
        } ?: error("Requested public playlist metadata not found")
}

object SoundCloudResolver {
    private const val TAG = "SCResolver"
    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    private fun buildHttpClient(proxyUrl: String?): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)

        if (!proxyUrl.isNullOrBlank()) {
            val clean = proxyUrl.replace("socks5h://", "").replace("socks5://", "").replace("http://", "")
            val parts = clean.split(":")
            val host = parts.getOrNull(0).orEmpty()
            val port = parts.getOrNull(1)?.toIntOrNull() ?: 10800
            if (host.isNotBlank() && port > 0) {
                builder.proxy(Proxy(Proxy.Type.SOCKS, InetSocketAddress(host, port)))
            }
        }
        return builder.build()
    }

    /** Reads public playlist metadata when the API cannot resolve the page. */
    suspend fun resolvePublicPlaylistPage(
        context: Context,
        url: String,
        proxyUrl: String?,
    ): SoundCloudPlaylistResolveResult = withContext(Dispatchers.IO) {
        val page = url.toHttpUrlOrNull() ?: error("Invalid SoundCloud playlist URL")
        require(page.host in setOf("soundcloud.com", "www.soundcloud.com", "m.soundcloud.com") &&
            page.pathSegments.contains("sets")) { "Invalid SoundCloud playlist URL" }
        val client = buildHttpClient(proxyUrl)
        val html = client.newCall(
            Request.Builder().url(page)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "text/html")
                .build(),
        ).execute().use { response ->
            check(response.isSuccessful) { "SoundCloud page HTTP ${response.code}" }
            val body = requireNotNull(response.body)
            val source = body.source()
            check(!source.request(MAX_PLAYLIST_PAGE_BYTES + 1)) { "SoundCloud page too large" }
            source.readUtf8()
        }
        val playlist = parsePublicPlaylistPage(html, page.toString())
        val hydration = publicPageHydration(html)
        val publicClientId = (0 until hydration.length()).asSequence()
            .mapNotNull { hydration.optJSONObject(it) }
            .firstOrNull { it.optString("hydratable") == "apiClient" }
            ?.optJSONObject("data")?.optString("id").orEmpty()
        check(publicClientId.isNotBlank()) { "SoundCloud page has no public API client metadata" }
        parseAndFetchAllPlaylistTracks(context, playlist.toString(), publicClientId, client)
    }

    private const val MAX_PLAYLIST_PAGE_BYTES = 4L * 1024 * 1024

    suspend fun resolvePlaylist(
        context: Context,
        url: String,
        proxyUrl: String? = null,
    ): SoundCloudPlaylistResolveResult = withContext(Dispatchers.IO) {
        val activeRoute = proxyUrl?.let { ActiveRoute(strategyId = "BYEDPI_SC_01", proxyUrl = it) }
        val cleanUrl = SoundCloudUrlNormalizer.normalize(url, activeRoute).canonicalUrl
        val clientIdProvider = SoundCloudClientIdProvider.create(context, proxyUrl)
        var clientId = clientIdProvider.getClientId()
        val client = buildHttpClient(proxyUrl)

        val resolveUrl = "https://api-v2.soundcloud.com/resolve".toHttpUrlOrNull()
            ?.newBuilder()
            ?.addQueryParameter("url", cleanUrl)
            ?.addQueryParameter("client_id", clientId)
            ?.build()
            ?: throw IllegalStateException("Invalid api-v2 resolve URL")

        AppLogger.i(TAG, "SC_RESOLVE_START host=${DownloadDiagnostics.safeHost(cleanUrl)}")
        AppLogger.i(TAG, "SC_RESOLVE_HOST host=api-v2.soundcloud.com")
        AppLogger.i(TAG, "SC_RESOLVE_METHOD method=api-v2")

        val responseStart = System.currentTimeMillis()
        var responseBody: String? = null

        for (attempt in 0..1) {
            try {
                val currentUrl = "https://api-v2.soundcloud.com/resolve".toHttpUrlOrNull()
                    ?.newBuilder()
                    ?.addQueryParameter("url", cleanUrl)
                    ?.addQueryParameter("client_id", clientId)
                    ?.build() ?: break

                client.newCall(
                    Request.Builder()
                        .url(currentUrl)
                        .header("Accept", "application/json")
                        .header("User-Agent", USER_AGENT)
                        .header("Referer", "https://soundcloud.com/")
                        .build(),
                ).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (response.code in listOf(401, 403) && attempt == 0) {
                        AppLogger.w(TAG, "SC_CLIENT_ID_STALE status=${response.code} -> refreshing client_id")
                        clientId = clientIdProvider.refreshClientId()
                        return@use
                    }
                    if (!response.isSuccessful) {
                        throw IllegalStateException("Не удалось открыть плейлист: HTTP ${response.code} ${body.take(180)}")
                    }
                    responseBody = body
                }
            } catch (t: Throwable) {
                if (attempt == 1) throw t
            }
            if (responseBody != null) break
        }

        val body = responseBody ?: throw IllegalStateException("Не удалось открыть плейлист")
        parseAndFetchAllPlaylistTracks(context, body, clientId, client)
    }

    private suspend fun parseAndFetchAllPlaylistTracks(
        context: Context,
        responseBody: String,
        clientId: String,
        client: OkHttpClient,
    ): SoundCloudPlaylistResolveResult {
        val root = JSONObject(responseBody)
        val playlist = root.optJSONObject("playlist") ?: root
        val title = playlist.optString("title").ifBlank { "Плейлист" }
        val rawArtworkUrl = playlist.optString("artwork_url")
            .takeIf { it.isNotBlank() && it != "null" }
            ?: playlist.optJSONObject("user")?.optString("avatar_url")?.takeIf { it.isNotBlank() && it != "null" }
        val playlistArtworkUrl = rawArtworkUrl?.replace("-large.jpg", "-t500x500.jpg")
        val playlistAuthor = playlist.optJSONObject("user")?.optString("username")?.takeIf { it.isNotBlank() }
        val entriesJson = playlist.optJSONArray("tracks")
            ?: playlist.optJSONArray("entries")
            ?: root.optJSONArray("collection")
            ?: throw IllegalStateException("Плейлист не содержит треков")
        check(entriesJson.length() > 0) { "Плейлист не содержит доступных треков" }

        val fullTracksMap = mutableMapOf<Int, JSONObject>()
        val missingTrackIds = mutableListOf<Pair<Int, String>>() // (index, trackId)

        for (index in 0 until entriesJson.length()) {
            val item = entriesJson.optJSONObject(index) ?: continue
            val hasFullData = item.has("title") && (item.has("permalink_url") || item.has("media"))
            val trackId = item.optString("id").ifBlank { item.optString("urn").substringAfterLast(":") }

            if (hasFullData) {
                fullTracksMap[index] = item
            } else if (trackId.isNotBlank()) {
                missingTrackIds.add(index to trackId)
            }
        }

        AppLogger.i(
            TAG,
            "SC_PLAYLIST_TRACKS_INSPECT total=${entriesJson.length()} full=${fullTracksMap.size} missing=${missingTrackIds.size}"
        )

        // Batch fetch missing track stubs in chunks of up to 50
        if (missingTrackIds.isNotEmpty()) {
            val chunks = missingTrackIds.chunked(50)
            for (chunk in chunks) {
                val idsParam = chunk.joinToString(",") { it.second }
                val tracksBatchUrl = "https://api-v2.soundcloud.com/tracks".toHttpUrlOrNull()
                    ?.newBuilder()
                    ?.addQueryParameter("ids", idsParam)
                    ?.addQueryParameter("client_id", clientId)
                    ?.build() ?: continue

                var fetched = false
                var lastFailure: Exception? = null
                for (attempt in 0 until 3) {
                    try {
                        client.newCall(
                            Request.Builder()
                                .url(tracksBatchUrl)
                                .header("Accept", "application/json")
                                .header("User-Agent", USER_AGENT)
                                .header("Referer", "https://soundcloud.com/")
                                .build()
                        ).execute().use { response ->
                            if (response.isSuccessful) {
                                val body = response.body?.string().orEmpty()
                                val array = JSONArray(body)
                                val fetchedById = mutableMapOf<String, JSONObject>()
                                for (i in 0 until array.length()) {
                                    val trackObj = array.optJSONObject(i) ?: continue
                                    val tid = trackObj.optString("id").ifBlank { trackObj.optString("urn").substringAfterLast(":") }
                                    if (tid.isNotBlank()) fetchedById[tid] = trackObj
                                }

                                check(chunk.all { (idx, tid) ->
                                    fullTracksMap[idx] = fetchedById[tid] ?: return@all false
                                    true
                                }) { "SoundCloud returned incomplete playlist metadata" }
                                fetched = true
                            } else if (response.code != 429 && response.code < 500) {
                                throw IllegalStateException("SoundCloud вернул HTTP ${response.code} при загрузке треков")
                            } else {
                                throw java.io.IOException("SoundCloud HTTP ${response.code}")
                            }
                        }
                    } catch (t: java.io.IOException) {
                        lastFailure = t
                        AppLogger.w(TAG, "SC_PLAYLIST_BATCH_FETCH_FAILED chunk_size=${chunk.size} failure=${DownloadDiagnostics.failureSummary(t)}")
                    }
                    if (fetched) break
                    if (attempt < 2) kotlinx.coroutines.delay(500L * (attempt + 1))
                }
                if (!fetched) throw IllegalStateException(
                    "Не удалось получить часть плейлиста. Проверьте подключение и повторите попытку.", lastFailure,
                )
            }
        }

        val parsedTracks = mutableListOf<SoundCloudSearchTrack>()
        val entries = mutableListOf<SoundCloudPlaylistEntry>()

        for (index in 0 until entriesJson.length()) {
            val item = fullTracksMap[index] ?: continue
            val track = SoundCloudNativeResolver.parseTrackJson(item)
            parsedTracks.add(track)

            val durationSec = ((track.durationMs ?: 0L) / 1000L).toInt()
            val entryUrl = track.canonicalUrl.ifBlank { "https://soundcloud.com/tracks/${track.id}" }

            val trackArtwork = track.artworkUrl?.replace("-large.jpg", "-t500x500.jpg") ?: track.artworkUrl

            entries.add(
                SoundCloudPlaylistEntry(
                    title = track.title.ifBlank { "Track ${index + 1}" },
                    url = entryUrl,
                    id = track.id,
                    artist = track.uploader?.username,
                    artworkUrl = trackArtwork,
                    durationSeconds = durationSec,
                )
            )
        }

        if (entries.isEmpty()) {
            throw IllegalStateException("Плейлист не содержит доступных треков")
        }

        // Register all parsed tracks in memory for instant 0ms reuse during downloads
        SoundCloudTrackRegistry.registerAll(parsedTracks)

        AppLogger.i(
            TAG,
            "SC_RESOLVE_PLAYLIST_COMPLETE total_entries=${entries.size} registered_in_cache=${parsedTracks.size} artwork_present=${!playlistArtworkUrl.isNullOrBlank()}"
        )

        val finalArtwork = playlistArtworkUrl ?: entries.firstOrNull { !it.artworkUrl.isNullOrBlank() }?.artworkUrl
        return SoundCloudPlaylistResolveResult(
            title = title,
            entries = entries,
            artworkUrl = finalArtwork,
            author = playlistAuthor,
        )
    }
}
