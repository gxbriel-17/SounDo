package com.gxbriel.soundo

import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.cancel
import androidx.compose.ui.test.down
import androidx.compose.ui.test.moveTo
import androidx.compose.ui.test.up
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gxbriel.soundo.playback.PlayableTrack
import com.gxbriel.soundo.playback.PlayerRepository
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlayerSeekGestureRegressionTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun waveformTapAndRapidTapsCommitTheirOwnPositions() = runBlocking {
        compose.mainClock.autoAdvance = false
        advanceAnimations()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val audio = createMarkedWav(File(context.cacheDir, "seek-gesture-markers.wav"))
        val track = PlayableTrack(
            id = "seek-gesture-markers",
            title = "Seek marker fixture",
            artist = "SounDo test audio",
            uri = Uri.fromFile(audio),
            durationMs = DURATION_MS,
            bytes = audio.length(),
        )

        try {
            compose.runOnIdle { PlayerRepository.playQueue(context, listOf(track)) }
            compose.waitUntil(15_000L) {
                PlayerRepository.state.value.currentTrack?.id == track.id && PlayerRepository.state.value.isPlaying
            }
            advanceAnimations()

            compose.onNodeWithTag("mini_player").assertIsDisplayed().performClick()
            advanceAnimations()
            compose.waitUntil(15_000L) {
                // Waveform generation finishes asynchronously after the sheet opens.
                compose.mainClock.advanceTimeBy(100L)
                compose.onAllNodesWithTag("player_waveform", useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag("player_waveform", useUnmergedTree = true).assertIsDisplayed()
            val waveform = compose.onNodeWithTag("player_waveform", useUnmergedTree = true)
                .performScrollTo().assertIsDisplayed()
            val width = waveform.fetchSemanticsNode().size.width.toFloat()

            // The 1/6 point is exactly 00:10 in this one-minute PCM fixture.
            Log.i("PlayerSeekAudioMarkers", "waveform_tap targetMs=10000 elapsedMs=${SystemClock.elapsedRealtime()}")
            waveform.performTouchInput { click(Offset(width / 6f, centerY)) }
            assertPositionNear(10_000L)
            delay(1_500L)

            // The older 00:45 request must not win over the later 00:30 tap.
            Log.i("PlayerSeekAudioMarkers", "waveform_tap targetMs=45000 elapsedMs=${SystemClock.elapsedRealtime()}")
            waveform.performTouchInput { click(Offset(width * 0.75f, centerY)) }
            Log.i("PlayerSeekAudioMarkers", "waveform_tap targetMs=30000 elapsedMs=${SystemClock.elapsedRealtime()}")
            waveform.performTouchInput { click(Offset(width * 0.5f, centerY)) }
            assertPositionNear(30_000L)
            delay(1_500L)

            // A continuous scrub must commit its release position, not an intermediate touch update.
            waveform.performTouchInput {
                swipe(
                    start = Offset(width * 0.2f, centerY),
                    end = Offset(width * 0.7f, centerY),
                    durationMillis = 350,
                )
            }
            assertPositionNear(42_000L)
            delay(1_500L)

            // Accessibility SetProgress + StateDescription on waveform seekbar.
            val seekNode = compose.onNodeWithTag("player_seek").fetchSemanticsNode()
            assertTrue(
                "Waveform must expose ProgressBarRangeInfo",
                SemanticsProperties.ProgressBarRangeInfo in seekNode.config,
            )
            val stateDesc = seekNode.config[SemanticsProperties.StateDescription]
            assertTrue("Expected position / duration stateDescription, got '$stateDesc'", stateDesc.contains("/"))
            compose.onNodeWithTag("player_seek").performSemanticsAction(SemanticsActions.SetProgress) { action ->
                action(40_000f / DURATION_MS.toFloat())
            }
            assertPositionNear(40_000L)
            delay(1_500L)
        } finally {
            compose.runOnIdle { PlayerRepository.clearQueue(context) }
            audio.delete()
        }
    }

    @Test
    fun longTimelineTapsAndAccessibilitySeekToTheirOwnPositions() = runBlocking {
        compose.mainClock.autoAdvance = false
        advanceAnimations()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val durationMs = 120_000L
        val audio = createMarkedWav(File(context.cacheDir, "seek-long-markers.wav"), durationMs)
        val track = PlayableTrack(
            id = "seek-long-markers",
            title = "Long seek fixture",
            artist = "SounDo test audio",
            uri = Uri.fromFile(audio),
            durationMs = durationMs,
            bytes = audio.length(),
        )
        try {
            compose.runOnIdle { PlayerRepository.playQueue(context, listOf(track)) }
            compose.waitUntil(15_000L) {
                val progress = PlayerRepository.playerProgressState.value
                progress.mediaId == track.id && progress.isSeekable && progress.durationMs >= 119_000L
            }
            advanceAnimations()
            compose.onNodeWithTag("mini_player").assertIsDisplayed().performClick()
            advanceAnimations()
            compose.waitUntil(15_000L) {
                compose.mainClock.advanceTimeBy(100L)
                compose.onAllNodesWithTag("player_waveform", useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            val waveform = compose.onNodeWithTag("player_waveform", useUnmergedTree = true)
                .performScrollTo().assertIsDisplayed()
            val width = waveform.fetchSemanticsNode().size.width.toFloat()
            for (target in listOf(60_000L, 100_000L, 10_000L, 40_000L, 115_000L)) {
                Log.i("PlayerSeekAudioMarkers", "long_waveform_targetMs=$target durationMs=$durationMs")
                waveform.performTouchInput {
                    click(Offset(width * target.toFloat() / durationMs, centerY))
                }
                compose.waitUntil(5_000L) {
                    val progress = PlayerRepository.playerProgressState.value
                    progress.mediaId == track.id && progress.isSeekable &&
                        progress.positionMs in (target - 500L)..(target + 900L)
                }
                val actual = PlayerRepository.playerProgressState.value.positionMs
                assertTrue("Expected $target ms, got $actual ms", kotlin.math.abs(actual - target) <= 1_000L)
                delay(1_200L)
            }
            compose.onNodeWithTag("player_seek").performSemanticsAction(SemanticsActions.SetProgress) { action ->
                action(60_000f / durationMs.toFloat())
            }
            compose.waitUntil(5_000L) {
                PlayerRepository.playerProgressState.value.positionMs in 59_500L..60_900L
            }
        } finally {
            compose.runOnIdle { PlayerRepository.clearQueue(context) }
            audio.delete()
        }
    }

    @Test
    fun waveformCancelAndTrackSwitchMidDragDoNotSeekStaleItem() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val audio = createMarkedWav(File(context.cacheDir, "seek-cancel-markers.wav"))
        val first = PlayableTrack("seek-cancel-1", "First marker", "SounDo", Uri.fromFile(audio), durationMs = DURATION_MS, bytes = audio.length())
        val second = PlayableTrack("seek-cancel-2", "Second marker", "SounDo", Uri.fromFile(audio), durationMs = DURATION_MS, bytes = audio.length())

        try {
            compose.waitForIdle()
            compose.runOnIdle { PlayerRepository.playQueue(context, listOf(first, second)) }
            compose.waitUntil(15_000L) {
                PlayerRepository.state.value.currentTrack?.id == first.id && PlayerRepository.state.value.isPlaying
            }

            compose.waitUntil(15_000L) {
                runCatching {
                    compose.onAllNodesWithTag("mini_player").fetchSemanticsNodes().isNotEmpty()
                }.getOrDefault(false)
            }
            compose.onNodeWithTag("mini_player").assertIsDisplayed().performClick()
            compose.waitUntil(15_000L) {
                compose.mainClock.advanceTimeBy(100L)
                runCatching {
                    compose.onAllNodesWithTag("player_waveform", useUnmergedTree = true)
                        .fetchSemanticsNodes().isNotEmpty()
                }.getOrDefault(false)
            }
            val waveform = compose.onNodeWithTag("player_waveform", useUnmergedTree = true)
                .performScrollTo().assertIsDisplayed()
            val width = waveform.fetchSemanticsNode().size.width.toFloat()

            // 1. ACTION_CANCEL during drag must not commit the dragged target (48s).
            waveform.performTouchInput {
                down(Offset(width * 0.1f, centerY))
                moveTo(Offset(width * 0.8f, centerY))
                cancel()
            }
            delay(500L)
            val afterCancelPos = PlayerRepository.playerProgressState.value.positionMs
            assertTrue("Cancelled drag must not seek to 48s, got $afterCancelPos", afterCancelPos < 15_000L)

            // 2. Switching track mid-drag must not seek the new track to the previous drag target.
            waveform.performTouchInput {
                down(Offset(width * 0.1f, centerY))
                moveTo(Offset(width * 0.8f, centerY))
            }
            compose.runOnIdle { PlayerRepository.next() }
            compose.waitUntil(5_000L) { PlayerRepository.state.value.currentTrack?.id == second.id }
            waveform.performTouchInput { up() }
            delay(800L)
            val secondPos = PlayerRepository.playerProgressState.value.positionMs
            assertTrue("Mid-drag track switch must not seek second track to 48s, got $secondPos", secondPos < 10_000L)

            // 3. Dragging past the right edge clamps safely near the end without crashing.
            waveform.performTouchInput {
                swipe(
                    start = Offset(width * 0.5f, centerY),
                    end = Offset(width * 1.25f, centerY),
                    durationMillis = 250,
                )
            }
            compose.waitUntil(5_000L) {
                val p = PlayerRepository.playerProgressState.value
                p.mediaId == second.id && (p.positionMs >= 55_000L || !PlayerRepository.state.value.isPlaying)
            }
        } finally {
            compose.runOnIdle { PlayerRepository.clearQueue(context) }
            audio.delete()
        }
    }

    @Test
    fun sliderAndWaveformSeekOnDownloadedLibraryTracks() = runBlocking {
        compose.mainClock.autoAdvance = false
        advanceAnimations()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.MediaColumns.VOLUME_NAME,
        )
        val tracks = context.contentResolver.query(
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL),
            projection,
            "${MediaStore.MediaColumns.RELATIVE_PATH} IN (?, ?) AND ${MediaStore.Audio.Media.DURATION} > 0 AND ${MediaStore.Audio.Media.SIZE} > 0",
            arrayOf("Music/SaunDo/", "Music/SounDo-Release-QA/"),
            "${MediaStore.Audio.Media._ID} ASC",
        )?.use { cursor ->
            buildList {
                while (size < 4 && cursor.moveToNext()) {
                    val id = cursor.getLong(0)
                    val volume = cursor.getString(3)
                    add(
                        PlayableTrack(
                            id = "seek-ui-$volume-$id",
                            title = "Downloaded seek QA track",
                            artist = "SounDo test",
                            uri = ContentUris.withAppendedId(MediaStore.Audio.Media.getContentUri(volume), id),
                            durationMs = cursor.getLong(1),
                            bytes = cursor.getLong(2),
                        ),
                    )
                }
            }
        }.orEmpty()
        assumeTrue("Four non-empty downloaded tracks with reported durations are required", tracks.size == 4)
        try {
            tracks.forEachIndexed { trackIndex, fixture ->
                compose.runOnIdle { PlayerRepository.playQueue(context, listOf(fixture)) }
                compose.waitUntil(15_000L) {
                    val progress = PlayerRepository.playerProgressState.value
                    PlayerRepository.state.value.currentTrack?.id == fixture.id &&
                        PlayerRepository.state.value.isPlaying && progress.isSeekable &&
                        progress.mediaId == fixture.id && progress.durationMs > 0L
                }
                val durationMs = PlayerRepository.playerProgressState.value.durationMs
                advanceAnimations()
                compose.onNodeWithTag("mini_player").assertIsDisplayed().performClick()
                advanceAnimations()
                compose.waitUntil(15_000L) {
                    compose.mainClock.advanceTimeBy(100L)
                    compose.onAllNodesWithTag("player_waveform", useUnmergedTree = true)
                        .fetchSemanticsNodes().isNotEmpty()
                }
                val waveform = compose.onNodeWithTag("player_waveform", useUnmergedTree = true)
                    .performScrollTo().assertIsDisplayed()
                val slider = compose.onNodeWithTag("player_seek", useUnmergedTree = true)
                    .performScrollTo().assertIsDisplayed()
                val lastSeekableMs = (durationMs - 1L).coerceAtLeast(0L)
                val seekControls = listOf("slider" to slider, "waveform" to waveform)

                seekControls.forEach { (controlName, node) ->
                    val width = node.fetchSemanticsNode().size.width.toFloat()
                    listOf(0.15, 0.50, 0.85, 0.90).forEach { ratio ->
                        val targetMs = (durationMs * ratio).toLong().coerceIn(0L, lastSeekableMs)
                        node.performTouchInput { click(Offset(width * ratio.toFloat(), centerY)) }
                        compose.waitUntil(5_000L) {
                            val progress = PlayerRepository.playerProgressState.value
                            progress.mediaId == fixture.id && progress.durationMs > 0L &&
                                kotlin.math.abs(progress.positionMs - targetMs) <= 1_500L
                        }
                        val actualMs = PlayerRepository.playerProgressState.value.positionMs
                        Log.i(
                            "PlayerSeekLibraryUi",
                            "trackIndex=$trackIndex input=$controlName targetMs=$targetMs actualMs=$actualMs durationMs=$durationMs",
                        )
                        assertTrue(
                            "$controlName selected $targetMs ms but Media3 reported $actualMs ms",
                            kotlin.math.abs(actualMs - targetMs) <= 1_500L,
                        )
                    }

                    val dragTargetMs = (durationMs * 0.70).toLong().coerceIn(0L, lastSeekableMs)
                    node.performTouchInput {
                        swipe(
                            start = Offset(width * 0.20f, centerY),
                            end = Offset(width * 0.70f, centerY),
                            durationMillis = 350,
                        )
                    }
                    compose.waitUntil(5_000L) {
                        kotlin.math.abs(PlayerRepository.playerProgressState.value.positionMs - dragTargetMs) <= 1_500L
                    }

                    // Rapid follow-up taps must leave the latest requested position authoritative.
                    val latestTargetMs = (durationMs * 0.15).toLong().coerceIn(0L, lastSeekableMs)
                    node.performTouchInput { click(Offset(width * 0.85f, centerY)) }
                    node.performTouchInput { click(Offset(width * 0.15f, centerY)) }
                    compose.waitUntil(5_000L) {
                        kotlin.math.abs(PlayerRepository.playerProgressState.value.positionMs - latestTargetMs) <= 1_500L
                    }
                }

                compose.runOnIdle { PlayerRepository.playPause() }
                compose.waitUntil(5_000L) { !PlayerRepository.state.value.isPlaying }
                seekControls.forEach { (controlName, node) ->
                    val width = node.fetchSemanticsNode().size.width.toFloat()
                    val pausedTargetMs = (durationMs * 0.50).toLong().coerceIn(0L, lastSeekableMs)
                    node.performTouchInput { click(Offset(width * 0.50f, centerY)) }
                    compose.waitUntil(5_000L) {
                        !PlayerRepository.state.value.isPlaying &&
                            kotlin.math.abs(PlayerRepository.playerProgressState.value.positionMs - pausedTargetMs) <= 1_500L
                    }
                    val positionAtSeek = PlayerRepository.playerProgressState.value.positionMs
                    delay(250L)
                    val positionAfter250Ms = PlayerRepository.playerProgressState.value.positionMs
                    delay(750L)
                    val positionAfter1s = PlayerRepository.playerProgressState.value.positionMs
                    assertTrue("$controlName moved while paused after seek", !PlayerRepository.state.value.isPlaying)
                    assertTrue("$controlName position changed at 250 ms while paused", kotlin.math.abs(positionAfter250Ms - positionAtSeek) <= 250L)
                    assertTrue("$controlName position changed at 1 s while paused", kotlin.math.abs(positionAfter1s - positionAtSeek) <= 250L)
                }

                compose.runOnIdle { PlayerRepository.playPause() }
                compose.waitUntil(5_000L) { PlayerRepository.state.value.isPlaying }
                compose.activityRule.scenario.onActivity { activity ->
                    activity.onBackPressedDispatcher.onBackPressed()
                }
                advanceAnimations()
                compose.onNodeWithTag("mini_player").assertIsDisplayed().performClick()
                advanceAnimations()
                compose.onNodeWithTag("player_seek", useUnmergedTree = true).assertIsDisplayed()
                compose.activityRule.scenario.onActivity { activity ->
                    activity.onBackPressedDispatcher.onBackPressed()
                }
                advanceAnimations()
            }
        } finally {
            compose.runOnIdle { PlayerRepository.clearQueue(context) }
        }
    }

    private fun assertPositionNear(targetMs: Long) {
        compose.waitUntil(5_000L) {
            val progress = PlayerRepository.playerProgressState.value
            progress.isSeekable && progress.positionMs in (targetMs - 1_500L)..(targetMs + 1_500L)
        }
        val actual = PlayerRepository.playerProgressState.value.positionMs
        assertTrue("Expected a confirmed seek near $targetMs ms, got $actual ms", kotlin.math.abs(actual - targetMs) <= 1_500L)
    }

    private fun advanceAnimations() {
        compose.mainClock.advanceTimeBy(1_000L)
        compose.waitForIdle()
    }

    private fun createMarkedWav(file: File, durationMs: Long = DURATION_MS): File {
        val bytesPerSecond = SAMPLE_RATE * CHANNELS * BITS_PER_SAMPLE / 8
        val dataBytes = bytesPerSecond * (durationMs / 1_000L).toInt()
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(dataBytes + 36).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1.toShort()).putShort(CHANNELS.toShort()).putInt(SAMPLE_RATE)
            .putInt(bytesPerSecond).putShort((BITS_PER_SAMPLE / 8).toShort()).putShort(BITS_PER_SAMPLE.toShort())
            .put("data".toByteArray()).putInt(dataBytes).array()
        file.outputStream().buffered().use { output ->
            output.write(header)
            val samples = ByteArray(64 * 1024)
            var sampleIndex = 0
            while (sampleIndex < dataBytes / 2) {
                val count = minOf(samples.size / 2, dataBytes / 2 - sampleIndex)
                for (offset in 0 until count) {
                    val absoluteSample = sampleIndex + offset
                    val seconds = absoluteSample / SAMPLE_RATE
                    val markerFrequency = when (seconds / 10) {
                        0 -> 220.0
                        1 -> 440.0 // 00:10 marker
                        2 -> 660.0 // 00:20 marker
                        3 -> 880.0 // 00:30 marker
                        4 -> 1_100.0 // 00:40 marker
                        6 -> 1_540.0 // 01:00 marker
                        10 -> 1_980.0 // 01:40 marker
                        else -> 1_320.0
                    }
                    val phase = 2.0 * PI * markerFrequency * absoluteSample / SAMPLE_RATE
                    val value = (sin(phase) * Short.MAX_VALUE * 0.25).toInt().toShort()
                    val byteOffset = offset * 2
                    samples[byteOffset] = (value.toInt() and 0xff).toByte()
                    samples[byteOffset + 1] = (value.toInt() shr 8).toByte()
                }
                output.write(samples, 0, count * 2)
                sampleIndex += count
            }
        }
        return file
    }

    private companion object {
        const val SAMPLE_RATE = 8_000
        const val CHANNELS = 1
        const val BITS_PER_SAMPLE = 16
        const val DURATION_MS = 60_000L
    }
}
