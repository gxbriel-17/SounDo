package com.gxbriel.soundo.backend.hitmo

import com.gxbriel.soundo.backend.awaitSearchResponse

import android.content.Context
import android.net.Uri
import com.gxbriel.soundo.backend.AppLogger
import com.gxbriel.soundo.backend.DownloadDiagnostics
import com.gxbriel.soundo.backend.AudioCodecInspector
import com.gxbriel.soundo.backend.DownloadPhase
import com.gxbriel.soundo.backend.DownloadProgress
import com.gxbriel.soundo.backend.DownloadRequestOptions
import com.gxbriel.soundo.backend.DownloadResult
import com.gxbriel.soundo.backend.SoundCloudDownloadEngine
import com.gxbriel.soundo.backend.SoundCloudError
import com.gxbriel.soundo.backend.SoundCloudException
import com.gxbriel.soundo.backend.SoundCloudMetadata
import com.gxbriel.soundo.backend.StorageManager
import com.gxbriel.soundo.backend.TrackSearchResult
import com.gxbriel.soundo.network.SoundoNetworkDispatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

object HitmoProvider {
    private const val TAG = "HitmoProvider"

    // Feature flag
    const val HITMO_PROVIDER_ENABLED = true

    // Verified mirrors (ru.hitmoz.org responds directly in Russia; eu.hitmoz.com redirects to blocked ru.hitmox.org)
    private const val PRIMARY_HOST = "https://ru.hitmoz.org"
    private val FALLBACK_MIRRORS = listOf("https://eu.hitmoz.com")

    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val downloadHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    // Circuit breaker state
    private val consecutiveFailures = AtomicInteger(0)
    private val circuitCooldownUntilMs = AtomicLong(0L)
    private val lastWorkingHost = AtomicReference<String?>(null)

    private fun orderedHostsToTry(): List<String> {
        val defaults = listOf(PRIMARY_HOST) + FALLBACK_MIRRORS
        val sticky = lastWorkingHost.get()?.takeIf { it in defaults } ?: return defaults
        return listOf(sticky) + defaults.filterNot { it == sticky }
    }

    // In-memory cache for resolved track metadata
    private val metadataCache = android.util.LruCache<String, HitmoTrack>(200)

    fun isHitmoUrl(url: String): Boolean {
        val lower = url.trim().lowercase()
        return lower.contains("hitmoz.com") ||
                lower.contains("hitmoz.org") ||
                lower.contains("hitmo.me") ||
                lower.contains("hitmcdn.com")
    }

    /**
     * Executes single-page search on Hitmo and returns up to [limit] results (max 5).
     * Guaranteed fail-soft: never throws exceptions, logs and returns empty list on any error.
     */
    suspend fun search(
        query: String,
        limit: Int = 5,
    ): List<TrackSearchResult> = searchOutcome(query = query, limit = limit, offset = 0).results

