package com.gxbriel.soundo.backend

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.SystemClock
import androidx.annotation.Keep
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File

@Keep
data class CodecValidationResult(
    val actualMimeType: String?,
    val formatName: String,
    val bitrate: Long,
    val durationMs: Long,
    val isRealMp3: Boolean,
    val needsTranscoding: Boolean
)

@Keep
object AudioCodecInspector {
    private const val TAG = "AudioCodecInspector"

    fun inspectAudioFile(
        context: Context,
        file: File,
        shouldCancel: () -> Boolean = { false },
    ): CodecValidationResult = inspectAudio(file.extension, shouldCancel) { it.setDataSource(file.absolutePath) }

    /** Keeps synchronous MediaCodec inspection responsive to structured coroutine cancellation. */
    suspend fun inspectAudioFileCancellable(
        context: Context,
        file: File,
        shouldCancel: () -> Boolean = { false },
    ): CodecValidationResult {
        val job: Job? = currentCoroutineContext()[Job]
        val callerContext = currentCoroutineContext()
        callerContext.ensureActive()
        val inspection = inspectAudioFile(context, file) { isCancellationRequested(job, shouldCancel) }
        callerContext.ensureActive()
        return inspection
    }

    internal fun isCancellationRequested(job: Job?, shouldCancel: () -> Boolean): Boolean =
        shouldCancel() || job?.isActive == false

    fun inspectAudioUri(
        context: Context,
        uri: Uri,
        shouldCancel: () -> Boolean = { false },
    ): CodecValidationResult = inspectAudio("", shouldCancel) { it.setDataSource(context, uri, null) }

    private fun inspectAudio(
        extension: String,
        shouldCancel: () -> Boolean,
        setSource: (MediaExtractor) -> Unit,
    ): CodecValidationResult {
        val extractor = MediaExtractor()
        return try {
            setSource(extractor)
            var mimeType: String? = null
            var bitrate: Long = 0L
            var audioMime: String? = null

            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME)
                if (mime?.startsWith("audio/") == true) {
                    mimeType = mime
                    audioMime = mime
                    if (format.containsKey(MediaFormat.KEY_BIT_RATE)) {
                        bitrate = format.getInteger(MediaFormat.KEY_BIT_RATE).toLong()
                    }
                    break
                }
            }

            val formatName = when (mimeType) {
                "audio/mpeg" -> "MP3 (MPEG Audio)"
                "audio/mp4a-latm", "audio/mp4" -> "AAC / M4A"
                "audio/opus" -> "Opus Audio"
                "audio/vorbis" -> "Vorbis Audio"
                "audio/flac" -> "FLAC Lossless"
                else -> mimeType ?: "Unknown Format"
            }

            val isRealMp3 = mimeType == "audio/mpeg"
            val needsTranscoding = extension.equals("mp3", ignoreCase = true) && !isRealMp3
            val decodedDurationMs = audioMime?.let { decodeAudioToEnd(setSource, it, shouldCancel) } ?: 0L

