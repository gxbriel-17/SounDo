package com.gxbriel.soundo

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gxbriel.soundo.waveform.FfmpegWaveformDecoder
import com.gxbriel.soundo.waveform.NativeWaveformDecoder
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class WaveformStereoParityTest {
    @Test
    fun antiphaseStereoRetainsEnergyInBothDecoders() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        assumeTrue(
            "Bundled FFmpeg runtime must be initialized before testing decoder parity",
            File(context.applicationInfo.nativeLibraryDir, "libffmpeg.so").exists() &&
                File(context.noBackupFilesDir, "youtubedl-android/packages/ffmpeg/usr/lib").exists(),
        )
        val fixture = File.createTempFile("stereo-parity-", ".mp3", context.cacheDir)
        try {
            instrumentation.context.assets.open("stereo-antiphase.mp3").use { input ->
                fixture.outputStream().use { input.copyTo(it) }
            }
            val uri = Uri.fromFile(fixture)
            val native = NativeWaveformDecoder.tryDecodeMp3(context, uri, 3_000)
            val ffmpeg = FfmpegWaveformDecoder.tryDecode(context, uri, 3_000_000)
            assertNotNull("Native decoder must return a complete profile", native)
            assertNotNull("FFmpeg runtime must be initialized and return a profile", ffmpeg)
            val nativeBars = native!!.toDisplayPeaks()
            val ffmpegBars = ffmpeg!!.toDisplayPeaks()
            val interior = 8 until nativeBars.size - 8
            assertTrue("Native stereo energy lost", interior.all { nativeBars[it] > 0.4f })
            assertTrue("FFmpeg stereo energy lost", interior.all { ffmpegBars[it] > 0.4f })
            val meanDifference = interior.map { abs(nativeBars[it] - ffmpegBars[it]) }.average()
            assertTrue("Mean peak difference was $meanDifference", meanDifference < 0.15)
        } finally {
            fixture.delete()
        }
    }
}
