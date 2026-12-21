package com.gxbriel.soundo.backend

import android.content.Context
import android.util.Log
import com.gxbriel.soundo.BuildConfig
import com.gxbriel.soundo.network.LocalProxyEndpoint
import com.gxbriel.soundo.network.LocalProxyRuntime
import com.gxbriel.soundo.network.NetworkRouteManager
import com.gxbriel.soundo.network.ActiveRoute
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.YoutubeDLResponse
import com.yausername.youtubedl_android.mapper.VideoInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import org.json.JSONObject
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap

object SoundCloudProvider {
    private const val TAG = "MusicProvider"
    private const val METADATA_CACHE_TTL_MS = 10 * 60 * 1000L
    private const val ENABLE_SC_DIRECT_DIAGNOSTIC = true
    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
    private val metadataCache = ConcurrentHashMap<String, CachedMetadata>()
    private val directDiagnosticClient: OkHttpClient = OkHttpClient.Builder()
        .proxy(null)
        .build()

    private data class CachedMetadata(
        val value: SoundCloudMetadata,
        val storedAtMs: Long,
    )

    private enum class YtDlpFailureType {
        CONTENT_NOT_FOUND,
        EXTRACTOR_HTTP_404,
        NETWORK_BLOCK,
        EXTRACTOR_FAILURE,
        RATE_LIMIT,
        UNKNOWN
    }

    fun isSoundCloudUrl(url: String): Boolean {
        val trimmed = url.trim().lowercase()
        return trimmed.contains("soundcloud.com") || trimmed.contains("on.soundcloud.com")
    }

    fun isSoundCloudPlaylistUrl(url: String): Boolean {
        val normalized = SoundCloudUrlNormalizer.normalize(url).lowercase()
        return isSoundCloudUrl(normalized) && normalized.contains("/sets/")
    }

    fun looksLikeUrl(value: String): Boolean {
        val trimmed = value.trim()
        return trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.contains("soundcloud.com", ignoreCase = true)
    }

    private fun parseHostAndPort(proxyUrl: String): Pair<String, Int>? {
        val clean = proxyUrl.replace("socks5h://", "").replace("socks5://", "").replace("http://", "")
        val parts = clean.split(":")
        if (parts.size == 2) {
            val port = parts[1].toIntOrNull()
            if (port != null && port > 0) {
                return Pair(parts[0], port)
            }
        }
        return null
    }

    private fun extractPortFromSocksUrl(socksUrl: String): Int {
        return parseHostAndPort(socksUrl)?.second ?: 0
    }

    private fun performDirectTlsProbe(timeoutMs: Int = 2000): Pair<Boolean, String> {
        val startTime = System.currentTimeMillis()
        return try {
            val socketFactory = javax.net.ssl.SSLSocketFactory.getDefault()
            socketFactory.createSocket().use { rawSocket ->
                rawSocket.connect(InetSocketAddress("api-v2.soundcloud.com", 443), timeoutMs)
                (rawSocket as javax.net.ssl.SSLSocket).startHandshake()
            }
            val elapsed = System.currentTimeMillis() - startTime
            Pair(true, "PASS (TLS handshake succeeded in ${elapsed}ms)")
        } catch (e: Exception) {
            val elapsed = System.currentTimeMillis() - startTime
            Pair(false, "FAIL (${e.javaClass.simpleName}: ${e.message} in ${elapsed}ms)")
        }
    }