            CodecValidationResult(
                actualMimeType = mimeType,
                formatName = formatName,
                bitrate = bitrate,
                durationMs = decodedDurationMs,
                isRealMp3 = isRealMp3,
                needsTranscoding = needsTranscoding
            )
        } catch (e: SoundCloudException) {
            if (e.error is SoundCloudError.DownloadCancelled) throw e
            AppLogger.e(TAG, "MediaExtractor inspection failed: ${e.javaClass.simpleName}")
            CodecValidationResult(null, "Unknown", 0, 0, false, false)
        } catch (e: Exception) {
            AppLogger.e(TAG, "MediaExtractor inspection failed: ${e.javaClass.simpleName}")
            CodecValidationResult(
                actualMimeType = null,
                formatName = "Unknown",
                bitrate = 0,
                durationMs = 0,
                isRealMp3 = false,
                needsTranscoding = false
            )
        } finally {
            extractor.release()
        }
    }

    /** Decode every compressed sample to EOS; container duration headers alone can outlive truncated data. */
    private fun decodeAudioToEnd(
        setSource: (MediaExtractor) -> Unit,
        expectedMime: String,
        shouldCancel: () -> Boolean,
    ): Long? {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        try {
            setSource(extractor)
            val trackIndex = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME) == expectedMime
            } ?: return null
            val inputFormat = extractor.getTrackFormat(trackIndex)
            val declaredDurationUs = if (inputFormat.containsKey(MediaFormat.KEY_DURATION)) {
                inputFormat.getLong(MediaFormat.KEY_DURATION)
            } else {
                0L
            }
            extractor.selectTrack(trackIndex)
            decoder = MediaCodec.createDecoderByType(expectedMime)
            decoder.configure(inputFormat, null, null, 0)
            decoder.start()

            var inputEnded = false
            var outputEnded = false
            var sampleRate = 0
            var channelCount = 0
            var bytesPerSample = 2
            var decodedDurationUs = 0L
            var maxSeenSampleTimeUs = 0L
            val info = MediaCodec.BufferInfo()
            val startMs = SystemClock.elapsedRealtime()
            val decodeDeadlineMs = startMs + 20_000L
            val isLongStream = declaredDurationUs > 15L * 60L * 1_000_000L

            while (!outputEnded) {
                if (shouldCancel()) throw SoundCloudException(SoundCloudError.DownloadCancelled())

                // For long mixes/streams (>15 min) or slow devices, once real PCM frames have been
                // verified, fast-scan remaining compressed packets to EOS so valid 1-2h files do not
                // time out and get deleted.
                val nowMs = SystemClock.elapsedRealtime()
                if ((isLongStream && decodedDurationUs >= 5_000_000L) ||
                    (nowMs >= decodeDeadlineMs && decodedDurationUs > 0L)
                ) {
                    while (!inputEnded) {
                        if (shouldCancel()) throw SoundCloudException(SoundCloudError.DownloadCancelled())
                        val sampleTimeUs = extractor.sampleTime
                        if (sampleTimeUs > maxSeenSampleTimeUs) {
                            maxSeenSampleTimeUs = sampleTimeUs
                        }
                        if (!extractor.advance()) {
                            inputEnded = true
                            outputEnded = true
                        }
                    }
                    break
                }

                if (nowMs >= startMs + 120_000L) break

                if (!inputEnded) {
                    // Feed available input without waiting for output buffers to be released.
                    val inputIndex = decoder.dequeueInputBuffer(0L)
                    if (inputIndex >= 0) {
                        val inputBuffer = decoder.getInputBuffer(inputIndex) ?: return null
                        inputBuffer.clear()
                        val sampleSize = extractor.readSampleData(inputBuffer, 0)
                        if (sampleSize < 0) {
                            decoder.queueInputBuffer(inputIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputEnded = true
                        } else {
                            val sampleTimeUs = extractor.sampleTime
                            if (sampleTimeUs > maxSeenSampleTimeUs) {
                                maxSeenSampleTimeUs = sampleTimeUs
                            }
                            decoder.queueInputBuffer(inputIndex, 0, sampleSize, sampleTimeUs, 0)
                            extractor.advance()
                        }
                    }
                }

                // Wait briefly for codec progress without adding 10 ms per compressed packet.
                when (val outputIndex = decoder.dequeueOutputBuffer(info, 1_000L)) {
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outputFormat = decoder.outputFormat
                        sampleRate = outputFormat.integerOrNull(MediaFormat.KEY_SAMPLE_RATE) ?: sampleRate
                        channelCount = outputFormat.integerOrNull(MediaFormat.KEY_CHANNEL_COUNT) ?: channelCount
                        val pcmEncoding = outputFormat.integerOrNull(MediaFormat.KEY_PCM_ENCODING) ?: 2
                        bytesPerSample = when (pcmEncoding) {
                            3 -> 1 // ENCODING_PCM_8BIT
                            4, 22 -> 4 // ENCODING_PCM_FLOAT / ENCODING_PCM_32BIT
                            21 -> 3 // ENCODING_PCM_24BIT_PACKED
                            else -> 2 // ENCODING_PCM_16BIT
                        }
                    }
                    MediaCodec.INFO_TRY_AGAIN_LATER, MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED -> Unit
                    else -> if (outputIndex >= 0) {
                        if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                            val bytesPerFrame = channelCount * bytesPerSample
                            if (sampleRate <= 0 || bytesPerFrame <= 0) return null
                            val frames = info.size / bytesPerFrame
                            decodedDurationUs += frames.toLong() * 1_000_000L / sampleRate
                        }
                        outputEnded = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        decoder.releaseOutputBuffer(outputIndex, false)
                    }
                }
            }
            val effectiveDurationUs = maxOf(decodedDurationUs, maxSeenSampleTimeUs)
            if (!outputEnded || effectiveDurationUs <= 0L) return null
            return effectiveDurationUs / 1000L
        } catch (e: SoundCloudException) {
            if (e.error is SoundCloudError.DownloadCancelled) throw e
            AppLogger.w(TAG, "Full audio decode validation failed: ${e.javaClass.simpleName}")
            return null
        } catch (e: Exception) {
            AppLogger.w(TAG, "Full audio decode validation failed: ${e.javaClass.simpleName}")
            return null
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun MediaFormat.integerOrNull(key: String): Int? =
        if (containsKey(key)) runCatching { getInteger(key) }.getOrNull() else null

    fun isSuspiciouslyShort(
        actualDurationMs: Long,
        expectedDurationMs: Long,
        fileSizeBytes: Long = 0L
    ): Boolean {
        // Size cannot prove completeness: a high-bitrate preview can exceed 500 KB.
        return DownloadIntegrity.isTooShort(actualDurationMs, expectedDurationMs)
    }

    fun requireCompleteAudio(inspection: CodecValidationResult, expectedDurationMs: Long, fileSizeBytes: Long) {
        val failure = DownloadIntegrity.failure(inspection.actualMimeType, inspection.durationMs, expectedDurationMs, fileSizeBytes)
        if (failure != null) {
            throw SoundCloudException(SoundCloudError.Extraction(failure))
        }
    }
}
