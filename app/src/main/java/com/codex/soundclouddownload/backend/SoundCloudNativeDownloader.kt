package com.gxbriel.soundo.backend

import android.content.Context
import com.gxbriel.soundo.search.SoundCloudSearchTrack
import com.gxbriel.soundo.search.SoundCloudTranscoding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.TimeUnit

/**
 * Production Native Media Downloader for SoundCloud audio streams.
 * Handles both progressive HTTP direct downloads and HLS stream segments
 * over active Adaptive Network routing (ByeDPI SOCKS5 proxy).
 */
object SoundCloudNativeDownloader {
    private const val TAG = "SCNativeDownloader"
    private val mediaClients = LinkedHashMap<String, OkHttpClient>(4, 0.75f, true)
    private val hlsControllers = java.util.WeakHashMap<OkHttpClient, HlsConcurrencyController>()
    private val directCdnCooldown = DirectCdnCooldown()
    private val segmentBudget = HlsRequestBudget(8)

    private fun directAvailable(host: String): Boolean = directCdnCooldown.available(host)

    private fun recordDirectFailure(host: String, error: IOException) {
        directCdnCooldown.failed(host)
        AppLogger.w(TAG, "SC_MEDIA_DIRECT_FALLBACK host=$host reason=${error.javaClass.simpleName}")
    }

    private fun directProbeClient(): OkHttpClient = buildMediaHttpClient(null).newBuilder()
        .connectTimeout(4, TimeUnit.SECONDS).readTimeout(6, TimeUnit.SECONDS)
        .callTimeout(8, TimeUnit.SECONDS).build()

    private fun isMediaTransportFailure(error: IOException): Boolean =
        error !is HlsHttpException && (HlsSegmentRetry.isTransient(error) || error is java.net.UnknownHostException)

