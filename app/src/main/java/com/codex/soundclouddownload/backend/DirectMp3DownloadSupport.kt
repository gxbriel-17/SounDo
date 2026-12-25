package com.gxbriel.soundo.backend

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

/**
 * Shared direct-MP3 download, codec verification, atomic persistence, and HTML helpers
 * for direct HTTP MP3 music providers (Muzofond, Lmusic).
 */
internal object DirectMp3DownloadSupport {
    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    val searchHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    val mediaHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun buildBrowserGet(url: String, referer: String? = null): Request =
        Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "ru-RU,ru;q=0.9,en-US;q=0.8,en;q=0.7")
            .apply { if (!referer.isNullOrBlank()) header("Referer", referer) }
            .build()

    fun unescapeHtml(raw: String): String {
        if (!raw.contains('&')) return raw.trim()
        var out = raw
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#34;", "\"")
            .replace("&#39;", "'")
            .replace("&#039;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
            .replace("&mdash;", "—")
            .replace("&ndash;", "–")
            .replace("&laquo;", "«")
            .replace("&raquo;", "»")
        out = Regex("&#(\\d+);").replace(out) { m ->
            m.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: m.value
        }
        out = Regex("&#x([0-9a-fA-F]+);").replace(out) { m ->
            m.groupValues[1].toIntOrNull(16)?.toChar()?.toString() ?: m.value
        }
        return out.trim()
    }

    fun resolveHttpsUrl(raw: String?, baseHost: String): String? {
        val trimmed = raw?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val normalized = when {
            trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            trimmed.startsWith("http://", ignoreCase = true) -> return null
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("/") -> "${baseHost.trimEnd('/')}$trimmed"
            else -> "${baseHost.trimEnd('/')}/$trimmed"
        }
        return normalized.takeIf { it.startsWith("https://", ignoreCase = true) }
    }

    suspend fun downloadAndSaveMp3(
        context: Context,
        tag: String,
        providerName: String,
        cacheFolder: String,
        metadata: SoundCloudMetadata,
        referer: String,
        requireRealMp3: Boolean = true,
        reResolve: suspend () -> String?,
        onProgress: (DownloadProgress) -> Unit,
    ): DownloadResult = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        onProgress(
            DownloadProgress(
                trackId = metadata.id,
                phase = DownloadPhase.PREPARING,
                percent = 0,
                statusText = "Подготовка загрузки $providerName...",
            ),
        )

        var activeUrl = metadata.formats.firstOrNull()?.formatExpression ?: metadata.normalizedUrl
        val cacheDir = File(context.cacheDir, cacheFolder).apply { mkdirs() }
        val tempFile = File.createTempFile("${cacheFolder}_", ".tmp", cacheDir)
        try {
            var success = false
            for (attempt in 0..1) {
                try {
                    if (SoundCloudDownloadEngine.isCancelled()) {
                        throw SoundCloudException(SoundCloudError.DownloadCancelled())
                    }
                    if (!activeUrl.startsWith("https://", ignoreCase = true)) {
                        throw SoundCloudException(SoundCloudError.Extraction("Небезопасный URL аудиопотока $providerName"))
                    }
                    success = streamMp3ToFile(
                        tag = tag,
                        url = activeUrl,
                        referer = referer,
                        outputFile = tempFile,
                        trackId = metadata.id,
                        onProgress = onProgress,
                    )
                    if (success) {
                        val inspected = AudioCodecInspector.inspectAudioFileCancellable(
                            context,
                            tempFile,
                            SoundCloudDownloadEngine::isCancelled,
                        )
                        AudioCodecInspector.requireCompleteAudio(
                            inspected,
                            metadata.durationSeconds.toLong() * 1000L,
                            tempFile.length(),
                        )
                        if (requireRealMp3 && !inspected.isRealMp3) {
                            throw SoundCloudException(SoundCloudError.Extraction("$providerName вернул файл не в формате MP3"))
                        }
                        if (!requireRealMp3 && inspected.actualMimeType?.startsWith("audio/") != true) {
                            throw SoundCloudException(SoundCloudError.Extraction("$providerName вернул файл неподдерживаемого аудиоформата"))
                        }
                        break
                    }
                } catch (t: Throwable) {
                    if (t is CancellationException || (t is SoundCloudException && t.error is SoundCloudError.DownloadCancelled)) {
                        throw t
                    }
                    success = false
                    AppLogger.w(tag, "$providerName download attempt $attempt failed: ${t.javaClass.simpleName}")
                }

                if (attempt == 0) {
                    currentCoroutineContext().ensureActive()
                    val freshUrl = runCatching { reResolve() }.getOrNull()
                    if (!freshUrl.isNullOrBlank() && freshUrl != activeUrl) {
                        activeUrl = freshUrl
                    }
                }
            }

            if (!success || !tempFile.exists() || tempFile.length() == 0L) {
                throw SoundCloudException(
                    SoundCloudError.Download("Не удалось скачать MP3 с $providerName. Проверьте соединение."),
                )
            }

            onProgress(
                DownloadProgress(
                    trackId = metadata.id,
                    phase = DownloadPhase.SAVING,
                    percent = 99,
                    statusText = "Сохранение аудиофайла...",
                ),
            )

            currentCoroutineContext().ensureActive()
            val inspection = AudioCodecInspector.inspectAudioFileCancellable(
                context,
                tempFile,
                SoundCloudDownloadEngine::isCancelled,
            )
            AudioCodecInspector.requireCompleteAudio(
                inspection,
                metadata.durationSeconds.toLong() * 1000L,
                tempFile.length(),
            )
            if (requireRealMp3 && !inspection.isRealMp3) {
                throw SoundCloudException(SoundCloudError.Extraction("$providerName вернул файл не в формате MP3"))
            }
            val actualExt = when (inspection.actualMimeType) {
                "audio/mpeg" -> "mp3"
                "audio/mp4a-latm", "audio/mp4" -> "m4a"
                "audio/opus" -> "opus"
                "audio/vorbis" -> "ogg"
                "audio/flac" -> "flac"
                else -> "mp3"
            }
            val mimeType = inspection.actualMimeType ?: when (actualExt) {
                "m4a" -> "audio/mp4"
                "opus" -> "audio/opus"
                "ogg" -> "audio/ogg"
                "flac" -> "audio/flac"
                else -> "audio/mpeg"
            }

            val displayArtist = metadata.artist?.ifBlank { providerName } ?: providerName
            val fileName = "$displayArtist - ${metadata.title}.$actualExt"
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
                mimeType = mimeType,
                artist = displayArtist,
                title = metadata.title,
                durationMs = durationMs,
                sourceTrackId = metadata.id,
            )
            val totalMs = System.currentTimeMillis() - startMs
            AppLogger.i(tag, "$providerName download finished bytes=${saveResult.audio.bytes} totalMs=$totalMs")
            saveResult.toDownloadResult(trackId = metadata.id)
        } finally {
            tempFile.delete()
        }
    }

    private suspend fun streamMp3ToFile(
        tag: String,
        url: String,
        referer: String,
        outputFile: File,
        trackId: String,
        onProgress: (DownloadProgress) -> Unit,
    ): Boolean {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "audio/*,*/*;q=0.9")
            .header("Referer", referer)
            .build()

        mediaHttpClient.newCall(request).execute().use { response ->
            val responseHost = DownloadDiagnostics.safeHost(url)
            if (response.code != 200) {
                AppLogger.w(tag, "HTTP status=${response.code} host=$responseHost stage=download")
                return false
            }
            val body = response.body ?: return false
            val contentType = body.contentType()?.toString()?.lowercase().orEmpty()
            if (contentType.contains("text/html") || contentType.contains("text/plain") || contentType.contains("application/json")) {
                AppLogger.w(tag, "HTTP reject non_audio contentType=${DownloadDiagnostics.safeLabel(contentType)}")
                return false
            }

            val totalBytes = body.contentLength()
            var downloadedBytes = 0L
            var lastProgressMs = 0L
            var lastBytes = 0L
            var smoothedSpeed = 0L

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
                                    percent = if (totalBytes > 0) ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 99) else null,
                                    downloadedBytes = downloadedBytes,
                                    totalBytes = totalBytes.takeIf { it > 0 },
                                    statusText = "Загрузка приостановлена",
                                ),
                            )
                            delay(300)
                        }
                        if (SoundCloudDownloadEngine.isCancelled()) {
                            throw SoundCloudException(SoundCloudError.DownloadCancelled())
                        }

                        output.write(buffer, 0, bytesRead)
                        downloadedBytes += bytesRead

                        val now = System.currentTimeMillis()
                        val elapsed = now - lastProgressMs
                        if (elapsed >= 250L || (totalBytes > 0 && downloadedBytes == totalBytes)) {
                            val bytesDelta = downloadedBytes - lastBytes
                            val instantSpeed = if (elapsed > 0L) (bytesDelta * 1000L) / elapsed else 0L
                            smoothedSpeed = if (smoothedSpeed == 0L) instantSpeed else ((smoothedSpeed * 7L + instantSpeed * 3L) / 10L)
                            lastProgressMs = now
                            lastBytes = downloadedBytes

                            val percent = if (totalBytes > 0) ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 99) else null
                            onProgress(
                                DownloadProgress(
                                    trackId = trackId,
                                    phase = DownloadPhase.DOWNLOADING,
                                    percent = percent,
                                    downloadedBytes = downloadedBytes,
                                    totalBytes = totalBytes.takeIf { it > 0 },
                                    speedBytesPerSec = smoothedSpeed.takeIf { it > 0 },
                                    statusText = if (percent != null) "Скачивание: $percent%" else "Скачивание...",
                                ),
                            )
                        }
                    }
                }
            }
            return downloadedBytes > 0L && (totalBytes <= 0L || downloadedBytes == totalBytes)
        }
    }
}
