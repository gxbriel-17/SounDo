package com.gxbriel.soundo.network

import android.content.Context
import com.gxbriel.soundo.backend.AppLogger
import com.gxbriel.soundo.backend.ByeDpiEngine
import com.gxbriel.soundo.backend.DownloadRequestOptions
import com.gxbriel.soundo.backend.DownloadStatus
import com.gxbriel.soundo.backend.SoundCloudException
import com.gxbriel.soundo.backend.SoundCloudMetadata
import com.gxbriel.soundo.backend.SoundCloudNativeResolver
import com.gxbriel.soundo.backend.SoundCloudProvider
import com.gxbriel.soundo.backend.SoundCloudStrategyRegistry
import com.gxbriel.soundo.backend.TrackSearchResult
import com.gxbriel.soundo.backend.SoundCloudTranscodingSelector
import com.gxbriel.soundo.search.SoundCloudSearchEngine
import com.gxbriel.soundo.search.SoundCloudSearchTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.TimeUnit

data class StrategyTestResult(
    val strategyName: String,
    val args: String,
    val searchSuccess: Boolean,
    val playbackSuccess: Boolean,
    val downloadSuccess: Boolean,
    val searchLatencyMs: Long,
    val playbackLatencyMs: Long,
    val downloadLatencyMs: Long,
    val details: String,
) {
    val isSuccess: Boolean get() = searchSuccess && playbackSuccess && downloadSuccess
    val latencyMs: Long get() = searchLatencyMs + playbackLatencyMs + downloadLatencyMs
}

object AdaptiveStrategyEngine {
    private const val TAG = "AdaptiveStrategyEngine"
    private val SEARCH_QUERIES = listOf("music", "alan walker", "dvrst")
    private const val SEARCH_PROBE_TIMEOUT_MS = 2200L
    private const val METADATA_TIMEOUT_MS = 9000L
    private const val MEDIA_READ_BYTES_PLAYBACK = 4096L
    private const val MEDIA_READ_BYTES_DOWNLOAD = 32768L

    @Volatile
    var winningStrategy: String = "BYEDPI_SC_01"
        private set

