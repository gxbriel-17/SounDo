package com.gxbriel.soundo.backend

import android.content.Context
import com.gxbriel.soundo.search.SoundCloudSearchTrack
import com.gxbriel.soundo.search.SoundCloudTranscoding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Production Native Media Downloader for SoundCloud audio streams.
 * Handles both progressive HTTP direct downloads and HLS stream segments
 * over active Adaptive Network routing (ByeDPI SOCKS5 proxy).
 */
object SoundCloudNativeDownloader {
    private const val TAG = "SCNativeDownloader"
    private const val HLS_SEGMENT_CONCURRENCY = 4
    private const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
    private val sharedConnectionPool = ConnectionPool(16, 2, TimeUnit.MINUTES)
    private val mediaClientCache = ConcurrentHashMap<String, OkHttpClient>()
    private val directCdnRoutes = SoundCloudCdnRoutePolicy()
    // Fast failure keeps a blocked direct route from delaying the working proxy route.
    private val directFastClient: OkHttpClient by lazy {
        buildMediaHttpClient(null).newBuilder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build()
    }

    suspend fun downloadTrack(
        context: Context,
        metadata: SoundCloudMetadata,
        options: DownloadRequestOptions = DownloadRequestOptions(),
        proxyUrl: String? = null,
        priority: SoundCloudRequestPriority = SoundCloudRequestPriority.INTERACTIVE,
        onProgress: (DownloadProgress) -> Unit
    ): DownloadResult = withContext(Dispatchers.IO) {
        val downloadStartMs = System.currentTimeMillis()
        onProgress(DownloadProgress(trackId = metadata.id, phase = DownloadPhase.PREPARING, percent = 0, statusText = "Подготовка аудиопотока..."))

        // 1. Obtain native track object (from registry or resolve)
        val track: SoundCloudSearchTrack = SoundCloudTrackRegistry.get(metadata.id)
            ?: SoundCloudTrackRegistry.get(metadata.originalUrl)
            ?: SoundCloudTrackRegistry.get(metadata.normalizedUrl)
            ?: SoundCloudNativeResolver.resolveTrack(context, metadata.originalUrl, proxyUrl)

        // A preview/blocked entitlement is not a full download candidate.
        if (track.access.equals("preview", true) || track.access.equals("blocked", true)) {
            throw SoundCloudException(SoundCloudError.TrackNotStreamable("Полная версия трека недоступна"))
        }
        val expectedDurationMs = DownloadIntegrity.expectedDurationMs(
            providerSeconds = metadata.durationSeconds,
            resolvedTrackMs = track.durationMs,
        )
        val requested = metadata.formats.firstOrNull { it.id == options.audioFormatId }?.formatExpression
            ?: options.audioFormatId
        val transcoding = SoundCloudTranscodingSelector.selectMatching(track.media, requested, expectedDurationMs)
            ?: throw SoundCloudException(SoundCloudError.FormatUnavailable("Полный аудиоформат недоступен"))

        AppLogger.i(
            TAG,
            "SC_NATIVE_TRANSCODING_SELECT preset=${DownloadDiagnostics.safeLabel(transcoding.preset)} protocol=${DownloadDiagnostics.safeLabel(transcoding.format.protocol)} mime=${DownloadDiagnostics.safeLabel(transcoding.format.mimeType)} quality=${transcoding.quality}"
        )

        // 3. Resolve final media stream URL
        val resolveStartMs = System.currentTimeMillis()
        val finalStreamUrl = SoundCloudNativeResolver.resolveStreamUrl(
            context = context,
            transcoding = transcoding,
            trackAuth = track.trackAuth,
            proxyUrl = proxyUrl,
            priority = priority,
        )
        val resolveElapsed = System.currentTimeMillis() - resolveStartMs
        AppLogger.i(TAG, "SC_NATIVE_TRANSCODING_RESOLVE latencyMs=$resolveElapsed host=${DownloadDiagnostics.safeHost(finalStreamUrl)}")

        // 4. Download media stream to cache directory
        val cacheDir = File(context.cacheDir, "downloads").apply { mkdirs() }
        val tempFile = File.createTempFile("native_track_", ".tmp", cacheDir)
        try {

        val isHls = transcoding.format.protocol.equals("hls", ignoreCase = true) || finalStreamUrl.contains(".m3u8")

        AppLogger.i(TAG, "SC_MEDIA_DOWNLOAD_START isHls=$isHls host=${DownloadDiagnostics.safeHost(metadata.normalizedUrl)}")
        onProgress(DownloadProgress(trackId = metadata.id, phase = DownloadPhase.DOWNLOADING, percent = 0, statusText = "Загрузка аудиопотока..."))

        val hlsDurationMs = if (isHls) {
            downloadHlsStream(
                proxyUrl = proxyUrl,
                playlistUrl = finalStreamUrl,
                outputFile = tempFile,
                trackId = metadata.id,
                onProgress = onProgress
            )
        } else {
            downloadProgressiveStream(
                proxyUrl = proxyUrl,
                mediaUrl = finalStreamUrl,
                outputFile = tempFile,
                trackId = metadata.id,
                onProgress = onProgress
            )
            0L
        }

        val totalDownloadMs = System.currentTimeMillis() - downloadStartMs
        AppLogger.i(TAG, "SC_DOWNLOAD_COMPLETE bytes=${tempFile.length()} totalMs=$totalDownloadMs")
        onProgress(DownloadProgress(trackId = metadata.id, phase = DownloadPhase.SAVING, percent = 99, statusText = "Сохранение аудиофайла..."))

        // 5. Codec inspection and MediaStore persistence
        val inspection = AudioCodecInspector.inspectAudioFileCancellable(context, tempFile, SoundCloudDownloadEngine::isCancelled)
        val effectiveDurationMs = inspection.durationMs
        if (isHls && DownloadIntegrity.isTooShort(hlsDurationMs, expectedDurationMs)) {
            throw SoundCloudException(SoundCloudError.Extraction("Неполный HLS-плейлист"))
        }

        AppLogger.i(
            TAG,
            "SC_DURATION_CHECK source=native expectedMs=$expectedDurationMs actualMs=${inspection.durationMs} effectiveMs=$effectiveDurationMs bytes=${tempFile.length()}",
        )
        AudioCodecInspector.requireCompleteAudio(inspection, expectedDurationMs, tempFile.length())
        val actualExt = when (inspection.actualMimeType) {
            "audio/mpeg" -> "mp3"
            "audio/mp4a-latm", "audio/mp4" -> "m4a"
            "audio/opus" -> "opus"
            "audio/vorbis" -> "ogg"
            "audio/flac" -> "flac"
            else -> if (transcoding.format.mimeType.contains("mp4")) "m4a" else if (transcoding.format.mimeType.contains("ogg") || transcoding.format.mimeType.contains("opus")) "opus" else "mp3"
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
        val finalDurationMs = if (effectiveDurationMs > 0L) effectiveDurationMs else (metadata.durationSeconds.toLong() * 1000L).takeIf { it > 0L }
        val saveResult = StorageManager.saveAudioFileAtomic(
            context = context,
            sourceFile = tempFile,
            desiredFileName = fileName,
            mimeType = mimeType,
            artist = displayArtist,
            title = metadata.title,
            durationMs = finalDurationMs,
            sourceTrackId = metadata.id,
        ).toDownloadResult(trackId = metadata.id)

        tempFile.delete()
        AppLogger.i(TAG, "SC_DOWNLOAD_SUCCESS saved=true")
        AppLogger.i(TAG, "SC_PIPELINE_DOWNLOAD_RESULT SUCCESS reason=none")
        onProgress(DownloadProgress(trackId = metadata.id, phase = DownloadPhase.COMPLETED, percent = 100, statusText = "Готово! Сохранено: ${saveResult.displayName}"))
        return@withContext saveResult
        } finally {
            tempFile.delete()
        }
    }

    private suspend fun downloadProgressiveStream(
        proxyUrl: String?,
        mediaUrl: String,
        outputFile: File,
        trackId: String,
        onProgress: (DownloadProgress) -> Unit
    ) {
        val request = Request.Builder()
            .url(mediaUrl)
            .header("User-Agent", USER_AGENT)
            .header("Referer", "https://soundcloud.com/")
            .build()

        val connectStart = System.currentTimeMillis()
        val (response, isDirect) = executeWithDirectFastPath(mediaUrl, proxyUrl) { client, direct ->
            val resp = client.newCall(request).execute()
            if (!resp.isSuccessful) {
                val code = resp.code
                resp.close()
                throw HttpStatusIOException(code, "Media download failed: HTTP $code")
            }
            resp to direct
        }
        AppLogger.i(TAG, "SC_MEDIA_ROUTE host=${DownloadDiagnostics.safeHost(mediaUrl)} route=${if (isDirect) "DIRECT" else "PROXY"} isHls=false")

        response.use {
        if (response.code != 200) throw IOException("Incomplete media response: HTTP ${response.code}")
        val body = response.body ?: throw IOException("Empty media response body")
        val totalBytes = body.contentLength().takeIf { it > 0L }

        body.byteStream().use { inputStream ->
            FileOutputStream(outputFile).use { outputStream ->
                val buffer = ByteArray(32 * 1024)
                var bytesRead: Int
                var totalRead = 0L
                var firstByteLogged = false
                var lastProgressUpdate = 0L

                while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                    if (!firstByteLogged) {
                        firstByteLogged = true
                        val firstByteLatency = System.currentTimeMillis() - connectStart
                        AppLogger.i(TAG, "SC_MEDIA_FIRST_BYTES latencyMs=$firstByteLatency totalBytes=${totalBytes ?: -1}")
                    }

                    outputStream.write(buffer, 0, bytesRead)
                    totalRead += bytesRead

                    val now = System.currentTimeMillis()
                    if (now - lastProgressUpdate > 250L || totalRead == totalBytes) {
                        lastProgressUpdate = now
                        val percent = if (totalBytes != null && totalBytes > 0L) {
                            ((totalRead * 100L) / totalBytes).toInt().coerceIn(0, 99)
                        } else null

                        onProgress(
                            DownloadProgress(
                                trackId = trackId,
                                phase = DownloadPhase.DOWNLOADING,
                                percent = percent,
                                downloadedBytes = totalRead,
                                totalBytes = totalBytes,
                                statusText = percent?.let { "Загрузка: $it%" } ?: "Загрузка аудио..."
                            )
                        )
                    }
                }
                if (totalRead <= 0L || (totalBytes != null && totalRead != totalBytes)) {
                    throw IOException("Incomplete progressive audio response")
                }
            }
        }
        }
    }