    @Synchronized private fun hlsController(client: OkHttpClient): HlsConcurrencyController =
        hlsControllers.getOrPut(client) { HlsConcurrencyController() }
    private const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    suspend fun downloadTrack(
        context: Context,
        metadata: SoundCloudMetadata,
        options: DownloadRequestOptions = DownloadRequestOptions(),
        proxyUrl: String? = null,
        priority: SoundCloudRequestPriority = SoundCloudRequestPriority.INTERACTIVE,
        onProgress: (DownloadProgress) -> Unit
    ): DownloadResult = withContext(Dispatchers.IO) {
        val connectivity = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
        directCdnCooldown.networkChanged(connectivity?.activeNetwork?.toString())
        val downloadStartMs = System.currentTimeMillis()
        onProgress(DownloadProgress(trackId = metadata.id, phase = DownloadPhase.PREPARING, percent = 0, statusText = "Подготовка аудиопотока..."))

        // 1. Obtain native track object (from registry or resolve)
        val track: SoundCloudSearchTrack = SoundCloudTrackRegistry.get(metadata.id)?.takeIf(SoundCloudTrackRegistry::hasStreamDetails)
            ?: SoundCloudTrackRegistry.get(metadata.originalUrl)?.takeIf(SoundCloudTrackRegistry::hasStreamDetails)
            ?: SoundCloudTrackRegistry.get(metadata.normalizedUrl)?.takeIf(SoundCloudTrackRegistry::hasStreamDetails)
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
        val preferred = SoundCloudTranscodingSelector.selectMatching(track.media, requested, expectedDurationMs)
            ?: run {
                val streams = track.media?.transcodings.orEmpty()
                AppLogger.w(TAG, "SC_NATIVE_NO_FULL_STREAM count=${streams.size} previews=${streams.count { SoundCloudTranscodingSelector.isSnippet(it) }} expectedMs=$expectedDurationMs")
                throw SoundCloudException(SoundCloudError.FormatUnavailable("Полный аудиоформат недоступен"))
            }

        // Respect an explicitly selected format. Automatic downloads may try one other full stream
        // when the CDN times out before a complete file is available.
        val candidates = listOf(preferred) + if (options.audioFormatId == null) {
            SoundCloudTranscodingSelector.alternatives(track.media, preferred, expectedDurationMs).take(1)
        } else emptyList()

        val cacheDir = File(context.cacheDir, "downloads").apply { mkdirs() }
        val tempFile = File.createTempFile("native_track_", ".tmp", cacheDir)
        try {
        val client = buildMediaHttpClient(proxyUrl)
        var transfer: Triple<com.gxbriel.soundo.search.SoundCloudTranscoding, Boolean, Long>? = null
        for ((index, transcoding) in candidates.withIndex()) {
        try {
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
        val isHls = transcoding.format.protocol.equals("hls", ignoreCase = true) || finalStreamUrl.contains(".m3u8")

        AppLogger.i(TAG, "SC_MEDIA_DOWNLOAD_START isHls=$isHls host=${DownloadDiagnostics.safeHost(metadata.normalizedUrl)}")
        onProgress(DownloadProgress(trackId = metadata.id, phase = DownloadPhase.PREPARING, statusText = "Подключение к аудиопотоку..."))

        val hlsDurationMs = if (isHls) {
            downloadHlsStream(
                client = client,
                proxyUrl = proxyUrl,
                playlistUrl = finalStreamUrl,
                outputFile = tempFile,
                trackId = metadata.id,
                onProgress = onProgress
            )
        } else {
            val host = DownloadDiagnostics.safeHost(finalStreamUrl)
            val tryDirect = !proxyUrl.isNullOrBlank() && directAvailable(host)
            try {
                val route = if (tryDirect) buildMediaHttpClient(null).newBuilder()
                    .connectTimeout(4, TimeUnit.SECONDS).readTimeout(12, TimeUnit.SECONDS).build() else client
                downloadProgressiveStream(route, finalStreamUrl, tempFile, metadata.id, onProgress)
                if (tryDirect) directCdnCooldown.succeeded(host)
            } catch (e: IOException) {
                if (!tryDirect || !isMediaTransportFailure(e)) throw e
                recordDirectFailure(host, e)
                downloadProgressiveStream(client, finalStreamUrl, tempFile, metadata.id, onProgress)
            }
            0L
        }
        transfer = Triple(transcoding, isHls, hlsDurationMs)
        break
        } catch (e: IOException) {
            val transient = HlsSegmentRetry.isTransient(e) || e is java.net.UnknownHostException
            if (!transient || index == candidates.lastIndex) throw e
            AppLogger.w(TAG, "SC_NATIVE_ALTERNATE_STREAM failure=${DownloadDiagnostics.failureSummary(e)}")
        }
        }
        val (transcoding, isHls, hlsDurationMs) = checkNotNull(transfer)

        val totalDownloadMs = System.currentTimeMillis() - downloadStartMs
        AppLogger.i(TAG, "SC_DOWNLOAD_COMPLETE bytes=${tempFile.length()} totalMs=$totalDownloadMs")
        onProgress(DownloadProgress(trackId = metadata.id, phase = DownloadPhase.SAVING, percent = 99, statusText = "Сохранение аудиофайла..."))

        // 5. Codec inspection and MediaStore persistence
        val inspectionStartMs = android.os.SystemClock.elapsedRealtime()
        val inspection = AudioCodecInspector.inspectAudioFileCancellable(context, tempFile, SoundCloudDownloadEngine::isCancelled)
        AppLogger.i(TAG, "SC_CODEC_VALIDATION elapsedMs=${android.os.SystemClock.elapsedRealtime() - inspectionStartMs}")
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
        val saveStart = System.nanoTime()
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
        AppLogger.i(TAG, "SC_MEDIA_PERSIST elapsedMs=${(System.nanoTime() - saveStart) / 1_000_000}")

        tempFile.delete()
        AppLogger.i(TAG, "SC_DOWNLOAD_SUCCESS saved=true")
        AppLogger.i(TAG, "SC_PIPELINE_DOWNLOAD_RESULT SUCCESS reason=none")
        onProgress(DownloadProgress(trackId = metadata.id, phase = DownloadPhase.COMPLETED, percent = 100, statusText = "Готово! Сохранено: ${saveResult.displayName}"))
        return@withContext saveResult
        } finally {
            tempFile.delete()
        }
    }

