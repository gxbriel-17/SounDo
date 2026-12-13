package com.gxbriel.soundo.backend

import android.content.Context
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.mapper.VideoInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

object RutubeProvider {
    private const val TAG = "RutubeProvider"
    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
    private const val METADATA_CACHE_TTL_MS = 10 * 60 * 1000L
    private const val STALE_TEMP_AGE_MS = 30 * 60 * 1000L // 30 mins

    private val metadataCache = ConcurrentHashMap<String, CachedMetadata>()
    // yt-dlp cancellation is addressed by process id, while the public cancel
    // entry point represents the currently active RuTube download. Serialize
    // executions so a second request cannot replace the first request's id.
    private val downloadMutex = Mutex()

    @Volatile
    private var isCancelledState = false

    @Volatile
    private var activeProcessId: String? = null

    private data class CachedMetadata(
        val value: SoundCloudMetadata,
        val storedAtMs: Long,
    )

    fun isRutubeUrl(url: String): Boolean {
        return SourceDetector.detect(url) == SupportedSource.RUTUBE
    }

    fun cancelDownload() {
        isCancelledState = true
        val pid = activeProcessId
        if (pid != null) {
            AppLogger.i(TAG, "RUTUBE_DOWNLOAD_CANCEL_REQUESTED processId=$pid")
            YtDlpRuntimeManager.destroyProcess(pid)
        }
    }

