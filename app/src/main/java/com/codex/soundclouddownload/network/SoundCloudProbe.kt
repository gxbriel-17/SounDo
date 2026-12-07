package com.gxbriel.soundo.network

import com.gxbriel.soundo.backend.AppLogger
import com.gxbriel.soundo.backend.SoundCloudClientIdProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URI
import java.util.concurrent.TimeUnit

/**
 * Result of a SoundCloud transport-level compatibility probe.
 */
data class ProbeResult(
    val strategyId: String,
    val isTransportSuccess: Boolean,
    val httpCode: Int?,
    val latencyMs: Long,
    val error: Throwable?,
    val errorKind: NetworkErrorClassifier.ErrorKind?,
)

data class DiagnosticTargetResult(
    val name: String,
    val success: Boolean,
    val httpCode: Int?,
    val latencyMs: Long,
    val error: String?,
)

data class StrategyDiagnosticScore(
    val strategyId: String,
    val passed: Int,
    val total: Int,
    val criticalPassed: Boolean,
    val totalLatencyMs: Long,
    val targets: List<DiagnosticTargetResult>,
)

object SoundCloudProbe {
    private const val TAG = "MusicProbe"
    private const val DEFAULT_PROBE_URL = "https://soundcloud.com"
    private const val CALIBRATION_SEARCH_QUERY = "alan walker"
    private const val CALIBRATION_SEARCH_LIMIT = 1
    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    /**
     * Executes a real HTTPS/TLS probe to SoundCloud through the active SOCKS proxy route.
     */
    suspend fun probeSoundCloudTls(
        strategyId: String,
        proxyUrl: String?,
        timeoutMs: Long = 3500L,
        targetUrl: String = DEFAULT_PROBE_URL,
    ): ProbeResult = withContext(Dispatchers.IO) {
        val proxy = proxyUrl?.let(::parseProxy)
        val client = OkHttpClient.Builder()
            .apply { if (proxy != null) proxy(proxy) }
            .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .callTimeout(timeoutMs + 1000L, TimeUnit.MILLISECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()

        val request = Request.Builder()
            .url(targetUrl)
            .header("User-Agent", USER_AGENT)
            .header("Referer", "https://soundcloud.com/")
            .head()
            .build()

        val start = System.currentTimeMillis()
        try {
            client.newCall(request).execute().use { response ->
                val latency = System.currentTimeMillis() - start
                val code = response.code
                AppLogger.i(TAG, "SC_ROUTE_PROBE_OK id=$strategyId code=$code latency=${latency}ms")
                ProbeResult(
                    strategyId = strategyId,
                    isTransportSuccess = true,
                    httpCode = code,
                    latencyMs = latency,
                    error = null,
                    errorKind = null,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (interrupted: InterruptedException) {
            throw interrupted
        } catch (t: Throwable) {
            val latency = System.currentTimeMillis() - start
            val kind = NetworkErrorClassifier.classify(t)
            AppLogger.i(TAG, "SC_ROUTE_PROBE_FAIL id=$strategyId kind=${kind.name} reason=${t.message}")
            ProbeResult(
                strategyId = strategyId,
                isTransportSuccess = false,
                httpCode = null,
                latencyMs = latency,
                error = t,
                errorKind = kind,
            )
        }
    }

    /**
     * Probes real on.soundcloud.com short-link resolution (evaluating Location redirect response).
     */
    suspend fun probeShortLinkRedirect(
        strategyId: String,
        proxyUrl: String?,
        timeoutMs: Long = 3500L,
    ): Pair<PathProbeStatus, Long> = withContext(Dispatchers.IO) {
        val proxy = proxyUrl?.let(::parseProxy)
        val client = OkHttpClient.Builder()
            .apply { if (proxy != null) proxy(proxy) }
            .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .callTimeout(timeoutMs + 1000L, TimeUnit.MILLISECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()

        val request = Request.Builder()
            .url("https://on.soundcloud.com")
            .header("User-Agent", USER_AGENT)
            .get()
            .build()

        val start = System.currentTimeMillis()
        try {
            client.newCall(request).execute().use { response ->
                val latency = System.currentTimeMillis() - start
                // on.soundcloud.com responds with 301/302/404 or redirect, proving connectivity
                val status = if (response.code in 100..599) PathProbeStatus.PASS else PathProbeStatus.HARD_FAIL
                Pair(status, latency)
            }
        } catch (e: java.net.SocketTimeoutException) {
            Pair(PathProbeStatus.TIMEOUT_INCONCLUSIVE, System.currentTimeMillis() - start)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (interrupted: InterruptedException) {
            throw interrupted
        } catch (_: Throwable) {
            Pair(PathProbeStatus.HARD_FAIL, System.currentTimeMillis() - start)
        }
    }

    /**
     * Probes real native Search V2 endpoint (GET /search/tracks or /search).
     */
    suspend fun probeSearchNative(
        context: android.content.Context,
        strategyId: String,
        proxyUrl: String?,
        timeoutMs: Long = 3500L,
    ): Pair<PathProbeStatus, Long> = withContext(Dispatchers.IO) {
        val proxy = proxyUrl?.let(::parseProxy)
        val client = OkHttpClient.Builder()
            .apply { if (proxy != null) proxy(proxy) }
            .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .callTimeout(timeoutMs + 1000L, TimeUnit.MILLISECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()

        val start = System.currentTimeMillis()
        try {
            val clientId = SoundCloudClientIdProvider.create(context, proxyUrl).getClientId()
            val url = "https://api-v2.soundcloud.com/search/tracks".toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("q", CALIBRATION_SEARCH_QUERY)
                ?.addQueryParameter("client_id", clientId)
                ?.addQueryParameter("limit", CALIBRATION_SEARCH_LIMIT.toString())
                ?.addQueryParameter("offset", "0")
                ?.build()
                ?: return@withContext Pair(PathProbeStatus.HARD_FAIL, System.currentTimeMillis() - start)

            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Referer", "https://soundcloud.com/")
                .header("Accept", "application/json")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                val latency = System.currentTimeMillis() - start
                if (!response.isSuccessful) {
                    AppLogger.i(TAG, "SC_SEARCH_PROBE_FAIL id=$strategyId code=${response.code} latency=${latency}ms")
                    return@use Pair(PathProbeStatus.HARD_FAIL, latency)
                }

                val body = response.body?.string().orEmpty()
                val tracks = runCatching {
                    JSONObject(body).optJSONArray("collection")
                }.getOrNull()
                val hasTracks = tracks != null && tracks.length() > 0
                val status = if (hasTracks) PathProbeStatus.PASS else PathProbeStatus.HARD_FAIL
                AppLogger.i(
                    TAG,
                    "SC_SEARCH_PROBE_${if (status.isSuccess) "PASS" else "FAIL"} id=$strategyId code=${response.code} tracks=${tracks?.length() ?: 0} latency=${latency}ms"
                )
                Pair(status, latency)
            }
        } catch (e: java.net.SocketTimeoutException) {
            Pair(PathProbeStatus.TIMEOUT_INCONCLUSIVE, System.currentTimeMillis() - start)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (interrupted: InterruptedException) {
            throw interrupted
        } catch (_: Throwable) {
            Pair(PathProbeStatus.HARD_FAIL, System.currentTimeMillis() - start)
        }
    }

    /**
     * Probes audio media CDN accessibility (sndcdn.com Range probe).
     */
    suspend fun probeDownloadInit(
        strategyId: String,
        proxyUrl: String?,
        timeoutMs: Long = 3500L,
    ): Pair<PathProbeStatus, Long> = withContext(Dispatchers.IO) {
        val proxy = proxyUrl?.let(::parseProxy)
        val client = OkHttpClient.Builder()
            .apply { if (proxy != null) proxy(proxy) }
            .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .callTimeout(timeoutMs + 1000L, TimeUnit.MILLISECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()

        val request = Request.Builder()
            .url("https://cf-media.sndcdn.com")
            .header("User-Agent", USER_AGENT)
            .head()
            .build()

        val start = System.currentTimeMillis()
        try {
            client.newCall(request).execute().use { response ->
                val latency = System.currentTimeMillis() - start
                val status = if (response.code in 100..599) PathProbeStatus.PASS else PathProbeStatus.HARD_FAIL
                Pair(status, latency)
            }
        } catch (e: java.net.SocketTimeoutException) {
            Pair(PathProbeStatus.TIMEOUT_INCONCLUSIVE, System.currentTimeMillis() - start)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (interrupted: InterruptedException) {
            throw interrupted
        } catch (_: Throwable) {
            Pair(PathProbeStatus.HARD_FAIL, System.currentTimeMillis() - start)
        }
    }

    /**
     * Probes canonical website HTTPS.
     */
    suspend fun probeWeb(
        strategyId: String,
        proxyUrl: String?,
        timeoutMs: Long = 3500L,
    ): Pair<PathProbeStatus, Long> = withContext(Dispatchers.IO) {
        val proxy = proxyUrl?.let(::parseProxy)
        val client = OkHttpClient.Builder()
            .apply { if (proxy != null) proxy(proxy) }
            .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .callTimeout(timeoutMs + 1000L, TimeUnit.MILLISECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()

        val request = Request.Builder()
            .url("https://soundcloud.com")
            .header("User-Agent", USER_AGENT)
            .head()
            .build()

        val start = System.currentTimeMillis()
        try {
            client.newCall(request).execute().use { response ->
                val latency = System.currentTimeMillis() - start
                val status = if (response.code in 100..599) PathProbeStatus.PASS else PathProbeStatus.HARD_FAIL
                Pair(status, latency)
            }
        } catch (e: java.net.SocketTimeoutException) {
            Pair(PathProbeStatus.TIMEOUT_INCONCLUSIVE, System.currentTimeMillis() - start)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (interrupted: InterruptedException) {
            throw interrupted
        } catch (_: Throwable) {
            Pair(PathProbeStatus.HARD_FAIL, System.currentTimeMillis() - start)
        }
    }

    /**
     * Probes API v2 root endpoint.
     */
    suspend fun probeApi(
        strategyId: String,
        proxyUrl: String?,
        timeoutMs: Long = 3500L,
    ): Pair<PathProbeStatus, Long> = withContext(Dispatchers.IO) {
        val proxy = proxyUrl?.let(::parseProxy)
        val client = OkHttpClient.Builder()
            .apply { if (proxy != null) proxy(proxy) }
            .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .callTimeout(timeoutMs + 1000L, TimeUnit.MILLISECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()

        val request = Request.Builder()
            .url("https://api-v2.soundcloud.com")
            .header("User-Agent", USER_AGENT)
            .header("Referer", "https://soundcloud.com/")
            .head()
            .build()

        val start = System.currentTimeMillis()
        try {
            client.newCall(request).execute().use { response ->
                val latency = System.currentTimeMillis() - start
                val status = if (response.code in 100..599) PathProbeStatus.PASS else PathProbeStatus.HARD_FAIL
                Pair(status, latency)
            }
        } catch (e: java.net.SocketTimeoutException) {
            Pair(PathProbeStatus.TIMEOUT_INCONCLUSIVE, System.currentTimeMillis() - start)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (interrupted: InterruptedException) {
            throw interrupted
        } catch (_: Throwable) {
            Pair(PathProbeStatus.HARD_FAIL, System.currentTimeMillis() - start)
        }
    }

    private fun parseProxy(proxyUrl: String): Proxy? = runCatching {
        val clean = proxyUrl.replace("socks5h://", "").replace("socks5://", "").replace("http://", "")
        val uri = URI("my://$clean")
        val host = uri.host ?: return@runCatching null
        val port = uri.port.takeIf { it > 0 } ?: return@runCatching null
        Proxy(Proxy.Type.SOCKS, InetSocketAddress(host, port))
    }.getOrNull()
}
