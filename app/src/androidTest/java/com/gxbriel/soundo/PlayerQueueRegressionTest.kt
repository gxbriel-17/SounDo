package com.gxbriel.soundo

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.util.concurrent.ListenableFuture
import com.gxbriel.soundo.playback.PlayableTrack
import com.gxbriel.soundo.playback.PlaybackService
import com.gxbriel.soundo.playback.PlayerRepository
import com.gxbriel.soundo.playback.RepeatMode
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test

class PlayerQueueRegressionTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private lateinit var probe: MediaController

    @Test fun playNextMovesExistingItemWithoutDuplicatesOrChangingCurrentTrack() = withSession { tracks ->
        main { PlayerRepository.playNext(tracks[0], context) }
        assertQueue(tracks.map { it.id })
        main { PlayerRepository.playNext(tracks[3], context) }
        assertQueue(listOf(tracks[0], tracks[3], tracks[1], tracks[2]).map { it.id })
        assertEquals(tracks[0].id, PlayerRepository.state.value.currentTrack?.id)
        main { PlayerRepository.next() }
        await { PlayerRepository.state.value.currentTrack?.id == tracks[3].id }
        awaitActualTrack(tracks[3].id)
        main { assertEquals(tracks[3].id, probe.currentMediaItem?.mediaId) }
        main { PlayerRepository.playNext(tracks[0], context) }
        assertQueue(listOf(tracks[3], tracks[0], tracks[1], tracks[2]).map { it.id })
        assertEquals(tracks[3].id, PlayerRepository.state.value.currentTrack?.id)
    }

    @Test fun movingMiddleItemsIsSavedEvenWhenQueueEndpointsAndCurrentIndexDoNotChange() = withSession { tracks ->
        main { PlayerRepository.moveInQueue(1, 2) }
        val expected = listOf(tracks[0], tracks[2], tracks[1], tracks[3]).map { it.id }
        assertQueue(expected)
        reconnect()
        assertQueue(expected)
    }

    @Test fun rapidQueueReordersPersistTheLatestSnapshot() = withSession { tracks ->
        main {
            PlayerRepository.moveInQueue(1, 2)
            PlayerRepository.moveInQueue(2, 3)
        }
        assertQueue(listOf(tracks[0], tracks[2], tracks[3], tracks[1]).map { it.id })
    }

    @Test fun queuedReorderThenClearCannotRestoreStaleSnapshot() = withSession {
        lateinit var clearCommit: kotlinx.coroutines.Deferred<Boolean>
        main {
            PlayerRepository.moveInQueue(1, 2)
            clearCommit = PlayerRepository.clearQueue(context)
        }
        assertTrue(runBlocking { clearCommit.await() })
        await { JSONArray(saved().getString("queue", "[]")).length() == 0 }
        assertEquals(0, JSONArray(saved().getString("queue", "[]")).length())
        main { PlayerRepository.connect(context) }
        assertQueue(emptyList())
    }

    @Test fun renameUpdatesSessionAndSurvivesReconnectIncludingWhilePlayerIsClosed() = withSession { tracks ->
        main {
            seekCurrentItem(23000L)
            PlayerRepository.updateTrackMetadata(tracks[0].id, "Renamed", "New artist")
        }
        await {
            var title = ""
            main { title = probe.currentMediaItem?.mediaMetadata?.title.toString() }
            title == "Renamed"
        }
        main { assertEquals(23000L, probe.currentPosition) }
        assertEquals("Renamed", JSONArray(saved().getString("queue", "[]")).getJSONObject(0).getString("title"))
        main {
            PlayerRepository.stop()
            PlayerRepository.updateTrackMetadata(tracks[0].id, "Renamed offline", "Artist offline")
            PlayerRepository.connect(context)
        }
        await { PlayerRepository.state.value.currentTrack?.title == "Renamed offline" }
        main { assertEquals("Renamed offline", probe.currentMediaItem?.mediaMetadata?.title.toString()) }
    }

    @Test fun artworkUpgradeUpdatesCurrentAndClosedPlayerWithoutChangingCursor() = withSession { tracks ->
        val artwork = Uri.parse("file:///artwork-qa-upgraded.jpg")
        main {
            seekCurrentItem(23000L)
            PlayerRepository.updateTrackArtwork(context, tracks[0].id, artwork)
        }
        await { PlayerRepository.state.value.currentTrack?.artworkUri == artwork }
        main { assertEquals(23000L, probe.currentPosition) }
        assertEquals(artwork.toString(), JSONArray(saved().getString("queue", "[]")).getJSONObject(0).getString("artworkUri"))
        assertQueue(tracks.map { it.id })
        main {
            PlayerRepository.stop()
            PlayerRepository.updateTrackArtwork(context, tracks[0].id, Uri.parse("file:///artwork-qa-offline.jpg"))
        }
        assertEquals(23000L, saved().getLong("position", -1L))
        main { PlayerRepository.connect(context) }
        await { PlayerRepository.state.value.currentTrack?.artworkUri.toString() == "file:///artwork-qa-offline.jpg" }
        main { assertEquals(23000L, probe.currentPosition) }
    }

    @Test fun deletedTracksAreRemovedFromBothVisibleAndActualTimeline() = withSession { tracks ->
        main { PlayerRepository.forgetUnavailableTrack(tracks[1].uri) }
        assertQueue(listOf(tracks[0], tracks[2], tracks[3]).map { it.id })
        main { PlayerRepository.next() }
        await { PlayerRepository.state.value.currentTrack?.id == tracks[2].id }
        awaitActualTrack(tracks[2].id)
        main { assertEquals(tracks[2].id, probe.currentMediaItem?.mediaId) }
        main { PlayerRepository.forgetUnavailableTrack(tracks[2].uri) }
        assertQueue(listOf(tracks[0], tracks[3]).map { it.id })
        await { PlayerRepository.state.value.currentTrack?.id == tracks[3].id }
    }

    @Test fun deletingSavedTrackWhilePlayerClosedDoesNotRestoreItLater() = withSession { tracks ->
        main {
            PlayerRepository.stop()
            PlayerRepository.forgetUnavailableTrack(tracks[0].uri)
            PlayerRepository.connect(context)
        }
        await { PlayerRepository.state.value.currentTrack?.id == tracks[1].id }
        assertQueue(tracks.drop(1).map { it.id })
    }

    @Test fun clearQueueAlsoClearsSavedQueueWithoutController() = withSession {
        lateinit var clearCommit: kotlinx.coroutines.Deferred<Boolean>
        main { PlayerRepository.stop(); clearCommit = PlayerRepository.clearQueue(context) }
        assertTrue(runBlocking { clearCommit.await() })
        await { JSONArray(saved().getString("queue", "[]")).length() == 0 }
        assertEquals(0, JSONArray(saved().getString("queue", "[]")).length())
        main { PlayerRepository.connect(context) }
        assertQueue(emptyList())
        assertNull(PlayerRepository.state.value.currentTrack)
    }

    @Test fun speedIsRestoredToActualPlayerAfterServiceRecreation() = withSession {
        main { PlayerRepository.setPlaybackSpeed(1.75f) }
        reconnect()
        await {
            var speed = 0f
            main { speed = probe.playbackParameters.speed }
            speed == 1.75f
        }
        assertEquals(1.75f, PlayerRepository.state.value.playbackSpeed, 0.001f)
        main { assertEquals(1.75f, probe.playbackParameters.speed, 0.001f) }
    }

    @Test fun requestedNextOverridesShuffleAndSurvivesReconnect() = withSession { tracks ->
        main { PlayerRepository.toggleShuffle(); PlayerRepository.playNext(tracks[3], context) }
        reconnect()
        assertTrue(PlayerRepository.state.value.shuffleEnabled)
        main { PlayerRepository.next() }
        await { PlayerRepository.state.value.currentTrack?.id == tracks[3].id }
        await {
            var ready = false
            main { ready = probe.currentMediaItem?.mediaId == tracks[3].id && probe.shuffleModeEnabled }
            ready
        }
        main {
            assertEquals(tracks[3].id, probe.currentMediaItem?.mediaId)
            assertTrue(probe.shuffleModeEnabled)
        }
    }

    @Test fun transportAndPlaybackModesStayAlignedWithMedia3AcrossReconnect() = withSession { tracks ->
        main { PlayerRepository.playPause() }
        await { PlayerRepository.state.value.isPlaying }
        main { assertTrue(probe.playWhenReady) }

        main { PlayerRepository.next() }
        await { PlayerRepository.state.value.currentTrack?.id == tracks[1].id && PlayerRepository.state.value.isPlaying }
        awaitActualTrack(tracks[1].id)

        main { PlayerRepository.previous() }
        await { PlayerRepository.state.value.currentTrack?.id == tracks[0].id && PlayerRepository.state.value.isPlaying }
        awaitActualTrack(tracks[0].id)

        android.os.SystemClock.sleep(1_600L)
        main { seekCurrentItem(20_000L) }
        await { PlayerRepository.state.value.positionMs >= 19_000L }
        main { PlayerRepository.previous() }
        await { PlayerRepository.state.value.currentTrack?.id == tracks[0].id && PlayerRepository.state.value.positionMs <= 1_000L }
        main { PlayerRepository.previous() }
        await { PlayerRepository.state.value.currentTrack?.id == tracks.last().id }
        awaitActualTrack(tracks.last().id)

        main { PlayerRepository.toggleShuffle() }
        await {
            var enabled = false
            main { enabled = probe.shuffleModeEnabled }
            enabled
        }

        main { PlayerRepository.cycleRepeatMode() }
        await {
            var mode = Player.REPEAT_MODE_OFF
            main { mode = probe.repeatMode }
            mode == Player.REPEAT_MODE_ALL
        }
        main { PlayerRepository.cycleRepeatMode() }
        await {
            var mode = Player.REPEAT_MODE_OFF
            main { mode = probe.repeatMode }
            mode == Player.REPEAT_MODE_ONE
        }

        reconnect()
        assertTrue(PlayerRepository.state.value.shuffleEnabled)
        assertEquals(RepeatMode.ONE, PlayerRepository.state.value.repeatMode)
        main {
            assertTrue(probe.shuffleModeEnabled)
            assertEquals(Player.REPEAT_MODE_ONE, probe.repeatMode)
        }

        main { PlayerRepository.cycleRepeatMode() }
        await { PlayerRepository.state.value.repeatMode == RepeatMode.OFF }
        main { PlayerRepository.playPause() }
        await { PlayerRepository.state.value.isPlaying }
        main { assertTrue(probe.playWhenReady) }
        main { PlayerRepository.playPause() }
        await { !PlayerRepository.state.value.isPlaying }
        main {
            assertEquals(Player.REPEAT_MODE_OFF, probe.repeatMode)
            assertFalse(probe.playWhenReady)
        }
    }

    @Test fun endOfTrackTimerPausesEvenWithRepeatOne() = withSession {
        main {
            while (PlayerRepository.state.value.repeatMode != RepeatMode.ONE) PlayerRepository.cycleRepeatMode()
            PlayerRepository.setSleepTimerEndOfTrack()
            seekCurrentItem(119800L)
            PlayerRepository.playPause()
        }
        await { !PlayerRepository.state.value.sleepTimerEndOfTrack && !PlayerRepository.state.value.isPlaying }
        await {
            var paused = false
            main { paused = !probe.playWhenReady }
            paused
        }
        main { assertFalse(probe.playWhenReady) }
    }

    private fun assertQueue(ids: List<String>) {
        await {
            var actual: List<String> = emptyList()
            main { actual = (0 until probe.mediaItemCount).map { probe.getMediaItemAt(it).mediaId } }
            val json = JSONArray(saved().getString("queue", "[]"))
            actual == ids && PlayerRepository.state.value.queue.map { it.id } == ids &&
                (0 until json.length()).map { json.getJSONObject(it).getString("id") } == ids
        }
        assertEquals(ids, PlayerRepository.state.value.queue.map { it.id })
        main { assertEquals(ids, (0 until probe.mediaItemCount).map { probe.getMediaItemAt(it).mediaId }) }
        val json = JSONArray(saved().getString("queue", "[]"))
        assertEquals(ids, (0 until json.length()).map { json.getJSONObject(it).getString("id") })
    }

    private fun awaitActualTrack(id: String) = await {
        var actual: String? = null
        main { actual = probe.currentMediaItem?.mediaId }
        actual == id
    }

    private fun reconnect() {
        val current = PlayerRepository.state.value.currentTrack?.id
        main {
            PlayerRepository.stop()
            probe.release()
            context.stopService(Intent(context, PlaybackService::class.java))
        }
        instrumentation.waitForIdleSync()
        main { PlayerRepository.connect(context) }
        await { PlayerRepository.state.value.currentTrack?.id == current }
        probe = newProbe()
    }

    private fun newProbe(): MediaController {
        lateinit var future: ListenableFuture<MediaController>
        main {
            future = MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java)))
                .buildAsync()
        }
        return future.get(10, TimeUnit.SECONDS)
    }

    private fun saved() = context.getSharedPreferences("player_state", Context.MODE_PRIVATE)
    private fun seekCurrentItem(positionMs: Long) {
        val progress = PlayerRepository.playerProgressState.value
        val mediaId = checkNotNull(progress.mediaId)
        val mediaUri = checkNotNull(progress.mediaUri)
        check(PlayerRepository.seekTo(positionMs, mediaId, mediaUri, progress.mediaItemIndex))
    }
    private fun main(block: () -> Unit) = instrumentation.runOnMainSync(block)
    private fun await(condition: () -> Boolean) {
        val deadline = android.os.SystemClock.elapsedRealtime() + 20000
        while (!condition()) {
            check(android.os.SystemClock.elapsedRealtime() < deadline) { "Player operation timed out" }
            Thread.sleep(50)
        }
        instrumentation.waitForIdleSync()
    }

    private fun withSession(test: (List<PlayableTrack>) -> Unit) {
        val original = saved().all.toMap()
        val restore = runBlocking { SettingsRepository.showLastTrackOnStart(context).first() }
        runBlocking { SettingsRepository.setShowLastTrackOnStart(context, true) }
        val files = (0..3).map { File(context.cacheDir, "queue-regression-$it.wav") }
        val size = 8000 * 2 * 120
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(size + 36).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1).putShort(1).putInt(8000).putInt(16000)
            .putShort(2).putShort(16).put("data".toByteArray()).putInt(size).array()
        files.forEach { file -> file.outputStream().use { it.write(header); it.write(ByteArray(size)) } }
        val tracks = files.mapIndexed { index, file -> PlayableTrack("queue-$index", "Queue $index", "SounDo QA", Uri.fromFile(file)) }
        val activity = ActivityScenario.launch(MainActivity::class.java)
        try {
            main { PlayerRepository.playQueue(context, tracks) }
            await { PlayerRepository.state.value.currentTrack?.id == tracks[0].id && PlayerRepository.state.value.isPlaying }
            main {
                PlayerRepository.playPause()
                PlayerRepository.setPlaybackSpeed(1f)
                while (PlayerRepository.state.value.repeatMode != RepeatMode.OFF) PlayerRepository.cycleRepeatMode()
            }
            probe = newProbe()
            await {
                var paused = false
                main { paused = !probe.playWhenReady }
                paused && !PlayerRepository.state.value.isPlaying
            }
            test(tracks)
        } finally {
            main {
                if (::probe.isInitialized) probe.release()
                PlayerRepository.stop()
            }
            activity.onActivity { it.finishAndRemoveTask() }
            activity.close()
            runBlocking { SettingsRepository.setShowLastTrackOnStart(context, restore) }
            val editor = saved().edit().clear()
            original.forEach { (key, value) ->
                when (value) {
                    is String -> editor.putString(key, value)
                    is Int -> editor.putInt(key, value)
                    is Long -> editor.putLong(key, value)
                    is Float -> editor.putFloat(key, value)
                    is Boolean -> editor.putBoolean(key, value)
                }
            }
            check(editor.commit())
            files.forEach { it.delete() }
        }
    }
}