    suspend fun fetchMetadata(
        context: Context,
        url: String,
    ): SoundCloudMetadata = withContext(Dispatchers.IO) {
        val cleanUrl = url.trim()
        AppLogger.i(TAG, "RUTUBE_RESOLVE_START host=${DownloadDiagnostics.safeHost(cleanUrl)}")

        metadataCache[cleanUrl]?.let { cached ->
            val ageMs = System.currentTimeMillis() - cached.storedAtMs
            if (ageMs <= METADATA_CACHE_TTL_MS) {
                AppLogger.i(TAG, "RUTUBE_METADATA_CACHE_HIT host=${DownloadDiagnostics.safeHost(cleanUrl)} ageMs=$ageMs")
                return@withContext cached.value
            }
            metadataCache.remove(cleanUrl, cached)
        }

        val request = YoutubeDLRequest(cleanUrl).apply {
            addOption("--no-playlist")
            addOption("--force-ipv4")
            addOption("--socket-timeout", "20")
            addOption("--user-agent", USER_AGENT)
            addOption("--add-header", "Referer:https://rutube.ru/")
            addOption("--add-header", "Accept-Language:ru-RU,ru;q=0.9,en-US;q=0.8,en;q=0.7")
        }

        try {
            AppLogger.i(TAG, "RUTUBE_METADATA_START host=${DownloadDiagnostics.safeHost(cleanUrl)} route=DIRECT")
            val videoInfo: VideoInfo = YtDlpRuntimeManager.getInfo(context, request)

            val rawTitle = videoInfo.title ?: "RuTube Audio"
            val rawUploader = videoInfo.uploader
                ?: videoInfo.uploaderId
                ?: "RuTube"

            // Analyze available video heights to determine optimal audio quality
            val formats = videoInfo.formats.orEmpty()
            val availableHeights = formats.mapNotNull { it.height }.distinct().sortedDescending()
            val maxAvailableHeight = availableHeights.firstOrNull() ?: 720

            val (estimatedBitrate, qualityLabel, formatExpression) = when {
                availableHeights.contains(720) -> {
                    Triple(192L, "M4A (AAC 192 kbps — Оригинал)", "best[height=720]/best[height=1080]/best[height<=720]/bestaudio/best")
                }
                availableHeights.any { it >= 1080 } -> {
                    Triple(192L, "M4A (AAC 192 kbps — Оригинал)", "best[height=1080]/best[height<=1080]/bestaudio/best")
                }
                availableHeights.contains(480) || availableHeights.contains(476) || availableHeights.any { it >= 360 } -> {
                    Triple(128L, "M4A (AAC 128 kbps)", "best[height<=720]/bestaudio/best")
                }
                availableHeights.isNotEmpty() -> {
                    Triple(64L, "M4A (AAC 64 kbps)", "best[height<=720]/bestaudio/best")
                }
                else -> {
                    Triple(192L, "M4A (AAC — Высокое качество)", "best[height<=720]/bestaudio/best")
                }
            }

            AppLogger.i(
                TAG,
                "RUTUBE_FORMAT_SELECTED audioCodec=mp4a.40.2 audioBitrate=$estimatedBitrate videoHeight=$maxAvailableHeight formatExpression=\"$formatExpression\""
            )

            val parsedFormats = listOf(
                AudioFormatOption(
                    id = "m4a_best",
                    label = qualityLabel,
                    formatExpression = formatExpression,
                    ext = "m4a",
                    acodec = "mp4a.40.2",
                    protocol = "m3u8_native",
                    bitrate = estimatedBitrate,
                    fileSize = null,
                    fileSizeApprox = null,
                    sampleRate = 44100,
                    isOriginal = true,
                    quality = "$estimatedBitrate kbps",
                ),
            )

            val metadata = SoundCloudMetadata(
                originalUrl = cleanUrl,
                normalizedUrl = videoInfo.webpageUrl ?: cleanUrl,
                id = videoInfo.id?.let { "rutube_$it" } ?: "rutube_${System.currentTimeMillis()}",
                title = rawTitle,
                artist = rawUploader,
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
                webpageUrl = videoInfo.webpageUrl ?: cleanUrl,
                sourceName = "RuTube",
            )

            AppLogger.i(TAG, "RUTUBE_METADATA_SUCCESS metadataReady=true artworkPresent=${!metadata.thumbnailUrl.isNullOrBlank()} durationSeconds=${metadata.durationSeconds}")
            metadataCache[cleanUrl] = CachedMetadata(metadata, System.currentTimeMillis())
            metadata
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            val rawMsg = t.message.orEmpty().lowercase()
            AppLogger.e(
                TAG,
                "RUTUBE_METADATA_FAILED host=${DownloadDiagnostics.safeHost(cleanUrl)} error=${t.javaClass.simpleName} httpStatuses=${DownloadDiagnostics.httpStatuses(t).joinToString(",")}",
            )
            val friendlyMsg = when {
                rawMsg.contains("404") || rawMsg.contains("not found") || rawMsg.contains("не найдено") ->
                    "Видео или трек на RuTube не найдены или удалены"
                rawMsg.contains("private") || rawMsg.contains("403") || rawMsg.contains("доступ ограничен") ->
                    "Доступ к этому контенту на RuTube ограничен"
                rawMsg.contains("timeout") || rawMsg.contains("timed out") || rawMsg.contains("network") ->
                    "Ошибка сети при получении данных с RuTube"
                else ->
                    "Не удалось получить информацию о треке с RuTube"
            }
            throw SoundCloudException(SoundCloudError.Extraction(friendlyMsg))
        }
    }

