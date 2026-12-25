package com.gxbriel.soundo.search

import com.gxbriel.soundo.backend.awaitSearchResponse

import android.content.Context
import com.gxbriel.soundo.backend.AppLogger
import com.gxbriel.soundo.backend.SoundCloudApiV2RequestGovernor
import com.gxbriel.soundo.backend.SoundCloudClientIdProvider
import com.gxbriel.soundo.backend.SoundCloudNativeResolver
import com.gxbriel.soundo.backend.SoundCloudRequestPriority
import com.gxbriel.soundo.backend.TrackSearchResult
import com.gxbriel.soundo.backend.YtDlpRuntimeManager
import com.gxbriel.soundo.network.NetworkRetryPolicy
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.Locale
import java.util.concurrent.TimeUnit

object SoundCloudSearchEngine {
    private const val TAG = "MusicSearchEngine"
    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    private class ApiV2StatusException(val statusCode: Int, message: String) : IOException(message)

    /**
     * Executes universal search V2 for SoundCloud query.
     */
    suspend fun search(
        context: Context,
        query: String,
        limit: Int = 10,
        proxyUrl: String? = null,
        offset: Int = 0,
    ): List<TrackSearchResult> = withContext(Dispatchers.IO) {
        val trimmedQuery = query.trim()
        if (trimmedQuery.isBlank()) return@withContext emptyList()

        AppLogger.i(TAG, "SC_SEARCH_V2_START query=\"$trimmedQuery\" offset=$offset proxy=${proxyUrl.orEmpty()}")

        val intent = QueryIntentAnalyzer.analyze(trimmedQuery)
        AppLogger.i(TAG, "SC_SEARCH_V2_INTENT type=${intent.type} confidence=${String.format(Locale.US, "%.2f", intent.confidence)} variants=${intent.requestedVariants}")

        // Attempt primary multi-query fetch via SoundCloud API v2
        val apiAttempt = runCatching {
            fetchViaApiV2(context, trimmedQuery, limit = maxOf(limit * 2, 20), proxyUrl = proxyUrl, offset = offset)
        }.onFailure { if (it is CancellationException || it is InterruptedException) throw it }
        var apiResults = apiAttempt.getOrNull()

        var apiError = apiAttempt.exceptionOrNull()
        var apiStatus = (apiError as? ApiV2StatusException)?.statusCode

        if (apiResults == null && apiStatus in setOf(401, 403) && intent.type != QueryIntentType.AMBIGUOUS) {
            AppLogger.i(TAG, "SC_SEARCH_V2_API_REFRESH_CLIENT_ID")
            runCatching { SoundCloudClientIdProvider.create(context, proxyUrl).refreshClientId() }
                .onFailure { if (it is CancellationException || it is InterruptedException) throw it }
            val retryAttempt = runCatching {
                fetchViaApiV2(context, trimmedQuery, limit = maxOf(limit * 2, 20), proxyUrl = proxyUrl, offset = offset)
            }.onFailure { if (it is CancellationException || it is InterruptedException) throw it }
            apiResults = retryAttempt.getOrNull()
            apiError = retryAttempt.exceptionOrNull()
            apiStatus = (apiError as? ApiV2StatusException)?.statusCode
        }

        if (apiResults == null && (apiStatus == 429 || apiStatus == 403 || apiStatus == 404 || apiStatus in 500..599)) {
            throw apiError ?: apiAttempt.exceptionOrNull()!!
        }

        val rawTracks = mutableListOf<SoundCloudSearchTrack>()
        val rawUsers = mutableListOf<SoundCloudSearchUser>()

        if (apiResults != null && (apiResults.first.isNotEmpty() || apiResults.second.isNotEmpty())) {
            rawTracks.addAll(apiResults.first)
            rawUsers.addAll(apiResults.second)
            AppLogger.i(TAG, "SC_SEARCH_V2_API_SUCCESS tracks=${rawTracks.size} users=${rawUsers.size}")
        } else if (offset == 0) {
            // Fallback to yt-dlp search if API v2 was unavailable
            AppLogger.i(TAG, "SC_SEARCH_V2_FALLBACK_YTDLP executing...")
            val ytAttempt = runCatching {
                fetchViaYtDlp(context, trimmedQuery, limit = maxOf(limit * 2, 15), proxyUrl = proxyUrl)
            }.onFailure { if (it is CancellationException || it is InterruptedException) throw it }
            val ytTracks = resolveYtDlpFallback(apiError, ytAttempt)
            rawTracks.addAll(ytTracks)
            AppLogger.i(TAG, "SC_SEARCH_V2_YTDLP_RESULT count=${rawTracks.size}")
        }

        if (rawTracks.isEmpty()) {
            return@withContext emptyList()
        }

        // If direct user search yielded no users, derive candidate users from track uploaders
        if (rawUsers.isEmpty()) {
            val derivedUsers = rawTracks.mapNotNull { it.uploader }
                .distinctBy { it.username.lowercase() }
            rawUsers.addAll(derivedUsers)
        }

        // Re-analyze intent with candidate users to detect prefix artist and track decomposition
        val refinedIntent = QueryIntentAnalyzer.analyze(trimmedQuery, rawUsers)
        AppLogger.i(
            TAG,
            "SC_SEARCH_V2_REFINED_INTENT type=${refinedIntent.type} artist=\"${refinedIntent.artistPart.orEmpty()}\" track=\"${refinedIntent.trackPart.orEmpty()}\"",
        )

        // Run data-driven artist resolution
        val resolution = ArtistResolver.resolve(trimmedQuery, rawUsers, rawTracks, refinedIntent)
        if (resolution.isConfident) {
            AppLogger.i(
                TAG,
                "SC_SEARCH_V2_ARTIST_RESOLVED user=\"${resolution.candidateUser?.username}\" confidence=${String.format(Locale.US, "%.2f", resolution.confidence)} notes=${resolution.notes}",
            )

            // If confident artist resolved and intent is artist-centric, enrich with artist tracks if available
            if (refinedIntent.type == QueryIntentType.ARTIST_LIKELY && resolution.candidateUser != null) {
                val artistTracks = runCatching {
                    fetchArtistTracks(context, resolution.candidateUser.id, limit = 10, proxyUrl = proxyUrl)
                }.onFailure { if (it is CancellationException || it is InterruptedException) throw it }.getOrDefault(emptyList())
                if (artistTracks.isNotEmpty()) {
                    AppLogger.i(TAG, "SC_SEARCH_V2_ENRICHED count=${artistTracks.size}")
                    rawTracks.addAll(0, artistTracks)
                }
            }
        } else {
            AppLogger.i(
                TAG,
                "SC_SEARCH_V2_ARTIST_UNRESOLVED confidence=${String.format(Locale.US, "%.2f", resolution.confidence)} notes=${resolution.notes}",
            )
        }

        // Universal Ranking
        val ranked = UniversalSearchRanker.rank(
            query = trimmedQuery,
            candidates = rawTracks,
            intent = refinedIntent,
            resolution = resolution,
        )

        AppLogger.i(TAG, "SC_SEARCH_V2_RANKED_COUNT total=${ranked.size} returning=${minOf(limit, ranked.size)}")
        ranked.take(5).forEachIndexed { i, candidate ->
            AppLogger.d(
                TAG,
                "SC_SEARCH_V2_TOP_$i score=${String.format(Locale.US, "%.3f", candidate.finalScore)} title=\"${candidate.track.title}\" artist=\"${candidate.track.uploader?.username}\" signals=${candidate.debugSignals}",
            )
        }

        return@withContext ranked.take(limit).map { it.track.toTrackSearchResult() }
    }

