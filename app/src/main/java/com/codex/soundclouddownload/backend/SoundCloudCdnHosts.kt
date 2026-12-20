package com.gxbriel.soundo.backend

import java.net.URI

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
    private val cooldown = DirectCdnCooldown(nowMs)

    fun clear() = cooldown.clear()
    fun networkChanged(identity: String?) = cooldown.networkChanged(identity)

    fun isBlocked(host: String): Boolean = !cooldown.available(host)

    fun shouldTryDirect(url: String, proxyConfigured: Boolean): Boolean {
        if (!proxyConfigured || !SoundCloudCdnHosts.allowsDirectFastPath(url)) return false
        val host = DownloadDiagnostics.safeHost(url)
        return cooldown.available(host)
    }

    fun recordFailure(url: String) {
        cooldown.failed(DownloadDiagnostics.safeHost(url))
    }
}