    suspend fun downloadTrack(
        context: Context,
        metadata: SoundCloudMetadata,
        options: DownloadRequestOptions = DownloadRequestOptions(),
        onProgress: (DownloadProgress) -> Unit,
    ): DownloadResult = withContext(Dispatchers.IO) {
        downloadMutex.withLock {
        isCancelledState = false
        val processId = "rt_${java.util.UUID.randomUUID()}"

        // Clean any stale temp directories from previous interrupted sessions
        // Never delete directories that might belong to an active download.

        // Pre-check storage space
        val usableSpace = context.cacheDir.usableSpace
        val estimatedMinBytes = if (metadata.durationSeconds > 0) {
            (metadata.durationSeconds * 1_500_000L / 60L).coerceIn(40_000_000L, 2_500_000_000L)
        } else {
            80_000_000L
        }

        if (usableSpace < estimatedMinBytes) {
            AppLogger.w(TAG, "RUTUBE_INSUFFICIENT_STORAGE usable=$usableSpace required=$estimatedMinBytes")
            throw SoundCloudException(SoundCloudError.StorageError("Недостаточно свободного места на устройстве для загрузки трека"))
        }

        val sessionDir = File(context.cacheDir, "rutube_${java.util.UUID.randomUUID()}").apply {
            if (!mkdir()) throw SoundCloudException(SoundCloudError.StorageError("Не удалось создать каталог загрузки"))
        }
        activeProcessId = processId
        val tempOutputTemplate = File(sessionDir, "audio.%(ext)s").absolutePath

        AppLogger.i(TAG, "RUTUBE_DOWNLOAD_START host=${DownloadDiagnostics.safeHost(metadata.normalizedUrl)} route=DIRECT")
        onProgress(DownloadProgress(trackId = metadata.id, phase = DownloadPhase.PREPARING, statusText = "Подготовка загрузки RuTube..."))

        val targetUrl = metadata.webpageUrl ?: metadata.normalizedUrl
        val matchingFormat = metadata.formats.find { it.id == options.audioFormatId || it.formatExpression == options.audioFormatId }
        val formatExp = matchingFormat?.formatExpression
            ?: options.audioFormatId?.takeIf { it.isNotBlank() && it != "m4a_best" && !it.startsWith("m4a_") }
            ?: metadata.formats.firstOrNull()?.formatExpression
            ?: "bestaudio/worstvideo+bestaudio/best[height<=720]/best"

        val request = YoutubeDLRequest(targetUrl).apply {
            addOption("-o", tempOutputTemplate)
            addOption("--extract-audio")
            addOption("-f", formatExp)
            addOption("--concurrent-fragments", "4")
            addOption("--abort-on-unavailable-fragments")
            addOption("--no-playlist")

            // Direct lossless AAC stream copy into M4A container (no re-encoding)
            when (options.audioOutputFormat) {
                AudioOutputFormat.MP3 -> {
                    addOption("--audio-format", "mp3")
                    addOption("--audio-quality", "0")
                }
                AudioOutputFormat.OPUS -> {
                    addOption("--audio-format", "opus")
                }
                AudioOutputFormat.M4A, AudioOutputFormat.ORIGINAL -> {
                    addOption("--audio-format", "m4a")
                }
            }

            addOption("--embed-thumbnail")
            addOption("--embed-metadata")
            addOption("--force-ipv4")
            addOption("--socket-timeout", "25")
            addOption("--user-agent", USER_AGENT)
            addOption("--add-header", "Referer:https://rutube.ru/")
        }

        try {
            var smoothedSpeed = 0L
            onProgress(DownloadProgress(trackId = metadata.id, phase = DownloadPhase.DOWNLOADING, percent = 0, statusText = "Загрузка аудиопотока..."))

            val response = YtDlpRuntimeManager.execute(
                context = context,
                request = request,
                processId = processId,
                redirectErrorStream = true,
            ) { progress, eta, speed ->
                if (isCancelledState || SoundCloudDownloadEngine.isCancelled()) {
                    YtDlpRuntimeManager.destroyProcess(processId)
                    throw SoundCloudException(SoundCloudError.DownloadCancelled())
                }

                val measuredSpeed = parseSpeed(speed)
                // yt-dlp can briefly report 0 while switching HLS fragments. Keep
                // the UI stable with an EMA instead of making speed/ETA flicker.
                if (measuredSpeed > 0L) {
                    smoothedSpeed = if (smoothedSpeed > 0L) {
                        (smoothedSpeed * 3L + measuredSpeed) / 4L
                    } else measuredSpeed
                }
                val speedVal = smoothedSpeed
                val currentBytes = sessionDir.listFiles()?.maxOfOrNull { it.length() }?.takeIf { it > 0L }
                val approxTotal = currentBytes?.let { bytes ->
                    if (progress > 0f) ((bytes * 100f) / progress.coerceAtLeast(1f)).toLong().coerceAtLeast(bytes) else null
                }
                val etaValue = eta.takeIf { it >= 0L } ?: run {
                    if (approxTotal != null && currentBytes != null && speedVal > 0L) {
                        ((approxTotal - currentBytes).coerceAtLeast(0L) / speedVal)
                    } else null
                }
                // Some yt-dlp builds omit the speed field for native HLS, while
                // still reporting ETA. Derive a conservative speed estimate so
                // the user always gets a useful transfer indicator.
                val displaySpeed = speedVal.takeIf { it > 0L } ?: run {
                    if (etaValue != null && etaValue > 0L && approxTotal != null && currentBytes != null) {
                        ((approxTotal - currentBytes).coerceAtLeast(0L) / etaValue).coerceAtLeast(1L)
                    } else 0L
                }
                onProgress(
                    DownloadProgress(
                        trackId = metadata.id,
                        phase = DownloadPhase.DOWNLOADING,
                        percent = progress.toInt().coerceIn(0, 95),
                        speedBytesPerSec = displaySpeed,
                        etaSeconds = etaValue,
                        downloadedBytes = currentBytes,
                        totalBytes = approxTotal,
                        statusText = "Загрузка: ${progress.toInt()}%",
                    ),
                )
            }

            if (isCancelledState || SoundCloudDownloadEngine.isCancelled()) {
                throw SoundCloudException(SoundCloudError.DownloadCancelled())
            }

            // Never inspect or persist leftovers when yt-dlp itself failed.  In
            // particular, an interrupted HLS download may leave a playable-looking
            // fragment beside the real output.
            if (response.exitCode != 0) {
                AppLogger.e(
                    TAG,
                    "RUTUBE_DOWNLOAD_FAILED ytDlpExit=${response.exitCode} httpStatuses=${DownloadDiagnostics.httpStatuses(response.out).joinToString(",")}",
                )
                throw SoundCloudException(SoundCloudError.Download("Не удалось загрузить аудио с RuTube"))
            }

            AppLogger.i(TAG, "RUTUBE_EXTRACT_START id=${metadata.id} code=${response.exitCode}")
            onProgress(DownloadProgress(trackId = metadata.id, phase = DownloadPhase.PROCESSING, percent = 96, statusText = "Обработка аудио..."))

            val extractedFiles = sessionDir.listFiles { file ->
                file.isFile && file.nameWithoutExtension == "audio" && (file.extension.equals("m4a", ignoreCase = true) ||
                        file.extension.equals("mp3", ignoreCase = true) ||
                        file.extension.equals("opus", ignoreCase = true) ||
                        file.extension.equals("ogg", ignoreCase = true))
            }

            val targetAudioFile = extractedFiles
                ?.filter { it.length() > 0L }
                ?.singleOrNull()
                ?: throw SoundCloudException(SoundCloudError.StorageError("Готовый аудиофайл не найден или неоднозначен"))

            AppLogger.i(TAG, "RUTUBE_EXTRACT_SUCCESS extension=${DownloadDiagnostics.safeLabel(targetAudioFile.extension)} size=${targetAudioFile.length()} bytes")
            onProgress(DownloadProgress(trackId = metadata.id, phase = DownloadPhase.SAVING, percent = 98, statusText = "Сохранение трека..."))

            val inspection = AudioCodecInspector.inspectAudioFileCancellable(context, targetAudioFile, SoundCloudDownloadEngine::isCancelled)
            AudioCodecInspector.requireCompleteAudio(inspection, metadata.durationSeconds.toLong() * 1000L, targetAudioFile.length())
            AppLogger.i(TAG, "Audio codec inspection: mime=${inspection.actualMimeType}, format=${inspection.formatName}, duration=${inspection.durationMs}ms, size=${targetAudioFile.length()} bytes")

            val actualExt = when (inspection.actualMimeType) {
                "audio/mpeg" -> "mp3"
                "audio/mp4a-latm", "audio/mp4" -> "m4a"
                "audio/opus" -> "opus"
                "audio/vorbis" -> "ogg"
                "audio/flac" -> "flac"
                else -> targetAudioFile.extension.ifBlank { "m4a" }
            }

            val mimeType = inspection.actualMimeType ?: when (actualExt.lowercase()) {
                "m4a" -> "audio/mp4"
                "opus" -> "audio/opus"
                "ogg" -> "audio/ogg"
                else -> "audio/mp4"
            }

            val displayArtist = metadata.artist?.ifBlank { "Rutube" } ?: "Rutube"
            val fileName = "$displayArtist - ${metadata.title}.$actualExt"
            currentCoroutineContext().ensureActive()
            val saveResult = StorageManager.saveAudioFileAtomic(
                context = context,
                sourceFile = targetAudioFile,
                desiredFileName = fileName,
                mimeType = mimeType,
                artist = displayArtist,
                title = metadata.title,
                durationMs = inspection.durationMs.takeIf { it > 0L } ?: (metadata.durationSeconds.toLong() * 1000L).takeIf { it > 0L },
                sourceTrackId = metadata.id,
            ).toDownloadResult(trackId = metadata.id)

            AppLogger.i(TAG, "RUTUBE_DOWNLOAD_SUCCESS uri=${saveResult.uri} name=\"${saveResult.displayName}\" size=${saveResult.bytes}")
            AppLogger.i(TAG, "LIBRARY_SAVE_SUCCESS uri=${saveResult.uri} displayName=\"${saveResult.displayName}\"")

            onProgress(DownloadProgress(trackId = metadata.id, phase = DownloadPhase.COMPLETED, percent = 100, statusText = "Готово! Сохранено: ${saveResult.displayName}"))
            saveResult
        } catch (t: Throwable) {
            AppLogger.e(
                TAG,
                "RUTUBE_DOWNLOAD_FAILED error=${t.javaClass.simpleName} httpStatuses=${DownloadDiagnostics.httpStatuses(t).joinToString(",")}",
            )
            if (t is kotlinx.coroutines.CancellationException || t is SoundCloudException) throw t
            val rawMsg = t.message.orEmpty().lowercase()
            val friendlyMsg = when {
                isCancelledState || SoundCloudDownloadEngine.isCancelled() || rawMsg.contains("cancelled") ->
                    "Загрузка отменена"
                rawMsg.contains("space") || rawMsg.contains("storage") ->
                    "Недостаточно места на накопителе устройства"
                rawMsg.contains("timeout") || rawMsg.contains("network") ->
                    "Ошибка сети при загрузке аудио"
                else ->
                    "Ошибка загрузки трека с RuTube"
            }
            throw SoundCloudException(SoundCloudError.Download(friendlyMsg))
        } finally {
            if (activeProcessId == processId) activeProcessId = null
            // Absolute temporary file cleanup guarantee
            try {
                AppLogger.i(TAG, "RUTUBE_TEMP_CLEANUP dir=${sessionDir.name}")
                sessionDir.deleteRecursively()
            } catch (e: Exception) {
                AppLogger.w(TAG, "Notice on temp cleanup: ${e.javaClass.simpleName}")
            }
        }
        }
    }

    private fun cleanStaleTempDirs(cacheDir: File) {
        try {
            val now = System.currentTimeMillis()
            cacheDir.listFiles { file ->
                file.isDirectory && file.name.startsWith("rutube_")
            }?.forEach { staleDir ->
                val age = now - staleDir.lastModified()
                if (age > STALE_TEMP_AGE_MS) {
                    AppLogger.i(TAG, "RUTUBE_TEMP_CLEANUP_STALE dir=${staleDir.name} ageMs=$age")
                    staleDir.deleteRecursively()
                }
            }
        } catch (_: Exception) {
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
