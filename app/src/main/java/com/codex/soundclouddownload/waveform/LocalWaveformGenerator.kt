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

/** Decodes local audio off the UI thread and retains only a small peak profile. */
internal object LocalWaveformGenerator {
    private const val TAG = "LocalWaveformGenerator"
    private const val DEFAULT_SAMPLE_RATE = 44_100
    private const val DEFAULT_CHANNEL_COUNT = 2
    private const val MAX_DURATION_US = 3L * 60L * 60L * 1_000_000L
    private const val MAX_DECODE_TIME_MS = 120_000L
    // Standard Android AudioFormat constants (available in API 31+ SDK, kept numeric for minSdk 24 parity)
    private const val PCM_24BIT_PACKED = 21 // AudioFormat.ENCODING_PCM_24BIT_PACKED
    private const val PCM_32BIT = 22 // AudioFormat.ENCODING_PCM_32BIT

    private val decoderDispatcher: CoroutineDispatcher by lazy {
        Executors.newSingleThreadExecutor { runnable ->
            Thread({
                Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT + Process.THREAD_PRIORITY_LESS_FAVORABLE)
                runnable.run()
            }, "SounDo-Waveform").apply { isDaemon = true }
        }.asCoroutineDispatcher()
    }

    suspend fun generate(
        context: Context,
        audioUri: Uri,
        fallbackDurationMs: Long,
        targetBars: Int = WaveformPcmAccumulator.DISPLAY_BARS,
    ): FloatArray? = generateProfile(context, audioUri, fallbackDurationMs)
        ?.toDisplayPeaks(targetBars.coerceIn(24, 256))

    suspend fun generateProfile(
        context: Context,
        audioUri: Uri,
        fallbackDurationMs: Long,
    ): WaveformRawProfile? = withContext(decoderDispatcher) {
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
            // Fragmented containers can report only the first fragment's duration.
            val durationUs = maxOf(formatDurationUs, fallbackDurationMs.coerceAtLeast(0L) * 1_000L)
            if (durationUs <= 0L || durationUs > MAX_DURATION_US) return@withContext null

            val deadlineMs = SystemClock.elapsedRealtime() + MAX_DECODE_TIME_MS

            if (mime.equals("audio/mpeg", ignoreCase = true)) {
                NativeWaveformDecoder.tryDecodeMp3(context, audioUri, durationUs / 1_000L)?.let {
                    return@withContext it
                }
            }
            if (SystemClock.elapsedRealtime() >= deadlineMs) return@withContext null
            FfmpegWaveformDecoder.tryDecode(context, audioUri, durationUs)?.let {
                return@withContext it
            }
            if (SystemClock.elapsedRealtime() >= deadlineMs) return@withContext null

            extractor.selectTrack(audioTrackIndex)
            // Fragmented containers can have an incomplete seek index as well as
            // an incorrect duration. Walk audio sample timestamps without decoding.
            var lastSampleUs = -1L
            var sampleCount = 0
            while (extractor.sampleTrackIndex >= 0) {
                val time = extractor.sampleTime
                if (time < 0L) break
                lastSampleUs = maxOf(lastSampleUs, time)
                if (lastSampleUs > MAX_DURATION_US || SystemClock.elapsedRealtime() >= deadlineMs) {
                    return@withContext null
                }
                if (++sampleCount % 256 == 0) currentCoroutineContext().ensureActive()
                if (!extractor.advance()) break
            }
            extractor.seekTo(0L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            val decodeDurationUs = waveformDecodeDurationUs(durationUs, lastSampleUs)
            if (decodeDurationUs > MAX_DURATION_US) return@withContext null
            decoder = MediaCodec.createDecoderByType(mime)
            decoder.configure(inputFormat, null, null, 0)
            decoder.start()

            val totalStartedAtMs = SystemClock.elapsedRealtime()
            val accumulator = WaveformPcmAccumulator(decodeDurationUs, WaveformPcmAccumulator.CANONICAL_BUCKETS)
            val info = MediaCodec.BufferInfo()
            val decodeStartedAtMs = SystemClock.elapsedRealtime()
            val setupMs = decodeStartedAtMs - totalStartedAtMs
            var inputEnded = false
            var outputEnded = false
            var maxOutputPtsUs = 0L
            var sampleRate = inputFormat.intOrDefault(MediaFormat.KEY_SAMPLE_RATE, DEFAULT_SAMPLE_RATE)
            var channelCount = inputFormat.intOrDefault(MediaFormat.KEY_CHANNEL_COUNT, DEFAULT_CHANNEL_COUNT).coerceAtLeast(1)
            var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT
            var inputBuffersFed = 0
            var outputBuffersDrained = 0
            var tryAgainCount = 0
            var pcmAccumNs = 0L

            while (!outputEnded) {
                currentCoroutineContext().ensureActive()
                if (SystemClock.elapsedRealtime() >= deadlineMs) return@withContext null

                var fedInput = false
                while (!inputEnded) {
                    val inputIndex = decoder.dequeueInputBuffer(0L)
                    if (inputIndex < 0) break
                    fedInput = true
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
                            inputBuffersFed++
                        }
                    }
                }

                var drainedAny = false
                while (!outputEnded) {
                    val waitUs = if (fedInput || drainedAny) 0L else DEQUEUE_TIMEOUT_US
                    when (val outputIndex = decoder.dequeueOutputBuffer(info, waitUs)) {
                        MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!fedInput && !drainedAny) tryAgainCount++
                            break
                        }
                        MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            drainedAny = true
                            val outputFormat = decoder.outputFormat
                            sampleRate = outputFormat.intOrDefault(MediaFormat.KEY_SAMPLE_RATE, sampleRate).coerceAtLeast(1)
                            channelCount = outputFormat.intOrDefault(MediaFormat.KEY_CHANNEL_COUNT, channelCount).coerceAtLeast(1)
                            pcmEncoding = outputFormat.intOrDefault(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                        }
                        else -> if (outputIndex >= 0) {
                            drainedAny = true
                            try {
                                if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                                    maxOutputPtsUs = maxOf(maxOutputPtsUs, info.presentationTimeUs)
                                    decoder.getOutputBuffer(outputIndex)?.let { outputBuffer ->
                                        val accumStartNs = System.nanoTime()
                                        outputBuffer.position(info.offset)
                                        outputBuffer.limit(info.offset + info.size)
                                        accumulator.processBuffer(
                                            buffer = outputBuffer,
                                            byteCount = info.size,
                                            ptsUs = info.presentationTimeUs.coerceAtLeast(0L),
                                            sampleRate = sampleRate,
                                            channelCount = channelCount,
                                            pcmEncoding = pcmEncoding,
                                        )
                                        pcmAccumNs += System.nanoTime() - accumStartNs
                                    }
                                }
                                outputBuffersDrained++
                                outputEnded = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                            } finally {
                                decoder.releaseOutputBuffer(outputIndex, false)
                            }
                        } else {
                            break
                        }
                    }
                }
            }

            if (!outputEnded || maxOutputPtsUs > decodeDurationUs + WaveformDecodeCoverage.toleranceUs(decodeDurationUs) || !WaveformDecodeCoverage.isComplete(
                    decodeDurationUs, accumulator.validFrameCount, sampleRate,
                ) || accumulator.maxCoveredPtsUs + 1_000_000L / sampleRate <
                decodeDurationUs - WaveformDecodeCoverage.toleranceUs(decodeDurationUs)
            ) {
                if (com.gxbriel.soundo.BuildConfig.DEBUG) {
                    android.util.Log.w(TAG, "Incomplete profile: expectedUs=$decodeDurationUs formatUs=$formatDurationUs " +
                        "frames=${accumulator.validFrameCount} rate=$sampleRate coveredUs=${accumulator.maxCoveredPtsUs} " +
                        "lastPtsUs=$maxOutputPtsUs ended=$outputEnded")
                }
                return@withContext null
            }
            val profile = accumulator.toProfile((decodeDurationUs / 1_000L).coerceAtLeast(1L))
            val totalDecodeMs = SystemClock.elapsedRealtime() - decodeStartedAtMs
            android.util.Log.i(
                TAG,
                "Decoded waveform: durMs=${decodeDurationUs / 1000}, setupMs=$setupMs, decodeMs=$totalDecodeMs, " +
                    "pcmMs=${pcmAccumNs / 1_000_000}, in=$inputBuffersFed, out=$outputBuffersDrained, " +
                    "tryAgain=$tryAgainCount, sr=$sampleRate, ch=$channelCount, enc=$pcmEncoding",
            )
            profile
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
        if (durationUs <= 0L || peaks.isEmpty() || channels <= 0) return
        val bytesPerSample = when (pcmEncoding) {
            AudioFormat.ENCODING_PCM_8BIT -> 1
            AudioFormat.ENCODING_PCM_16BIT -> 2
            PCM_24BIT_PACKED -> 3
            AudioFormat.ENCODING_PCM_FLOAT, PCM_32BIT -> 4
            else -> return // Do not misinterpret unknown PCM encodings as 16-bit
        }
        val frameSize = bytesPerSample * channels
        if (frameSize <= 0 || size < frameSize) return

        val buffer = outputBuffer.duplicate().order(ByteOrder.nativeOrder())
        val end = (offset + size).coerceAtMost(buffer.capacity())
        val frameCount = (end - offset) / frameSize
        if (frameCount <= 0) return

        val safeSampleRate = sampleRate.coerceAtLeast(1)
        val usPerFrame = 1_000_000.0 / safeSampleRate
        val bucketCount = peaks.size
        val startUs = presentationTimeUs.coerceAtLeast(0L).toDouble()
        val bucketsPerUs = bucketCount.toDouble() / durationUs.toDouble()

        var frame = 0
        while (frame < frameCount) {
            val bucket = ((startUs + frame * usPerFrame) * bucketsPerUs).toInt().coerceIn(0, bucketCount - 1)
            val nextBucketStartUs = (bucket + 1) / bucketsPerUs
            val nextBucketFrame = ((nextBucketStartUs - startUs) / usPerFrame).toInt()
                .coerceIn(frame + 1, frameCount)

            var bucketPeak = peaks[bucket]
            val startPos = offset + frame * frameSize
            val endPos = offset + nextBucketFrame * frameSize
            when (pcmEncoding) {
                AudioFormat.ENCODING_PCM_16BIT -> {
                    var pos = startPos
                    while (pos < endPos) {
                        val s = abs(buffer.getShort(pos) / 32_768f)
                        if (s > bucketPeak) bucketPeak = s
                        pos += 2
                    }
                }
                AudioFormat.ENCODING_PCM_8BIT -> {
                    var pos = startPos
                    while (pos < endPos) {
                        val s = abs(((buffer.get(pos).toInt() and 0xFF) - 128) / 128f)
                        if (s > bucketPeak) bucketPeak = s
                        pos += 1
                    }
                }
                AudioFormat.ENCODING_PCM_FLOAT -> {
                    var pos = startPos
                    while (pos < endPos) {
                        val v = buffer.getFloat(pos)
                        if (v.isFinite()) {
                            val s = abs(v)
                            if (s > bucketPeak) bucketPeak = s
                        }
                        pos += 4
                    }
                }
                PCM_24BIT_PACKED -> {
                    var pos = startPos
                    while (pos < endPos) {
                        var sample = (buffer.get(pos).toInt() and 0xFF) or
                            ((buffer.get(pos + 1).toInt() and 0xFF) shl 8) or
                            ((buffer.get(pos + 2).toInt() and 0xFF) shl 16)
                        if (sample and 0x800000 != 0) sample = sample or -0x1000000
                        val s = abs(sample / 8_388_608f)
                        if (s > bucketPeak) bucketPeak = s
                        pos += 3
                    }
                }
                PCM_32BIT -> {
                    var pos = startPos
                    while (pos < endPos) {
                        val s = abs((buffer.getInt(pos).toDouble() / 2_147_483_648.0).toFloat())
                        if (s > bucketPeak) bucketPeak = s
                        pos += 4
                    }
                }
            }
            peaks[bucket] = bucketPeak.coerceAtMost(1f)
            frame = nextBucketFrame
        }
    }

    private fun MediaFormat.intOrDefault(key: String, default: Int): Int =
        if (containsKey(key)) runCatching { getInteger(key) }.getOrDefault(default) else default

    private const val DEQUEUE_TIMEOUT_US = 2_000L
}