    private suspend fun fetchViaApiV2(
        context: Context,
        query: String,
        limit: Int,
        proxyUrl: String?,
        offset: Int = 0,
    ): Pair<List<SoundCloudSearchTrack>, List<SoundCloudSearchUser>> = coroutineScope {
        val clientIdProvider = SoundCloudClientIdProvider.create(context, proxyUrl)
        val clientId = clientIdProvider.getClientId()
        val client = buildHttpClient(proxyUrl)

        val tracksDeferred = async {
            fetchTracksApi(client, query, clientId, limit, offset)
        }
        val usersDeferred = async {
            if (offset == 0) fetchUsersApi(client, query, clientId, limit = 8) else emptyList()
        }

        val tracks = tracksDeferred.await()
        val users = usersDeferred.await()
        tracks to users
    }

    private suspend fun fetchTracksApi(
        client: OkHttpClient,
        query: String,
        clientId: String,
        limit: Int,
        offset: Int = 0,
    ): List<SoundCloudSearchTrack> {
        val url = "https://api-v2.soundcloud.com/search/tracks".toHttpUrlOrNull()
            ?.newBuilder()
            ?.addQueryParameter("q", query)
            ?.addQueryParameter("client_id", clientId)
            ?.addQueryParameter("limit", limit.toString())
            ?.addQueryParameter("offset", offset.coerceAtLeast(0).toString())
            ?.build() ?: return emptyList()

        return SoundCloudApiV2RequestGovernor.get().execute(url.toString(), SoundCloudRequestPriority.INTERACTIVE) {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", USER_AGENT)
                .header("Referer", "https://soundcloud.com/")
                .build()

            val body = client.newCall(request).awaitSearchResponse().use { response ->
                if (response.code == 429) {
                    SoundCloudApiV2RequestGovernor.get().onHttp429(response.header("Retry-After"))
                }
                if (!response.isSuccessful) throw ApiV2StatusException(response.code, "HTTP ${response.code}")
                response.body?.string().orEmpty()
            }

            val json = JSONObject(body)
            val collection = json.optJSONArray("collection") ?: return@execute emptyList()
            parseTracksCollection(collection)
        }
    }

