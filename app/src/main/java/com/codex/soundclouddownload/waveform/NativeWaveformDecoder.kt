package com.gxbriel.soundo.waveform

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import com.gxbriel.soundo.BuildConfig
import java.util.function.BooleanSupplier
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive

/** Experimental C/JNI MP3 waveform decoder backed by dr_mp3 (MIT-0 / Public Domain). */
internal object NativeWaveformDecoder {
    private const val TAG = "NativeWaveformDecoder"
    private const val MAX_NATIVE_MS = 120_000L

    // Keep the new decoder in the isolated benchmark and debug variants until parity,
    // cancellation, release ABI/alignment and performance are demonstrated on Android.
    private val enabled: Boolean
        get() = BuildConfig.DEBUG || BuildConfig.BUILD_TYPE == "benchmark"

    private val loaded: Boolean by lazy {
        runCatching {
            System.loadLibrary("soundo_waveform")
            true
        }.getOrElse { false }
    }

    @JvmStatic
    private external fun decodeMp3Fd(
        fd: Int,
        fallbackDurationMs: Long,
        shouldStop: BooleanSupplier,
        outPeaks: FloatArray,
        outSumSq: DoubleArray,
        outSampleCounts: LongArray,
    ): Long

    suspend fun tryDecodeMp3(
        context: Context,
        audioUri: Uri,
        fallbackDurationMs: Long,
    ): WaveformRawProfile? {
        if (!enabled || !loaded) return null
        val coroutine = currentCoroutineContext()
        coroutine.ensureActive()
        val startMs = SystemClock.elapsedRealtime()
        val shouldStop = BooleanSupplier {
            !coroutine.isActive || SystemClock.elapsedRealtime() - startMs >= MAX_NATIVE_MS
        }
        // Only accept a whole seekable file, not a provider's subsection or pipe.
        // Other inputs keep the existing MediaExtractor/MediaCodec path.
        val asset = runCatching { context.contentResolver.openAssetFileDescriptor(audioUri, "r") }.getOrNull()
            ?: return null
        return asset.use { descriptor ->
            coroutine.ensureActive()
            val fd = descriptor.parcelFileDescriptor
            val statSize = fd.statSize
            if (descriptor.startOffset != 0L || statSize <= 0L ||
                (descriptor.declaredLength >= 0L && descriptor.declaredLength != statSize) ||
                shouldStop.asBoolean
            ) return@use null
            val peaks = FloatArray(WaveformPcmAccumulator.CANONICAL_BUCKETS)
            val sumSq = DoubleArray(WaveformPcmAccumulator.CANONICAL_BUCKETS)
            val sampleCounts = LongArray(WaveformPcmAccumulator.CANONICAL_BUCKETS)
            val durationMs = runCatching {
                decodeMp3Fd(
                    fd = fd.fd,
                    fallbackDurationMs = fallbackDurationMs,
                    shouldStop = shouldStop,
                    outPeaks = peaks,
                    outSumSq = sumSq,
                    outSampleCounts = sampleCounts,
                )
            }.getOrDefault(-1L)
            // JNI is synchronous; its callbacks observe the Job on this worker.
            // Never swallow cancellation or publish a result for a cancelled track.
            coroutine.ensureActive()
            if (durationMs <= 0L || shouldStop.asBoolean) {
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
