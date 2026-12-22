package com.gxbriel.soundo.waveform

import android.content.Context
import android.media.AudioFormat
import android.net.Uri
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Fast local waveform decoder leveraging the already-bundled yt-dlp FFmpeg binary
 * for non-MP3 formats (M4A/AAC/Opus/FLAC/OGG) to avoid slow MediaCodec IPC.
 */
internal object FfmpegWaveformDecoder {
    private const val TAG = "FfmpegWaveformDecoder"
    private const val SAMPLE_RATE = 11_025
    // Preserve stereo energy when the channels have opposite polarity.
    private const val CHANNELS = 2
    private const val FRAME_BYTES = 2 * CHANNELS

    private const val DECODE_TIMEOUT_MS = 120_000L

    suspend fun tryDecode(
        context: Context,
        audioUri: Uri,
        durationUs: Long,
    ): WaveformRawProfile? = withTimeoutOrNull(DECODE_TIMEOUT_MS) {
        suspendCancellableCoroutine { continuation ->
            val cancelled = AtomicBoolean(false)
            val running = AtomicReference<Process?>(null)
            val input = AtomicReference<InputStream?>(null)
            continuation.invokeOnCancellation {
                cancelled.set(true)
                // Process cleanup can block. Keep it off the cancelling thread.
                Thread({
                    running.get()?.let(::stopProcess)
                    runCatching { input.getAndSet(null)?.close() }
                }, "SounDo-FFmpeg-stop").apply { isDaemon = true; start() }
            }
            Thread({
                val result = runCatching { decodeBlocking(context, audioUri, durationUs, cancelled, running, input) }.getOrNull()
                continuation.resume(result)
            }, "SounDo-FFmpeg").apply { isDaemon = true; start() }
        }
    }