    suspend fun searchOutcome(
        query: String,
        limit: Int = 5,
        offset: Int = 0,
    ): com.gxbriel.soundo.backend.ProviderSearchOutcome = withContext(Dispatchers.IO) {
        if (!HITMO_PROVIDER_ENABLED) {
            return@withContext com.gxbriel.soundo.backend.ProviderSearchOutcome(
                source = com.gxbriel.soundo.backend.SearchSource.HITMO,
                status = com.gxbriel.soundo.backend.ProviderStatus.DISABLED,
            )
        }

        val trimmed = query.trim()
        if (trimmed.isBlank()) {
            return@withContext com.gxbriel.soundo.backend.ProviderSearchOutcome(
                source = com.gxbriel.soundo.backend.SearchSource.HITMO,
                status = com.gxbriel.soundo.backend.ProviderStatus.EMPTY,
            )
        }

        val effectiveLimit = limit.coerceIn(1, 20)
        com.gxbriel.soundo.backend.ProviderSearchSupport.getCachedSlice(
            source = com.gxbriel.soundo.backend.SearchSource.HITMO,
            query = trimmed,
            offset = offset,
            limit = effectiveLimit,
        )?.let { return@withContext it }

        val now = System.currentTimeMillis()
        if (now < circuitCooldownUntilMs.get()) {
            AppLogger.i(TAG, "Hitmo temporarily in circuit-breaker cooldown, skipping query=\"$trimmed\"")
            return@withContext com.gxbriel.soundo.backend.ProviderSearchOutcome(
                source = com.gxbriel.soundo.backend.SearchSource.HITMO,
                status = com.gxbriel.soundo.backend.ProviderStatus.FAILED,
                error = "circuit cooldown",
            )
        }

        AppLogger.i(TAG, "Hitmo search started query=\"$trimmed\" limit=$effectiveLimit offset=$offset")

        val startedMs = System.currentTimeMillis()
        val nextPage = com.gxbriel.soundo.backend.ProviderSearchSupport.nextPage(
            com.gxbriel.soundo.backend.SearchSource.HITMO, trimmed, offset)
        if (nextPage != null) {
            return@withContext try {
                val (url, remainder) = nextPage
                val request = Request.Builder().url(url).header("User-Agent", USER_AGENT)
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8").build()
                httpClient.newCall(request).awaitSearchResponse().use { response ->
                    if (!response.isSuccessful) {
                        com.gxbriel.soundo.backend.ProviderSearchSupport.httpFailure(
                            com.gxbriel.soundo.backend.SearchSource.HITMO, response.code, System.currentTimeMillis() - startedMs)
                    } else {
                        val tracks = HitmoHtmlParser.parseSearchPage(response.body?.string().orEmpty(), java.net.URI(url).let { "https://" + it.host })
                        tracks.forEach { track ->
                            metadataCache.put(track.id, track)
                            track.sourcePageUrl?.let { metadataCache.put(it, track) }
                            metadataCache.put(track.downloadUrl, track)
                        }
                        val rows = (remainder + tracks.map { it.toTrackSearchResult() }).distinctBy { it.id }.take(effectiveLimit)
                        com.gxbriel.soundo.backend.ProviderSearchOutcome(
                            com.gxbriel.soundo.backend.SearchSource.HITMO, rows,
                            if (rows.isEmpty()) com.gxbriel.soundo.backend.ProviderStatus.EMPTY else com.gxbriel.soundo.backend.ProviderStatus.SUCCESS,
                            System.currentTimeMillis() - startedMs)
                    }
                }
            } catch (t: Throwable) {
                com.gxbriel.soundo.backend.ProviderSearchSupport.failureOutcome(
                    com.gxbriel.soundo.backend.SearchSource.HITMO, t, System.currentTimeMillis() - startedMs)
            }
        }
        if (offset > 0) return@withContext com.gxbriel.soundo.backend.ProviderSearchOutcome(
            com.gxbriel.soundo.backend.SearchSource.HITMO, status = com.gxbriel.soundo.backend.ProviderStatus.EMPTY)
        var lastOutcome: com.gxbriel.soundo.backend.ProviderSearchOutcome? = null
        val hostsToTry = orderedHostsToTry()
        for (host in hostsToTry) {
            try {
                val encodedQuery = URLEncoder.encode(trimmed, "UTF-8")
                val searchUrl = "$host/search?q=$encodedQuery"

                val request = Request.Builder()
                    .url(searchUrl)
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", "ru-RU,ru;q=0.9,en-US;q=0.8,en;q=0.7")
                    .header("Referer", "$host/")
                    .build()

                val startTime = System.currentTimeMillis()
                val response = httpClient.newCall(request).awaitSearchResponse()
                val latency = System.currentTimeMillis() - startTime

                val statusCode = response.code
                AppLogger.i(TAG, "Hitmo HTTP status $statusCode host=$host latency=${latency}ms")

                if (!response.isSuccessful) {
                    response.close()
                    onProviderFailure()
                    lastOutcome = com.gxbriel.soundo.backend.ProviderSearchSupport.httpFailure(
                        com.gxbriel.soundo.backend.SearchSource.HITMO,
                        statusCode,
                        System.currentTimeMillis() - startedMs,
                    )
                    continue
                }

                val html = response.body?.string().orEmpty()
                if (html.isBlank()) {
                    onProviderFailure()
                    lastOutcome = com.gxbriel.soundo.backend.ProviderSearchOutcome(
                        source = com.gxbriel.soundo.backend.SearchSource.HITMO,
                        status = com.gxbriel.soundo.backend.ProviderStatus.FAILED,
                        latencyMs = System.currentTimeMillis() - startedMs,
                        error = "empty response body",
                    )
                    continue
                }

                val tracks = HitmoHtmlParser.parseSearchPage(html, host)
                AppLogger.i(TAG, "Hitmo parsed ${tracks.size} tracks from host=$host")

                if (tracks.isNotEmpty()) {
                    lastWorkingHost.set(host)
                    onProviderSuccess()
                    for (track in tracks) {
                        metadataCache.put(track.id, track)
                        if (!track.sourcePageUrl.isNullOrBlank()) {
                            metadataCache.put(track.sourcePageUrl, track)
                        }
                        metadataCache.put(track.downloadUrl, track)
                    }

                    val mappedAll = tracks.map { it.toTrackSearchResult() }
                    val outcome = com.gxbriel.soundo.backend.ProviderSearchSupport.sliceOutcome(
                        source = com.gxbriel.soundo.backend.SearchSource.HITMO,
                        query = trimmed,
                        allResults = mappedAll,
                        offset = offset,
                        limit = effectiveLimit,
                        latencyMs = System.currentTimeMillis() - startedMs,
                        nextUrl = com.gxbriel.soundo.backend.ProviderSearchSupport.nextSearchUrl(
                            html, host, com.gxbriel.soundo.backend.SearchSource.HITMO),
                    )
                    AppLogger.i(TAG, "Hitmo returned ${outcome.results.size} tracks")
                    return@withContext outcome
                } else {
                    lastWorkingHost.set(host)
                    onProviderSuccess()
                    return@withContext com.gxbriel.soundo.backend.ProviderSearchOutcome(
                        source = com.gxbriel.soundo.backend.SearchSource.HITMO,
                        results = emptyList(),
                        status = com.gxbriel.soundo.backend.ProviderStatus.EMPTY,
                        latencyMs = System.currentTimeMillis() - startedMs,
                    )
                }
            } catch (t: Throwable) {
                lastOutcome = com.gxbriel.soundo.backend.ProviderSearchSupport.failureOutcome(
                    com.gxbriel.soundo.backend.SearchSource.HITMO,
                    t,
                    System.currentTimeMillis() - startedMs,
                )
                AppLogger.w(TAG, "Hitmo search error host=${DownloadDiagnostics.safeLabel(host)} failure=${DownloadDiagnostics.failureSummary(t)}")
                onProviderFailure()
            }
        }

        lastOutcome ?: com.gxbriel.soundo.backend.ProviderSearchOutcome(
            source = com.gxbriel.soundo.backend.SearchSource.HITMO,
            status = com.gxbriel.soundo.backend.ProviderStatus.EMPTY,
            latencyMs = System.currentTimeMillis() - startedMs,
        )
    }