    suspend fun runNetworkLabSuite(
        context: Context,
        testUrl: String = "https://soundcloud.com/alanwalker/faded",
        onProgress: (String) -> Unit,
    ): List<StrategyTestResult> = withContext(Dispatchers.IO) {
        val results = mutableListOf<StrategyTestResult>()
        AppLogger.i(TAG, "========== STARTING NETWORK LAB STAGED SUITE ==========")

        val byeDpiEngine = ByeDpiEngine.getInstance()
        val proxyRuntime = LocalProxyRuntime.getInstance()

        for (strat in SoundCloudStrategyRegistry.STRATEGIES) {
            onProgress("Проверка ${strat.name}...")
            AppLogger.i(TAG, "Testing Strategy: ${strat.id} (${strat.name})")

            val startedAt = System.currentTimeMillis()
            var proxyUrl: String? = null

            val stage = runCatching {
                proxyUrl = startProxyForStrategy(context, strat, byeDpiEngine, proxyRuntime)
                val searchProbe = SoundCloudProbe.probeSearchNative(context, strat.id, proxyUrl, timeoutMs = SEARCH_PROBE_TIMEOUT_MS)
                if (!searchProbe.first.isSuccess) {
                    return@runCatching StrategyTestResult(
                        strategyName = strat.id,
                        args = strat.cliArgs.joinToString(" "),
                        searchSuccess = false,
                        playbackSuccess = false,
                        downloadSuccess = false,
                        searchLatencyMs = searchProbe.second,
                        playbackLatencyMs = 0L,
                        downloadLatencyMs = 0L,
                        details = "SEARCH_FAIL ${searchProbe.first.name}"
                    )
                }

                val searchTrack = fetchSearchTrack(context, proxyUrl)
                    ?: return@runCatching StrategyTestResult(
                        strategyName = strat.id,
                        args = strat.cliArgs.joinToString(" "),
                        searchSuccess = false,
                        playbackSuccess = false,
                        downloadSuccess = false,
                        searchLatencyMs = searchProbe.second,
                        playbackLatencyMs = 0L,
                        downloadLatencyMs = 0L,
                        details = "SEARCH_EMPTY"
                    )

                val metadataStage = probeMetadata(context, searchTrack, proxyUrl)
                if (!metadataStage.success) {
                    return@runCatching StrategyTestResult(
                        strategyName = strat.id,
                        args = strat.cliArgs.joinToString(" "),
                        searchSuccess = true,
                        playbackSuccess = false,
                        downloadSuccess = false,
                        searchLatencyMs = searchProbe.second,
                        playbackLatencyMs = metadataStage.latencyMs,
                        downloadLatencyMs = 0L,
                        details = "SEARCH_OK METADATA_FAIL ${metadataStage.error}"
                    )
                }

                val playbackStage = probePlayableMedia(context, searchTrack, proxyUrl, MEDIA_READ_BYTES_PLAYBACK)
                if (!playbackStage.success) {
                    return@runCatching StrategyTestResult(
                        strategyName = strat.id,
                        args = strat.cliArgs.joinToString(" "),
                        searchSuccess = true,
                        playbackSuccess = false,
                        downloadSuccess = false,
                        searchLatencyMs = searchProbe.second,
                        playbackLatencyMs = playbackStage.latencyMs,
                        downloadLatencyMs = 0L,
                        details = "SEARCH_OK METADATA_OK PLAYBACK_FAIL ${playbackStage.error}"
                    )
                }

                val downloadStage = probePlayableMedia(context, searchTrack, proxyUrl, MEDIA_READ_BYTES_DOWNLOAD)
                StrategyTestResult(
                    strategyName = strat.id,
                    args = strat.cliArgs.joinToString(" "),
                    searchSuccess = true,
                    playbackSuccess = true,
                    downloadSuccess = downloadStage.success,
                    searchLatencyMs = searchProbe.second,
                    playbackLatencyMs = playbackStage.latencyMs,
                    downloadLatencyMs = downloadStage.latencyMs,
                    details = if (downloadStage.success) {
                        "SEARCH_OK METADATA_OK PLAYBACK_OK DOWNLOAD_OK track=${searchTrack.id}"
                    } else {
                        "SEARCH_OK METADATA_OK PLAYBACK_OK DOWNLOAD_FAIL ${downloadStage.error}"
                    }
                )
            }.getOrElse { t ->
                StrategyTestResult(
                    strategyName = strat.id,
                    args = strat.cliArgs.joinToString(" "),
                    searchSuccess = false,
                    playbackSuccess = false,
                    downloadSuccess = false,
                    searchLatencyMs = System.currentTimeMillis() - startedAt,
                    playbackLatencyMs = 0L,
                    downloadLatencyMs = 0L,
                    details = "FAILED: ${t.message}"
                )
            }

            results += stage
            AppLogger.i(TAG, "Strategy ${strat.id} result: ${stage.details}")

            byeDpiEngine.stop()
            proxyRuntime.stop()
        }

        val winner = results
            .filter { it.isSuccess }
            .minWithOrNull(
                compareBy<StrategyTestResult> { res ->
                    SoundCloudStrategyRegistry.getById(res.strategyName)?.officialIndex ?: Int.MAX_VALUE
                }.thenBy { it.strategyName }
            )
            ?.strategyName ?: "BYEDPI_SC_01"

        winningStrategy = winner
        AppLogger.i(TAG, "==========================================================")
        AppLogger.i(TAG, "WINNING STRATEGY LOGGED: $winner")
        AppLogger.i(TAG, "==========================================================")

        onProgress("Победившая стратегия: $winner!")
        results
    }

    private suspend fun fetchSearchTrack(
        context: Context,
        proxyUrl: String?,
    ): TrackSearchResult? {
        for (query in SEARCH_QUERIES) {
            val tracks = runCatching {
                SoundCloudSearchEngine.search(context, query, limit = 1, proxyUrl = proxyUrl)
            }.getOrDefault(emptyList())
            if (tracks.isNotEmpty()) return tracks.first()
        }
        return null
    }

