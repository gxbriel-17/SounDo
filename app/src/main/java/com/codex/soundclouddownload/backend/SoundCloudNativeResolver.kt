package com.gxbriel.soundo.backend

import android.content.Context
import com.gxbriel.soundo.search.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Production Native SoundCloud API V2 Resolver.
 * Resolves short links, canonical URLs, and transcoding stream endpoints
 * directly through api-v2.soundcloud.com without scraping HTML web pages.
 */
object SoundCloudNativeResolver {
    private const val TAG = "SCNativeResolver"
    private const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    suspend fun resolveTrack(
        context: Context,
        rawUrl: String,
        proxyUrl: String? = null,
    ): SoundCloudSearchTrack = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        var targetUrl = rawUrl.trim()

        // 1. Resolve short link redirect if on.soundcloud.com
        if (targetUrl.contains("on.soundcloud.com", ignoreCase = true)) {
            val redirectStart = System.currentTimeMillis()
            val canonical = resolveShortLink(targetUrl, proxyUrl)
            val redirectElapsed = System.currentTimeMillis() - redirectStart
            AppLogger.i(TAG, "SC_SHORT_RESOLVE inputHost=${DownloadDiagnostics.safeHost(targetUrl)} canonicalHost=${DownloadDiagnostics.safeHost(canonical)} latencyMs=$redirectElapsed")
            targetUrl = canonical
        }

        // 2. Check in-memory registry before making network call
        SoundCloudTrackRegistry.get(targetUrl)?.takeIf(SoundCloudTrackRegistry::hasStreamDetails)?.let { cached ->
            AppLogger.i(TAG, "SC_NATIVE_TRACK_REUSE cached=true transcodings=${cached.media?.transcodings?.size ?: 0}")
            return@withContext cached
        }

        val clientIdProvider = SoundCloudClientIdProvider.create(context, proxyUrl)
        var clientId = clientIdProvider.getClientId()
        val client = buildHttpClient(proxyUrl)

        AppLogger.i(TAG, "SC_NATIVE_URL_RESOLVE host=${DownloadDiagnostics.safeHost(targetUrl)} stage=resolve")

        var responseJson: JSONObject? = null
        var retried = false

        while (true) {
            val resolveUrl = "https://api-v2.soundcloud.com/resolve".toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("url", targetUrl)
                ?.addQueryParameter("client_id", clientId)
                ?.build() ?: throw IOException("Invalid resolve URL")

            val request = Request.Builder()
                .url(resolveUrl)
                .header("Accept", "application/json")
                .header("User-Agent", USER_AGENT)
                .header("Referer", "https://soundcloud.com/")
                .build()

            try {
                SoundCloudApiV2RequestGovernor.get().execute(resolveUrl.toString(), SoundCloudRequestPriority.INTERACTIVE) {
                    client.newCall(request).execute().use { response ->
                        if (response.code in listOf(401, 403) && !retried) {
                            AppLogger.w(TAG, "SC_CLIENT_ID_STALE status=${response.code} -> refreshing client_id")
                            retried = true
                            clientId = clientIdProvider.refreshClientId()
                            return@use // continue loop
                        }

                        if (response.code == 429) {
                            AppLogger.w(TAG, "SC_NATIVE_HTTP status=${response.code} stage=resolve")
                            SoundCloudApiV2RequestGovernor.get().onHttp429(response.header("Retry-After"))
                            throw SoundCloudException(SoundCloudError.SoundCloudUnreachable("HTTP 429 Rate Limit"))
                        }

                        if (!response.isSuccessful) {
                            AppLogger.w(TAG, "SC_NATIVE_HTTP status=${response.code} stage=resolve")
                            throw SoundCloudException(SoundCloudError.SoundCloudUnreachable("API resolve failed: HTTP ${response.code}"))
                        }

                        val body = response.body?.string().orEmpty()
                        responseJson = JSONObject(body)
                    }
                }
            } catch (t: Throwable) {
                if (retried || t is SoundCloudException) throw t
                AppLogger.w(TAG, "SC_RESOLVE_NETWORK_ERROR retry=${!retried} failure=${DownloadDiagnostics.failureSummary(t)}")
                throw t
            }

            if (responseJson != null) break
        }

        val json = responseJson ?: throw SoundCloudException(SoundCloudError.Extraction("Empty response from /resolve"))
        val kind = json.optString("kind")
        if (kind != "track" && !json.has("title")) {
            throw SoundCloudException(SoundCloudError.Extraction("Неподдерживаемый тип музыкального ресурса: $kind"))
        }

