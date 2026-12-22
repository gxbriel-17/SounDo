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
    @Test fun cancelsBundledFfmpegWhileInputIsStalled() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue("Bundled FFmpeg must be initialized",
            File(context.applicationInfo.nativeLibraryDir, "libffmpeg.so").exists() &&
                File(context.noBackupFilesDir, "youtubedl-android/packages/ffmpeg/usr/lib").exists())
        val uri = Uri.parse("content://com.gxbriel.soundo.test.stalled-audio/audio")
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
