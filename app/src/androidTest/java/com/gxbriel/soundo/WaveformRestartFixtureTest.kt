package com.gxbriel.soundo

import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gxbriel.soundo.waveform.WaveformDiskCache
import com.gxbriel.soundo.waveform.WaveformRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Run prepare, then verify in a separate instrumentation process on an isolated device. */
@RunWith(AndroidJUnit4::class)
class WaveformRestartFixtureTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val directory = File(context.cacheDir, "waveform-restart-test")
    private val fixture = File(directory, "silent-fixture.mp3")

    @Test
    fun prepare() = runBlocking {
        directory.mkdirs()
        instrumentation.context.assets.open("qa-silent-30s.mp3").use { input ->
            fixture.outputStream().use { input.copyTo(it) }
        }
        val uri = Uri.fromFile(fixture)
        val digest = checkNotNull(WaveformDiskCache.computeMediaRevisionDigest(context, uri, 30_000))
        val cache = File(context.cacheDir, "waveforms_v2/${WaveformDiskCache.cacheKeyHex(digest)}.swf2")
        // Only remove the entry belonging to this test's private fixture.
        cache.delete()
        val start = SystemClock.elapsedRealtime()
        val peaks = WaveformRepository.loadOrGenerateLocalWaveform(context, "restart-fixture", uri, 30_000)
        assertNotNull(peaks)
        val coldMs = SystemClock.elapsedRealtime() - start
        withTimeout(10_000) {
            while (WaveformDiskCache.read(context.cacheDir, digest) == null) delay(20)
        }
        val ramStart = SystemClock.elapsedRealtime()
        val ram = WaveformRepository.loadOrGenerateLocalWaveform(context, "restart-fixture", uri, 30_000)
        assertArrayEquals(checkNotNull(peaks), checkNotNull(ram), 0.000001f)
        Log.i("WaveformRestartFixture", "coldMs=$coldMs ramMs=${SystemClock.elapsedRealtime() - ramStart}")
        Unit
    }

    @Test
    fun verifyAfterRestart() = runBlocking {
        val uri = Uri.fromFile(fixture)
        val digest = checkNotNull(WaveformDiskCache.computeMediaRevisionDigest(context, uri, 30_000))
        val profile = checkNotNull(WaveformDiskCache.read(context.cacheDir, digest))
        val start = SystemClock.elapsedRealtime()
        val peaks = WaveformRepository.loadOrGenerateLocalWaveform(context, "restart-fixture", uri, 30_000)
        assertArrayEquals(profile.toDisplayPeaks(), checkNotNull(peaks), 0.000001f)
        Log.i("WaveformRestartFixture", "diskAfterRestartMs=${SystemClock.elapsedRealtime() - start}")
        Unit
    }
}
