package com.gxbriel.soundo.backend

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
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

    internal suspend fun awaitRetryAllowed() {
        while (isPausedState && !isCancelledState) delay(300)
        if (isCancelledState) throw CancellationException("Download cancelled")
    }

    suspend fun executeDownload(
        context: Context,
        metadata: SoundCloudMetadata,
        options: DownloadRequestOptions = DownloadRequestOptions(),
        proxyUrl: String? = null,
        priority: SoundCloudRequestPriority = SoundCloudRequestPriority.INTERACTIVE,
        retryAttempts: Int = 3,
        onProgress: (DownloadProgress) -> Unit
    ): DownloadResult = withContext(Dispatchers.IO) {
        isPausedState = false
        isCancelledState = false
        AppLogger.i(TAG, "Executing music download for '${metadata.title}' (source=${metadata.sourceName})")

        DownloadRetryExecutor.execute(
            attempts = retryAttempts,
            beforeAttempt = { awaitRetryAllowed() },
            onRetry = { attempt, delayMs, failure ->
                AppLogger.w(
                    TAG,
                    "DOWNLOAD_RETRY attempt=$attempt delayMs=$delayMs trackId=${DownloadDiagnostics.safeLabel(metadata.id)} " +
                        "failure=${DownloadDiagnostics.failureSummary(failure)}",
                )
            },
        ) {
            when {
                metadata.sourceName == "RuTube" || metadata.id.startsWith("rutube_") ||
                    RutubeProvider.isRutubeUrl(metadata.originalUrl) || metadata.originalUrl.contains("rutube.ru", ignoreCase = true) ->
                    RutubeProvider.downloadTrack(
                        context = context,
                        metadata = metadata,
                        options = options,
                    ) { progress -> emitProgress(progress, onProgress) }

                metadata.sourceName == "Hitmo" ||
                    com.gxbriel.soundo.backend.hitmo.HitmoProvider.isHitmoUrl(metadata.originalUrl) ||
                    com.gxbriel.soundo.backend.hitmo.HitmoProvider.isHitmoUrl(metadata.normalizedUrl) ->
                    com.gxbriel.soundo.backend.hitmo.HitmoProvider.downloadTrack(
                        context = context,
                        metadata = metadata,
                        options = options,
                    ) { progress -> emitProgress(progress, onProgress) }

                metadata.sourceName == "Muzofond" ||
                    com.gxbriel.soundo.backend.muzofond.MuzofondProvider.isMuzofondUrl(metadata.originalUrl) ||
                    com.gxbriel.soundo.backend.muzofond.MuzofondProvider.isMuzofondUrl(metadata.normalizedUrl) ->
                    com.gxbriel.soundo.backend.muzofond.MuzofondProvider.downloadTrack(
                        context = context,
                        metadata = metadata,
                        options = options,
                    ) { progress -> emitProgress(progress, onProgress) }

                metadata.sourceName == "Lmusic" ||
                    com.gxbriel.soundo.backend.lmusic.LmusicProvider.isLmusicUrl(metadata.originalUrl) ||
                    com.gxbriel.soundo.backend.lmusic.LmusicProvider.isLmusicUrl(metadata.normalizedUrl) ->
                    com.gxbriel.soundo.backend.lmusic.LmusicProvider.downloadTrack(
                        context = context,
                        metadata = metadata,
                        options = options,
                    ) { progress -> emitProgress(progress, onProgress) }

                metadata.sourceName == "Zvyki" ||
                    com.gxbriel.soundo.backend.zvyki.ZvykiProvider.isZvykiUrl(metadata.originalUrl) ||
                    com.gxbriel.soundo.backend.zvyki.ZvykiProvider.isZvykiUrl(metadata.normalizedUrl) ->
                    com.gxbriel.soundo.backend.zvyki.ZvykiProvider.downloadTrack(
                        context = context,
                        metadata = metadata,
                        options = options,
                    ) { progress -> emitProgress(progress, onProgress) }

                else -> SoundCloudProvider.downloadTrack(
                    context = context,
                    metadata = metadata,
                    options = options,
                    proxyUrl = proxyUrl,
                    priority = priority,
                ) { progress -> emitProgress(progress, onProgress) }
            }
        }
    }

    private fun emitProgress(progress: DownloadProgress, onProgress: (DownloadProgress) -> Unit) {
        if (isCancelledState) throw SoundCloudException(SoundCloudError.DownloadCancelled())
        while (isPausedState && !isCancelledState) {
            onProgress(progress.copy(phase = DownloadPhase.PAUSED, statusText = "Загрузка приостановлена"))
            Thread.sleep(300)
        }
        if (isCancelledState) throw SoundCloudException(SoundCloudError.DownloadCancelled())
        onProgress(progress)
    }
}

