package com.gxbriel.soundo

import android.net.Uri
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gxbriel.soundo.waveform.FfmpegWaveformDecoder
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FfmpegStalledInputTest {
    @Test fun rejectsTruncatedM4a() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        assumeTrue("Bundled FFmpeg must be initialized",
            File(context.applicationInfo.nativeLibraryDir, "libffmpeg.so").exists() &&
                File(context.noBackupFilesDir, "youtubedl-android/packages/ffmpeg/usr/lib").exists())
        val complete = File.createTempFile("waveform-complete-", ".m4a", context.cacheDir)
        val truncated = File.createTempFile("waveform-truncated-", ".m4a", context.cacheDir)
        try {
            instrumentation.context.assets.open("fragmented-marker-fixture.m4a").use { input ->
                complete.outputStream().use { input.copyTo(it) }
            }
            // Android reports only the first fragment's duration for this fixture.
            // Its full audio duration is 20.023220 seconds (ffprobe).
            val durationUs = 20_023_220L
            complete.inputStream().use { input ->
                truncated.outputStream().use { out -> out.write(input.readBytes().copyOf((complete.length() / 2).toInt())) }
            }
            val valid = FfmpegWaveformDecoder.tryDecode(context, Uri.fromFile(complete), durationUs)
            assertTrue("Complete M4A must decode", valid != null)
            val partial = FfmpegWaveformDecoder.tryDecode(context, Uri.fromFile(truncated), durationUs)
            assertTrue("Truncated M4A must not yield a complete profile", partial == null)
        } finally {
            complete.delete()
            truncated.delete()
        }
    }

    @Test fun cancelsBundledFfmpegWhileInputIsStalled() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue("Bundled FFmpeg must be initialized",
            File(context.applicationInfo.nativeLibraryDir, "libffmpeg.so").exists() &&
                File(context.noBackupFilesDir, "youtubedl-android/packages/ffmpeg/usr/lib").exists())
        val uri = Uri.parse("content://${androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().context.packageName}.stalled-audio/audio")
        val resolver = context.contentResolver
        val decode = async(Dispatchers.IO) { FfmpegWaveformDecoder.tryDecode(context, uri, 120_000_000L) }
        try {
            withTimeout(10_000L) {
                while (resolver.call(uri, "status", null, null)?.getBoolean("opened") != true) delay(25L)
            }
            delay(300L)
            assertTrue("FFmpeg must still be waiting for the unfinished stream", decode.isActive)
            val start = SystemClock.elapsedRealtime()
            withTimeout(3_000L) { decode.cancelAndJoin() }
            assertTrue("Cancellation exceeded the deadline", SystemClock.elapsedRealtime() - start < 3_000L)
            withTimeout(3_000L) {
                while (Thread.getAllStackTraces().values.any { stack ->
                    stack.any { it.className == FfmpegWaveformDecoder::class.java.name && it.methodName == "decodeBlocking" }
                }) delay(25L)
            }
        } finally {
            resolver.call(uri, "release", null, null)
            decode.cancelAndJoin()
        }
    }
}
