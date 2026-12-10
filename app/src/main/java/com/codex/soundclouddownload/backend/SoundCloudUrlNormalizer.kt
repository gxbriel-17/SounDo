package com.gxbriel.soundo.backend

import com.gxbriel.soundo.network.ActiveRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.TimeUnit

data class NormalizedSoundCloudUrl(
    val originalUrl: String,
    val canonicalUrl: String,
    val type: SoundCloudUrlType,
    val wasShortLink: Boolean,
    val trackingRemoved: Boolean,
    val secretPresent: Boolean,
    /**
     * The route that successfully resolved the short link (on.soundcloud.com → canonical URL).
     * Non-null only when [wasShortLink] = true and the resolve succeeded.
     * Callers MUST continue using this route for subsequent operations (metadata, download)
     * to avoid re-trying a different strategy that may fail.
     */
    val workingRoute: ActiveRoute? = null,
)

enum class SoundCloudUrlType { TRACK, PLAYLIST, UNKNOWN }

object SoundCloudUrlNormalizer {
    private const val TAG = "SCUrlNormalizer"
    private val shortLinkClient = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .callTimeout(5, TimeUnit.SECONDS)
        .build()

    /** Synchronous local normalization (no network). Does NOT resolve short links. */
    fun normalize(inputUrl: String): String = normalizeLocal(inputUrl)

    /**
     * Resolves an on.soundcloud.com short link to its canonical target URL by reading
     * the HTTP 302/301 Location header in ~100ms WITHOUT following redirect into soundcloud.com.
     */
    suspend fun resolveShortLinkFast(url: String, activeRoute: ActiveRoute? = null): String =
        withContext(Dispatchers.IO) {
            val proxy = activeRoute?.proxyUrl?.let(::proxyFromUrl)
            val client = if (proxy != null) {
                shortLinkClient.newBuilder().proxy(proxy).build()
            } else {
                shortLinkClient
            }

            // 1. Try resolving via active route proxy
            val viaRoute = runCatching {
                client.newCall(
                    Request.Builder()
                        .url(url)
                        .get()
                        .header("User-Agent", USER_AGENT)
                        .build()
                ).execute().use { response ->
                    response.header("Location")
                        ?: if (response.code in 300..399) response.header("location") else null
                }
            }.getOrNull()

            if (!viaRoute.isNullOrBlank()) {
                AppLogger.i(TAG, "SC_SHORTLINK_RESOLVED via=route host=${DownloadDiagnostics.safeHost(viaRoute)}")
                return@withContext viaRoute
            }

            // 2. Direct fallback: on.soundcloud.com is hosted on AWS/Branch.io and is unblocked in Russia
            val direct = runCatching {
                shortLinkClient.newCall(
                    Request.Builder()
                        .url(url)
                        .get()
                        .header("User-Agent", USER_AGENT)
                        .build()
                ).execute().use { response ->
                    response.header("Location")
                        ?: if (response.code in 300..399) response.header("location") else null
                }
            }.getOrNull()

            if (!direct.isNullOrBlank()) {
                AppLogger.i(TAG, "SC_SHORTLINK_RESOLVED via=direct host=${DownloadDiagnostics.safeHost(direct)}")
                return@withContext direct
            }

            url
        }

    /**
     * Full normalization including short-link resolution through the given [activeRoute].
     */
    suspend fun normalize(inputUrl: String, activeRoute: ActiveRoute?): NormalizedSoundCloudUrl =
        withContext(Dispatchers.IO) {
            val trimmed = inputUrl.trim().trim('"', '\'').trimEnd('.')
            val secretPresent = containsSecret(trimmed)

            AppLogger.i(TAG, "SC_URL_INPUT host=${hostOf(trimmed)}")
            if (isShortLink(trimmed)) {
                AppLogger.i(TAG, "SC_URL_SHORTLINK_RESOLVE_START strategy=${activeRoute?.strategyId ?: "none"}")
                val resolved = resolveShortLink(trimmed, activeRoute)
                val canonical = normalizeLocal(resolved)
                val finalClass = classify(canonical)
                AppLogger.i(TAG, "SC_URL_SHORTLINK_REDIRECT host=${hostOf(canonical)}")
                AppLogger.i(TAG, "SC_URL_NORMALIZED type=${finalClass.name} short=true tracking_removed=${canonical != resolved} secret_present=$secretPresent")
                return@withContext NormalizedSoundCloudUrl(
                    originalUrl = trimmed,
                    canonicalUrl = canonical,
                    type = finalClass,
                    wasShortLink = true,
                    trackingRemoved = canonical != resolved,
                    secretPresent = secretPresent,
                    workingRoute = activeRoute,
                )
            }

            val local = normalizeLocal(trimmed)
            val finalClass = classify(local)
            val trackingRemoved = local != trimmed
            if (trackingRemoved || isMobileHost(trimmed)) {
                AppLogger.i(TAG, "SC_URL_NORMALIZED type=${finalClass.name} short=false tracking_removed=$trackingRemoved secret_present=$secretPresent")
            }
            NormalizedSoundCloudUrl(
                originalUrl = trimmed,
                canonicalUrl = local,
                type = finalClass,
                wasShortLink = false,
                trackingRemoved = trackingRemoved,
                secretPresent = secretPresent,
                workingRoute = null,
            )
        }

