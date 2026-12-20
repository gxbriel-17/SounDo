package com.gxbriel.soundo.backend

import java.net.URI
import java.util.concurrent.ConcurrentHashMap

/** Only SoundCloud media hosts may bypass the configured download proxy. */
internal object SoundCloudCdnHosts {
    fun allowsDirectFastPath(url: String): Boolean {
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        val host = uri.host?.lowercase() ?: return false
        return uri.scheme.equals("https", ignoreCase = true) &&
            (host.endsWith(".sndcdn.com") || host.endsWith(".media-streaming.soundcloud.cloud"))
    }
}

/** Remembers failures per CDN host so later segments can immediately use the proxy. */
internal class SoundCloudCdnRoutePolicy(
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000L },
) {
    private val blockedUntil = ConcurrentHashMap<String, Long>()

    fun clear() = blockedUntil.clear()

    fun isBlocked(host: String): Boolean = (blockedUntil[host] ?: Long.MIN_VALUE) > nowMs()

    fun shouldTryDirect(url: String, proxyConfigured: Boolean): Boolean {
        if (!proxyConfigured || !SoundCloudCdnHosts.allowsDirectFastPath(url)) return false
        val host = DownloadDiagnostics.safeHost(url)
        return (blockedUntil[host] ?: Long.MIN_VALUE) <= nowMs()
    }

    fun recordFailure(url: String) {
        blockedUntil[DownloadDiagnostics.safeHost(url)] = nowMs() + COOLDOWN_MS
    }

    private companion object {
        const val COOLDOWN_MS = 10 * 60_000L
    }
}
