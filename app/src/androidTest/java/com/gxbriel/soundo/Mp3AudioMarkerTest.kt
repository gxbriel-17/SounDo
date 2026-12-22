@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.gxbriel.soundo

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/** CBR and VBR fixtures contain 440 Hz before 70 s and 880 Hz afterwards. */
@RunWith(AndroidJUnit4::class)
class Mp3AudioMarkerTest {
    @Test fun cbrAndVbrSeekDecodeExpectedMarkers() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        for (asset in listOf("seek-markers-cbr.mp3", "seek-markers-vbr.mp3")) {
            val fixture = File.createTempFile("mp3-marker-", ".mp3", context.cacheDir)
            instrumentation.context.assets.open(asset).use { input ->
                fixture.outputStream().use { input.copyTo(it) }
            }
            val processor = FragmentAudioMarkerTest.MarkerProcessor()
            var player: ExoPlayer? = null
            try {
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
                        setMediaItem(MediaItem.fromUri(Uri.fromFile(fixture)))
                        prepare()
                        play()
                    }
                }
                withTimeout(15_000) {
                    while (true) {
                        var ready = false
                        instrumentation.runOnMainSync {
                            ready = player!!.playbackState == Player.STATE_READY && player!!.currentPosition > 500
                        }
                        if (ready) break
                        delay(20)
                    }
                }
                for ((position, expected) in listOf(
                    60_000L to 440.0, 100_000L to 880.0, 10_000L to 440.0,
                    30_000L to 440.0, 40_000L to 440.0, 115_000L to 880.0,
                )) {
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
                    assertTrue("$asset seek $position decoded $frequency Hz, expected $expected", abs(frequency - expected) < 35)
                }
            } finally {
                instrumentation.runOnMainSync { player?.release() }
                fixture.delete()
            }
        }
    }
}