    private fun decodeBlocking(
        context: Context,
        audioUri: Uri,
        durationUs: Long,
        cancelled: AtomicBoolean,
        running: AtomicReference<Process?>,
        input: AtomicReference<InputStream?>,
    ): WaveformRawProfile? {
        if (durationUs <= 0L) return null
        val ffmpegBin = File(context.applicationInfo.nativeLibraryDir, "libffmpeg.so")
        val ffmpegLibDir = File(context.noBackupFilesDir, "youtubedl-android/packages/ffmpeg/usr/lib")
        val pythonLibDir = File(context.noBackupFilesDir, "youtubedl-android/packages/python/usr/lib")
        if (!ffmpegBin.exists() || !ffmpegLibDir.exists()) {
            Log.w(TAG, "FFmpeg missing: bin=${ffmpegBin.exists()}, lib=${ffmpegLibDir.exists()}")
            return null
        }

        val directFile = resolveReadableFile(context, audioUri)
        val inputArg = directFile?.absolutePath ?: "pipe:0"
        val startMs = SystemClock.elapsedRealtime()

        val pb = ProcessBuilder(
            ffmpegBin.absolutePath,
            "-v", "error",
            "-threads", "2",
            "-i", inputArg,
            "-vn",
            "-ac", CHANNELS.toString(),
            "-ar", SAMPLE_RATE.toString(),
            "-f", "s16le",
            "pipe:1",
        )
        val env = pb.environment()
        val prevLd = env["LD_LIBRARY_PATH"]
        val ldParts = buildList {
            add(ffmpegLibDir.absolutePath)
            if (pythonLibDir.exists()) add(pythonLibDir.absolutePath)
            add(context.applicationInfo.nativeLibraryDir)
            if (!prevLd.isNullOrBlank()) add(prevLd)
        }
        env["LD_LIBRARY_PATH"] = ldParts.joinToString(":")

        var process: Process? = null
        var feederThread: Thread? = null
        try {
            process = pb.start()
            running.set(process)
            if (cancelled.get()) return null
            val errorStream = process.errorStream
            Thread({
                runCatching {
                    errorStream.use { stream ->
                        val buffer = ByteArray(1024)
                        while (stream.read(buffer) >= 0) { /* drain without retaining output */ }
                    }
                }
            }, "SounDo-FFmpeg-stderr").apply { isDaemon = true; start() }
            if (directFile == null) {
                val inputStream = context.contentResolver.openInputStream(audioUri)
                if (inputStream == null) {
                    process.destroy()
                    return null
                }
                input.set(inputStream)
                if (cancelled.get()) {
                    input.getAndSet(null)?.close()
                    return null
                }
                val procOut = process.outputStream
                feederThread = Thread {
                    runCatching {
                        inputStream.use { src ->
                            procOut.use { dst ->
                                val buf = ByteArray(16_384)
                                while (!cancelled.get()) {
                                    val n = src.read(buf)
                                    if (n <= 0) break
                                    dst.write(buf, 0, n)
                                }
                                dst.flush()
                            }
                        }
                    }
                }.apply {
                    isDaemon = true
                    start()
                }
            } else {
                runCatching { process.outputStream.close() }
            }

            val accumulator = WaveformPcmAccumulator(durationUs, WaveformPcmAccumulator.CANONICAL_BUCKETS)
            val byteBuf = ByteArray(16_384)
            val bb = ByteBuffer.wrap(byteBuf).order(ByteOrder.LITTLE_ENDIAN)
            val stdout = process.inputStream
            var totalFrames = 0L
            var carryBytes = 0

            while (true) {
                if (cancelled.get()) return null
                val read = stdout.read(byteBuf, carryBytes, byteBuf.size - carryBytes)
                if (read <= 0) break
                val available = carryBytes + read
                val aligned = available - available % FRAME_BYTES
                if (aligned > 0) {
                    val ptsUs = (totalFrames * 1_000_000L) / SAMPLE_RATE
                    bb.position(0)
                    bb.limit(aligned)
                    accumulator.processBuffer(
                        buffer = bb,
                        byteCount = aligned,
                        ptsUs = ptsUs,
                        sampleRate = SAMPLE_RATE,
                        channelCount = CHANNELS,
                        pcmEncoding = AudioFormat.ENCODING_PCM_16BIT,
                    )
                    totalFrames += (aligned / FRAME_BYTES).toLong()
                }
                carryBytes = available - aligned
                if (carryBytes > 0) {
                    System.arraycopy(byteBuf, aligned, byteBuf, 0, carryBytes)
                }
            }

            val exitCode = process.waitFor()
            if (exitCode != 0 || !WaveformDecodeCoverage.isComplete(durationUs, totalFrames, SAMPLE_RATE)) {
                Log.w(TAG, "FFmpeg incomplete: exit=$exitCode, frames=$totalFrames")
                return null
            }
            val profile = accumulator.toProfile((durationUs / 1_000L).coerceAtLeast(1L)) ?: return null
            val elapsedMs = SystemClock.elapsedRealtime() - startMs
            Log.i(TAG, "FFmpeg decoded: durMs=${durationUs / 1000}, elapsedMs=$elapsedMs, direct=${directFile != null}, frames=$totalFrames")
            return profile
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines.CancellationException) throw t
            Log.w(TAG, "FFmpeg fallback failed: ${t.javaClass.simpleName}: ${t.message}")
            return null
        } finally {
            process?.let(::stopProcess)
            runCatching { input.getAndSet(null)?.close() }
            runCatching { feederThread?.interrupt() }
            running.compareAndSet(process, null)
        }
    }

    internal fun stopProcess(process: Process) {
        runCatching { process.destroy() }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            runCatching { if (process.isAlive) process.destroyForcibly() }
        }
        runCatching { process.inputStream.close() }
        runCatching { process.outputStream.close() }
        runCatching { process.errorStream.close() }
    }

    private fun resolveReadableFile(context: Context, uri: Uri): File? {
        if (uri.scheme == "file") {
            return uri.path?.let(::File)?.takeIf { it.exists() && it.canRead() }
        }
        if (uri.scheme == "content") {
            val path = runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(MediaStore.Audio.Media.DATA),
                    null,
                    null,
                    null,
                )?.use { c ->
                    if (c.moveToFirst()) {
                        val idx = c.getColumnIndex(MediaStore.Audio.Media.DATA)
                        if (idx >= 0 && !c.isNull(idx)) c.getString(idx) else null
                    } else null
                }
            }.getOrNull()
            if (!path.isNullOrBlank()) {
                val f = File(path)
                if (f.exists() && f.canRead()) return f
            }
        }
        return null
    }
}