    fun isValidSoundCloudUrl(url: String): Boolean {
        val normalized = normalizeLocal(url)
        return normalized.startsWith("scsearch", ignoreCase = true) ||
                normalized.contains("soundcloud.com/", ignoreCase = true)
    }

    private fun normalizeLocal(inputUrl: String): String {
        var trimmed = inputUrl.trim().trim('"', '\'').trimEnd('.')
        if (trimmed.isEmpty()) return ""
        if (trimmed.startsWith("scsearch", ignoreCase = true)) {
            return trimmed.replace(" ", "%20")
        }
        if (!trimmed.startsWith("http://", ignoreCase = true) && !trimmed.startsWith("https://", ignoreCase = true)) {
            if (trimmed.contains("soundcloud.com", ignoreCase = true) || trimmed.contains("on.soundcloud.com", ignoreCase = true)) {
                trimmed = "https://$trimmed"
            }
        }
        if (!trimmed.contains("soundcloud.com", ignoreCase = true) &&
            !trimmed.contains("on.soundcloud.com", ignoreCase = true)
        ) {
            return trimmed.trimEnd('/')
        }
        val url = trimmed.toHttpUrlOrNull() ?: return trimmed.trimEnd('/')
        val builder = url.newBuilder()
        if (isMobileHost(trimmed)) {
            builder.host("soundcloud.com")
        }
        // `in` is SoundCloud's playlist-context parameter. It does not identify
        // the track and can make a direct track URL look playlist-scoped to
        // downstream resolvers, so strip it while preserving secret tokens.
        val toRemove = listOf("utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content", "si", "in")
        toRemove.forEach { builder.removeAllQueryParameters(it) }
        return builder.build().toString().trimEnd('/')
    }

    /**
     * Resolves short link redirect target.
     */
    private suspend fun resolveShortLink(url: String, activeRoute: ActiveRoute?): String =
        resolveShortLinkFast(url, activeRoute)

    private fun proxyFromUrl(proxyUrl: String): Proxy? {
        val clean = proxyUrl.replace("socks5h://", "").replace("socks5://", "").replace("http://", "")
        val parts = clean.split(":")
        val host = parts.getOrNull(0)?.takeIf { it.isNotBlank() } ?: return null
        val port = parts.getOrNull(1)?.toIntOrNull() ?: return null
        return Proxy(Proxy.Type.SOCKS, InetSocketAddress(host, port))
    }

    private fun classify(url: String): SoundCloudUrlType {
        val lower = url.lowercase()
        return when {
            lower.contains("/sets/") -> SoundCloudUrlType.PLAYLIST
            lower.contains("soundcloud.com/") -> SoundCloudUrlType.TRACK
            else -> SoundCloudUrlType.UNKNOWN
        }
    }

    private fun isShortLink(url: String): Boolean =
        hostOf(url).equals("on.soundcloud.com", ignoreCase = true)

    private fun isMobileHost(url: String): Boolean =
        hostOf(url).equals("m.soundcloud.com", ignoreCase = true)

    private fun hostOf(url: String): String =
        runCatching { url.toHttpUrlOrNull()?.host.orEmpty() }.getOrDefault("")

    private fun containsSecret(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains("secret_token=") || lower.contains("/s-") || lower.contains("token=")
    }

    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
}