    suspend fun fetchMetadata(
        context: Context,
        url: String,
        forceRefresh: Boolean = false,
    ): SoundCloudMetadata = withContext(Dispatchers.IO) {
        val cleanUrl = url.trim()
        AppLogger.i(TAG, "HITMO_METADATA_RESOLVE_START host=${DownloadDiagnostics.safeHost(cleanUrl)}")
        if (HitmoHtmlParser.isPreviewAudioUrl(cleanUrl)) {
            throw SoundCloudException(SoundCloudError.Extraction("Hitmo предоставил только короткий preview, полная загрузка недоступна"))
        }

        // 1. Check memory cache
        if (!forceRefresh) metadataCache.get(cleanUrl)?.let { cached ->
            AppLogger.i(TAG, "HITMO_METADATA_CACHE_HIT host=${DownloadDiagnostics.safeHost(cleanUrl)}")
            return@withContext cached.toSoundCloudMetadata()
        }

        // 2. If it's a song page URL, fetch and parse it
        val parsedUrl = cleanUrl.toHttpUrlOrNull()
        val isDirectMp3 = parsedUrl?.encodedPath?.endsWith(".mp3", ignoreCase = true) == true
        if (!isDirectMp3) {
            val hostsToTry = orderedHostsToTry()
            for (host in hostsToTry) {
                try {
                    val resolvedUrl = if (cleanUrl.startsWith("http")) cleanUrl else "$host/$cleanUrl"
                    val request = Request.Builder()
                        .url(resolvedUrl)
                        .header("User-Agent", USER_AGENT)
                        .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                        .header("Referer", "$host/")
                        .build()

                    val response = httpClient.newCall(request).execute()
                    if (response.isSuccessful) {
                        val html = response.body?.string().orEmpty()
                        val track = HitmoHtmlParser.parseSingleTrackPage(html, resolvedUrl, host)
                        if (track != null) {
                            lastWorkingHost.set(host)
                            metadataCache.put(track.id, track)
                            metadataCache.put(cleanUrl, track)
                            return@withContext track.toSoundCloudMetadata()
                        }
                    } else {
                        response.close()
                    }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    AppLogger.w(TAG, "Failed resolving Hitmo track page on $host: ${e.javaClass.simpleName}")
                }
            }
        }

        // A failed HTML resolve is not an MP3 download URL.
        if (!isDirectMp3) throw SoundCloudException(SoundCloudError.Extraction("Не удалось получить аудиоссылку Hitmo"))
        val trackName = parsedUrl!!.encodedPath.substringAfterLast("/").substringBeforeLast(".")
        val parts = trackName.split("_-_", limit = 2)
        val artist = parts.getOrNull(0)?.replace("_", " ")?.trim() ?: "Hitmo"
        val title = parts.getOrNull(1)?.replace("_", " ")?.replace(Regex("_[a-f0-9]+$"), "")?.trim() ?: trackName
        val trackId = cleanUrl.hashCode().toString()

        val track = HitmoTrack(
            id = trackId,
            title = title,
            artist = artist,
            durationMs = null,
            artworkUrl = null,
            downloadUrl = cleanUrl,
            sourcePageUrl = cleanUrl,
        )
        metadataCache.put(cleanUrl, track)
        track.toSoundCloudMetadata()
    }

