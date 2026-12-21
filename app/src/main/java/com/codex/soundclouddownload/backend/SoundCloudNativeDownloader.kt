package com.gxbriel.soundo.backend

import android.content.Context
import com.gxbriel.soundo.search.SoundCloudSearchTrack
import com.gxbriel.soundo.search.SoundCloudTranscoding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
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

/**
 * Production Native Media Downloader for SoundCloud audio streams.
 * Handles both progressive HTTP direct downloads and HLS stream segments
 * over active Adaptive Network routing (ByeDPI SOCKS5 proxy).
 */
object SoundCloudNativeDownloader {
    private const val TAG = "SCNativeDownloader"
    private const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
    private const val HLS_CONCURRENCY = 6
    private const val HLS_SEGMENT_MAX_ATTEMPTS = 2
    private const val PROGRESS_THROTTLE_MS = 200L

    private val baseMediaClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }
    private val proxiedMediaClients = ConcurrentHashMap<String, OkHttpClient>()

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

        val client = buildMediaHttpClient(proxyUrl)
        val isHls = transcoding.format.protocol.equals("hls", ignoreCase = true) || finalStreamUrl.contains(".m3u8")

        AppLogger.i(TAG, "SC_MEDIA_DOWNLOAD_START isHls=$isHls host=${DownloadDiagnostics.safeHost(metadata.normalizedUrl)}")
        onProgress(DownloadProgress(trackId = metadata.id, phase = DownloadPhase.DOWNLOADING, percent = 0, statusText = "Загрузка аудиопотока..."))

        val hlsDurationMs = if (isHls) {
            downloadHlsStream(
                client = client,
                playlistUrl = finalStreamUrl,
                outputFile = tempFile,
                trackId = metadata.id,
                onProgress = onProgress
            )
        } else {
            downloadProgressiveStream(
                client = client,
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
            throw IOException("Media download failed: HTTP ${response.code}")
        }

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
        client: OkHttpClient,
        playlistUrl: String,
        outputFile: File,
        trackId: String,
        onProgress: (DownloadProgress) -> Unit
    ): Long = coroutineScope {
        // 1. Fetch .m3u8 playlist
        val playlistRequest = Request.Builder()
            .url(playlistUrl)
            .header("User-Agent", USER_AGENT)
            .header("Referer", "https://soundcloud.com/")
            .build()

        val playlistContent = client.newCall(playlistRequest).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HLS playlist fetch failed: HTTP ${response.code}")
            response.body?.string().orEmpty()
        }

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

        // 3. Download segments with bounded concurrency and concatenate in order
        val connectStart = System.currentTimeMillis()
        val firstByteLogged = AtomicBoolean(false)
        var totalBytesWritten = 0L
        val semaphore = Semaphore(HLS_CONCURRENCY)
        val urls = listOfNotNull(initSegmentUrl) + segmentUrls

        val deferredSegments = urls.mapIndexed { index, segUrl ->
            async(Dispatchers.IO) {
                semaphore.withPermit {
                    currentCoroutineContext().ensureActive()
                    var lastError: IOException? = null
                    var resultBytes: ByteArray? = null
                    for (attempt in 1..HLS_SEGMENT_MAX_ATTEMPTS) {
                        currentCoroutineContext().ensureActive()
                        try {
                            val segRequest = Request.Builder()
                                .url(segUrl)
                                .header("User-Agent", USER_AGENT)
                                .header("Referer", "https://soundcloud.com/")
                                .build()

                            resultBytes = client.newCall(segRequest).execute().use { segResp ->
                                if (segResp.code != 200) throw IOException("Segment $index download failed: HTTP ${segResp.code}")
                                val segBody = segResp.body ?: throw IOException("Empty segment body")
                                val expectedBytes = segBody.contentLength()
                                val segStream = segBody.byteStream()
                                val out = ByteArrayOutputStream(
                                    if (expectedBytes > 0L && expectedBytes <= Int.MAX_VALUE) expectedBytes.toInt() else 64 * 1024
                                )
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
                                out.toByteArray()
                            }
                            break
                        } catch (e: IOException) {
                            lastError = e
                            if (attempt == HLS_SEGMENT_MAX_ATTEMPTS) throw e
                        }
                    }
                    resultBytes ?: throw (lastError ?: IOException("Failed to download HLS segment $index"))
                }
            }
        }

        var lastProgressEmitMs = 0L
        var lastEmittedPercent = -1
        FileOutputStream(outputFile).use { outputStream ->
            deferredSegments.forEachIndexed { index, deferred ->
                val segmentBytes = deferred.await()
                outputStream.write(segmentBytes)
                totalBytesWritten += segmentBytes.size

                val mediaIndex = index - if (initSegmentUrl != null) 1 else 0
                val percent = if (mediaIndex < 0) 0 else (((mediaIndex + 1) * 100) / segmentUrls.size).coerceIn(0, 99)
                val nowMs = System.currentTimeMillis()
                val isLast = index == deferredSegments.lastIndex
                if (isLast || (percent != lastEmittedPercent && nowMs - lastProgressEmitMs >= PROGRESS_THROTTLE_MS)) {
                    lastProgressEmitMs = nowMs
                    lastEmittedPercent = percent
                    onProgress(
                        DownloadProgress(
                            trackId = trackId,
                            phase = DownloadPhase.DOWNLOADING,
                            percent = percent,
                            downloadedBytes = totalBytesWritten,
                            totalBytes = null,
                            statusText = "Загрузка потока: $percent%"
                        )
                    )
                }
            }
        }
        parsedDurationMs
    }

    private fun buildMediaHttpClient(proxyUrl: String?): OkHttpClient {
        if (proxyUrl.isNullOrBlank()) return baseMediaClient
        return proxiedMediaClients.getOrPut(proxyUrl) {
            val clean = proxyUrl.replace("socks5h://", "").replace("socks5://", "").replace("http://", "")
            val parts = clean.split(":")
            val host = parts.getOrNull(0).orEmpty()
            val port = parts.getOrNull(1)?.toIntOrNull() ?: 10800
            if (host.isNotBlank() && port > 0) {
                baseMediaClient.newBuilder()
                    .proxy(Proxy(Proxy.Type.SOCKS, InetSocketAddress(host, port)))
                    .build()
            } else {
                baseMediaClient
            }
        }
    }
}
