package com.gxbriel.soundo.backend

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object SoundCloudDownloadEngine {
    private const val TAG = "SCDownloadEngine"

    @Volatile
    private var isPausedState = false

    @Volatile
    private var isCancelledState = false

    fun pauseDownload() {
        isPausedState = true
        AppLogger.i(TAG, "Download pause requested")
    }

    fun resumeDownload() {
        isPausedState = false
        AppLogger.i(TAG, "Download resume requested")
    }

    fun cancelDownload() {
        isCancelledState = true
        AppLogger.i(TAG, "Download cancel requested")
        RutubeProvider.cancelDownload()
    }

    fun isPaused(): Boolean = isPausedState
    fun isCancelled(): Boolean = isCancelledState

    suspend fun executeDownload(
        context: Context,
        metadata: SoundCloudMetadata,
        options: DownloadRequestOptions = DownloadRequestOptions(),
        proxyUrl: String? = null,
        priority: SoundCloudRequestPriority = SoundCloudRequestPriority.INTERACTIVE,
        onProgress: (DownloadProgress) -> Unit
    ): DownloadResult = withContext(Dispatchers.IO) {
        isPausedState = false
        isCancelledState = false
        AppLogger.i(TAG, "Executing music download for '${metadata.title}' (source=${metadata.sourceName})")

        if (metadata.sourceName == "RuTube" || RutubeProvider.isRutubeUrl(metadata.originalUrl) || metadata.originalUrl.contains("rutube.ru", ignoreCase = true)) {
            return@withContext RutubeProvider.downloadTrack(
                context = context,
                metadata = metadata,
                options = options,
            ) { progress ->
                if (isCancelledState) {
                    throw SoundCloudException(SoundCloudError.DownloadCancelled())
                }
                while (isPausedState && !isCancelledState) {
                    onProgress(progress.copy(phase = DownloadPhase.PAUSED, statusText = "Загрузка приостановлена"))
                    Thread.sleep(300)
                }
                onProgress(progress)
            }
        }

        if (metadata.sourceName == "Hitmo" || com.gxbriel.soundo.backend.hitmo.HitmoProvider.isHitmoUrl(metadata.originalUrl) || com.gxbriel.soundo.backend.hitmo.HitmoProvider.isHitmoUrl(metadata.normalizedUrl)) {
            return@withContext com.gxbriel.soundo.backend.hitmo.HitmoProvider.downloadTrack(
                context = context,
                metadata = metadata,
                options = options,
            ) { progress ->
                if (isCancelledState) {
                    throw SoundCloudException(SoundCloudError.DownloadCancelled())
                }
                while (isPausedState && !isCancelledState) {
                    onProgress(progress.copy(phase = DownloadPhase.PAUSED, statusText = "Загрузка приостановлена"))
                    Thread.sleep(300)
                }
                onProgress(progress)
            }
        }

        SoundCloudProvider.downloadTrack(
            context = context,
            metadata = metadata,
            options = options,
            proxyUrl = proxyUrl,
            priority = priority,
        ) { progress ->
            if (isCancelledState) {
                throw SoundCloudException(SoundCloudError.DownloadCancelled())
            }
            while (isPausedState && !isCancelledState) {
                onProgress(progress.copy(phase = DownloadPhase.PAUSED, statusText = "Загрузка приостановлена"))
                Thread.sleep(300)
            }
            onProgress(progress)
        }
    }
}

