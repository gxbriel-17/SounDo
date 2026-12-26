package com.gxbriel.soundo.backend

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

object SoundCloudDownloadEngine {
    private const val TAG = "SCDownloadEngine"

    private data class Control(val paused: Boolean = false, val cancelled: Boolean = false)
    private val control = MutableStateFlow(Control())
    private val controlMonitor = Object()

    private fun updateControl(value: Control) = synchronized(controlMonitor) {
        control.value = value
        controlMonitor.notifyAll()
    }

    internal fun resetControl() = updateControl(Control())

    fun pauseDownload() {
        synchronized(controlMonitor) {
            if (!control.value.cancelled) updateControl(Control(paused = true))
        }
        AppLogger.i(TAG, "Download pause requested")
    }

    fun resumeDownload() {
        synchronized(controlMonitor) {
            if (!control.value.cancelled) updateControl(Control())
        }
        AppLogger.i(TAG, "Download resume requested")
    }

    fun cancelDownload() {
        updateControl(Control(cancelled = true))
        AppLogger.i(TAG, "Download cancel requested")
        RutubeProvider.cancelDownload()
    }

    fun isPaused(): Boolean = control.value.paused
    fun isCancelled(): Boolean = control.value.cancelled

    internal suspend fun awaitRetryAllowed() {
        val state = control.first { !it.paused || it.cancelled }
        if (state.cancelled) throw CancellationException("Download cancelled")
    }

    suspend fun executeDownload(
        context: Context,
        metadata: SoundCloudMetadata,
        options: DownloadRequestOptions = DownloadRequestOptions(),
        proxyUrl: String? = null,
        priority: SoundCloudRequestPriority = SoundCloudRequestPriority.INTERACTIVE,
        retryAttempts: Int = 3,
        preserveControlState: Boolean = false,
        onProgress: (DownloadProgress) -> Unit
    ): DownloadResult = withContext(Dispatchers.IO) {
        if (!preserveControlState) resetControl()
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
        if (isCancelled()) throw SoundCloudException(SoundCloudError.DownloadCancelled())
        if (isPaused()) {
            onProgress(progress.copy(phase = DownloadPhase.PAUSED, statusText = "Загрузка приостановлена"))
            synchronized(controlMonitor) {
                try {
                    while (isPaused() && !isCancelled()) controlMonitor.wait()
                } catch (interrupted: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw CancellationException("Download interrupted")
                }
            }
        }
        if (isCancelled()) throw SoundCloudException(SoundCloudError.DownloadCancelled())
        onProgress(progress)
    }
}

