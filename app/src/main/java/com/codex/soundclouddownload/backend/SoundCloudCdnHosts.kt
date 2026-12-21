package com.gxbriel.soundo.backend

import java.net.URI
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class DirectRouteDeferred : IOException("Direct route is cooling down")

/** Only SoundCloud media hosts may bypass the configured download proxy. */
internal object SoundCloudCdnHosts {
    fun allowsDirectFastPath(url: String): Boolean {
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        val host = uri.host?.lowercase() ?: return false
        return uri.scheme.equals("https", ignoreCase = true) &&
            uri.rawUserInfo == null && (uri.port == -1 || uri.port == 443) &&
            (host.endsWith(".sndcdn.com") || host.endsWith(".media-streaming.soundcloud.cloud"))
    }
}

/** Remembers failures per CDN host so later segments can immediately use the proxy. */
internal class SoundCloudCdnRoutePolicy(
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000L },
) {
    private val cooldown = DirectCdnCooldown(nowMs)
    private val probeLocks = Array(16) { Mutex() }
    private val healthyUntil = ConcurrentHashMap<String, Long>()

    fun clear() { cooldown.clear(); healthyUntil.clear() }
    private var network: String? = null
    @Synchronized fun networkChanged(identity: String?) {
        if (network != identity) { healthyUntil.clear(); network = identity }
        cooldown.networkChanged(identity)
    }

    fun isBlocked(host: String): Boolean = !cooldown.available(host)

    fun shouldTryDirect(url: String, proxyConfigured: Boolean): Boolean {
        if (!proxyConfigured || !SoundCloudCdnHosts.allowsDirectFastPath(url)) return false
        val host = DownloadDiagnostics.safeHost(url)
        return cooldown.available(host)
    }

    fun recordFailure(url: String) {
        val host = DownloadDiagnostics.safeHost(url)
        healthyUntil.remove(host)
        cooldown.failed(host)
    }

    /** Coalesce the first real segment request for an unverified host across tracks. */
    suspend fun <T : Any> directAttempt(url: String, networkFailure: (IOException) -> Boolean, fetch: suspend () -> T): T {
        val host = DownloadDiagnostics.safeHost(url)
        suspend fun attempt(): T {
            if (!cooldown.available(host)) throw DirectRouteDeferred()
            return try {
                fetch().also {
                    if (healthyUntil.size >= 32) healthyUntil.entries.removeIf { entry -> entry.value <= nowMs() }
                    if (healthyUntil.size < 32) healthyUntil[host] = nowMs() + 60_000
                }
            } catch (e: IOException) {
                if (networkFailure(e)) recordFailure(url)
                throw e
            }
        }
        if ((healthyUntil[host] ?: Long.MIN_VALUE) > nowMs()) return attempt()
        val probed = probeLocks[(host.hashCode() and Int.MAX_VALUE) % probeLocks.size].withLock {
            if (!cooldown.available(host)) throw DirectRouteDeferred()
            if ((healthyUntil[host] ?: Long.MIN_VALUE) > nowMs()) null else attempt()
        }
        return probed ?: attempt()
    }
}

/** Follow direct CDN redirects only after validating every destination. */
internal class DirectCdnRedirectInterceptor : okhttp3.Interceptor {
    override fun intercept(chain: okhttp3.Interceptor.Chain): okhttp3.Response {
        var request = chain.request()
        repeat(6) {
            val response = chain.proceed(request)
            if (response.code !in 300..399) return response
            val target = response.header("Location")?.let { request.url.resolve(it) }
            response.close()
            if (target == null || !SoundCloudCdnHosts.allowsDirectFastPath(target.toString())) {
                throw IOException("Untrusted direct CDN redirect")
            }
            request = request.newBuilder().url(target).build()
        }
        throw IOException("Too many direct CDN redirects")
    }
}