    suspend fun downloadTrack(
        context: Context,
        metadata: SoundCloudMetadata,
        options: DownloadRequestOptions = DownloadRequestOptions(),
        onProgress: (DownloadProgress) -> Unit,
    ): DownloadResult = withContext(Dispatchers.IO) {
        val downloadStartMs = System.currentTimeMillis()
        AppLogger.i(
            TAG,
            "HITMO_DOWNLOAD_REQUESTED host=${DownloadDiagnostics.safeHost(metadata.normalizedUrl)}",
        )

        onProgress(
            DownloadProgress(
                trackId = metadata.id,
                phase = DownloadPhase.PREPARING,
                percent = 0,
                statusText = "Подготовка загрузки Hitmo..."
            )
        )

        val directUrl = metadata.formats.firstOrNull()?.formatExpression ?: metadata.normalizedUrl
        val cacheDir = File(context.cacheDir, "hitmo_downloads").apply { mkdirs() }
        val tempFile = File.createTempFile("hitmo_", ".tmp", cacheDir)
        try {

        var downloadSuccess = false
        var activeUrl = directUrl

        // Try direct download; if 403/404, attempt 1 controlled re-resolve
        for (attempt in 0..1) {
            try {
                if (SoundCloudDownloadEngine.isCancelled()) {
                    throw SoundCloudException(SoundCloudError.DownloadCancelled())
                }

                downloadSuccess = executeFileDownload(
                    url = activeUrl,
                    outputFile = tempFile,
                    trackId = metadata.id,
                    onProgress = onProgress
                )
                if (downloadSuccess) {
                    val inspected = AudioCodecInspector.inspectAudioFileCancellable(context, tempFile, SoundCloudDownloadEngine::isCancelled)
                    AudioCodecInspector.requireCompleteAudio(inspected, metadata.durationSeconds.toLong() * 1000L, tempFile.length())
                    if (!inspected.isRealMp3) throw SoundCloudException(SoundCloudError.Extraction("Hitmo вернул файл не в формате MP3"))
                    break
                }
            } catch (t: Exception) {
                if (t is CancellationException || (t is SoundCloudException && t.error is SoundCloudError.DownloadCancelled)) throw t
                downloadSuccess = false
                AppLogger.w(TAG, "Hitmo download attempt $attempt failed: ${t.javaClass.simpleName}")
            }

            if (attempt == 0 && (metadata.webpageUrl != null || metadata.originalUrl.isNotBlank())) {
                AppLogger.i(TAG, "Hitmo direct URL failed, Hitmo re-resolve attempted")
                currentCoroutineContext().ensureActive()
                val freshMeta = try {
                    fetchMetadata(context, metadata.webpageUrl ?: metadata.originalUrl, forceRefresh = true)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }

                val freshUrl = freshMeta?.formats?.firstOrNull()?.formatExpression
                if (!freshUrl.isNullOrBlank() && freshUrl != activeUrl) {
                    activeUrl = freshUrl
                }
            }
        }

        if (!downloadSuccess || !tempFile.exists() || tempFile.length() == 0L) {
            tempFile.delete()
            throw SoundCloudException(
                SoundCloudError.Download("Не удалось скачать MP3 с Hitmo. Проверьте соединение.")
            )
        }

        onProgress(
            DownloadProgress(
                trackId = metadata.id,
                phase = DownloadPhase.SAVING,
                percent = 99,
                statusText = "Сохранение аудиофайла..."
            )
        )

        // Inspection & persistence via standard Soundo StorageManager
        currentCoroutineContext().ensureActive()
        val inspection = AudioCodecInspector.inspectAudioFileCancellable(context, tempFile, SoundCloudDownloadEngine::isCancelled)
        AudioCodecInspector.requireCompleteAudio(inspection, metadata.durationSeconds.toLong() * 1000L, tempFile.length())
        if (!inspection.isRealMp3) throw SoundCloudException(SoundCloudError.Extraction("Hitmo вернул файл не в формате MP3"))
        val displayArtist = metadata.artist?.ifBlank { "Hitmo" } ?: "Hitmo"
        val fileName = "$displayArtist - ${metadata.title}.mp3"
        val durationMs = if (inspection.durationMs > 0L) {
            inspection.durationMs
        } else {
            (metadata.durationSeconds.toLong() * 1000L).takeIf { it > 0L }
        }

        currentCoroutineContext().ensureActive()
        val saveResult = StorageManager.saveAudioFileAtomic(
            context = context,
            sourceFile = tempFile,
            desiredFileName = fileName,
            mimeType = "audio/mpeg",
            artist = displayArtist,
            title = metadata.title,
            durationMs = durationMs,
            sourceTrackId = metadata.id,
        )

        tempFile.delete()
        val totalMs = System.currentTimeMillis() - downloadStartMs
        AppLogger.i(TAG, "Hitmo download finished: ${saveResult.audio.displayName} (${saveResult.audio.bytes} bytes) in ${totalMs}ms")

        saveResult.toDownloadResult(trackId = metadata.id)
        } finally {
            tempFile.delete()
        }
    }

