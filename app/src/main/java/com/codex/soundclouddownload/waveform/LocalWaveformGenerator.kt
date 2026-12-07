package com.gxbriel.soundo.waveform

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Process
import android.os.SystemClock
import com.gxbriel.soundo.backend.AppLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.max

/** Decodes local audio off the UI thread and retains only a small peak profile. */
internal object LocalWaveformGenerator {
    private const val TAG = "LocalWaveformGenerator"
    private const val DEFAULT_SAMPLE_RATE = 44_100
    private const val DEFAULT_CHANNEL_COUNT = 2
    private const val MAX_DURATION_US = 3L * 60L * 60L * 1_000_000L
    private const val MAX_DECODE_TIME_MS = 120_000L
    private const val PCM_24BIT_PACKED = 0x60000000
    private const val PCM_32BIT = 0x50000000

    private val decoderDispatcher: CoroutineDispatcher by lazy {
        Executors.newSingleThreadExecutor { runnable ->
            Thread({
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
                runnable.run()
            }, "SounDo-Waveform").apply { isDaemon = true }
        }.asCoroutineDispatcher()
    }

    suspend fun generate(
        context: Context,
        audioUri: Uri,
        fallbackDurationMs: Long,
        targetBars: Int,
    ): FloatArray? = withContext(decoderDispatcher) {
        val bars = targetBars.coerceIn(100, 180)
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        try {
            currentCoroutineContext().ensureActive()
            extractor.setDataSource(context, audioUri, null)
            val audioTrackIndex = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return@withContext null

            val inputFormat = extractor.getTrackFormat(audioTrackIndex)
            val mime = inputFormat.getString(MediaFormat.KEY_MIME) ?: return@withContext null
            val formatDurationUs = if (inputFormat.containsKey(MediaFormat.KEY_DURATION)) {
                runCatching { inputFormat.getLong(MediaFormat.KEY_DURATION) }.getOrDefault(0L)
            } else 0L
            val durationUs = formatDurationUs.takeIf { it > 0L }
                ?: fallbackDurationMs.takeIf { it > 0L }?.times(1_000L)
                ?: 0L
            if (durationUs <= 0L || durationUs > MAX_DURATION_US) return@withContext null

            extractor.selectTrack(audioTrackIndex)
            decoder = MediaCodec.createDecoderByType(mime)
            decoder.configure(inputFormat, null, null, 0)
            decoder.start()

            val result = FloatArray(bars)
            val info = MediaCodec.BufferInfo()
            val decodeStartedAtMs = SystemClock.elapsedRealtime()
            var inputEnded = false
            var outputEnded = false
            var sampleRate = inputFormat.intOrDefault(MediaFormat.KEY_SAMPLE_RATE, DEFAULT_SAMPLE_RATE)
            var channelCount = inputFormat.intOrDefault(MediaFormat.KEY_CHANNEL_COUNT, DEFAULT_CHANNEL_COUNT).coerceAtLeast(1)
            var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT

            while (!outputEnded) {
                currentCoroutineContext().ensureActive()
                if (SystemClock.elapsedRealtime() - decodeStartedAtMs > MAX_DECODE_TIME_MS) return@withContext null

                if (!inputEnded) {
                    val inputIndex = decoder.dequeueInputBuffer(DEQUEUE_TIMEOUT_US)
                    if (inputIndex >= 0) {
                        val inputBuffer = decoder.getInputBuffer(inputIndex)
                        if (inputBuffer == null) {
                            decoder.queueInputBuffer(inputIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputEnded = true
                        } else {
                            inputBuffer.clear()
                            val sampleSize = extractor.readSampleData(inputBuffer, 0)
                            if (sampleSize < 0) {
                                decoder.queueInputBuffer(inputIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputEnded = true
                            } else {
                                val presentationTimeUs = extractor.sampleTime.coerceAtLeast(0L)
                                decoder.queueInputBuffer(inputIndex, 0, sampleSize, presentationTimeUs, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                when (val outputIndex = decoder.dequeueOutputBuffer(info, DEQUEUE_TIMEOUT_US)) {
                    MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outputFormat = decoder.outputFormat
                        sampleRate = outputFormat.intOrDefault(MediaFormat.KEY_SAMPLE_RATE, sampleRate).coerceAtLeast(1)
                        channelCount = outputFormat.intOrDefault(MediaFormat.KEY_CHANNEL_COUNT, channelCount).coerceAtLeast(1)
                        pcmEncoding = outputFormat.intOrDefault(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                    }
                    else -> if (outputIndex >= 0) {
                        try {
                            if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                                decoder.getOutputBuffer(outputIndex)?.let { outputBuffer ->
                                    accumulatePeaks(
                                        outputBuffer = outputBuffer,
                                        offset = info.offset,
                                        size = info.size,
                                        presentationTimeUs = info.presentationTimeUs.coerceAtLeast(0L),
                                        durationUs = durationUs,
                                        sampleRate = sampleRate,
                                        channels = channelCount,
                                        pcmEncoding = pcmEncoding,
                                        peaks = result,
                                    )
                                }
                            }
                            outputEnded = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        } finally {
                            decoder.releaseOutputBuffer(outputIndex, false)
                        }
                    }
                }
            }

            val peakMax = result.maxOrNull() ?: return@withContext null
            if (peakMax > 0f) {
                for (i in result.indices) result[i] = (result[i] / peakMax).coerceIn(0f, 1f)
            }
            result
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            AppLogger.d(TAG, "Local waveform unavailable (${error.javaClass.simpleName})")
            null
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { extractor.release() }
        }
    }

    internal fun accumulatePeaks(
        outputBuffer: ByteBuffer,
        offset: Int,
        size: Int,
        presentationTimeUs: Long,
        durationUs: Long,
        sampleRate: Int,
        channels: Int,
        pcmEncoding: Int,
        peaks: FloatArray,
    ) {
        val bytesPerSample = when (pcmEncoding) {
            AudioFormat.ENCODING_PCM_8BIT -> 1
            PCM_24BIT_PACKED -> 3
            AudioFormat.ENCODING_PCM_FLOAT, PCM_32BIT -> 4
            else -> 2
        }
        val frameSize = bytesPerSample * channels
        if (frameSize <= 0 || size < frameSize) return

        val buffer = outputBuffer.duplicate().order(ByteOrder.nativeOrder())
        val end = (offset + size).coerceAtMost(buffer.capacity())
        val frameCount = (end - offset) / frameSize
        val safeSampleRate = sampleRate.coerceAtLeast(1)
        for (frame in 0 until frameCount) {
            val frameTimeUs = presentationTimeUs + frame.toLong() * 1_000_000L / safeSampleRate
            val bucket = ((frameTimeUs.coerceAtLeast(0L) * peaks.size) / durationUs)
                .toInt()
                .coerceIn(0, peaks.lastIndex)
            val frameOffset = offset + frame * frameSize
            var framePeak = 0f
            for (channel in 0 until channels) {
                framePeak = max(framePeak, readAbsoluteSample(buffer, frameOffset + channel * bytesPerSample, pcmEncoding))
            }
            if (framePeak > peaks[bucket]) peaks[bucket] = framePeak
        }
    }

    private fun readAbsoluteSample(buffer: ByteBuffer, offset: Int, pcmEncoding: Int): Float {
        val value = when (pcmEncoding) {
            AudioFormat.ENCODING_PCM_8BIT -> ((buffer.get(offset).toInt() and 0xFF) - 128) / 128f
            AudioFormat.ENCODING_PCM_FLOAT -> buffer.getFloat(offset)
            PCM_24BIT_PACKED -> {
                var sample = (buffer.get(offset).toInt() and 0xFF) or
                    ((buffer.get(offset + 1).toInt() and 0xFF) shl 8) or
                    ((buffer.get(offset + 2).toInt() and 0xFF) shl 16)
                if (sample and 0x800000 != 0) sample = sample or -0x1000000
                sample / 8_388_608f
            }
            PCM_32BIT -> (buffer.getInt(offset).toDouble() / 2_147_483_648.0).toFloat()
            else -> buffer.getShort(offset) / 32_768f
        }
        return if (value.isFinite()) abs(value).coerceAtMost(1f) else 0f
    }

    private fun MediaFormat.intOrDefault(key: String, default: Int): Int =
        if (containsKey(key)) runCatching { getInteger(key) }.getOrDefault(default) else default

    private const val DEQUEUE_TIMEOUT_US = 10_000L
}