    private suspend fun fetchUsersApi(
        client: OkHttpClient,
        query: String,
        clientId: String,
        limit: Int,
    ): List<SoundCloudSearchUser> {
        val url = "https://api-v2.soundcloud.com/search/users".toHttpUrlOrNull()
            ?.newBuilder()
            ?.addQueryParameter("q", query)
            ?.addQueryParameter("client_id", clientId)
            ?.addQueryParameter("limit", limit.toString())
            ?.addQueryParameter("offset", "0")
            ?.build() ?: return emptyList()

        return SoundCloudApiV2RequestGovernor.get().execute(url.toString(), SoundCloudRequestPriority.INTERACTIVE) {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", USER_AGENT)
                .header("Referer", "https://soundcloud.com/")
                .build()

            val body = client.newCall(request).awaitSearchResponse().use { response ->
                if (response.code == 429) {
                    SoundCloudApiV2RequestGovernor.get().onHttp429(response.header("Retry-After"))
                }
                if (!response.isSuccessful) throw ApiV2StatusException(response.code, "HTTP ${response.code}")
                response.body?.string().orEmpty()
            }

            val json = JSONObject(body)
            val collection = json.optJSONArray("collection") ?: return@execute emptyList()
            (0 until collection.length()).mapNotNull { i ->
                val userObj = collection.optJSONObject(i) ?: return@mapNotNull null
                parseUser(userObj)
            }
        }
    }

    private suspend fun fetchArtistTracks(
        context: Context,
        userId: String,
        limit: Int,
        proxyUrl: String?,
    ): List<SoundCloudSearchTrack> {
        val clientId = runCatching { SoundCloudClientIdProvider.create(context, proxyUrl).getClientId() }
            .onFailure { if (it is CancellationException || it is InterruptedException) throw it }
            .getOrNull() ?: return emptyList()
        val client = buildHttpClient(proxyUrl)
        val url = "https://api-v2.soundcloud.com/users/$userId/tracks".toHttpUrlOrNull()
            ?.newBuilder()
            ?.addQueryParameter("client_id", clientId)
            ?.addQueryParameter("limit", limit.toString())
            ?.build() ?: return emptyList()

        return SoundCloudApiV2RequestGovernor.get().execute(url.toString(), SoundCloudRequestPriority.INTERACTIVE) {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", USER_AGENT)
                .header("Referer", "https://soundcloud.com/")
                .build()

            val body = client.newCall(request).awaitSearchResponse().use { response ->
                if (response.code == 429) {
                    SoundCloudApiV2RequestGovernor.get().onHttp429(response.header("Retry-After"))
                }
                if (!response.isSuccessful) return@execute emptyList()
                response.body?.string().orEmpty()
            }

            val json = JSONObject(body)
            val collection = json.optJSONArray("collection") ?: return@execute emptyList()
            parseTracksCollection(collection)
        }
    }

    internal fun <T> resolveYtDlpFallback(
        apiError: Throwable?,
        ytDlpAttempt: Result<T>,
    ): T = ytDlpAttempt.getOrElse { ytDlpError ->
        if (apiError != null && NetworkRetryPolicy.shouldTryAnotherRoute(apiError)) {
            throw apiError
        }
        throw ytDlpError
    }

    private fun parseTracksCollection(collection: JSONArray): List<SoundCloudSearchTrack> {
        val tracks = (0 until collection.length()).mapNotNull { i ->
            val item = collection.optJSONObject(i) ?: return@mapNotNull null
            val permalink = item.optString("permalink_url").ifBlank { item.optString("uri") }
            if (permalink.isBlank()) return@mapNotNull null

            SoundCloudNativeResolver.parseTrackJson(item)
        }
        com.gxbriel.soundo.backend.SoundCloudTrackRegistry.registerAll(tracks)
        return tracks
    }

    private fun parseUser(obj: JSONObject): SoundCloudSearchUser {
        return SoundCloudSearchUser(
            id = obj.optString("id").ifBlank { obj.optString("urn") },
            username = obj.optString("username").ifBlank { "Исполнитель" },
            fullName = obj.optString("full_name").takeIf { it.isNotBlank() },
            permalink = obj.optString("permalink").takeIf { it.isNotBlank() },
            permalinkUrl = obj.optString("permalink_url").takeIf { it.isNotBlank() },
            avatarUrl = obj.optString("avatar_url").takeIf { it.isNotBlank() }?.let { upgradeArtworkQuality(it) },
            verified = obj.optBoolean("verified", false),
            followersCount = obj.optLong("followers_count", 0L),
            trackCount = obj.optInt("track_count", 0),
            description = obj.optString("description").takeIf { it.isNotBlank() },
        )
    }