    private fun performSocksPrecheck(proxyUrl: String): Pair<Boolean, String> {
        val hostPort = parseHostAndPort(proxyUrl) ?: return Pair(false, "Invalid proxy URI format: $proxyUrl")
        val (host, port) = hostPort
        val startTime = System.currentTimeMillis()
        return try {
            java.net.Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), 200)
            }
            Pair(true, "PASS (connected to $host:$port in ${System.currentTimeMillis() - startTime}ms)")
        } catch (e: Exception) {
            Pair(false, "FAIL (${e.javaClass.simpleName}: ${e.message} on $host:$port)")
        }
    }

    private fun classifyError(t: Throwable, proxyUrl: String?): String {
        val msg = (t.message ?: "") + " " + (t.cause?.message ?: "") + " " + t.javaClass.simpleName
        val lower = msg.lowercase()

        if (!proxyUrl.isNullOrBlank()) {
            if (lower.contains("socks_precheck fail") || lower.contains("local_proxy_not_ready")) {
                return "LOCAL_PROXY_NOT_READY"
            }
            if (lower.contains("connection refused") && (lower.contains("127.0.0.1") || lower.contains("localhost"))) {
                return "LOCAL_PROXY_REFUSED"
            }
        }

        if (lower.contains("404") || lower.contains("not found") ||
            lower.contains("403") || lower.contains("forbidden") ||
            lower.contains("429") || lower.contains("too many requests") ||
            lower.contains("geo restriction")) {
            return "MUSIC_SERVICE_HTTP_ERROR"
        }

        if (lower.contains("ssl") || lower.contains("handshake") || lower.contains("certificate")) {
            return "TLS_FAILURE"
        }

        if (lower.contains("timed out") || lower.contains("timeout") || lower.contains("sockettimeout")) {
            return "REMOTE_CONNECT_TIMEOUT"
        }

        if (lower.contains("unknownhost") || lower.contains("enetunreach") || lower.contains("network is unreachable")) {
            return "MUSIC_SERVICE_UNREACHABLE"
        }

        if (lower.contains("connection refused")) {
            return if (!proxyUrl.isNullOrBlank()) "LOCAL_PROXY_REFUSED" else "MUSIC_SERVICE_UNREACHABLE"
        }

        return "UNKNOWN_EXTRACTION_ERROR"
    }

    private fun isContentError(t: Throwable): Boolean {
        val msg = (t.message ?: "").lowercase()
        return msg.contains("404") || msg.contains("not found") ||
                msg.contains("403") || msg.contains("forbidden") ||
                msg.contains("429") || msg.contains("too many requests") ||
                msg.contains("geo restriction") || msg.contains("client_id")
    }

    suspend fun fetchMetadata(
        context: Context,
        url: String,
        proxyUrl: String? = null,
        routeName: String? = null,
        strategyId: String? = null,
        timeoutSeconds: String = "20",
    ): SoundCloudMetadata = withContext(Dispatchers.IO) {
        val isQuery = !url.startsWith("http://", ignoreCase = true) &&
                !url.startsWith("https://", ignoreCase = true) &&
                !url.contains("soundcloud.com", ignoreCase = true)
        val cleanUrl = if (isQuery && !url.startsWith("scsearch:", ignoreCase = true)) {
            "scsearch:$url"
        } else {
            SoundCloudUrlNormalizer.normalize(url, ActiveRoute(strategyId ?: routeName ?: "DIRECT", proxyUrl)).canonicalUrl
        }
        AppLogger.i(TAG, "SC_RESOLVE_START host=${DownloadDiagnostics.safeHost(cleanUrl)}")

        if (cleanUrl.startsWith("scsearch:", ignoreCase = true)) {
            val query = cleanUrl.removePrefix("scsearch:").trim()
            val searchResults = runCatching {
                SoundCloudSearchProvider.search(context, query, limit = 1)
            }.getOrDefault(emptyList())
            val firstResult = searchResults.firstOrNull()
            if (firstResult != null) {
                return@withContext fetchMetadata(
                    context = context,
                    url = firstResult.canonicalUrl,
                    proxyUrl = proxyUrl,
                    routeName = routeName,
                    strategyId = strategyId,
                    timeoutSeconds = timeoutSeconds,
                )
            }
        }

        // 1. Instant in-memory reuse from Search V2
        SoundCloudTrackRegistry.get(cleanUrl)?.takeIf(SoundCloudTrackRegistry::hasStreamDetails)?.let { cachedTrack ->
            val meta = SoundCloudTrackRegistry.toSoundCloudMetadata(cachedTrack)
            metadataCache[cleanUrl] = CachedMetadata(meta, System.currentTimeMillis())
            AppLogger.i(TAG, "SC_NATIVE_TRACK_REUSE formats=${meta.formats.size}")
            return@withContext meta
        }

        // 2. Metadata Cache Hit
        metadataCache[cleanUrl]?.let { cached ->
            val ageMs = System.currentTimeMillis() - cached.storedAtMs
            if (ageMs <= METADATA_CACHE_TTL_MS && cached.value.formats.isNotEmpty()) {
                AppLogger.i(TAG, "SC_METADATA_CACHE_HIT query=\"$cleanUrl\" ageMs=$ageMs")
                return@withContext cached.value
            }
            metadataCache.remove(cleanUrl, cached)
        }

        // 3. Native API V2 /resolve (Primary)
        val safeProxyUrl = proxyUrl?.takeIf { it.isNotBlank() }
            ?: ByeDpiEngine.getInstance().proxyEndpoint()?.toSocks5Url()
            ?: (if (ByeDpiEngine.getInstance().isRunning()) "socks5h://127.0.0.1:10800" else null)

        val nativeResolveResult = runCatching {
            val resolvedTrack = SoundCloudNativeResolver.resolveTrack(context, cleanUrl, safeProxyUrl)
            val meta = SoundCloudTrackRegistry.toSoundCloudMetadata(resolvedTrack)
            metadataCache[cleanUrl] = CachedMetadata(meta, System.currentTimeMillis())
            meta
        }
        if (nativeResolveResult.isSuccess) {
            val meta = nativeResolveResult.getOrThrow()
            AppLogger.i(TAG, "SC_NATIVE_RESOLVE_SUCCESS formats=${meta.formats.size}")
            return@withContext meta
        } else {
            nativeResolveResult.exceptionOrNull()?.let { AppLogger.w(TAG, "SC_NATIVE_RESOLVE_FAILED fallback=ytdlp failure=${DownloadDiagnostics.failureSummary(it)}") }
        }

        if (SoundCloudGatewayMetadataProvider.isConfigured()) {
            SoundCloudGatewayMetadataProvider.fetchMetadata(context, cleanUrl)?.let { gatewayMeta ->
                metadataCache[cleanUrl] = CachedMetadata(gatewayMeta, System.currentTimeMillis())
                AppLogger.i(TAG, "SC_METADATA_PRIMARY provider=GATEWAY formats=${gatewayMeta.formats.size}")
                return@withContext gatewayMeta
            }
            AppLogger.i(TAG, "SC_METADATA_FALLBACK provider=ytdlp cache=miss fallback=true reason=gateway_unavailable")
        }

        val resolvedRouteName = routeName ?: if (safeProxyUrl != null) "EXPLICIT" else "DIRECT"
        val resolvedStrategyId = strategyId ?: resolvedRouteName
        if (safeProxyUrl != null) {
            AppLogger.i(TAG, "Fetching metadata via explicit proxy fallback: $safeProxyUrl")
            return@withContext fetchMetadataInternal(
                context = context,
                cleanUrl = cleanUrl,
                proxyUrl = safeProxyUrl,
                routeName = resolvedRouteName,
                strategyId = resolvedStrategyId,
                timeoutSeconds = timeoutSeconds,
            )
        }

        val skipLongDirect = com.gxbriel.soundo.network.RouteCacheManager.shouldSkipLongDirectProbe(context)
        val directTimeoutMs = if (skipLongDirect) 2000L else 3000L
        val startTimeDirect = System.currentTimeMillis()
        AppLogger.i(TAG, "Testing DIRECT route (bounded TLS probe timeout=${directTimeoutMs}ms)...")

        val (probePass, probeDetails) = performDirectTlsProbe(directTimeoutMs.toInt())
        val probeElapsed = System.currentTimeMillis() - startTimeDirect

        if (probePass) {
            try {
                fetchSearchMetadataFlat(context, cleanUrl, null, routeName = resolvedRouteName, strategyId = resolvedStrategyId)?.let { meta ->
                    AppLogger.i(TAG, "SC_FLAT_SEARCH_SUCCESS result=available")
                    com.gxbriel.soundo.network.RouteCacheManager.recordSuccess(context, "DIRECT")
                    return@withContext meta
                }
                val meta = kotlinx.coroutines.withTimeout(directTimeoutMs) {
                    fetchMetadataInternal(context, cleanUrl, null, routeName = resolvedRouteName, strategyId = resolvedStrategyId, timeoutSeconds = (directTimeoutMs / 1000).coerceAtLeast(1).toString())
                }
                val elapsed = System.currentTimeMillis() - startTimeDirect
                AppLogger.i(TAG, "SUCCESS fetching metadata via DIRECT route! DIRECT elapsedMs=$elapsed")
                com.gxbriel.soundo.network.RouteCacheManager.recordSuccess(context, "DIRECT")
                return@withContext meta
            } catch (t: Throwable) {
                val elapsed = System.currentTimeMillis() - startTimeDirect
                val errKind = classifyError(t, null)
                AppLogger.w(TAG, "DIRECT route failed elapsedMs=$elapsed ErrorKind=$errKind failure=${DownloadDiagnostics.failureSummary(t)}")
                if (errKind == "MUSIC_SERVICE_HTTP_ERROR" || isContentError(t)) {
                    AppLogger.e(TAG, "Aborting route search due to content/client error kind=$errKind failure=${DownloadDiagnostics.failureSummary(t)}")
                    throw t
                } else {
                    com.gxbriel.soundo.network.RouteCacheManager.recordDirectFailure(context)
                }
            }
        } else {
            AppLogger.w(TAG, "DIRECT route failed (DIRECT elapsedMs=$probeElapsed, ErrorKind=TLS_FAILURE): $probeDetails")
            com.gxbriel.soundo.network.RouteCacheManager.recordDirectFailure(context)
        }

        val baselineStrat = SoundCloudStrategyRegistry.getById("BYEDPI_SC_01")
            ?: SoundCloudStrategyRegistry.STRATEGIES.first { it.engine == "BYEDPI" }

        AppLogger.i(TAG, "Testing baseline strategy '${baselineStrat.name}' (${baselineStrat.cliArgs.joinToString(" ")})")
        val socksUrl = startEngineForStrategy(baselineStrat)
        if (!socksUrl.isNullOrBlank()) {
            val (socksPass, socksDetails) = performSocksPrecheck(socksUrl)
            AppLogger.i(TAG, "SC_PROXY_PRECHECK " + (if (socksPass) "PASS" else "FAIL") + " details=" + socksDetails)
            if (socksPass) {
                try {
                    fetchSearchMetadataFlat(context, cleanUrl, socksUrl, routeName = baselineStrat.engine, strategyId = baselineStrat.id)?.let { meta ->
                        AppLogger.i(TAG, "SC_FLAT_SEARCH_SUCCESS result=available")
                        com.gxbriel.soundo.network.RouteCacheManager.recordSuccess(context, baselineStrat.id)
                        return@withContext meta
                    }
                    val meta = fetchMetadataInternal(context, cleanUrl, socksUrl, routeName = baselineStrat.engine, strategyId = baselineStrat.id)
                    AppLogger.i(TAG, "SUCCESS fetching metadata with strategy '${baselineStrat.id}'!")
                    com.gxbriel.soundo.network.RouteCacheManager.recordSuccess(context, baselineStrat.id)
                    return@withContext meta
                } catch (t: Throwable) {
                    val errKind = classifyError(t, socksUrl)
                    AppLogger.w(TAG, "Baseline strategy '${DownloadDiagnostics.safeLabel(baselineStrat.id)}' failed kind=$errKind failure=${DownloadDiagnostics.failureSummary(t)}")
                    if (errKind == "MUSIC_SERVICE_HTTP_ERROR" || isContentError(t)) {
                        AppLogger.e(TAG, "Aborting route search due to content error kind=$errKind failure=${DownloadDiagnostics.failureSummary(t)}")
                        throw t
                    }
                }
            }
        }

        throw SoundCloudException(SoundCloudError.Extraction("Не удалось подключиться к музыкальному сервису ни через один из вариантов подключения"))
    }

    private suspend fun startEngineForStrategy(strat: SoundCloudStrategy): String? {
        return when (strat.engine) {
            "BYEDPI" -> {
                val ep = ByeDpiEngine.getInstance().start(strategyArgs = strat.cliArgs, port = 0).getOrNull()
                ep?.toSocks5Url()
            }
            "TPWS" -> {
                val ep = TpwsEngine.getInstance().start(strategyArgs = strat.cliArgs, port = 0).getOrNull()
                ep?.toSocks5Url()
            }
            else -> null
        }
    }

    private suspend fun fetchSearchMetadataFlat(
        context: Context,
        cleanUrl: String,
        proxyUrl: String?,
        routeName: String,
        strategyId: String,
    ): SoundCloudMetadata? = withContext(Dispatchers.IO) {
        if (!cleanUrl.startsWith("scsearch:", ignoreCase = true)) return@withContext null

        val reqId = "flat_" + java.util.UUID.randomUUID().toString().take(8)
        val searchQuery = cleanUrl.replace(Regex("^scsearch:", RegexOption.IGNORE_CASE), "scsearch1:")
        AppLogger.i(TAG, "SC_FLAT_SEARCH_REQUEST id=$reqId proxyConfigured=${!proxyUrl.isNullOrBlank()} route=${DownloadDiagnostics.safeLabel(routeName)} strategy=${DownloadDiagnostics.safeLabel(strategyId)}")
        val request = YoutubeDLRequest(searchQuery).apply {
            addOption("--flat-playlist")
            addOption("--dump-single-json")
            addOption("--skip-download")
            addOption("--force-ipv4")
            addOption("--socket-timeout", "10")
            addOption("--abort-on-unavailable-fragments")
            addOption("--no-playlist")
            addOption("--user-agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
            addOption("--add-header", "Referer:https://soundcloud.com/")
            if (!proxyUrl.isNullOrBlank()) {
                addOption("--proxy", proxyUrl)
            }
        }

        runCatching {
            val response = YtDlpRuntimeManager.execute(
                context = context,
                request = request,
                processId = reqId,
                redirectErrorStream = true,
            )
            if (response.exitCode != 0) {
                throw SoundCloudException(SoundCloudError.Extraction("Flat search failed with code ${response.exitCode}"))
            }
            val root = JSONObject(response.out)
            val item = root.optJSONArray("entries")?.optJSONObject(0) ?: root
            val webpageUrl = item.optString("webpage_url")
                .ifBlank { item.optString("url") }
                .ifBlank { cleanUrl }
            val title = item.optString("title").ifBlank { "Трек" }
            val baseMetadata = SoundCloudMetadata(
                originalUrl = cleanUrl,
                normalizedUrl = webpageUrl,
                id = item.optString("id").ifBlank { "sc_${System.currentTimeMillis()}" },
                title = title,
                artist = item.optString("uploader")
                    .ifBlank { item.optString("channel") }
                    .ifBlank { item.optString("artist") }
                    .ifBlank { "Unknown Artist" },
                uploaderId = item.optString("uploader_id").ifBlank { null },
                description = null,
                durationSeconds = item.optInt("duration", 0),
                thumbnailUrl = item.optString("thumbnail").ifBlank { null },
                timestamp = null,
                releaseDate = null,
                genre = null,
                album = null,
                trackNumber = null,
                formats = emptyList(),
                webpageUrl = webpageUrl,
            )
            metadataCache[cleanUrl] = CachedMetadata(baseMetadata, System.currentTimeMillis())
            AppLogger.i(TAG, "SC_FLAT_SEARCH_RESULT id=$reqId thumbnailPresent=${!baseMetadata.thumbnailUrl.isNullOrBlank()}")
            baseMetadata
        }.onFailure {
            AppLogger.w(TAG, "SC_FLAT_SEARCH_FALLBACK id=$reqId failure=${DownloadDiagnostics.failureSummary(it)}")
        }.getOrNull()
    }

    private suspend fun fetchMetadataInternal(
        context: Context,
        cleanUrl: String,
        proxyUrl: String?,
        routeName: String,
        strategyId: String = "UNKNOWN",
        timeoutSeconds: String = "20"
    ): SoundCloudMetadata = withContext(Dispatchers.IO) {
        if (!proxyUrl.isNullOrBlank()) {
            val byeDpi = ByeDpiEngine.getInstance()
            val currentEp = byeDpi.proxyEndpoint()
            val running = byeDpi.isRunning()
            val port = currentEp?.port ?: extractPortFromSocksUrl(proxyUrl)
            val ready = currentEp != null && running
            AppLogger.i(TAG, "BYEDPI_STATE route=$routeName running=$running port=$port ready=$ready")

            val (pass, details) = performSocksPrecheck(proxyUrl)
            if (!pass) {
                AppLogger.e(TAG, "SC_PROXY_PRECHECK FAIL route=${DownloadDiagnostics.safeLabel(routeName)} proxyHost=${DownloadDiagnostics.safeHost(proxyUrl)} details=${DownloadDiagnostics.safeLabel(details)}")
                throw SoundCloudException(SoundCloudError.Extraction("LOCAL_PROXY_NOT_READY: ${DownloadDiagnostics.safeLabel(details)}"))
            }
            AppLogger.i(TAG, "SC_PROXY_PRECHECK PASS route=${DownloadDiagnostics.safeLabel(routeName)} proxyHost=${DownloadDiagnostics.safeHost(proxyUrl)} details=${DownloadDiagnostics.safeLabel(details)}")
        }

        val request = YoutubeDLRequest(cleanUrl).apply {
            addOption("--no-playlist")
            addOption("--force-ipv4")
            addOption("--socket-timeout", timeoutSeconds)
            addOption("--user-agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36")
            addOption("--add-header", "Referer:https://soundcloud.com/")
            addOption("--add-header", "Accept-Language:en-US,en;q=0.9")
            if (!proxyUrl.isNullOrBlank()) {
                addOption("--proxy", proxyUrl)
            }
        }

        val httpStartMs = System.currentTimeMillis()
        try {
            if (BuildConfig.DEBUG) {
                runCatching {
                    runMetadataDiagnosticTrace(
                        context = context,
                        cleanUrl = cleanUrl,
                        proxyUrl = proxyUrl,
                        routeName = routeName
                    )
                }
            }
            AppLogger.i(TAG, "SC_METADATA_START route=${DownloadDiagnostics.safeLabel(routeName)} strategy=${DownloadDiagnostics.safeLabel(strategyId)} host=${DownloadDiagnostics.safeHost(cleanUrl)} proxyConfigured=${!proxyUrl.isNullOrBlank()}")
            AppLogger.i(TAG, "SC_PIPELINE_HTTP_CLIENT client=YTDLP host=api-v2.soundcloud.com path=/resolve proxyConfigured=${!proxyUrl.isNullOrBlank()}")
            AppLogger.i(TAG, "YTDLP_START route=${DownloadDiagnostics.safeLabel(routeName)} strategy=${DownloadDiagnostics.safeLabel(strategyId)} host=${DownloadDiagnostics.safeHost(cleanUrl)} proxyConfigured=${!proxyUrl.isNullOrBlank()}")
            val videoInfo: VideoInfo = YtDlpRuntimeManager.getInfo(context, request)

            val parsedFormats = videoInfo.formats?.mapIndexed { index, fmt ->
                AudioFormatOption(
                    id = fmt.formatId ?: "format_$index",
                    label = "${fmt.ext?.uppercase() ?: "AUDIO"} ${fmt.acodec ?: ""} (${(fmt.tbr ?: 0.0).toInt()} kbps)",
                    formatExpression = fmt.formatId ?: "bestaudio",
                    ext = fmt.ext ?: "mp3",
                    acodec = fmt.acodec,
                    protocol = null,
                    bitrate = fmt.tbr?.toLong(),
                    fileSize = null,
                    fileSizeApprox = null,
                    sampleRate = fmt.asr?.toInt(),
                    isOriginal = index == 0,
                    quality = "${(fmt.tbr ?: 0.0).toInt()} kbps"
                )
            } ?: emptyList()

            val metadata = SoundCloudMetadata(
                originalUrl = cleanUrl,
                normalizedUrl = videoInfo.webpageUrl ?: cleanUrl,
                id = videoInfo.id ?: "sc_${System.currentTimeMillis()}",
                title = videoInfo.title ?: "Трек",
                artist = videoInfo.uploader ?: "Unknown Artist",
                uploaderId = videoInfo.uploaderId,
                description = videoInfo.description,
                durationSeconds = videoInfo.duration,
                thumbnailUrl = videoInfo.thumbnail,
                timestamp = null,
                releaseDate = null,
                genre = null,
                album = null,
                trackNumber = null,
                formats = parsedFormats,
                webpageUrl = videoInfo.webpageUrl
            )

            AppLogger.i(
                TAG,
                "SC_METADATA_SUCCESS route=${DownloadDiagnostics.safeLabel(routeName)} transcodings=${videoInfo.formats?.size ?: 0}"
            )
            AppLogger.i(TAG, "SC_PIPELINE_HTTP_SUCCESS code=200 duration=${System.currentTimeMillis() - httpStartMs} bytes=${videoInfo.formats?.size ?: 0}")
            AppLogger.i(TAG, "SC_PIPELINE_STREAM_READY download_url_present=${!metadata.webpageUrl.isNullOrBlank() || !metadata.normalizedUrl.isNullOrBlank()}")
            AppLogger.i(TAG, "SC_RESOLVE_RESPONSE status=200 route=${DownloadDiagnostics.safeLabel(routeName)} host=${DownloadDiagnostics.safeHost(cleanUrl)}")
            metadataCache[cleanUrl] = CachedMetadata(metadata, System.currentTimeMillis())
            metadata
        } catch (t: Throwable) {
            val errMessage = t.message ?: "Unknown extraction error"
            val statuses = DownloadDiagnostics.httpStatuses(t).joinToString(",")
            AppLogger.w(TAG, "SC_PIPELINE_HTTP_ERROR exception=${t.javaClass.simpleName} httpStatuses=$statuses duration=${System.currentTimeMillis() - httpStartMs}")
            AppLogger.e(TAG, "Failed to fetch metadata from music service: ${DownloadDiagnostics.failureSummary(t)}")
            AppLogger.i(
                TAG,
                "YTDLP_FAILURE_CLASSIFICATION: type=${classifyYtDlpFailure(t)} httpStatuses=$statuses stage=metadata route=${DownloadDiagnostics.safeLabel(routeName)} host=${DownloadDiagnostics.safeHost(cleanUrl)}"
            )
            AppLogger.i(TAG, "SC_RESOLVE_RESPONSE status=failed route=${DownloadDiagnostics.safeLabel(routeName)} host=${DownloadDiagnostics.safeHost(cleanUrl)} failure=${DownloadDiagnostics.failureSummary(t)}")
            throw SoundCloudException(SoundCloudError.Extraction(errMessage))
        }
    }

    private suspend fun runMetadataDiagnosticTrace(
        context: Context,
        cleanUrl: String,
        proxyUrl: String?,
        routeName: String
    ): YoutubeDLResponse {
        val request = YoutubeDLRequest(cleanUrl).apply {
            addOption("--skip-download")
            addOption("--no-playlist")
            addOption("--force-ipv4")
            addOption("--socket-timeout", "20")
            addOption("--dump-single-json")
            addOption("--no-geo-bypass")

            addOption("--user-agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36")
            addOption("--add-header", "Referer:https://soundcloud.com/")
            addOption("--add-header", "Accept-Language:en-US,en;q=0.9")

            if (!proxyUrl.isNullOrBlank()) {
                addOption("--proxy", proxyUrl)
            }
        }

        val response = YtDlpRuntimeManager.executeDiagnostic(
            context = context,
            request = request,
            route = routeName,
            proxy = proxyUrl,
            extractor = "soundcloud",
            finalUrl = cleanUrl,
        )
        AppLogger.i(TAG, "YTDLP_DIAG_RESULT exit=${response.exitCode} httpStatuses=${DownloadDiagnostics.httpStatuses(response.out).joinToString(",")} host=${DownloadDiagnostics.safeHost(cleanUrl)} proxyConfigured=${!proxyUrl.isNullOrBlank()}")

        return response
    }

    internal suspend fun diagnoseMetadataPair(
        context: Context,
        url: String,
        proxyUrl: String
    ) {
        val cleanUrl = SoundCloudUrlNormalizer.normalize(url)
        runCatching {
            runMetadataDiagnosticTrace(
                context = context,
                cleanUrl = cleanUrl,
                proxyUrl = null,
                routeName = "DIRECT"
            )
        }
        runCatching {
            runMetadataDiagnosticTrace(
                context = context,
                cleanUrl = cleanUrl,
                proxyUrl = proxyUrl,
                routeName = "PROXY"
            )
        }
    }

    internal suspend fun diagnoseSoundCloudMetadataRoute(context: Context, url: String) {
        withContext(Dispatchers.IO) {
            if (!BuildConfig.DEBUG && !ENABLE_SC_DIRECT_DIAGNOSTIC) return@withContext
            val cleanUrl = SoundCloudUrlNormalizer.normalize(url)

            AppLogger.i(TAG, "SC_DIAG_PLAYLIST_RESOLVE_START host=${DownloadDiagnostics.safeHost(cleanUrl)}")
            val playlistStart = System.currentTimeMillis()
            val playlistResult = runCatching {
                PlaylistDownloadOrchestrator.resolveQueue(context, cleanUrl)
            }
            playlistResult.onSuccess { queue ->
                AppLogger.i(
                    TAG,
                    "SC_DIAG_PLAYLIST_RESOLVE_RESULT status=SUCCESS tracks=${queue.items.size} artworkHost=${DownloadDiagnostics.safeHost(queue.artworkUrl)} titlePresent=${queue.title.isNotBlank()} authorPresent=${!queue.author.isNullOrBlank()} duration_ms=${System.currentTimeMillis() - playlistStart}"
                )
            }.onFailure { error ->
                AppLogger.i(
                    TAG,
                    "SC_DIAG_PLAYLIST_RESOLVE_RESULT status=FAILED tracks=0 artwork=false failure=${DownloadDiagnostics.failureSummary(error)} duration_ms=${System.currentTimeMillis() - playlistStart}"
                )
            }

            val firstTrackUrl = playlistResult.getOrNull()?.items?.firstOrNull()?.url ?: cleanUrl

            val baselineRoute = NetworkRouteManager.activateRouteForDownload(context)
            val baselineStart = System.currentTimeMillis()
            AppLogger.i(TAG, "SC_DIAGNOSTIC_START route=${DownloadDiagnostics.safeLabel(baselineRoute.strategyId)} proxyConfigured=${!baselineRoute.proxyUrl.isNullOrBlank()} host=${DownloadDiagnostics.safeHost(firstTrackUrl)}")
            val baselineResult = runCatching {
                fetchMetadata(
                    context = context,
                    url = firstTrackUrl,
                    proxyUrl = baselineRoute.proxyUrl,
                    routeName = baselineRoute.strategyId,
                    strategyId = baselineRoute.strategyId,
                )
            }
            AppLogger.i(
                TAG,
                "SC_DIAGNOSTIC_RESULT route=${DownloadDiagnostics.safeLabel(baselineRoute.strategyId)} status=${if (baselineResult.isSuccess) "SUCCESS" else "FAILED"} duration_ms=${System.currentTimeMillis() - baselineStart} failure=${baselineResult.exceptionOrNull()?.let { DownloadDiagnostics.failureSummary(it) }.orEmpty()}"
            )

            val directStart = System.currentTimeMillis()
            AppLogger.i(TAG, "SC_DIAGNOSTIC_START route=DIRECT proxyConfigured=false host=${DownloadDiagnostics.safeHost(firstTrackUrl)}")
            val directResult = runCatching {
                val clientId = SoundCloudClientIdProvider.create(context).getClientId()
                val resolveResponse = executeDirectResolve(firstTrackUrl, clientId)
                val directId = resolveResponse.optString("id").takeIf { it.isNotBlank() }
                val trackCode = directId?.let { executeDirectTrack(it, clientId) } ?: 200
                Pair(resolveResponse, trackCode)
            }
            AppLogger.i(
                TAG,
                "SC_DIAGNOSTIC_RESULT route=DIRECT status=${if (directResult.isSuccess) "SUCCESS" else "FAILED"} http_code=${directResult.getOrNull()?.second ?: directResult.exceptionOrNull()?.let { DownloadDiagnostics.httpStatuses(it).firstOrNull() } ?: -1} duration_ms=${System.currentTimeMillis() - directStart} failure=${directResult.exceptionOrNull()?.let { DownloadDiagnostics.failureSummary(it) }.orEmpty()}"
            )
            AppLogger.i(
                TAG,
                "SC_ROUTE_COMPARISON BYEDPI_${baselineRoute.strategyId}: status=${if (baselineResult.isSuccess) "SUCCESS" else "FAILED"} time=${System.currentTimeMillis() - baselineStart} DIRECT: status=${if (directResult.isSuccess) "SUCCESS" else "FAILED"} time=${System.currentTimeMillis() - directStart}"
            )

            val ytdlpStart = System.currentTimeMillis()
            AppLogger.i(TAG, "SC_YTDLP_START host=${DownloadDiagnostics.safeHost(firstTrackUrl)}")
            val ytdlpResult = runCatching {
                fetchMetadata(
                    context = context,
                    url = firstTrackUrl,
                    proxyUrl = baselineRoute.proxyUrl,
                    routeName = baselineRoute.strategyId,
                    strategyId = baselineRoute.strategyId,
                )
            }
            if (ytdlpResult.isSuccess) {
                ytdlpResult.getOrNull()?.let { metadata ->
                    AppLogger.i(TAG, "SC_YTDLP_METADATA_SUCCESS duration_ms=${System.currentTimeMillis() - ytdlpStart} formats=${metadata.formats.size}")
                    AppLogger.i(TAG, "SC_YTDLP_FORMAT_SUCCESS formats=${metadata.formats.size}")
                } ?: AppLogger.w(TAG, "SC_YTDLP_EMPTY_RESULT duration_ms=${System.currentTimeMillis() - ytdlpStart}")
            } else {
                AppLogger.i(TAG, "SC_YTDLP_FAILED failure=${ytdlpResult.exceptionOrNull()?.let { DownloadDiagnostics.failureSummary(it) }.orEmpty()} duration_ms=${System.currentTimeMillis() - ytdlpStart}")
            }
        }
    }

    internal suspend fun diagnoseSoundCloudPlaylistResolve(context: Context, url: String) {
        withContext(Dispatchers.IO) {
            if (!BuildConfig.DEBUG && !ENABLE_SC_DIRECT_DIAGNOSTIC) return@withContext
            val cleanUrl = SoundCloudUrlNormalizer.normalize(url)
            val route = NetworkRouteManager.activateRouteForDownload(context)
            val byedpiProxy = route.proxyUrl
                ?: com.gxbriel.soundo.backend.ByeDpiEngine.getInstance().proxyEndpoint()?.toSocks5Url()
                ?: "socks5h://127.0.0.1:10800"

            runPlaylistDiagnostic(context, cleanUrl, "BYEDPI", byedpiProxy, useProxy = true)
            runPlaylistDiagnostic(context, cleanUrl, "DIRECT", null, useProxy = false)
        }
    }

    private fun executeDirectResolve(cleanUrl: String, clientId: String): JSONObject {
        val resolveUrl = "https://api-v2.soundcloud.com/resolve".toHttpUrlOrNull()
            ?.newBuilder()
            ?.addQueryParameter("url", cleanUrl)
            ?.addQueryParameter("client_id", clientId)
            ?.build()
            ?: throw IllegalStateException("Invalid api-v2 resolve URL")
        logDirectRequest(resolveUrl.host, null, "DIRECT", 30_000L)
        return directDiagnosticClient.newCall(
            Request.Builder()
                .url(resolveUrl)
                .header("User-Agent", USER_AGENT)
                .header("Referer", "https://soundcloud.com/")
                .header("Accept-Language", "en-US,en;q=0.9")
                .build(),
        ).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException("HTTP ${response.code}")
            }
            JSONObject(body)
        }
    }

    private fun executeDirectTrack(trackId: String, clientId: String): Int {
        val trackUrl = "https://api-v2.soundcloud.com/tracks/$trackId".toHttpUrlOrNull()
            ?.newBuilder()
            ?.addQueryParameter("client_id", clientId)
            ?.build()
            ?: throw IllegalStateException("Invalid api-v2 track URL")
        logDirectRequest(trackUrl.host, null, "DIRECT", 30_000L)
        return directDiagnosticClient.newCall(
            Request.Builder()
                .url(trackUrl)
                .header("User-Agent", USER_AGENT)
                .header("Referer", "https://soundcloud.com/")
                .header("Accept-Language", "en-US,en;q=0.9")
                .build(),
        ).execute().use { response ->
            response.body?.close()
            if (!response.isSuccessful) {
                throw IllegalStateException("HTTP ${response.code}")
            }
            response.code
        }
    }

    private fun logDirectRequest(host: String, proxy: String?, route: String, timeoutMs: Long) {
        val resolvedIp = runCatching { InetAddress.getAllByName(host).firstOrNull()?.hostAddress }.getOrNull().orEmpty()
        AppLogger.i(TAG, "SC_DIAGNOSTIC_REQUEST host=${DownloadDiagnostics.safeLabel(host)} resolvedIpPresent=${resolvedIp.isNotBlank()} proxyConfigured=${!proxy.isNullOrBlank()} route=${DownloadDiagnostics.safeLabel(route)} timeout=$timeoutMs")
    }

    private suspend fun runPlaylistDiagnostic(
        context: Context,
        playlistUrl: String,
        route: String,
        proxyUrl: String?,
        useProxy: Boolean,
    ) {
        val startMs = System.currentTimeMillis()
        runCatching {
            YtDlpRuntimeManager.ensureInitialized(context)
            val engine = com.gxbriel.soundo.backend.ByeDpiEngine.getInstance()
            if (useProxy && !engine.isRunning()) {
                throw SoundCloudException(SoundCloudError.BackendInitializationFailure("ByeDPI engine is not running"))
            }
            val activeProxy = if (useProxy) {
                proxyUrl ?: engine.proxyEndpoint()?.toSocks5Url() ?: "socks5h://127.0.0.1:10800"
            } else {
                null
            }
            val request = YoutubeDLRequest(playlistUrl).apply {
                addOption("--flat-playlist")
                addOption("--dump-single-json")
                addOption("--skip-download")
                addOption("--force-ipv4")
                addOption("--socket-timeout", "20")
                addOption("--no-geo-bypass")
                addOption("--user-agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36")
                addOption("--add-header", "Referer:https://soundcloud.com/")
                addOption("--add-header", "Accept-Language:en-US,en;q=0.9")
                if (!activeProxy.isNullOrBlank()) {
                    addOption("--proxy", activeProxy)
                }
            }
            val response = YtDlpRuntimeManager.execute(context, request)
            val jsonOutput = response.out ?: throw SoundCloudException(SoundCloudError.Extraction("yt-dlp returned empty response"))
            val json = org.json.JSONObject(jsonOutput)
            val playlistTitle = json.optString("title").takeIf { it.isNotBlank() } ?: json.optString("playlist").takeIf { it.isNotBlank() } ?: "Плейлист"
            val entriesArray = json.optJSONArray("entries") ?: org.json.JSONArray()
            val entries = mutableListOf<SoundCloudPlaylistEntry>()
            for (i in 0 until entriesArray.length()) {
                val item = entriesArray.optJSONObject(i) ?: continue
                val rawUrl = item.optString("url").takeIf { it.isNotBlank() }
                    ?: item.optString("webpage_url").takeIf { it.isNotBlank() }
                    ?: item.optString("id").takeIf { it.isNotBlank() }?.let { "https://soundcloud.com/track/$it" }
                    ?: continue
                val fullUrl = when {
                    rawUrl.startsWith("http://") || rawUrl.startsWith("https://") -> rawUrl
                    rawUrl.contains("soundcloud.com") -> "https://$rawUrl"
                    else -> "https://soundcloud.com/$rawUrl"
                }
                entries.add(
                    SoundCloudPlaylistEntry(
                        title = item.optString("title").takeIf { it.isNotBlank() } ?: item.optString("fulltitle").takeIf { it.isNotBlank() } ?: "Track ${i + 1}",
                        url = fullUrl,
                        id = item.optString("id").takeIf { it.isNotBlank() },
                        artist = item.optString("uploader").takeIf { it.isNotBlank() } ?: item.optString("artist").takeIf { it.isNotBlank() } ?: item.optString("uploader_id").takeIf { it.isNotBlank() },
                        artworkUrl = item.optString("thumbnail").takeIf { it.isNotBlank() },
                        durationSeconds = item.optInt("duration", 0),
                    )
                )
            }
            AppLogger.i(TAG, "SC_PLAYLIST_DIAG route=${DownloadDiagnostics.safeLabel(route)} status=SUCCESS entries=${entries.size} duration_ms=${System.currentTimeMillis() - startMs} error=")
            playlistTitle to entries
        }.onFailure { error ->
            AppLogger.i(TAG, "SC_PLAYLIST_DIAG route=${DownloadDiagnostics.safeLabel(route)} status=FAILED entries=0 duration_ms=${System.currentTimeMillis() - startMs} failure=${DownloadDiagnostics.failureSummary(error)}")
        }
    }

    private fun classifyYtDlpFailure(t: Throwable): YtDlpFailureType {
        val msg = (t.message ?: "") + " " + (t.cause?.message ?: "")
        val lower = msg.lowercase()
        return when {
            lower.contains("429") || lower.contains("too many requests") -> YtDlpFailureType.RATE_LIMIT
            lower.contains("track not found") ||
                lower.contains("this track was not found") ||
                lower.contains("requested track was not found") -> YtDlpFailureType.CONTENT_NOT_FOUND
            lower.contains("404") || lower.contains("http error 404") -> YtDlpFailureType.EXTRACTOR_HTTP_404
            lower.contains("403") || lower.contains("forbidden") || lower.contains("client_id") -> YtDlpFailureType.EXTRACTOR_FAILURE
            lower.contains("timed out") || lower.contains("handshake") || lower.contains("_ssl") ||
                lower.contains("unreachable") || lower.contains("connection refused") || lower.contains("proxyerror") ||
                lower.contains("unable to download webpage") -> YtDlpFailureType.NETWORK_BLOCK
            else -> YtDlpFailureType.UNKNOWN
        }
    }

    private fun logRouteAttempt(
        strategyId: String,
        proxyUrl: String?,
        cleanUrl: String,
        stage: String,
        success: Boolean,
        failureType: YtDlpFailureType?,
        durationMs: Long?
    ) {
        AppLogger.i(
            TAG,
            "SC_ROUTE_ATTEMPT strategy=${DownloadDiagnostics.safeLabel(strategyId)} proxyConfigured=${!proxyUrl.isNullOrBlank()} host=${DownloadDiagnostics.safeHost(cleanUrl)} result=${if (success) "SUCCESS" else "FAILED"} " +
                "errorType=${failureType?.name ?: "NONE"} stage=$stage timeMs=${durationMs ?: "n/a"}"
        )
    }

    suspend fun downloadTrack(
        context: Context,
        metadata: SoundCloudMetadata,
        options: DownloadRequestOptions = DownloadRequestOptions(),
        proxyUrl: String? = null,
        priority: SoundCloudRequestPriority = SoundCloudRequestPriority.INTERACTIVE,
        onProgress: (DownloadProgress) -> Unit
    ): DownloadResult = withContext(Dispatchers.IO) {
        val activeProxy = proxyUrl ?: run {
            val engine = ByeDpiEngine.getInstance()
            if (engine.isRunning()) {
                engine.proxyEndpoint()?.toSocks5Url()
            } else {
                val route = NetworkRouteManager.activateRouteForDownload(context)
                route.proxyUrl
            }
        }

        // 1. Native Download Pipeline (Primary)
        val nativeResult = runCatching {
            SoundCloudNativeDownloader.downloadTrack(
                context = context,
                metadata = metadata,
                options = options,
                proxyUrl = activeProxy,
                priority = priority,
                onProgress = onProgress
            )
        }
        if (nativeResult.isSuccess) {
            return@withContext nativeResult.getOrThrow()
        }

        val nativeException = nativeResult.exceptionOrNull()
        if (nativeException is HlsHttpException && nativeException.status in setOf(401, 403, 404, 429)) {
            throw nativeException
        }
        if (nativeException != null && com.gxbriel.soundo.network.NetworkErrorClassifier.classify(nativeException) ==
            com.gxbriel.soundo.network.NetworkErrorClassifier.ErrorKind.RATE_LIMIT
        ) throw nativeException
        if (nativeException is kotlinx.coroutines.CancellationException ||
            (nativeException is SoundCloudException && (nativeException.error is SoundCloudError.DownloadCancelled || nativeException.error is SoundCloudError.TrackNotStreamable))
        ) {
            throw nativeException
        }
        nativeException?.let { AppLogger.w(TAG, "SC_NATIVE_DOWNLOAD_FAILED fallback=ytdlp failure=${DownloadDiagnostics.failureSummary(it)}") }

        // 2. yt-dlp Fallback Pipeline
        val cacheDir = File(context.cacheDir, "downloads").apply { mkdirs() }
        val sessionDir = File(cacheDir, "sc_${java.util.UUID.randomUUID()}").apply {
            if (!mkdir()) throw SoundCloudException(SoundCloudError.StorageError("Не удалось создать каталог загрузки"))
        }
        val tempOutput = File(sessionDir, "audio.%(ext)s")
        try {

        AppLogger.i(TAG, "Starting fallback yt-dlp download proxyConfigured=${!activeProxy.isNullOrBlank()}")
        AppLogger.i(TAG, "SC_DOWNLOAD_START tempFileCreated=${tempOutput.parentFile?.exists() == true}")
        AppLogger.i(TAG, "SC_PIPELINE_HTTP_CLIENT client=YTDLP host=api-v2.soundcloud.com path=/download proxyConfigured=${!activeProxy.isNullOrBlank()}")
        onProgress(DownloadProgress(trackId = metadata.id, phase = DownloadPhase.PREPARING, statusText = "Подготовка загрузки (резерв)..."))

        val targetUrl = metadata.webpageUrl ?: metadata.normalizedUrl
        val request = YoutubeDLRequest(targetUrl).apply {
            addOption("-o", tempOutput.absolutePath)
            addOption("--extract-audio")
            val requested = options.audioFormatId
            if (requested != null && DownloadIntegrity.isPreviewFormat(requested)) {
                throw SoundCloudException(SoundCloudError.TrackNotStreamable("Полная версия трека недоступна"))
            }
            // Native transcoding URLs and synthetic IDs are not yt-dlp format IDs.
            val explicit = requested?.takeIf { it.matches(Regex("[A-Za-z0-9_.-]+")) && !it.startsWith("sc_") }
            val fullAudio = "bestaudio[format_id!*=preview][format_id!*=snip]"
            val fmt = if (explicit != null) "$explicit[format_id!*=preview][format_id!*=snip]/$fullAudio" else fullAudio
            AppLogger.i(TAG, "SC_FORMAT_SELECTED format=${DownloadDiagnostics.safeLabel(fmt)}")
            addOption("-f", fmt)

            when (options.audioOutputFormat) {
                AudioOutputFormat.MP3 -> {
                    addOption("--audio-format", "mp3")
                    addOption("--audio-quality", "0")
                }
                AudioOutputFormat.M4A -> {
                    addOption("--audio-format", "m4a")
                }
                AudioOutputFormat.OPUS -> {
                    addOption("--audio-format", "opus")
                }
                AudioOutputFormat.ORIGINAL -> {
                    // keep source format
                }
            }

            addOption("--embed-thumbnail")
            addOption("--embed-metadata")
            addOption("--force-ipv4")
            addOption("--socket-timeout", "15")
            addOption("--retries", "1")
            addOption("--fragment-retries", "1")
            addOption("--extractor-retries", "1")
            addOption("--abort-on-unavailable-fragments")
            addOption("--no-playlist")
            addOption("--user-agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
            if (!activeProxy.isNullOrBlank()) {
                addOption("--proxy", activeProxy)
            }
        }
        AppLogger.i(TAG, "YTDLP_PROXY_CONFIG scope=downloadTrack configured=${!activeProxy.isNullOrBlank()}")

        try {
            onProgress(DownloadProgress(trackId = metadata.id, phase = DownloadPhase.DOWNLOADING, percent = 0, statusText = "Загрузка аудио..."))
            val progressGate = ProgressEmissionGate()

            val response = YtDlpRuntimeManager.execute(
                context = context,
                request = request,
                redirectErrorStream = true
            ) { progress, eta, speed ->
                if (!progressGate.shouldEmit(DownloadProgress(
                        trackId = metadata.id, phase = DownloadPhase.DOWNLOADING, percent = progress.toInt(),
                    ))) return@execute
                val speedVal = parseSpeed(speed)
                val currentBytes = sessionDir.listFiles()?.maxOfOrNull { it.length() }?.takeIf { it > 0L }
                val approxTotal = currentBytes?.let { bytes ->
                    if (progress > 0f) ((bytes * 100f) / progress.coerceAtLeast(1f)).toLong().coerceAtLeast(bytes) else null
                }
                AppLogger.i(
                    TAG,
                    "SC_DOWNLOAD_PROGRESS trackId=${metadata.id} percent=${progress.toInt()} bytes=${currentBytes ?: -1} speed=$speedVal eta=$eta"
                )
                onProgress(
                    DownloadProgress(
                        trackId = metadata.id,
                        phase = DownloadPhase.DOWNLOADING,
                        percent = progress.toInt(),
                        speedBytesPerSec = speedVal,
                        etaSeconds = eta,
                        downloadedBytes = currentBytes,
                        totalBytes = approxTotal,
                        statusText = "Загрузка: ${progress.toInt()}%"
                    )
                )
            }

            AppLogger.i(TAG, "yt-dlp download finished. Response code=${response.exitCode}")

            if (response.exitCode != 0) {
                throw SoundCloudException(SoundCloudError.Download("Модуль загрузки завершился с ошибкой"))
            }
            val targetFile = sessionDir.listFiles()?.singleOrNull { file ->
                file.isFile && file.nameWithoutExtension == "audio" && file.length() > 0L &&
                    file.extension.lowercase() in setOf("mp3", "m4a", "aac", "opus", "ogg", "flac", "wav", "webm")
            }
                ?: throw SoundCloudException(SoundCloudError.StorageError("Скачанный аудиофайл не найден в кэше"))

            onProgress(DownloadProgress(trackId = metadata.id, phase = DownloadPhase.SAVING, percent = 99, statusText = "Проверка кодека и сохранение трека..."))

            val inspection = AudioCodecInspector.inspectAudioFileCancellable(context, targetFile, SoundCloudDownloadEngine::isCancelled)
            AppLogger.i(TAG, "Audio file codec inspection: mime=${inspection.actualMimeType}, format=${inspection.formatName}, duration=${inspection.durationMs}ms, size=${targetFile.length()} bytes")
            val resolvedTrackDurationMs = sequenceOf(metadata.id, metadata.originalUrl, metadata.normalizedUrl)
                .mapNotNull { SoundCloudTrackRegistry.get(it)?.durationMs }
                .maxOrNull()
            val expectedDurationMs = DownloadIntegrity.expectedDurationMs(
                providerSeconds = metadata.durationSeconds,
                resolvedTrackMs = resolvedTrackDurationMs,
            )
            AppLogger.i(
                TAG,
                "SC_DURATION_CHECK source=ytdlp expectedMs=$expectedDurationMs actualMs=${inspection.durationMs} bytes=${targetFile.length()}",
            )
            AudioCodecInspector.requireCompleteAudio(inspection, expectedDurationMs, targetFile.length())

            val actualExt = when (inspection.actualMimeType) {
                "audio/mpeg" -> "mp3"
                "audio/mp4a-latm", "audio/mp4" -> "m4a"
                "audio/opus" -> "opus"
                "audio/vorbis" -> "ogg"
                "audio/flac" -> "flac"
                else -> targetFile.extension.ifBlank { "audio" }
            }

            val mimeType = inspection.actualMimeType ?: when (actualExt.lowercase()) {
                "m4a" -> "audio/mp4"
                "opus" -> "audio/opus"
                "ogg" -> "audio/ogg"
                else -> "audio/mpeg"
            }

            val displayArtist = metadata.artist?.ifBlank { "Исполнитель" } ?: "Исполнитель"
            val fileName = "$displayArtist - ${metadata.title}.$actualExt"
            currentCoroutineContext().ensureActive()
            val saveResult = StorageManager.saveAudioFileAtomic(
                context = context,
                sourceFile = targetFile,
                desiredFileName = fileName,
                mimeType = mimeType,
                artist = displayArtist,
                title = metadata.title,
                durationMs = inspection.durationMs.takeIf { it > 0L } ?: (metadata.durationSeconds.toLong() * 1000L).takeIf { it > 0L },
                sourceTrackId = metadata.id,
            ).toDownloadResult(trackId = metadata.id)

            targetFile.delete()

        AppLogger.i(TAG, "SC_DOWNLOAD_SUCCESS saved=true")
            AppLogger.i(TAG, "SC_PIPELINE_DOWNLOAD_RESULT SUCCESS reason=none")
            onProgress(DownloadProgress(trackId = metadata.id, phase = DownloadPhase.COMPLETED, percent = 100, statusText = "Готово! Сохранено: ${saveResult.displayName}"))
            saveResult
        } catch (t: Throwable) {
            AppLogger.e(TAG, "SC_DOWNLOAD_FAILED failure=${DownloadDiagnostics.failureSummary(t)}")
            AppLogger.w(TAG, "SC_PIPELINE_DOWNLOAD_RESULT FAILED failure=${DownloadDiagnostics.failureSummary(t)}")
            if (t is kotlinx.coroutines.CancellationException) throw t
            // The fallback can wrap a transport failure in an opaque yt-dlp exception.
            // Preserve the native transport cause so the bounded retry can run.
            val failure = downloadFallbackFailure(nativeException, t)
            if (failure !== t) throw failure
            throw if (t is SoundCloudException) t else SoundCloudException(SoundCloudError.Download(t.message ?: "Download failed"))
        }
        } finally {
            sessionDir.deleteRecursively()
        }
    }

    private fun parseSpeed(speedStr: String): Long {
        val clean = speedStr.trim().lowercase()
        return try {
            if (clean.contains("mib/s")) {
                (clean.replace("mib/s", "").trim().toDouble() * 1024 * 1024).toLong()
            } else if (clean.contains("kib/s")) {
                (clean.replace("kib/s", "").trim().toDouble() * 1024).toLong()
            } else {
                clean.replace("b/s", "").trim().toDouble().toLong()
            }
        } catch (_: Exception) {
            0L
        }
    }
}