    private fun downloadProgressiveStream(
        client: OkHttpClient,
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
        val response = client.newCall(request).execute()
        if (!response.isSuccessful) {
            response.close()
            throw HlsHttpException(response.code)
        }

        response.use {
        if (response.code != 200) throw IOException("Incomplete media response: HTTP ${response.code}")
        val body = response.body ?: throw IOException("Empty media response body")
        val totalBytes = body.contentLength().takeIf { it > 0L }
        onProgress(DownloadProgress(trackId = trackId, phase = DownloadPhase.DOWNLOADING, percent = 0, totalBytes = totalBytes, statusText = "Загрузка аудиопотока..."))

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

    private fun downloadHlsStream(
        client: OkHttpClient,
        proxyUrl: String?,
        playlistUrl: String,
        outputFile: File,
        trackId: String,
        onProgress: (DownloadProgress) -> Unit,
        parallelismOverride: Int? = null,
        preferDirect: Boolean = true,
    ): Long {
        // 1. Fetch .m3u8 playlist
        val playlistRequest = Request.Builder()
            .url(playlistUrl)
            .header("User-Agent", USER_AGENT)
            .header("Referer", "https://soundcloud.com/")
            .build()

        val host = DownloadDiagnostics.safeHost(playlistUrl)
        fun readManifest(route: OkHttpClient, retry: Boolean = true): String {
            val fetch = {
            val started = System.nanoTime()
            try {
            route.newBuilder().readTimeout(if (retry) 8 else 5, TimeUnit.SECONDS).callTimeout(if (retry) 12 else 8, TimeUnit.SECONDS)
                .build().newCall(playlistRequest).execute().use { response ->
                AppLogger.i(TAG, "SC_HLS_MANIFEST_HEADERS elapsedMs=${(System.nanoTime() - started) / 1_000_000} directProbe=${!retry} status=${response.code}")
                if (!response.isSuccessful) throw HlsHttpException(response.code)
                response.body?.string().orEmpty()
            }
            } finally {
                AppLogger.i(TAG, "SC_HLS_MANIFEST_TOTAL elapsedMs=${(System.nanoTime() - started) / 1_000_000} directProbe=${!retry}")
            }
            }
            return if (retry) HlsSegmentRetry.execute(fetch = fetch) else fetch()
        }
        var direct = preferDirect && !proxyUrl.isNullOrBlank() && directAvailable(host)
        val playlistContent = if (direct) {
            try {
                readManifest(directProbeClient(), retry = false)
            } catch (e: IOException) {
                if (!isMediaTransportFailure(e)) throw e
                recordDirectFailure(host, e)
                direct = false
                readManifest(client)
            }
        } else readManifest(client)
        val activeClient = if (direct) buildMediaHttpClient(null) else client
        val useProxy = java.util.concurrent.atomic.AtomicBoolean(!direct)
        AppLogger.i(TAG, "SC_MEDIA_ROUTE host=$host route=${if (direct) "DIRECT" else "CONFIGURED"} isHls=true")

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
        onProgress(DownloadProgress(trackId = trackId, phase = DownloadPhase.DOWNLOADING, percent = 0, statusText = "Загрузка аудиопотока..."))

        // Keep a bounded number of requests in flight and write in manifest order.
        // A failed segment aborts the track; the existing bounded retry policy handles it.
        val urls = listOfNotNull(initSegmentUrl) + segmentUrls
        val calls = java.util.concurrent.ConcurrentHashMap.newKeySet<okhttp3.Call>()
        val directCalls = java.util.concurrent.ConcurrentHashMap.newKeySet<okhttp3.Call>()
        val requestTimeMs = java.util.concurrent.atomic.AtomicLong()
        val metrics = HlsTransferMetrics()
        val startMs = System.currentTimeMillis()
        val startNanos = System.nanoTime()
        val segmentClient = activeClient.newBuilder().readTimeout(12, TimeUnit.SECONDS)
            .callTimeout(18, TimeUnit.SECONDS).build()
        val directSegmentClient = segmentClient.newBuilder().connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS).callTimeout(8, TimeUnit.SECONDS).build()
        val directHttp1Client = directSegmentClient.newBuilder().protocols(listOf(okhttp3.Protocol.HTTP_1_1)).build()
        val http1Client = segmentClient.newBuilder().protocols(listOf(okhttp3.Protocol.HTTP_1_1)).build()
        val proxySegmentClient = client.newBuilder().readTimeout(12, TimeUnit.SECONDS)
            .callTimeout(18, TimeUnit.SECONDS).protocols(listOf(okhttp3.Protocol.HTTP_1_1)).build()
        val useHttp1 = java.util.concurrent.atomic.AtomicBoolean(false)
        val hadTransportFailure = java.util.concurrent.atomic.AtomicBoolean(false)
        val controller = hlsController(activeClient)
        val parallelism = parallelismOverride?.coerceIn(1, 8) ?: controller.current()
        var totalBytesWritten = 0L
        var transferCompleted = false
        try {
            FileOutputStream(outputFile).use { outputStream ->
                OrderedSegmentDownloader.download(
                    count = urls.size,
                    parallelism = parallelism,
                    fetch = { index -> HlsSegmentRetry.execute(onRetry = metrics::retry) { segmentBudget.withPermit {
                        if (SoundCloudDownloadEngine.isCancelled()) {
                            throw SoundCloudException(SoundCloudError.DownloadCancelled())
                        }
                        val request = Request.Builder()
                            .url(urls[index])
                            .header("User-Agent", USER_AGENT)
                            .header("Referer", "https://soundcloud.com/")
                            .build()
                        val isDirectCall = direct && !useProxy.get()
                        val routeClient = if (direct && !isDirectCall) proxySegmentClient
                            else if (isDirectCall) { if (useHttp1.get()) directHttp1Client else directSegmentClient }
                            else if (useHttp1.get()) http1Client else segmentClient
                        val call = routeClient.newCall(request)
                        val requestStart = System.nanoTime()
                        var stage = "headers"
                        calls.add(call)
                        if (isDirectCall) directCalls.add(call)
                        try {
                            if (Thread.currentThread().isInterrupted) {
                                call.cancel()
                                throw InterruptedException("HLS download cancelled")
                            }
                            call.execute().use { response ->
                                if (response.code != 200) throw HlsHttpException(response.code)
                                metrics.routeResponded()
                                stage = "body"
                                val body = response.body ?: throw IOException("Empty segment body")
                                val expected = body.contentLength()
                                val maxBytes = 16 * 1024 * 1024
                                if (expected > maxBytes) throw IOException("HLS segment exceeds size limit")
                                val output = java.io.ByteArrayOutputStream()
                                val buffer = ByteArray(32 * 1024)
                                body.byteStream().use { input ->
                                    while (true) {
                                        val read = input.read(buffer)
                                        if (read < 0) break
                                        if (read > 0 && output.size() == 0) metrics.firstByte(initSegmentUrl != null && index == 0)
                                        if (output.size() + read > maxBytes) throw IOException("HLS segment exceeds size limit")
                                        output.write(buffer, 0, read)
                                    }
                                }
                                if (output.size() == 0 || (expected >= 0 && output.size().toLong() != expected)) {
                                    throw IOException("Incomplete HLS segment $index")
                                }
                                output.toByteArray()
                            }
                        } catch (e: IOException) {
                            AppLogger.w(TAG, "SC_HLS_SEGMENT_FAILURE index=$index stage=$stage direct=$isDirectCall elapsedMs=${(System.nanoTime() - requestStart) / 1_000_000} failure=${e.javaClass.simpleName}")
                            if (e is HlsHttpException || Thread.currentThread().isInterrupted || SoundCloudDownloadEngine.isCancelled()) throw e
                            if (isDirectCall && (useProxy.get() || isMediaTransportFailure(e))) {
                                hadTransportFailure.set(true)
                                if (useProxy.compareAndSet(false, true)) {
                                    metrics.switched()
                                    recordDirectFailure(host, e)
                                    directCalls.forEach { it.cancel() }
                                }
                                // Other direct calls may have been cancelled by the route switch.
                                // Retry them on the configured route without treating cancellation as user intent.
                                throw java.net.SocketException("Direct route switched").apply { initCause(e) }
                            }
                            if (HlsSegmentRetry.isTransient(e)) hadTransportFailure.set(true)
                            val connectionReset = HlsSegmentRetry.shouldUseHttp1(e)
                            if (connectionReset && useHttp1.compareAndSet(false, true)) {
                                AppLogger.w(TAG, "SC_HLS_TRANSPORT_FALLBACK protocol=http1 failure=${e.javaClass.simpleName}")
                            }
                            throw e
                        } finally {
                            val elapsed = (System.nanoTime() - requestStart) / 1_000_000
                            requestTimeMs.addAndGet(elapsed)
                            metrics.segment(elapsed)
                            calls.remove(call)
                            directCalls.remove(call)
                        }
                    } } },
                    consume = { index, bytes ->
                        if (SoundCloudDownloadEngine.isCancelled()) {
                            throw SoundCloudException(SoundCloudError.DownloadCancelled())
                        }
                        outputStream.write(bytes)
                        totalBytesWritten += bytes.size
                        val mediaIndex = index - if (initSegmentUrl != null) 1 else 0
                        val percent = if (mediaIndex < 0) 0 else (((mediaIndex + 1) * 100) / segmentUrls.size).coerceIn(0, 99)
                        val elapsedMs = ((System.nanoTime() - startNanos) / 1_000_000).coerceAtLeast(1)
                        val completed = (mediaIndex + 1).coerceAtLeast(0)
                        val speed = (totalBytesWritten * 1000L / elapsedMs).takeIf { completed > 0 && elapsedMs >= 500 }
                        val eta = completed.takeIf { it >= 2 && elapsedMs >= 500 }
                            ?.let { elapsedMs * (segmentUrls.size - it) / it / 1000L }
                        onProgress(
                            DownloadProgress(
                                trackId = trackId,
                                phase = DownloadPhase.DOWNLOADING,
                                percent = percent,
                                speedBytesPerSec = speed,
                                etaSeconds = eta,
                                downloadedBytes = totalBytesWritten,
                                totalBytes = null,
                                statusText = "Загрузка потока: $percent%",
                            )
                        )
                    },
                )
            }
            transferCompleted = true
            if (direct && !useProxy.get()) directCdnCooldown.succeeded(host)
            val elapsed = (System.nanoTime() - startNanos) / 1_000_000
            AppLogger.i(TAG, "SC_HLS_TRANSFER_COMPLETE segments=${segmentUrls.size} bytes=$totalBytesWritten elapsedMs=$elapsed bytesPerSec=${totalBytesWritten * 1000 / elapsed.coerceAtLeast(1)} requestMs=${requestTimeMs.get()} parallelism=$parallelism ${metrics.summary()}")
        } catch (e: IOException) {
            if (HlsSegmentRetry.isTransient(e)) hadTransportFailure.set(true)
            throw e
        } finally {
            if (transferCompleted || hadTransportFailure.get()) controller.recordTransfer(hadTransportFailure.get())
            calls.forEach { it.cancel() }
        }
        return parsedDurationMs
    }

    /** Used by the opt-in device benchmark with a disposable cache file. */
    internal fun benchmarkHls(
        playlistUrl: String, outputFile: File, proxyUrl: String?, parallelism: Int, direct: Boolean,
    ): Long = downloadHlsStream(
        buildMediaHttpClient(proxyUrl), proxyUrl, playlistUrl, outputFile, "benchmark", {}, parallelism, direct,
    )

    @Synchronized
    private fun buildMediaHttpClient(proxyUrl: String?): OkHttpClient {
        val key = proxyUrl.orEmpty()
        mediaClients[key]?.let { return it }
        val builder = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)

        if (!proxyUrl.isNullOrBlank()) {
            val clean = proxyUrl.replace("socks5h://", "").replace("socks5://", "").replace("http://", "")
            val parts = clean.split(":")
            val host = parts.getOrNull(0).orEmpty()
            val port = parts.getOrNull(1)?.toIntOrNull() ?: 10800
            if (host.isNotBlank() && port > 0) {
                builder.proxy(Proxy(Proxy.Type.SOCKS, InetSocketAddress(host, port)))
            }
        }
        return builder.build().also { client ->
            mediaClients[key] = client
            if (mediaClients.size > 4) {
                val eldest = mediaClients.entries.iterator()
                val old = eldest.next().value
                eldest.remove()
                old.connectionPool.evictAll()
            }
        }
    }
}