    private suspend fun executeFileDownload(
        url: String,
        outputFile: File,
        trackId: String,
        onProgress: (DownloadProgress) -> Unit,
    ): Boolean {
        val referer = extractReferer(url)
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "audio/*,*/*;q=0.9")
            .header("Referer", referer)
            .build()

        val response = downloadHttpClient.newCall(request).execute()
        response.use {
        val responseHost = DownloadDiagnostics.safeHost(url)
        if (response.code != 200) {
            AppLogger.w(TAG, "HITMO_HTTP status=${response.code} host=$responseHost stage=download")
            return false
        }

        val body = response.body ?: run {
            AppLogger.w(TAG, "HITMO_HTTP status=${response.code} host=$responseHost contentType=missing_body")
            response.close()
            return false
        }

        val contentType = body.contentType()?.toString()?.lowercase().orEmpty()
        val contentLength = body.contentLength()
        AppLogger.i(
            TAG,
            "HITMO_HTTP status=${response.code} host=$responseHost contentType=${DownloadDiagnostics.safeLabel(contentType.substringBefore(';'))} expectedBytes=$contentLength",
        )
        // Reject HTML error pages
        if (contentType.contains("text/html") || contentType.contains("text/plain")) {
            AppLogger.w(TAG, "HITMO_HTTP_REJECT reason=non_audio_content_type")
            response.close()
            return false
        }

        val totalBytes = contentLength
        var downloadedBytes = 0L
        var lastProgressUpdateMs = 0L
        var lastBytes = 0L
        var smoothedSpeed = 0L

        try {
            FileOutputStream(outputFile).use { output ->
                body.byteStream().use { input ->
                    val buffer = ByteArray(32 * 1024)
                    var bytesRead: Int
                    while (input.read(buffer).also { bytesRead = it } != -1) {
                        currentCoroutineContext().ensureActive()
                        if (SoundCloudDownloadEngine.isCancelled()) {
                            throw SoundCloudException(SoundCloudError.DownloadCancelled())
                        }
                        while (SoundCloudDownloadEngine.isPaused() && !SoundCloudDownloadEngine.isCancelled()) {
                            onProgress(
                                DownloadProgress(
                                    trackId = trackId,
                                    phase = DownloadPhase.PAUSED,
                                    statusText = "Загрузка приостановлена"
                                )
                            )
                            delay(300)
                        }

                        currentCoroutineContext().ensureActive()
                        if (SoundCloudDownloadEngine.isCancelled()) throw SoundCloudException(SoundCloudError.DownloadCancelled())
                        output.write(buffer, 0, bytesRead)
                        downloadedBytes += bytesRead

                        val now = System.currentTimeMillis()
                        if (now - lastProgressUpdateMs >= 300L || downloadedBytes == totalBytes) {
                            val deltaMs = (now - lastProgressUpdateMs).coerceAtLeast(1L)
                            val deltaBytes = downloadedBytes - lastBytes
                            val instantSpeed = (deltaBytes * 1000L) / deltaMs
                            smoothedSpeed = if (smoothedSpeed > 0L) (smoothedSpeed * 3L + instantSpeed) / 4L else instantSpeed

                            val percent = if (totalBytes > 0L) ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 99) else null
                            val eta = if (smoothedSpeed > 0L && totalBytes > 0L) ((totalBytes - downloadedBytes) / smoothedSpeed).coerceAtLeast(0L) else null

                            onProgress(
                                DownloadProgress(
                                    trackId = trackId,
                                    phase = DownloadPhase.DOWNLOADING,
                                    percent = percent,
                                    speedBytesPerSec = smoothedSpeed,
                                    etaSeconds = eta,
                                    downloadedBytes = downloadedBytes,
                                    totalBytes = if (totalBytes > 0L) totalBytes else null,
                                    statusText = "Загрузка MP3 с Hitmo...",
                                )
                            )

                            lastProgressUpdateMs = now
                            lastBytes = downloadedBytes
                        }
                    }
                }
        }
        } catch (t: Throwable) {
            outputFile.delete()
            throw t
        }

        val complete = HitmoDownloadResponse.isComplete(totalBytes, downloadedBytes)
        if (!complete) {
            outputFile.delete()
            AppLogger.w(
                TAG,
                "HITMO_HTTP_REJECT reason=incomplete_body receivedBytes=$downloadedBytes expectedBytes=$totalBytes",
            )
        }
        return complete
        }
    }

    private fun extractReferer(url: String): String {
        return runCatching {
            val uri = Uri.parse(url)
            val scheme = uri.scheme ?: "https"
            val host = uri.host ?: "eu.hitmoz.com"
            "$scheme://$host/"
        }.getOrDefault("https://eu.hitmoz.com/")
    }

    private fun onProviderSuccess() {
        consecutiveFailures.set(0)
    }

    private fun onProviderFailure() {
        val failures = consecutiveFailures.incrementAndGet()
        if (failures >= 3) {
            circuitCooldownUntilMs.set(System.currentTimeMillis() + 20_000L)
            AppLogger.w(TAG, "Hitmo unavailable (3 consecutive failures), entering 20s cooldown")
        }
    }
}
