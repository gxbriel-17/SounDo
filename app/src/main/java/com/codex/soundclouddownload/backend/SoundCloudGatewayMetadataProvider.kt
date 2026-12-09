package com.gxbriel.soundo.backend

import android.content.Context
import com.gxbriel.soundo.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.TimeUnit

object SoundCloudGatewayMetadataProvider {
    private const val TAG = "SCGatewayMetadata"
    private const val COOLDOWN_MS = 60_000L

    private enum class CircuitState { CLOSED, OPEN }

    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .build()

    private val gatewayRequests = AtomicLong(0)
    private val gatewayCircuitBypasses = AtomicLong(0)

    @Volatile
    private var circuitState = CircuitState.CLOSED

    @Volatile
    private var openedAtMs = 0L

    @Volatile
    private var openReason: String? = null

    fun isConfigured(): Boolean = BuildConfig.SOUNDCLOUD_GATEWAY_BASE_URL.isNotBlank()

    fun requestCount(): Long = gatewayRequests.get()

    fun bypassCount(): Long = gatewayCircuitBypasses.get()

    suspend fun fetchMetadata(context: Context, query: String): SoundCloudMetadata? = withContext(Dispatchers.IO) {
        val base = BuildConfig.SOUNDCLOUD_GATEWAY_BASE_URL.trim().trimEnd('/')
        if (base.isBlank()) return@withContext null
        if (shouldBypass()) return@withContext null

        val startedAt = System.currentTimeMillis()
        val isSearch = query.startsWith("scsearch:", ignoreCase = true)
        val endpoint = if (isSearch) "$base/soundcloud/search" else "$base/soundcloud/resolve"
        val url = endpoint.toHttpUrlOrNull()
            ?.newBuilder()
            ?.addQueryParameter(if (isSearch) "q" else "url", query.removePrefix("scsearch:"))
            ?.build()
            ?: return@withContext null

        if (isSearch) {
            AppLogger.i(TAG, "SC_GATEWAY_SEARCH_REQUEST provider=gateway cache=miss fallback=false host=${DownloadDiagnostics.safeHost(url.toString())}")
        } else {
            AppLogger.i(TAG, "SC_GATEWAY_RESOLVE_REQUEST provider=gateway cache=miss fallback=false host=${DownloadDiagnostics.safeHost(url.toString())}")
        }
        gatewayRequests.incrementAndGet()
        runCatching {
            val body = client.newCall(
                Request.Builder()
                    .url(url)
                    .header("Accept", "application/json")
                    .build(),
            ).execute().use { response ->
                val responseBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw GatewayHttpException(response.code, responseBody)
                }
                responseBody
            }
            parseTrack(JSONObject(body), originalQuery = query)
        }.onSuccess {
            closeCircuitIfNeeded()
            val latencyMs = System.currentTimeMillis() - startedAt
            if (isSearch) {
                AppLogger.i(TAG, "SC_GATEWAY_SEARCH_RESULT provider=gateway latencyMs=$latencyMs cache=miss fallback=false formats=${it.formats.size}")
            } else {
                AppLogger.i(TAG, "SC_GATEWAY_RESOLVE_RESULT provider=gateway latencyMs=$latencyMs cache=miss fallback=false formats=${it.formats.size}")
            }
        }.onFailure {
            openCircuitForFailure(it)
            val latencyMs = System.currentTimeMillis() - startedAt
            if (isSearch) {
                AppLogger.w(TAG, "SC_GATEWAY_SEARCH_FAIL provider=gateway latencyMs=$latencyMs cache=miss fallback=true failure=${DownloadDiagnostics.failureSummary(it)}")
            } else {
                AppLogger.w(TAG, "SC_GATEWAY_RESOLVE_FAIL provider=gateway latencyMs=$latencyMs cache=miss fallback=true failure=${DownloadDiagnostics.failureSummary(it)}")
            }
        }.getOrNull()
    }

    suspend fun fetchPlaylistEntries(context: Context, playlistUrl: String): Pair<String, List<SoundCloudPlaylistEntry>>? =
        withContext(Dispatchers.IO) {
            val base = BuildConfig.SOUNDCLOUD_GATEWAY_BASE_URL.trim().trimEnd('/')
            if (base.isBlank()) return@withContext null
            if (shouldBypass()) return@withContext null

            val resolveUrl = "$base/soundcloud/resolve".toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("url", playlistUrl)
                ?.build()
                ?: return@withContext null

            val startedAt = System.currentTimeMillis()
            AppLogger.i(TAG, "SC_GATEWAY_PLAYLIST_REQUEST provider=gateway cache=miss fallback=false host=${DownloadDiagnostics.safeHost(resolveUrl.toString())}")
            gatewayRequests.incrementAndGet()
            runCatching {
                val resolveBody = client.newCall(
                    Request.Builder()
                        .url(resolveUrl)
                        .header("Accept", "application/json")
                        .build(),
                ).execute().use { response ->
                    val responseBody = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        throw GatewayHttpException(response.code, responseBody)
                    }
                    responseBody
                }
                val playlist = JSONObject(resolveBody).optJSONObject("playlist")
                    ?: throw SoundCloudException(SoundCloudError.Extraction("Gateway resolve did not return playlist"))
                val playlistTitle = playlist.optString("title", "Плейлист")
                val urn = playlist.optString("urn").ifBlank { playlist.optString("id") }
                if (urn.isBlank()) {
                    throw SoundCloudException(SoundCloudError.Extraction("Gateway playlist urn is empty"))
                }

                val tracksUrl = "$base/soundcloud/playlists/${java.net.URLEncoder.encode(urn, "UTF-8")}/tracks".toHttpUrlOrNull()
                    ?: throw SoundCloudException(SoundCloudError.Extraction("Invalid gateway playlist tracks URL"))
                val tracksBody = client.newCall(
                    Request.Builder()
                        .url(tracksUrl)
                        .header("Accept", "application/json")
                        .build(),
                ).execute().use { response ->
                    val responseBody = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        throw GatewayHttpException(response.code, responseBody)
                    }
                    responseBody
                }
                val entriesJson = JSONObject(tracksBody).optJSONArray("tracks") ?: return@runCatching playlistTitle to emptyList()
                val entries = buildList {
                    for (index in 0 until entriesJson.length()) {
                        val track = entriesJson.optJSONObject(index) ?: continue
                        val title = track.optString("title", "Track ${index + 1}")
                        val trackUrl = track.optString("permalinkUrl")
                        if (trackUrl.isNotBlank()) {
                            add(
                                SoundCloudPlaylistEntry(
                                    title = title,
                                    url = trackUrl,
                                    id = track.optString("id").ifBlank { extractTrackId(trackUrl) },
                                    artist = track.optJSONObject("user")?.optString("username")?.ifBlank { null },
                                    artworkUrl = track.optString("artworkUrl")
                                        .ifBlank { track.optString("artwork_url") }
                                        .ifBlank { null },
                                ),
                            )
                        }
                    }
                }
                playlistTitle to entries
            }.onSuccess {
                closeCircuitIfNeeded()
                AppLogger.i(TAG, "SC_GATEWAY_PLAYLIST_RESULT provider=gateway latencyMs=${System.currentTimeMillis() - startedAt} cache=miss fallback=false count=${it.second.size}")
            }.onFailure {
                openCircuitForFailure(it)
                AppLogger.w(TAG, "SC_GATEWAY_PLAYLIST_FAIL provider=gateway latencyMs=${System.currentTimeMillis() - startedAt} cache=miss fallback=true failure=${DownloadDiagnostics.failureSummary(it)}")
            }.getOrNull()
        }

    private fun shouldBypass(): Boolean {
        if (circuitState != CircuitState.OPEN) return false
        if (openReason == "credentials_missing") {
            gatewayCircuitBypasses.incrementAndGet()
            AppLogger.i(TAG, "SC_GATEWAY_CIRCUIT_BYPASS")
            return true
        }
        val elapsed = System.currentTimeMillis() - openedAtMs
        if (elapsed < COOLDOWN_MS) {
            gatewayCircuitBypasses.incrementAndGet()
            AppLogger.i(TAG, "SC_GATEWAY_CIRCUIT_BYPASS")
            return true
        }
        AppLogger.i(TAG, "SC_GATEWAY_CIRCUIT_HALF_OPEN")
        return false
    }

    private fun closeCircuitIfNeeded() {
        if (circuitState == CircuitState.OPEN) {
            circuitState = CircuitState.CLOSED
            openReason = null
            AppLogger.i(TAG, "SC_GATEWAY_CIRCUIT_CLOSED")
        }
    }

    private fun extractTrackId(url: String): String? =
        Regex("""/tracks/(\d+)""").find(url)?.groupValues?.getOrNull(1)

    private fun openCircuitForFailure(t: Throwable) {
        val reason = when {
            t is GatewayHttpException && t.credentialsMissing -> "credentials_missing"
            t is GatewayHttpException && t.code >= 500 -> "infrastructure_unavailable"
            else -> "infrastructure_unavailable"
        }
        if (circuitState != CircuitState.OPEN || openReason != reason) {
            circuitState = CircuitState.OPEN
            openedAtMs = System.currentTimeMillis()
            openReason = reason
            AppLogger.w(TAG, "SC_GATEWAY_CIRCUIT_OPEN reason=$reason")
        }
    }

    private class GatewayHttpException(
        val code: Int,
        val responseBody: String,
    ) : Exception("Gateway HTTP $code ${responseBody.take(180)}") {
        val credentialsMissing: Boolean =
            code == 503 &&
                (responseBody.contains("credentialsConfigured\":false", ignoreCase = true) ||
                    responseBody.contains("soundcloud_credentials_missing", ignoreCase = true))
    }

    private fun parseTrack(root: JSONObject, originalQuery: String): SoundCloudMetadata {
        val track = root.optJSONObject("track")
            ?: root.optJSONArray("tracks")?.optJSONObject(0)
            ?: root.optJSONArray("collection")?.optJSONObject(0)
            ?: root
        val user = track.optJSONObject("user")
        val durationMs = track.optLong("duration", 0L)
        val artwork = track.optString("artworkUrl")
            .ifBlank { track.optString("artwork_url") }
            .ifBlank { track.optString("thumbnail_url") }
            .ifBlank { user?.optString("avatar_url").orEmpty() }
        val permalinkUrl = track.optString("permalinkUrl")
            .ifBlank { track.optString("permalink_url") }
            .ifBlank { originalQuery }

        return SoundCloudMetadata(
            originalUrl = originalQuery,
            normalizedUrl = permalinkUrl,
            id = track.optString("id").ifBlank { "sc_${System.currentTimeMillis()}" },
            title = track.optString("title").ifBlank { "Трек" },
            artist = track.optString("artist").ifBlank { user?.optString("username")?.ifBlank { null } },
            uploaderId = track.optString("urn").ifBlank { user?.optString("id")?.ifBlank { null } },
            description = track.optString("description").ifBlank { null },
            durationSeconds = track.optInt("durationSeconds", if (durationMs > 0) (durationMs / 1000L).toInt() else track.optInt("duration_seconds", 0)),
            thumbnailUrl = artwork.ifBlank { null },
            timestamp = null,
            releaseDate = track.optString("release_date").ifBlank { null },
            genre = track.optString("genre").ifBlank { null },
            album = null,
            trackNumber = null,
            formats = emptyList(),
            webpageUrl = permalinkUrl,
        )
    }
}

