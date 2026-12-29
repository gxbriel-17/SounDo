package com.gxbriel.soundo.backend

import android.content.Context
import com.gxbriel.soundo.search.SoundCloudSearchTrack
import com.gxbriel.soundo.search.SoundCloudTranscoding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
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
import java.util.Collections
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
    private const val HLS_REORDER_WINDOW = HLS_SEGMENT_CONCURRENCY * 2
    private const val PROGRESS_THROTTLE_MS = 200L
    private const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
    private val sharedConnectionPool = ConnectionPool(28, 2, TimeUnit.MINUTES)
    private val mediaClientCache = ConcurrentHashMap<String, OkHttpClient>()
    private val directCdnRoutes = SoundCloudCdnRoutePolicy()
    private val mediaRouteSpeed = HlsMediaRouteSpeedPolicy()
    private val segmentBudget = Semaphore(8)
    private val directFastClient: OkHttpClient by lazy {
        buildMediaHttpClient(null).newBuilder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .addInterceptor(DirectCdnRedirectInterceptor())
            .build()
    }

    fun clearDirectRouteCooldowns() {
        directCdnRoutes.clear()
        mediaRouteSpeed.clear()
    }

    internal fun isDirectHostBlocked(host: String): Boolean =
        directCdnRoutes.isBlocked(host)

    suspend fun downloadTrack(
        context: Context,
        metadata: SoundCloudMetadata,
        options: DownloadRequestOptions = DownloadRequestOptions(),
        proxyUrl: String? = null,
        priority: SoundCloudRequestPriority = SoundCloudRequestPriority.INTERACTIVE,
        onProgress: (DownloadProgress) -> Unit
    ): DownloadResult = withContext(Dispatchers.IO) {
        val connectivity = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
        val networkIdentity = connectivity?.activeNetwork?.toString()
        directCdnRoutes.networkChanged(networkIdentity)
        mediaRouteSpeed.networkChanged(networkIdentity)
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
        var transcoding = SoundCloudTranscodingSelector.selectMatching(track.media, requested, expectedDurationMs)
            ?: throw SoundCloudException(SoundCloudError.FormatUnavailable("Полный аудиоформат недоступен"))

        AppLogger.i(
            TAG,
            "SC_NATIVE_TRANSCODING_SELECT preset=${DownloadDiagnostics.safeLabel(transcoding.preset)} protocol=${DownloadDiagnostics.safeLabel(transcoding.format.protocol)} mime=${DownloadDiagnostics.safeLabel(transcoding.format.mimeType)} quality=${transcoding.quality}"
        )

        // 4. Download media stream to cache directory
        val cacheDir = File(context.cacheDir, "downloads").apply { mkdirs() }
        val tempFile = File.createTempFile("native_track_", ".tmp", cacheDir)
        try {

        val candidates = listOf(transcoding) + if (options.audioFormatId == null) {
            SoundCloudTranscodingSelector.alternatives(track.media, transcoding, expectedDurationMs).take(2)
        } else emptyList()
        var resolveElapsed = 0L
        var isHls = false
        val transferStartMs = System.currentTimeMillis()
        var hlsDurationMs = 0L
        for ((index, candidate) in candidates.withIndex()) {
            currentCoroutineContext().ensureActive()
            try {
                val resolveStart = System.currentTimeMillis()
                val finalStreamUrl = SoundCloudNativeResolver.resolveStreamUrl(context, candidate, track.trackAuth, proxyUrl, priority)
                resolveElapsed += System.currentTimeMillis() - resolveStart
                isHls = SoundCloudTranscodingSelector.isHls(candidate) || finalStreamUrl.contains(".m3u8")

        AppLogger.i(TAG, "SC_MEDIA_DOWNLOAD_START isHls=$isHls host=${DownloadDiagnostics.safeHost(metadata.normalizedUrl)}")
        onProgress(
            DownloadProgress(
                trackId = metadata.id,
                phase = DownloadPhase.PREPARING,
                percent = 0,
                statusText = if (isHls) "Получение плейлиста..." else "Подключение к медиа-серверу..."
            )
        )

        hlsDurationMs = if (isHls) {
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
                transcoding = candidate
                break
            } catch (e: IOException) {
                currentCoroutineContext().ensureActive()
                if (index == candidates.lastIndex || !HlsSegmentRetry.canUseAlternate(e)) throw e
                AppLogger.w(TAG, "SC_NATIVE_ALTERNATE_STREAM failure=${e.javaClass.simpleName}")
            }
        }

        val transferMs = System.currentTimeMillis() - transferStartMs
        val totalDownloadMs = System.currentTimeMillis() - downloadStartMs
        AppLogger.i(TAG, "SC_DOWNLOAD_COMPLETE bytes=${tempFile.length()} transferMs=$transferMs totalMs=$totalDownloadMs")
        onProgress(DownloadProgress(trackId = metadata.id, phase = DownloadPhase.SAVING, percent = 99, statusText = "Сохранение аудиофайла..."))

        // 5. Codec inspection and MediaStore persistence
        val codecStartMs = System.currentTimeMillis()
        val inspection = AudioCodecInspector.inspectAudioFileCancellable(context, tempFile, SoundCloudDownloadEngine::isCancelled)
        val codecInspectMs = System.currentTimeMillis() - codecStartMs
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
        val persistStartMs = System.currentTimeMillis()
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
        val persistMs = System.currentTimeMillis() - persistStartMs
        AppLogger.i(TAG, "SC_STAGE_TIMINGS resolveMs=$resolveElapsed transferMs=$transferMs codecMs=$codecInspectMs persistMs=$persistMs")

        tempFile.delete()
        AppLogger.i(TAG, "SC_DOWNLOAD_SUCCESS saved=true")
        AppLogger.i(TAG, "SC_PIPELINE_DOWNLOAD_RESULT SUCCESS reason=none")
        onProgress(DownloadProgress(trackId = metadata.id, phase = DownloadPhase.COMPLETED, percent = 100, statusText = "Готово! Сохранено: ${saveResult.displayName}"))
        return@withContext saveResult
        } finally {
            tempFile.delete()
        }
    }

    internal suspend fun downloadProgressiveStream(
        proxyUrl: String?,
        mediaUrl: String,
        outputFile: File,
        trackId: String,
        onProgress: (DownloadProgress) -> Unit,
        directClientOverride: OkHttpClient? = null,
        proxyClientOverride: OkHttpClient? = null,
    ) {
        val directClient = directClientOverride ?: if (proxyUrl.isNullOrBlank()) buildMediaHttpClient(null) else directFastClient
        val proxyClient = proxyClientOverride ?: if (!proxyUrl.isNullOrBlank()) buildMediaHttpClient(proxyUrl) else null
        val request = Request.Builder()
            .url(mediaUrl)
            .header("User-Agent", USER_AGENT)
            .header("Referer", "https://soundcloud.com/")
            .build()

        val downloadContext = currentCoroutineContext()
        val connectStart = System.currentTimeMillis()
        var activeCancellation: kotlinx.coroutines.DisposableHandle? = null
        try {
            val (response, isDirect) = executeWithDirectFastPath(
                url = mediaUrl,
                directClient = directClient,
                proxyClient = proxyClient,
            ) { client, direct ->
                downloadContext.ensureActive()
                val call = client.newCall(request)
                val cancellation = registerCallCancellation(call, downloadContext)
                var handedOff = false
                try {
                    val resp = call.execute()
                    downloadContext.ensureActive()
                    if (!resp.isSuccessful) {
                        val code = resp.code
                        resp.close()
                        throw HlsHttpException(code, "Media download failed: HTTP $code")
                    }
                    activeCancellation = cancellation
                    handedOff = true
                    resp to direct
                } catch (e: IOException) {
                    downloadContext.ensureActive()
                    throw e
                } finally {
                    if (!handedOff) cancellation?.dispose()
                }
            }
            AppLogger.i(TAG, "SC_MEDIA_ROUTE host=${DownloadDiagnostics.safeHost(mediaUrl)} route=${if (isDirect) "DIRECT" else "PROXY"} isHls=false")

            response.use {
                try {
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
                                downloadContext.ensureActive()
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
                } catch (e: IOException) {
                    downloadContext.ensureActive()
                    throw e
                }
            }
        } finally {
            activeCancellation?.dispose()
        }
    }

    internal suspend fun downloadHlsStream(
        proxyUrl: String?,
        playlistUrl: String,
        outputFile: File,
        trackId: String,
        onProgress: (DownloadProgress) -> Unit,
        directClientOverride: OkHttpClient? = null,
        proxyClientOverride: OkHttpClient? = null,
        parallelismOverride: Int = HLS_SEGMENT_CONCURRENCY,
        preferConfigured: Boolean = false,
        sampleNanoTime: () -> Long = System::nanoTime,
    ): Long {
        val parallelism = parallelismOverride.coerceIn(1, 8)
        val directClient = directClientOverride ?: if (proxyUrl.isNullOrBlank()) buildMediaHttpClient(null) else directFastClient
        val proxyClient = proxyClientOverride ?: if (!proxyUrl.isNullOrBlank()) buildMediaHttpClient(proxyUrl) else null
        val segmentRoutes = ConcurrentHashMap.newKeySet<String>()

        // 1. Fetch .m3u8 playlist (prefer direct CDN when reachable; fall back to ByeDPI proxy on network failure)
        val playlistRequest = Request.Builder()
            .url(playlistUrl)
            .header("User-Agent", USER_AGENT)
            .header("Referer", "https://soundcloud.com/")
            .build()

        val manifestContext = currentCoroutineContext()
        val manifestStartMs = System.currentTimeMillis()
        val (manifest, manifestTtfbMs, isDirectManifest) = executeWithDirectFastPath(
            url = playlistUrl,
            directClient = directClient,
            proxyClient = proxyClient,
            forceProxy = preferConfigured,
        ) { client, direct ->
            val ttfbStart = System.currentTimeMillis()
            executeCancellableCall(client, playlistRequest, manifestContext) { response ->
                val ttfb = System.currentTimeMillis() - ttfbStart
                if (!response.isSuccessful) throw HlsHttpException(response.code, "HLS playlist fetch failed: HTTP ${response.code}")
                val bodyText = response.body?.string().orEmpty()
                manifestContext.ensureActive()
                Triple(bodyText to response.request.url, ttfb, direct)
            }
        }
        val (playlistContent, manifestUrl) = manifest
        fun resolveReference(raw: String): okhttp3.HttpUrl =
            manifestUrl.resolve(raw) ?: throw IOException("Invalid HLS reference")
        val manifestTotalMs = System.currentTimeMillis() - manifestStartMs
        AppLogger.i(
            TAG,
            "SC_MEDIA_ROUTE host=${DownloadDiagnostics.safeHost(playlistUrl)} route=${if (isDirectManifest) "DIRECT" else "PROXY"} isHls=true manifestTtfbMs=$manifestTtfbMs manifestTotalMs=$manifestTotalMs"
        )

        // Only concatenate simple, complete VOD media playlists. Never log manifest URLs.
        val manifestProblem = HlsManifestPolicy.unsupportedReason(playlistContent)
        if (manifestProblem != null && manifestProblem != "AES128_IDENTITY") {
            AppLogger.w(TAG, "SC_HLS_MANIFEST_REJECTED reason=$manifestProblem")
            throw HlsUnsupportedManifestException(manifestProblem)
        }

        // 2. Extract the fMP4 initialization segment, media segment URLs, and total segment duration.
        // EXT-X-MAP is required for fMP4; without it the concatenated file has
        // no MP4 header and Media3 cannot recognize it as audio.
        var initSegmentUrl: String? = null
        val segmentUrls = mutableListOf<String>()
        var totalExtinfSeconds = 0.0

        playlistContent.lines().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.startsWith("#EXTINF:")) {
                val secStr = trimmed.substringAfter("#EXTINF:").substringBefore(",").trim()
                secStr.toDoubleOrNull()?.let { totalExtinfSeconds += it }
            }
            if (trimmed.startsWith("#EXT-X-MAP:")) {
                val raw = Regex("URI=\"([^\"]+)\"").find(trimmed)?.groupValues?.getOrNull(1)
                if (!raw.isNullOrBlank()) {
                    initSegmentUrl = resolveReference(raw).toString()
                }
            }
            if (trimmed.isNotBlank() && !trimmed.startsWith("#")) {
                segmentUrls.add(resolveReference(trimmed).toString())
            }
        }

        if (segmentUrls.isEmpty() || !totalExtinfSeconds.isFinite() || totalExtinfSeconds <= 0.0 ||
            playlistContent.lineSequence().count { it.trim().startsWith("#EXTINF:") } != segmentUrls.size) {
            throw IOException("No segments found in HLS playlist")
        }

        val encryption = HlsIdentityEncryption.parse(playlistContent)
        if (encryption.media.size != segmentUrls.size) throw IOException("Invalid HLS key alignment")
        val keyBytes = mutableMapOf<String, ByteArray>()
        val keyContext = currentCoroutineContext()
        for (spec in listOfNotNull(encryption.init) + encryption.media.filterNotNull()) {
            keyContext.ensureActive()
            if (keyBytes.containsKey(spec.uri)) continue
            val keyUrl = try {
                resolveReference(spec.uri)
            } catch (_: IOException) {
                throw HlsUnsupportedManifestException("KEY_URI")
            }
            if (!SoundCloudCdnHosts.allowsDirectFastPath(keyUrl.toString()) ||
                keyUrl.username.isNotEmpty() || keyUrl.password.isNotEmpty() || keyUrl.port != 443)
                throw HlsUnsupportedManifestException("KEY_HOST")
            val request = Request.Builder().url(keyUrl).header("User-Agent", USER_AGENT)
                .header("Referer", "https://soundcloud.com/").build()
            keyBytes[spec.uri] = executeWithDirectFastPath(
                url = keyUrl.toString(), directClient = directClient, proxyClient = proxyClient, forceProxy = preferConfigured
            ) { client, _ ->
                val noRedirectClient = client.newBuilder().followRedirects(false).followSslRedirects(false).build()
                executeCancellableCall(noRedirectClient, request, keyContext) { response ->
                    if (!response.isSuccessful) throw HlsHttpException(response.code, "HLS key fetch failed: HTTP ${response.code}")
                    val source = response.body?.source() ?: throw HlsUnsupportedManifestException("KEY_BODY")
                    val key = try {
                        source.readByteArray(16)
                    } catch (_: java.io.EOFException) {
                        keyContext.ensureActive()
                        throw HlsUnsupportedManifestException("KEY_LENGTH")
                    }
                    keyContext.ensureActive()
                    if (!source.exhausted()) throw HlsUnsupportedManifestException("KEY_LENGTH")
                    key
                }
            }
        }

        val parsedDurationMs = (totalExtinfSeconds * 1000.0).toLong()
        AppLogger.i(TAG, "SC_HLS_SEGMENTS_FOUND count=${segmentUrls.size} hasInit=${initSegmentUrl != null} durationMs=$parsedDurationMs")

        // 3. Download segments concurrently within a bounded reorder window and write in order
        val connectStart = System.currentTimeMillis()
        val firstInitByteLogged = AtomicBoolean(false)
        val firstMediaByteLogged = AtomicBoolean(false)
        val totalBytesDownloaded = AtomicLong(0L)
        val completedMediaSegments = AtomicInteger(0)
        val completedBytes = AtomicLong(0L)
        val retryCount = AtomicInteger(0)
        val lastProgressEmitMs = AtomicLong(0L)
        val urls = listOfNotNull(initSegmentUrl) + segmentUrls
        val hasInit = initSegmentUrl != null
        val segmentDurationsMs = Collections.synchronizedList(mutableListOf<Long>())
        val semaphore = Semaphore(parallelism)

        fun emitProgress(force: Boolean = false) {
            val nowMs = System.currentTimeMillis()
            val previous = lastProgressEmitMs.get()
            if (!force && (nowMs - previous < PROGRESS_THROTTLE_MS ||
                    !lastProgressEmitMs.compareAndSet(previous, nowMs))) return
            if (force) lastProgressEmitMs.set(nowMs)
            val downloaded = totalBytesDownloaded.get().coerceAtLeast(0L)
            val mediaDone = completedMediaSegments.get()
            val percent = ((mediaDone * 100) / segmentUrls.size).coerceIn(0, 99)
            val elapsedMs = (nowMs - connectStart).coerceAtLeast(1L)
            val speed = downloaded * 1000L / elapsedMs
            val estimatedTotal = if (mediaDone > 0) completedBytes.get() * segmentUrls.size / mediaDone else null
            val eta = if (speed > 0L && estimatedTotal != null && estimatedTotal > downloaded) {
                (estimatedTotal - downloaded) / speed
            } else null
            val status = when {
                percent > 0 -> "Загрузка потока: $percent%"
                downloaded > 0 -> "Загрузка потока: ${(downloaded / 1024).coerceAtLeast(1)} КБ"
                else -> "Загрузка аудиопотока..."
            }
            onProgress(DownloadProgress(
                trackId = trackId,
                phase = DownloadPhase.DOWNLOADING,
                percent = percent,
                downloadedBytes = downloaded,
                totalBytes = estimatedTotal,
                speedBytesPerSec = speed,
                etaSeconds = eta,
                statusText = status,
            ))
        }

        emitProgress(force = true)

        FileOutputStream(outputFile).use { outputStream ->
            orderedDownloadWindow(
                count = urls.size,
                window = parallelism * 2,
                fetch = { index ->
                    semaphore.withPermit { segmentBudget.withPermit {
                        currentCoroutineContext().ensureActive()
                        val segStartMs = System.currentTimeMillis()
                        val bytes = fetchHlsSegmentWithRetry(
                            directClient = directClient,
                            proxyClient = proxyClient,
                            sampleNanoTime = sampleNanoTime,
                            segmentRoutes = segmentRoutes,
                            preferConfigured = preferConfigured,
                            segUrl = urls[index],
                            index = index,
                            isInitSegment = hasInit && index == 0,
                            connectStart = connectStart,
                            firstInitByteLogged = firstInitByteLogged,
                            firstMediaByteLogged = firstMediaByteLogged,
                            retryCount = retryCount,
                            onBytes = { delta ->
                                totalBytesDownloaded.addAndGet(delta)
                                if (delta > 0) emitProgress()
                            },
                        )
                        val spec = if (hasInit && index == 0) encryption.init
                            else encryption.media[index - if (hasInit) 1 else 0]
                        val clearBytes = if (spec == null) {
                            bytes
                        } else {
                            HlsIdentityEncryption.decrypt(bytes, keyBytes.getValue(spec.uri), spec)
                        }
                        segmentDurationsMs.add(System.currentTimeMillis() - segStartMs)
                        if (!hasInit || index != 0) completedBytes.addAndGet(bytes.size.toLong())
                        val mediaDone = if (hasInit && index == 0) completedMediaSegments.get()
                            else completedMediaSegments.incrementAndGet()
                        emitProgress(force = mediaDone == segmentUrls.size)
                        clearBytes
                    } }
                },
                consume = { bytes -> withContext(Dispatchers.IO) { outputStream.write(bytes) } },
            )
        }

        val transferElapsedMs = (System.currentTimeMillis() - connectStart).coerceAtLeast(1L)
        val sortedDurations = segmentDurationsMs.toList().sorted()
        val p50 = if (sortedDurations.isNotEmpty()) sortedDurations[sortedDurations.size / 2] else 0L
        val p95 = if (sortedDurations.isNotEmpty()) sortedDurations[((sortedDurations.size - 1) * 95) / 100] else 0L
        val totalBytes = totalBytesDownloaded.get()
        val bytesPerSec = (totalBytes * 1000L) / transferElapsedMs
        AppLogger.i(
            TAG,
            "SC_HLS_METRICS segments=${urls.size} bytes=$totalBytes transferMs=$transferElapsedMs bytesPerSec=$bytesPerSec p50Ms=$p50 p95Ms=$p95 retries=${retryCount.get()} routes=${segmentRoutes.sorted().joinToString(",")}"
        )
        return parsedDurationMs
    }

    @OptIn(kotlinx.coroutines.InternalCoroutinesApi::class)
    private fun registerCallCancellation(
        call: okhttp3.Call,
        context: kotlin.coroutines.CoroutineContext,
    ): kotlinx.coroutines.DisposableHandle? =
        context[kotlinx.coroutines.Job]?.invokeOnCompletion(
            onCancelling = true,
            invokeImmediately = true,
        ) { cause ->
            if (cause != null) call.cancel()
        }

    private suspend inline fun <T> executeCancellableCall(
        client: OkHttpClient,
        request: Request,
        context: kotlin.coroutines.CoroutineContext,
        onResponse: (okhttp3.Response) -> T,
    ): T {
        context.ensureActive()
        val call = client.newCall(request)
        val cancellation = registerCallCancellation(call, context)
        try {
            return call.execute().use { response ->
                context.ensureActive()
                onResponse(response)
            }
        } catch (e: IOException) {
            context.ensureActive()
            throw e
        } finally {
            cancellation?.dispose()
        }
    }

    private suspend inline fun <T> executeWithDirectFastPath(
        url: String,
        directClient: OkHttpClient,
        proxyClient: OkHttpClient?,
        forceProxy: Boolean = false,
        block: (client: OkHttpClient, isDirect: Boolean) -> T,
    ): T {
        currentCoroutineContext().ensureActive()
        val host = DownloadDiagnostics.safeHost(url)
        if (!forceProxy && directCdnRoutes.shouldTryDirect(url, proxyClient != null)) {
            val attemptStart = System.currentTimeMillis()
            try {
                return block(directClient, true)
            } catch (e: HlsHttpException) {
                throw e
            } catch (e: IOException) {
                currentCoroutineContext().ensureActive()
                if (e is javax.net.ssl.SSLPeerUnverifiedException || e is javax.net.ssl.SSLHandshakeException) throw e
                directCdnRoutes.recordFailure(url)
                AppLogger.w(TAG, "SC_MEDIA_DIRECT_FALLBACK host=$host reason=${e.javaClass.simpleName} latencyMs=${System.currentTimeMillis() - attemptStart}")
            }
        }
        currentCoroutineContext().ensureActive()
        return block(proxyClient ?: directClient, proxyClient == null)
    }

    private suspend fun fetchHlsSegmentWithRetry(
        directClient: OkHttpClient,
        proxyClient: OkHttpClient?,
        sampleNanoTime: () -> Long,
        segmentRoutes: MutableSet<String>,
        preferConfigured: Boolean,
        segUrl: String,
        index: Int,
        isInitSegment: Boolean,
        connectStart: Long,
        firstInitByteLogged: AtomicBoolean,
        firstMediaByteLogged: AtomicBoolean,
        retryCount: AtomicInteger,
        onBytes: (Long) -> Unit,
    ): ByteArray {
        val segHost = DownloadDiagnostics.safeHost(segUrl)
        var lastError: IOException? = null
        var retryDirect = false
        // A late transient failure should retry only this segment. Replaying the
        // whole track discards already transferred media on slow connections.
        repeat(3) { attempt ->
            currentCoroutineContext().ensureActive()
            val directAllowed = proxyClient != null && !preferConfigured && directCdnRoutes.shouldTryDirect(segUrl, true)
            val trustedRequest = runCatching { java.net.URI(segUrl) }.getOrNull()?.let {
                it.userInfo == null && (it.port == -1 || it.port == 443)
            } == true
            val choice = if (attempt == 0 && !isInitSegment && directAllowed && trustedRequest && proxyClient != null) {
                mediaRouteSpeed.choose(segHost, proxyClient)
            } else null
            val useProxy = proxyClient != null && (!directAllowed || (attempt > 0 && !retryDirect) || choice?.useProxy == true)
            retryDirect = false
            val baseClient = if (useProxy) proxyClient!! else directClient
            val targetClient = if (attempt > 0 && lastError?.let(HlsSegmentRetry::shouldUseHttp1) == true) {
                baseClient.newBuilder().protocols(listOf(okhttp3.Protocol.HTTP_1_1)).build()
            } else baseClient
            val segRequest = Request.Builder()
                .url(segUrl)
                .header("User-Agent", USER_AGENT)
                .header("Referer", "https://soundcloud.com/")
                .build()
            val attemptStart = System.currentTimeMillis()
            val segmentContext = currentCoroutineContext()
            suspend fun readSegment(): ByteArray {
                val sampleStart = if (choice != null) sampleNanoTime() else 0L
                val call = targetClient.newCall(segRequest)
                val cancellation = registerCallCancellation(call, segmentContext)
                try {
                    call.execute().use { segResp ->
                        if (segResp.code != 200) throw HlsHttpException(segResp.code, "Segment $index download failed: HTTP ${segResp.code}")
                        val segBody = segResp.body ?: throw IOException("Empty segment body")
                        val expectedBytes = segBody.contentLength()
                        val segStream = segBody.byteStream()
                        val out = ByteArrayOutputStream(if (expectedBytes > 0L && expectedBytes < 4 * 1024 * 1024) expectedBytes.toInt() else 128 * 1024)
                        val buffer = ByteArray(32 * 1024)
                        var segmentRead = 0L
                        var complete = false
                        try {
                            var segBytes: Int
                            while (segStream.read(buffer).also { segBytes = it } != -1) {
                                currentCoroutineContext().ensureActive()
                                if (isInitSegment && firstInitByteLogged.compareAndSet(false, true)) {
                                    AppLogger.i(TAG, "SC_MEDIA_FIRST_INIT_BYTE latencyMs=${System.currentTimeMillis() - connectStart}")
                                } else if (!isInitSegment && firstMediaByteLogged.compareAndSet(false, true)) {
                                    AppLogger.i(TAG, "SC_MEDIA_FIRST_BYTES latencyMs=${System.currentTimeMillis() - connectStart} isHls=true")
                                }
                                out.write(buffer, 0, segBytes)
                                segmentRead += segBytes
                                onBytes(segBytes.toLong())
                            }
                            if (segmentRead <= 0L || (expectedBytes >= 0L && segmentRead != expectedBytes)) {
                                throw IOException("Incomplete HLS segment $index")
                            }
                            complete = true
                        } finally {
                            if (!complete && segmentRead > 0L) onBytes(-segmentRead)
                        }
                        val route = if (useProxy) { "PROXY" } else { "DIRECT" }
                        val finalUrl = segResp.request.url
                        if (choice != null && finalUrl.host.equals(segHost, ignoreCase = true) &&
                            finalUrl.isHttps && finalUrl.port == 443 && finalUrl.username.isEmpty() && finalUrl.password.isEmpty()
                        ) {
                            val comparison = mediaRouteSpeed.completed(choice, segmentRead, sampleNanoTime() - sampleStart)
                            if (comparison != null) AppLogger.i(TAG, "SC_MEDIA_ROUTE_COMPARE host=$segHost directBps=${comparison.directBytesPerSec} proxyBps=${comparison.proxyBytesPerSec} winner=${if (comparison.proxyWins) "PROXY" else "DIRECT"}")
                        }
                        if (segmentRoutes.add("$segHost:$route")) {
                            AppLogger.i(TAG, "SC_MEDIA_SEGMENT_ROUTE host=$segHost route=$route")
                        }
                        return out.toByteArray()
                    }
                } finally {
                    cancellation?.dispose()
                }
            }
            try {
                return if (!useProxy && proxyClient != null) {
                    directCdnRoutes.directAttempt(segUrl, networkFailure = {
                        segmentContext[kotlinx.coroutines.Job]?.isActive != false &&
                            it !is HlsHttpException && it !is javax.net.ssl.SSLPeerUnverifiedException &&
                            it !is javax.net.ssl.SSLHandshakeException
                    }) { readSegment() }
                } else readSegment()
            } catch (e: IOException) {
                currentCoroutineContext().ensureActive()
                if (e is HlsHttpException && !HlsSegmentRetry.isTransient(e)) throw e
                lastError = e
                if (e is javax.net.ssl.SSLPeerUnverifiedException || e is javax.net.ssl.SSLHandshakeException) throw e
                if (e is HlsHttpException && !HlsSegmentRetry.isTransient(e)) throw e
                if ((useProxy || proxyClient == null) && !HlsSegmentRetry.isTransient(e)) throw e
                if (choice?.useProxy == true && e !is HlsHttpException && segmentContext[kotlinx.coroutines.Job]?.isActive != false) {
                    mediaRouteSpeed.proxyTransportFailed(choice)
                    retryDirect = directCdnRoutes.shouldTryDirect(segUrl, true)
                }
                if (e is DirectRouteDeferred) return@repeat
                if (!useProxy && proxyClient != null) {
                    val directFailMs = System.currentTimeMillis() - attemptStart
                    AppLogger.w(TAG, "SC_MEDIA_DIRECT_FALLBACK host=$segHost segment=$index reason=${e.javaClass.simpleName} latencyMs=$directFailMs")
                }
                if (attempt < 2) {
                    retryCount.incrementAndGet()
                    AppLogger.w(TAG, "Retrying HLS segment $index after ${e.javaClass.simpleName}")
                    if (useProxy || proxyClient == null || e is HlsHttpException) delay(250)
                }
            } finally {
                if (choice != null) mediaRouteSpeed.release(choice)
            }
        }
        throw lastError ?: IOException("Failed to download HLS segment $index")
    }

    private fun buildMediaHttpClient(proxyUrl: String?): OkHttpClient {
        val key = proxyUrl.orEmpty()
        return mediaClientCache.getOrPut(key) {
            val dispatcher = Dispatcher().apply {
                maxRequests = 48
                maxRequestsPerHost = 16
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