    private fun parsePublisher(obj: JSONObject): PublisherMetadata {
        return PublisherMetadata(
            artist = obj.optString("artist").takeIf { it.isNotBlank() },
            albumTitle = obj.optString("album_title").takeIf { it.isNotBlank() },
            isrc = obj.optString("isrc").takeIf { it.isNotBlank() },
            releaseTitle = obj.optString("release_title").takeIf { it.isNotBlank() },
            cLine = obj.optString("c_line").takeIf { it.isNotBlank() },
            pLine = obj.optString("p_line").takeIf { it.isNotBlank() },
            containsMusic = if (obj.has("contains_music")) obj.optBoolean("contains_music") else null,
        )
    }

    private suspend fun fetchViaYtDlp(
        context: Context,
        query: String,
        limit: Int,
        proxyUrl: String?,
    ): List<SoundCloudSearchTrack> {
        val request = YoutubeDLRequest("scsearch$limit:$query").apply {
            addOption("--flat-playlist")
            addOption("--skip-download")
            addOption("--dump-single-json")
            addOption("--socket-timeout", "10")
            addOption("--force-ipv4")
            if (!proxyUrl.isNullOrBlank()) addOption("--proxy", proxyUrl)
        }
        val response = YtDlpRuntimeManager.execute(
            context = context,
            request = request,
            processId = "search_engine_${System.currentTimeMillis()}",
        )
        if (response.exitCode != 0) return emptyList()
        val root = JSONObject(response.out ?: "")
        val entries = root.optJSONArray("entries") ?: return emptyList()
        return (0 until entries.length()).mapNotNull { i ->
            val item = entries.optJSONObject(i) ?: return@mapNotNull null
            val url = item.optString("webpage_url").ifBlank { item.optString("url") }
            if (url.isBlank()) return@mapNotNull null
            val uploaderName = item.optString("uploader").ifBlank { item.optString("channel") }
            SoundCloudSearchTrack(
                id = item.optString("id").ifBlank { url },
                title = item.optString("title").ifBlank { "Трек" },
                uploader = if (uploaderName.isNotBlank()) SoundCloudSearchUser(id = item.optString("uploader_id"), username = uploaderName) else null,
                canonicalUrl = url,
                durationMs = item.optDouble("duration", Double.NaN).takeUnless { it.isNaN() }?.times(1000)?.toLong(),
                artworkUrl = extractArtworkUrl(item),
                waveformUrl = item.optCleanString("waveform_url")?.takeIf { it.startsWith("https://") },
                playbackCount = item.optLong("view_count", 0L),
                likesCount = item.optLong("like_count", 0L),
                publisherMetadata = item.optString("artist").takeIf { it.isNotBlank() }?.let { PublisherMetadata(artist = it) },
            )
        }
    }

    private fun extractArtworkUrl(item: JSONObject): String? {
        val raw = item.optCleanString("artwork_url")
            ?: item.optCleanString("thumbnail")
            ?: item.optJSONArray("thumbnails")?.let { arr ->
                var best: String? = null
                for (idx in arr.length() - 1 downTo 0) {
                    val u = arr.optJSONObject(idx)?.optCleanString("url")
                    if (!u.isNullOrBlank()) {
                        best = u
                        break
                    }
                }
                best
            }
        return raw?.let { upgradeArtworkQuality(it) }
    }

    private fun JSONObject.optCleanString(name: String): String? {
        if (isNull(name)) return null
        val str = optString(name)
        return if (str.isBlank() || str.equals("null", ignoreCase = true) || str.equals("undefined", ignoreCase = true)) null else str
    }

    private fun upgradeArtworkQuality(url: String): String {
        return url.replace("-large.", "-t500x500.")
            .replace("-badge.", "-t500x500.")
            .replace("-small.", "-t500x500.")
            .replace("-tiny.", "-t500x500.")
            .replace("-mini.", "-t500x500.")
    }

    private fun buildHttpClient(proxyUrl: String?): OkHttpClient {
        if (proxyUrl.isNullOrBlank()) {
            return com.gxbriel.soundo.network.SoundoNetworkDispatcher.sharedOkHttpClient
        }
        val proxy = proxyUrl.toSocksProxy()
        return OkHttpClient.Builder()
            .apply { if (proxy != null) this.proxy(proxy) }
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    private fun String.toSocksProxy(): Proxy? {
        val clean = replace("socks5h://", "").replace("socks5://", "").replace("http://", "")
        val parts = clean.split(":")
        val host = parts.getOrNull(0).orEmpty()
        val port = parts.getOrNull(1)?.toIntOrNull() ?: return null
        if (host.isBlank() || port <= 0) return null
        return Proxy(Proxy.Type.SOCKS, InetSocketAddress(host, port))
    }
}
