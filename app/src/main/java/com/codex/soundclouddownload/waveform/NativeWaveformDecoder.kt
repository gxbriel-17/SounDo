package com.gxbriel.soundo.waveform

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/** Fast C/JNI MP3 waveform decoder backed by dr_mp3 (MIT-0 / Public Domain). */
internal object NativeWaveformDecoder {
    private const val TAG = "NativeWaveformDecoder"

    private val loaded: Boolean by lazy {
        runCatching {
            System.loadLibrary("soundo_waveform")
            true
        }.getOrElse { false }
    }

    @JvmStatic
    private external fun decodeMp3Fd(
        fd: Int,
        cancelled: AtomicBoolean,
        fallbackDurationMs: Long,
        outPeaks: FloatArray,
        outSumSq: DoubleArray,
        outSampleCounts: LongArray,
    ): Long

    suspend fun tryDecodeMp3(
        context: Context,
        audioUri: Uri,
        fallbackDurationMs: Long,
    ): WaveformRawProfile? = withTimeoutOrNull(120_000L) {
        suspendCancellableCoroutine { continuation ->
            val cancelled = AtomicBoolean(false)
            continuation.invokeOnCancellation { cancelled.set(true) }
            Thread({
                val result = runCatching {
                    if (cancelled.get()) null else decodeMp3(context, audioUri, fallbackDurationMs, cancelled)
                }.getOrNull()
                continuation.resume(result)
            }, "SounDo-NativeWaveform").apply { isDaemon = true; start() }
        }
    }

    private fun decodeMp3(
        context: Context,
        audioUri: Uri,
        fallbackDurationMs: Long,
        cancelled: AtomicBoolean,
    ): WaveformRawProfile? {
        if (!loaded || cancelled.get()) return null
        val startMs = SystemClock.elapsedRealtime()
        val pfd = runCatching { context.contentResolver.openFileDescriptor(audioUri, "r") }.getOrNull()
            ?: return null
        return pfd.use { descriptor ->
            val peaks = FloatArray(WaveformPcmAccumulator.CANONICAL_BUCKETS)
            val sumSq = DoubleArray(WaveformPcmAccumulator.CANONICAL_BUCKETS)
            val sampleCounts = LongArray(WaveformPcmAccumulator.CANONICAL_BUCKETS)
            val durationMs = runCatching {
                decodeMp3Fd(
                    fd = descriptor.fd,
                    cancelled = cancelled,
                    fallbackDurationMs = fallbackDurationMs,
                    outPeaks = peaks,
                    outSumSq = sumSq,
                    outSampleCounts = sampleCounts,
                )
            }.getOrDefault(-1L)
            if (durationMs <= 0L || (fallbackDurationMs > 0L &&
                    !WaveformDecodeCoverage.isComplete(fallbackDurationMs * 1_000L, durationMs, 1_000))
            ) {
                null
            } else {
                val elapsedMs = SystemClock.elapsedRealtime() - startMs
                Log.i(TAG, "Native MP3 decoded: durMs=$durationMs, elapsedMs=$elapsedMs")
                WaveformRawProfile(
                    durationMs = durationMs,
                    peaks = peaks,
                    sumSq = sumSq,
                    sampleCounts = sampleCounts,
                )
            }
        }
    }
}