    private suspend fun probeMetadata(
        context: Context,
        track: TrackSearchResult,
        proxyUrl: String?,
    ): StageProbe = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        runCatching {
            val meta = SoundCloudProvider.fetchMetadata(
                context = context,
                url = track.canonicalUrl,
                proxyUrl = proxyUrl,
                routeName = "benchmark",
                strategyId = "benchmark",
            )
            val hasFormats = meta.formats.isNotEmpty()
            StageProbe(
                success = hasFormats,
                latencyMs = System.currentTimeMillis() - started,
                error = if (hasFormats) null else "formats_missing",
                metadata = meta,
            )
        }.getOrElse { t ->
            StageProbe(
                success = false,
                latencyMs = System.currentTimeMillis() - started,
                error = t.message ?: t.javaClass.simpleName,
                metadata = null,
            )
        }
    }

    private suspend fun probePlayableMedia(
        context: Context,
        track: TrackSearchResult,
        proxyUrl: String?,
        minBytes: Long,
    ): StageProbe = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        runCatching {
            val resolvedTrack = SoundCloudNativeResolver.resolveTrack(context, track.canonicalUrl, proxyUrl)
            val transcoding = SoundCloudTranscodingSelector.selectMatching(resolvedTrack.media, null)
                ?: throw SoundCloudException(com.gxbriel.soundo.backend.SoundCloudError.FormatUnavailable("No media"))
            val mediaUrl = SoundCloudNativeResolver.resolveStreamUrl(
                context = context,
                transcoding = transcoding,
                trackAuth = resolvedTrack.trackAuth,
                proxyUrl = proxyUrl,
            )
            val bytes = readMediaBytes(mediaUrl, proxyUrl, minBytes)
            StageProbe(
                success = bytes > 0L,
                latencyMs = System.currentTimeMillis() - started,
                error = if (bytes > 0L) null else "no_bytes",
                metadata = null,
            )
        }.getOrElse { t ->
            StageProbe(
                success = false,
                latencyMs = System.currentTimeMillis() - started,
                error = t.message ?: t.javaClass.simpleName,
                metadata = null,
            )
        }
    }

    private fun readMediaBytes(
        mediaUrl: String,
        proxyUrl: String?,
        minBytes: Long,
    ): Long {
        val proxy = proxyUrl?.toSocksProxy()
        val client = OkHttpClient.Builder()
            .apply { if (proxy != null) proxy(proxy) }
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(12, TimeUnit.SECONDS)
            .build()

        val request = Request.Builder()
            .url(mediaUrl)
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36")
            .header("Referer", "https://soundcloud.com/")
            .header("Range", "bytes=0-${minBytes.coerceAtLeast(1) - 1}")
            .build()

        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful && response.code != 206) return 0L
            response.body?.byteStream()?.use { input ->
                val buffer = ByteArray(4096)
                var total = 0L
                while (total < minBytes) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    total += read
                }
                total
            } ?: 0L
        }
    }

    private data class StageProbe(
        val success: Boolean,
        val latencyMs: Long,
        val error: String?,
        val metadata: SoundCloudMetadata?,
    )

    private suspend fun startProxyForStrategy(
        context: Context,
        strat: com.gxbriel.soundo.backend.SoundCloudStrategy,
        byeDpiEngine: ByeDpiEngine,
        proxyRuntime: LocalProxyRuntime,
    ): String? {
        return when (strat.engine) {
            "DIRECT" -> null
            "BYEDPI" -> byeDpiEngine.start(
                strategyArgs = strat.cliArgs,
                bindAddress = "127.0.0.1",
                port = 0,
            ).getOrThrow().toSocks5Url()
            "TPWS" -> proxyRuntime.start(
                context = context,
                port = 0,
                strategyName = "tpws",
                args = strat.cliArgs,
            ).getOrThrow().toSocks5Url()
            else -> null
        }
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