    private suspend fun downloadHlsStream(
        proxyUrl: String?,
        playlistUrl: String,
        outputFile: File,
        trackId: String,
        onProgress: (DownloadProgress) -> Unit
    ): Long {
        // 1. Fetch .m3u8 playlist (prefer direct CDN when reachable; fall back to ByeDPI proxy on network failure)
        val playlistRequest = Request.Builder()
            .url(playlistUrl)
            .header("User-Agent", USER_AGENT)
            .header("Referer", "https://soundcloud.com/")
            .build()

        val (playlistContent, isDirect) = executeWithDirectFastPath(playlistUrl, proxyUrl) { client, direct ->
            client.newCall(playlistRequest).execute().use { response ->
                if (!response.isSuccessful) throw HttpStatusIOException(response.code, "HLS playlist fetch failed: HTTP ${response.code}")
                response.body?.string().orEmpty() to direct
            }
        }
        val segmentRoutesLogged = ConcurrentHashMap.newKeySet<String>()
        AppLogger.i(TAG, "SC_MEDIA_ROUTE host=${DownloadDiagnostics.safeHost(playlistUrl)} route=${if (isDirect) "DIRECT" else "PROXY"} isHls=true")

        // Only concatenate simple, complete VOD media playlists. Unsupported manifests fail closed.
        if (!playlistContent.trimStart().startsWith("#EXTM3U") ||
            playlistContent.lineSequence().none { it.trim() == "#EXT-X-ENDLIST" } ||
            playlistContent.lineSequence().any { line ->
                val tag = line.trim()
                tag.startsWith("#EXT-X-STREAM-INF") || tag.startsWith("#EXT-X-BYTERANGE") ||
                    tag.startsWith("#EXT-X-KEY:") || tag.startsWith("#EXT-X-DISCONTINUITY") ||
                    (tag.startsWith("#EXT-X-MAP:") && tag.contains("BYTERANGE", true))
            } || playlistContent.lineSequence().count { it.trim().startsWith("#EXT-X-MAP:") } > 1
        ) throw IOException("Unsupported or incomplete HLS media playlist")

        // 2. Extract the fMP4 initialization segment, media segment URLs, and total segment duration.
        // EXT-X-MAP is required for fMP4; without it the concatenated file has
        // no MP4 header and Media3 cannot recognize it as audio.
        var initSegmentUrl: String? = null
        val segmentUrls = mutableListOf<String>()
        var totalExtinfSeconds = 0.0
        val baseUri = playlistUrl.substringBeforeLast('/') + "/"

        playlistContent.lines().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.startsWith("#EXTINF:")) {
                val secStr = trimmed.substringAfter("#EXTINF:").substringBefore(",").trim()
                secStr.toDoubleOrNull()?.let { totalExtinfSeconds += it }
            }
            if (trimmed.startsWith("#EXT-X-MAP:")) {
                val raw = Regex("URI=\"([^\"]+)\"").find(trimmed)?.groupValues?.getOrNull(1)
                if (!raw.isNullOrBlank()) {
                    initSegmentUrl = if (raw.startsWith("http://") || raw.startsWith("https://")) raw else baseUri + raw
                }
            }
            if (trimmed.isNotBlank() && !trimmed.startsWith("#")) {
                val fullUrl = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                    trimmed
                } else {
                    baseUri + trimmed
                }
                segmentUrls.add(fullUrl)
            }
        }

        if (segmentUrls.isEmpty() || !totalExtinfSeconds.isFinite() || totalExtinfSeconds <= 0.0 ||
            playlistContent.lineSequence().count { it.trim().startsWith("#EXTINF:") } != segmentUrls.size) {
            throw IOException("No segments found in HLS playlist")
        }

        val parsedDurationMs = (totalExtinfSeconds * 1000.0).toLong()
        AppLogger.i(TAG, "SC_HLS_SEGMENTS_FOUND count=${segmentUrls.size} hasInit=${initSegmentUrl != null} durationMs=$parsedDurationMs")

        // 3. Download segments concurrently and write in order
        val connectStart = System.currentTimeMillis()
        val firstByteLogged = AtomicBoolean(false)
        val totalBytesDownloaded = AtomicLong(0L)
        val completedSegments = AtomicInteger(0)
        val urls = listOfNotNull(initSegmentUrl) + segmentUrls
        val hasInit = initSegmentUrl != null
        val segmentBuffers = arrayOfNulls<ByteArray>(urls.size)
        val writeLock = Mutex()
        var nextWriteIndex = 0
        val semaphore = Semaphore(HLS_SEGMENT_CONCURRENCY)

        FileOutputStream(outputFile).use { outputStream ->
            coroutineScope {
                urls.mapIndexed { index, segUrl ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            currentCoroutineContext().ensureActive()
                            val bytes = fetchHlsSegmentWithRetry(
                                proxyUrl = proxyUrl,
                                routesLogged = segmentRoutesLogged,
                                segUrl = segUrl,
                                index = index,
                                connectStart = connectStart,
                                firstByteLogged = firstByteLogged,
                            )
                            val downloadedNow = totalBytesDownloaded.addAndGet(bytes.size.toLong())
                            val doneCount = completedSegments.incrementAndGet()
                            writeLock.withLock {
                                segmentBuffers[index] = bytes
                                while (nextWriteIndex < urls.size) {
                                    val ready = segmentBuffers[nextWriteIndex] ?: break
                                    outputStream.write(ready)
                                    segmentBuffers[nextWriteIndex] = null
                                    nextWriteIndex++
                                }
                            }

                            val mediaDone = (doneCount - if (hasInit) 1 else 0).coerceAtLeast(0)
                            val percent = ((mediaDone * 100) / segmentUrls.size).coerceIn(0, 99)
                            val elapsedMs = (System.currentTimeMillis() - connectStart).coerceAtLeast(1L)
                            val speedBytesPerSec = (downloadedNow * 1000L) / elapsedMs
                            val estimatedTotal = if (mediaDone > 0) (downloadedNow * segmentUrls.size) / mediaDone else null
                            val etaSeconds = if (speedBytesPerSec > 0L && estimatedTotal != null && estimatedTotal > downloadedNow) {
                                (estimatedTotal - downloadedNow) / speedBytesPerSec
                            } else null

                            onProgress(
                                DownloadProgress(
                                    trackId = trackId,
                                    phase = DownloadPhase.DOWNLOADING,
                                    percent = percent,
                                    downloadedBytes = downloadedNow,
                                    totalBytes = estimatedTotal,
                                    speedBytesPerSec = speedBytesPerSec,
                                    etaSeconds = etaSeconds,
                                    statusText = "Загрузка потока: $percent%"
                                )
                            )
                        }
                    }
                }.awaitAll()
            }
        }
        return parsedDurationMs
    }

    private class HttpStatusIOException(val code: Int, message: String) : IOException(message)

    private inline fun <T> executeWithDirectFastPath(
        url: String,
        proxyUrl: String?,
        block: (client: OkHttpClient, isDirect: Boolean) -> T,
    ): T {
        val host = DownloadDiagnostics.safeHost(url)
        if (directCdnRoutes.shouldTryDirect(url, !proxyUrl.isNullOrBlank())) {
            try {
                return block(directFastClient, true)
            } catch (e: IOException) {
                // A direct 403 can be network-dependent. Other HTTP errors may indicate an
                // expired stream or rate limit, so preserve them for the normal error handling.
                if (!directCdnRoutes.shouldFallback((e as? HttpStatusIOException)?.code)) throw e
                directCdnRoutes.recordFailure(url)
                AppLogger.w(TAG, "SC_MEDIA_DIRECT_FALLBACK host=$host reason=${e.javaClass.simpleName}")
            }
        }
        return block(buildMediaHttpClient(proxyUrl), proxyUrl.isNullOrBlank())
    }

    private suspend fun fetchHlsSegmentWithRetry(
        proxyUrl: String?,
        routesLogged: MutableSet<String>,
        segUrl: String,
        index: Int,
        connectStart: Long,
        firstByteLogged: AtomicBoolean,
    ): ByteArray {
        var lastError: IOException? = null
        repeat(2) { attempt ->
            currentCoroutineContext().ensureActive()
            val segRequest = Request.Builder()
                .url(segUrl)
                .header("User-Agent", USER_AGENT)
                .header("Referer", "https://soundcloud.com/")
                .build()
            try {
                return executeWithDirectFastPath(segUrl, proxyUrl) { targetClient, direct ->
                    targetClient.newCall(segRequest).execute().use { segResp ->
                        if (segResp.code != 200) throw HttpStatusIOException(segResp.code, "Segment $index download failed: HTTP ${segResp.code}")
                        val segBody = segResp.body ?: throw IOException("Empty segment body")
                        val expectedBytes = segBody.contentLength()
                        val segStream = segBody.byteStream()
                        val out = ByteArrayOutputStream(if (expectedBytes > 0L && expectedBytes < 4 * 1024 * 1024) expectedBytes.toInt() else 128 * 1024)
                        val buffer = ByteArray(32 * 1024)
                        var segmentRead = 0L
                        var segBytes: Int
                        while (segStream.read(buffer).also { segBytes = it } != -1) {
                            currentCoroutineContext().ensureActive()
                            if (firstByteLogged.compareAndSet(false, true)) {
                                val firstByteLatency = System.currentTimeMillis() - connectStart
                                AppLogger.i(TAG, "SC_MEDIA_FIRST_BYTES latencyMs=$firstByteLatency isHls=true")
                            }
                            out.write(buffer, 0, segBytes)
                            segmentRead += segBytes
                        }
                        if (segmentRead <= 0L || (expectedBytes >= 0L && segmentRead != expectedBytes)) {
                            throw IOException("Incomplete HLS segment $index")
                        }
                        val host = DownloadDiagnostics.safeHost(segUrl)
                        val route = if (direct) "DIRECT" else "PROXY"
                        if (routesLogged.add("$host:$route")) {
                            AppLogger.i(TAG, "SC_MEDIA_SEGMENT_ROUTE host=$host route=$route")
                        }
                        out.toByteArray()
                    }
                }
            } catch (e: HttpStatusIOException) {
                throw e
            } catch (e: IOException) {
                lastError = e
                if (attempt == 0) {
                    AppLogger.w(TAG, "Retrying HLS segment $index after ${e.javaClass.simpleName}")
                }
            }
        }
        throw lastError ?: IOException("Failed to download HLS segment $index")
    }

    private fun buildMediaHttpClient(proxyUrl: String?): OkHttpClient {
        val key = proxyUrl.orEmpty()
        return mediaClientCache.getOrPut(key) {
            val dispatcher = Dispatcher().apply {
                maxRequests = 32
                maxRequestsPerHost = 12
            }
            val builder = OkHttpClient.Builder()
                .dispatcher(dispatcher)
                .connectionPool(sharedConnectionPool)
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)

            if (proxyUrl.isNullOrBlank()) {
                builder.proxy(Proxy.NO_PROXY)
            } else {
                val clean = proxyUrl.replace("socks5h://", "").replace("socks5://", "").replace("http://", "")
                val parts = clean.split(":")
                val host = parts.getOrNull(0).orEmpty()
                val port = parts.getOrNull(1)?.toIntOrNull() ?: 10800
                if (host.isNotBlank() && port > 0) {
                    builder.proxy(Proxy(Proxy.Type.SOCKS, InetSocketAddress(host, port)))
                }
            }
            builder.build()
        }
    }
}
