@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.gxbriel.soundo

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gxbriel.soundo.playback.LocalFragmentExtractorsFactory
import com.gxbriel.soundo.playback.LocalFragmentIndex
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Decoded PCM markers from a synthetic fragmented AAC file, using the production seek map. */
@RunWith(AndroidJUnit4::class)
class FragmentAudioMarkerTest {
    internal class MarkerProcessor : BaseAudioProcessor() {
        private var armed = false
        private var collecting = false
        private var samples = 0
        private var skipSamples = 0
        private var crossings = 0
        private var previous = 0
        private var frequency: Double? = null

        @Synchronized fun arm() {
            armed = true
            collecting = false
            frequency = null
        }

        @Synchronized fun result() = frequency

        override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
            require(inputAudioFormat.encoding == C.ENCODING_PCM_16BIT)
            return inputAudioFormat
        }

        @Synchronized override fun onFlush() {
            if (armed) {
                armed = false
                collecting = true
                samples = 0
                skipSamples = inputAudioFormat.sampleRate / 4
                crossings = 0
                previous = 0
            }
        }

        @Synchronized override fun queueInput(inputBuffer: ByteBuffer) {
            if (collecting) {
                val input = inputBuffer.duplicate().order(ByteOrder.nativeOrder())
                while (input.remaining() >= inputAudioFormat.bytesPerFrame && samples < 4096) {
                    val sample = input.short.toInt()
                    repeat(inputAudioFormat.channelCount - 1) { input.short }
                    if (skipSamples > 0) {
                        skipSamples--
                        continue
                    }
                    if (previous <= 0 && sample > 0) crossings++
                    previous = sample
                    samples++
                }
                if (samples >= 4096) {
                    frequency = crossings.toDouble() * inputAudioFormat.sampleRate / samples
                    collecting = false
                }
            }
            val bytes = ByteArray(inputBuffer.remaining())
            inputBuffer.get(bytes)
            val output = replaceOutputBuffer(bytes.size)
            output.put(bytes)
            output.flip()
        }
    }

    @Test fun seeksDecodeTheExpectedAudioMarkers() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val fixture = File.createTempFile("fragment-marker-", ".m4a", context.cacheDir)
        instrumentation.context.assets.open("fragmented-marker-fixture.m4a").use { input ->
            fixture.outputStream().use { input.copyTo(it) }
        }
        val processor = MarkerProcessor()
        var player: ExoPlayer? = null
        try {
            fixture.inputStream().channel.use { assertNotNull(LocalFragmentIndex.read(it)) }
            instrumentation.runOnMainSync {
                val renderers = object : DefaultRenderersFactory(context) {
                    override fun buildAudioSink(
                        context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean,
                    ): AudioSink = DefaultAudioSink.Builder(context).setAudioProcessors(arrayOf(processor)).build()
                }
                val sources = DefaultMediaSourceFactory(
                    DefaultDataSource.Factory(context),
                    LocalFragmentExtractorsFactory(context, DefaultExtractorsFactory()),
                )
                player = ExoPlayer.Builder(context, renderers).setMediaSourceFactory(sources).build().apply {
                    addListener(object : Player.Listener {
                        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                            android.util.Log.e("FragmentMarker", "Playback failed", error)
                        }
                    })
                    setMediaItem(MediaItem.fromUri(Uri.fromFile(fixture)))
                    prepare()
                    play()
                }
            }
            withTimeout(15_000) {
                while (true) {
                    var ready = false
                    instrumentation.runOnMainSync { ready = player!!.currentPosition > 500 && player!!.playbackState == Player.STATE_READY }
                    if (ready) break
                    delay(20)
                }
            }
            for ((position, expectedHz) in listOf(13_000L to 880.0, 3_000L to 440.0, 16_000L to 880.0)) {
                instrumentation.runOnMainSync {
                    processor.arm()
                    player!!.seekTo(position)
                }
                val frequency = withTimeout(10_000) {
                    var measured: Double?
                    do {
                        delay(20)
                        measured = processor.result()
                    } while (measured == null)
                    measured
                }
                assertTrue("Seek to $position ms decoded $frequency Hz, expected $expectedHz", kotlin.math.abs(frequency - expectedHz) < 35)
            }
        } finally {
            instrumentation.runOnMainSync { player?.release() }
            fixture.delete()
        }
    }
}
