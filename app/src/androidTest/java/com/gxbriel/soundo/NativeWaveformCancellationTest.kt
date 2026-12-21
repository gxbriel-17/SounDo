package com.gxbriel.soundo

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gxbriel.soundo.waveform.NativeWaveformDecoder
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class NativeWaveformCancellationTest {
    @Test
    fun decodesFixtureAndAllowsCancellation() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val fixture = File.createTempFile("waveform-test-", ".mp3", context.cacheDir)
        try {
            instrumentation.context.assets.open("qa-silent-30s.mp3").use { input ->
                fixture.outputStream().use { input.copyTo(it) }
            }
            val uri = Uri.fromFile(fixture)
            assertNotNull(NativeWaveformDecoder.tryDecodeMp3(context, uri, 30_000))
            val job = launch(start = CoroutineStart.UNDISPATCHED) { NativeWaveformDecoder.tryDecodeMp3(context, uri, 30_000) }
            job.cancelAndJoin()
        } finally {
            fixture.delete()
        }
    }
}
