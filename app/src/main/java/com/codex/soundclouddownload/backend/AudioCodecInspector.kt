package com.gxbriel.soundo.backend

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.File

data class CodecValidationResult(
    val actualMimeType: String?,
    val formatName: String,
    val bitrate: Long,
    val durationMs: Long,
    val isRealMp3: Boolean,
    val needsTranscoding: Boolean
)

object AudioCodecInspector {
    private const val TAG = "AudioCodecInspector"

    fun inspectAudioFile(context: Context, file: File): CodecValidationResult =
        inspectAudio(file.extension) { it.setDataSource(file.absolutePath) }

    fun inspectAudioUri(context: Context, uri: Uri): CodecValidationResult =
        inspectAudio("") { it.setDataSource(context, uri, null) }

    private fun inspectAudio(extension: String, setSource: (MediaExtractor) -> Unit): CodecValidationResult {
        val extractor = MediaExtractor()
        return try {
            setSource(extractor)
            var mimeType: String? = null
            var durationUs: Long = 0L
            var bitrate: Long = 0L

            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME)
                if (mime?.startsWith("audio/") == true) {
                    mimeType = mime
                    if (format.containsKey(MediaFormat.KEY_DURATION)) {
                        durationUs = format.getLong(MediaFormat.KEY_DURATION)
                    }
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

            CodecValidationResult(
                actualMimeType = mimeType,
                formatName = formatName,
                bitrate = bitrate,
                durationMs = durationUs / 1000,
                isRealMp3 = isRealMp3,
                needsTranscoding = needsTranscoding
            )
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