        val track = parseTrackJson(json)
        SoundCloudTrackRegistry.register(track)

        val totalElapsed = System.currentTimeMillis() - startMs
        AppLogger.i(TAG, "TRACK_OBJECT_OK transcodings=${track.media?.transcodings?.size ?: 0} latencyMs=$totalElapsed")
        return@withContext track
    }

    suspend fun resolveStreamUrl(
        context: Context,
        transcoding: SoundCloudTranscoding,
        trackAuth: String? = null,
        proxyUrl: String? = null,
        priority: SoundCloudRequestPriority = SoundCloudRequestPriority.INTERACTIVE,
    ): String = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        AppLogger.i(
            TAG,
            "SC_NATIVE_TRANSCODING_RESOLVE host=${DownloadDiagnostics.safeHost(transcoding.url)} protocol=${DownloadDiagnostics.safeLabel(transcoding.format.protocol)} mime=${DownloadDiagnostics.safeLabel(transcoding.format.mimeType)}",
        )

        val clientIdProvider = SoundCloudClientIdProvider.create(context, proxyUrl)
        var clientId = clientIdProvider.getClientId()
        val client = buildHttpClient(proxyUrl)

        var finalStreamUrl: String? = null
        var retried = false

        while (true) {
            val urlBuilder = transcoding.url.toHttpUrlOrNull()?.newBuilder()
                ?: throw IOException("Invalid transcoding URL: ${transcoding.url}")

            urlBuilder.addQueryParameter("client_id", clientId)
            if (!trackAuth.isNullOrBlank()) {
                urlBuilder.addQueryParameter("track_authorization", trackAuth)
            }

            val targetRequestUrl = urlBuilder.build()
            val request = Request.Builder()
                .url(targetRequestUrl)
                .header("Accept", "application/json")
                .header("User-Agent", USER_AGENT)
                .header("Referer", "https://soundcloud.com/")
                .build()

            try {
                SoundCloudApiV2RequestGovernor.get().execute(targetRequestUrl.toString(), priority) {
                    client.newCall(request).execute().use { response ->
                        if (response.code in listOf(401, 403) && !retried) {
                            AppLogger.w(TAG, "SC_CLIENT_ID_STALE_TRANSCODING status=${response.code} -> refreshing client_id")
                            retried = true
                            clientId = clientIdProvider.refreshClientId()
                            return@use
                        }

                        if (response.code == 429) {
                            AppLogger.w(TAG, "SC_NATIVE_HTTP status=${response.code} stage=transcoding")
                            SoundCloudApiV2RequestGovernor.get().onHttp429(response.header("Retry-After"))
                            throw SoundCloudException(SoundCloudError.SoundCloudUnreachable("HTTP 429 Rate Limit"))
                        }

                        if (!response.isSuccessful) {
                            AppLogger.w(TAG, "SC_NATIVE_HTTP status=${response.code} stage=transcoding")
                            throw SoundCloudException(SoundCloudError.SoundCloudUnreachable("Transcoding resolve failed: HTTP ${response.code}"))
                        }

                        val body = response.body?.string().orEmpty()
                        val json = JSONObject(body)
                        finalStreamUrl = json.optString("url")
                    }
                }
            } catch (t: Throwable) {
                if (retried || t is SoundCloudException) throw t
                throw t
            }

            if (!finalStreamUrl.isNullOrBlank()) break
        }

        val resolved = finalStreamUrl ?: throw SoundCloudException(SoundCloudError.Extraction("Failed to extract media URL from transcoding"))
        val elapsed = System.currentTimeMillis() - startMs
        AppLogger.i(TAG, "SC_NATIVE_STREAM_RESOLVED latencyMs=$elapsed host=${DownloadDiagnostics.safeHost(resolved)}")
        return@withContext resolved
    }

    private fun resolveShortLink(shortUrl: String, proxyUrl: String?): String {
        val client = buildHttpClient(proxyUrl, followRedirects = false)
        val request = Request.Builder()
            .url(shortUrl)
            .header("User-Agent", USER_AGENT)
            .build()

        client.newCall(request).execute().use { response ->
            val location = response.header("Location")
            if (!location.isNullOrBlank()) {
                return location.substringBefore("?")
            }
        }
        return shortUrl
    }

    internal fun parseTrackJson(item: JSONObject): SoundCloudSearchTrack {
        val permalink = item.optString("permalink_url").ifBlank { item.optString("uri") }
        val userObj = item.optJSONObject("user")
        val publisherObj = item.optJSONObject("publisher_metadata")
        val mediaObj = item.optJSONObject("media")

        val transcodingsList = mutableListOf<SoundCloudTranscoding>()
        if (mediaObj != null) {
            val transArray = mediaObj.optJSONArray("transcodings") ?: JSONArray()
            for (i in 0 until transArray.length()) {
                val tcObj = transArray.optJSONObject(i) ?: continue
                val tcUrl = tcObj.optString("url")
                if (tcUrl.isBlank()) continue

                val formatObj = tcObj.optJSONObject("format")
                val protocol = formatObj?.optString("protocol") ?: "progressive"
                val mimeType = formatObj?.optString("mime_type") ?: "audio/mpeg"

                val preset = tcObj.optString("preset").ifBlank { "default" }
                val isSnipped = tcObj.optBoolean("snipped", false) ||
                    tcUrl.contains("/preview/", ignoreCase = true) ||
                    preset.contains("preview", ignoreCase = true) ||
                    preset.contains("snip", ignoreCase = true)

                transcodingsList.add(
                    SoundCloudTranscoding(
                        url = tcUrl,
                        preset = preset,
                        durationMs = tcObj.optLong("duration", 0L).takeIf { it > 0L },
                        snipped = isSnipped,
                        format = SoundCloudTranscodingFormat(
                            protocol = protocol,
                            mimeType = mimeType,
                        ),
                        quality = tcObj.optString("quality").ifBlank { "sq" },
                    )
                )
            }
        }

        val publisherMetadata = publisherObj?.let { pub ->
            PublisherMetadata(
                artist = pub.optString("artist").takeIf { it.isNotBlank() },
                albumTitle = pub.optString("album_title").takeIf { it.isNotBlank() },
                isrc = pub.optString("isrc").takeIf { it.isNotBlank() },
                releaseTitle = pub.optString("release_title").takeIf { it.isNotBlank() },
                cLine = pub.optString("c_line").takeIf { it.isNotBlank() },
                pLine = pub.optString("p_line").takeIf { it.isNotBlank() },
                containsMusic = if (pub.has("contains_music")) pub.optBoolean("contains_music") else null,
            )
        }

        val uploader = userObj?.let { u ->
            SoundCloudSearchUser(
                id = u.optCleanString("id") ?: u.optCleanString("urn") ?: "",
                username = u.optCleanString("username") ?: "Исполнитель",
                fullName = u.optCleanString("full_name"),
                permalink = u.optCleanString("permalink"),
                permalinkUrl = u.optCleanString("permalink_url"),
                avatarUrl = u.optCleanString("avatar_url")?.replace("-large.", "-t500x500."),
                verified = u.optBoolean("verified", false),
                followersCount = u.optLong("followers_count", 0L),
                trackCount = u.optInt("track_count", 0),
                description = u.optCleanString("description"),
            )
        }

        val artworkRaw = item.optCleanString("artwork_url") ?: userObj?.optCleanString("avatar_url")
        val artworkUrl = artworkRaw?.replace("-large.", "-t500x500.")

        return SoundCloudSearchTrack(
            id = item.optCleanString("id") ?: permalink,
            title = item.optCleanString("title") ?: "Трек",
            uploader = uploader,
            canonicalUrl = permalink,
            durationMs = item.optLong("duration", 0L).takeIf { it > 0L },
            artworkUrl = artworkUrl,
            description = item.optCleanString("description"),
            publisherMetadata = publisherMetadata,
            genre = item.optCleanString("genre"),
            playbackCount = item.optLong("playback_count", 0L),
            likesCount = item.optLong("likes_count", 0L),
            repostsCount = item.optLong("reposts_count", 0L),
            commentCount = item.optLong("comment_count", 0L),
            labelName = item.optCleanString("label_name"),
            isExplicit = item.optBoolean("explicit", false),
            trackAuth = item.optCleanString("track_authorization"),
            media = SoundCloudMedia(transcodings = transcodingsList),
            waveformUrl = item.optCleanString("waveform_url")?.takeIf { it.startsWith("https://") },
            access = item.optCleanString("access"),
        )
    }

    private fun JSONObject.optCleanString(name: String): String? {
        if (isNull(name)) return null
        val str = optString(name)
        return if (str.isBlank() || str.equals("null", ignoreCase = true) || str.equals("undefined", ignoreCase = true)) null else str
    }

    private fun buildHttpClient(proxyUrl: String?, followRedirects: Boolean = true): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .followRedirects(followRedirects)
            .followSslRedirects(followRedirects)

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
}
