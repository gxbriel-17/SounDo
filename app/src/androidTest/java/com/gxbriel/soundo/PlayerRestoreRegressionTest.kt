package com.gxbriel.soundo

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.gxbriel.soundo.playback.PlayableTrack
import com.gxbriel.soundo.playback.PlayerRepository
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** Real service/task teardown, rather than just checking that the preferences were written. */
class PlayerRestoreRegressionTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test fun removingTaskRestoresLastQueueItemAndPositionPaused() = withSavedSession { tracks ->
        runBlocking { SettingsRepository.setShowLastTrackOnStart(context, true) }
        var activity = ActivityScenario.launch(MainActivity::class.java)
        try {
            playPausedSecondTrack(tracks)
            closeTask(activity)
            val prefs = context.getSharedPreferences("player_state", Context.MODE_PRIVATE)
            assertEquals(1, prefs.getInt("index", -1))
            assertEquals(47000L, prefs.getLong("position", -1))
            activity = ActivityScenario.launch(MainActivity::class.java)
            await { PlayerRepository.state.value.currentTrack?.id == tracks[1].id }
            await { PlayerRepository.state.value.durationMs > 0 }
            assertEquals(2, PlayerRepository.state.value.queueSize)
            assertEquals(47000L, PlayerRepository.state.value.positionMs)
            assertFalse(PlayerRepository.state.value.isPlaying)
        } finally {
            closeTask(activity, stopPlayback = true)
        }
    }

    @Test fun disabledRestoreKeepsStartupEmptyAndDoesNotInterruptExistingPlayback() = withSavedSession { tracks ->
        runBlocking { SettingsRepository.setShowLastTrackOnStart(context, true) }
        var activity = ActivityScenario.launch(MainActivity::class.java)
        try {
            playPausedSecondTrack(tracks)
            runBlocking { SettingsRepository.setShowLastTrackOnStart(context, false) }
            activity.recreate()
            assertEquals(tracks[1].id, PlayerRepository.state.value.currentTrack?.id)
            closeTask(activity)
            activity = ActivityScenario.launch(MainActivity::class.java)
            // Await a real connection by querying its session through a new controller.
            val token = androidx.media3.session.SessionToken(context, android.content.ComponentName(context,
                com.gxbriel.soundo.playback.PlaybackService::class.java))
            lateinit var future: com.google.common.util.concurrent.ListenableFuture<androidx.media3.session.MediaController>
            main { future = androidx.media3.session.MediaController.Builder(context, token).buildAsync() }
            val probe = future.get(10, java.util.concurrent.TimeUnit.SECONDS)
            try {
                instrumentation.waitForIdleSync()
                Thread.sleep(500)
                assertNull(PlayerRepository.state.value.currentTrack)
                assertFalse(PlayerRepository.state.value.isPlaying)
            } finally {
                main { probe.release() }
            }
            main { PlayerRepository.playTrack(context, tracks[0]) }
            await { PlayerRepository.state.value.currentTrack?.id == tracks[0].id }
            main { PlayerRepository.playPause() }
        } finally {
            closeTask(activity, stopPlayback = true)
        }
    }

    @Test fun closingMiniPlayerRetainsLastTrackForNextLaunch() = withSavedSession { tracks ->
        runBlocking { SettingsRepository.setShowLastTrackOnStart(context, true) }
        var activity = ActivityScenario.launch(MainActivity::class.java)
        try {
            playPausedSecondTrack(tracks)
            main { PlayerRepository.stop() }
            await { PlayerRepository.state.value.currentTrack == null }
            closeTask(activity)
            activity = ActivityScenario.launch(MainActivity::class.java)
            await { PlayerRepository.state.value.currentTrack?.id == tracks[1].id }
            assertEquals(47000L, PlayerRepository.state.value.positionMs)
            assertFalse(PlayerRepository.state.value.isPlaying)
        } finally {
            closeTask(activity, stopPlayback = true)
        }
    }

    private fun seekCurrentItem(positionMs: Long) {
        val progress = PlayerRepository.playerProgressState.value
        val mediaId = checkNotNull(progress.mediaId)
        val mediaUri = checkNotNull(progress.mediaUri)
        check(PlayerRepository.seekTo(positionMs, mediaId, mediaUri, progress.mediaItemIndex))
    }

    private fun playPausedSecondTrack(tracks: List<PlayableTrack>) {
        main { PlayerRepository.playQueue(context, tracks) }
        await { PlayerRepository.state.value.isPlaying }
        main { PlayerRepository.next() }
        await { PlayerRepository.state.value.currentTrack?.id == tracks[1].id && PlayerRepository.state.value.isPlaying }
        main { PlayerRepository.playPause(); seekCurrentItem(47000L) }
        await { !PlayerRepository.state.value.isPlaying && PlayerRepository.state.value.positionMs == 47000L }
    }

    private fun closeTask(activity: ActivityScenario<MainActivity>, stopPlayback: Boolean = false) {
        // A restored paused service may be bound-only, so Android need not call onTaskRemoved.
        if (stopPlayback) main { PlayerRepository.stop() }
        if (activity.state != androidx.lifecycle.Lifecycle.State.DESTROYED) {
            activity.onActivity { it.finishAndRemoveTask() }
        }
        activity.close()
        await { PlayerRepository.state.value.currentTrack == null }
    }

    private fun main(block: () -> Unit) = instrumentation.runOnMainSync(block)

    private fun await(condition: () -> Boolean) {
        val deadline = android.os.SystemClock.elapsedRealtime() + 15000
        while (!condition()) {
            check(android.os.SystemClock.elapsedRealtime() < deadline) { "Timed out waiting for player lifecycle" }
            Thread.sleep(50)
        }
        instrumentation.waitForIdleSync()
    }

    private fun withSavedSession(test: (List<PlayableTrack>) -> Unit) {
        val prefs = context.getSharedPreferences("player_state", Context.MODE_PRIVATE)
        val originalPrefs = prefs.all.toMap()
        val originalSetting = runBlocking { SettingsRepository.showLastTrackOnStart(context).first() }
        val audio = File(context.cacheDir, "restore-regression.wav")
        val dataSize = 8000 * 2 * 120
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(dataSize + 36).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1).putShort(1).putInt(8000).putInt(16000)
            .putShort(2).putShort(16).put("data".toByteArray()).putInt(dataSize).array()
        audio.outputStream().use { it.write(header); it.write(ByteArray(dataSize)) }
        val first = PlayableTrack("restore-first", "Restore fixture 1", "SounDo QA", Uri.fromFile(audio))
        try {
            test(listOf(first, first.copy(id = "restore-second", title = "Restore fixture 2")))
        } finally {
            runBlocking { SettingsRepository.setShowLastTrackOnStart(context, originalSetting) }
            val editor = prefs.edit().clear()
            originalPrefs.forEach { (key, value) ->
                when (value) {
                    is String -> editor.putString(key, value)
                    is Int -> editor.putInt(key, value)
                    is Long -> editor.putLong(key, value)
                    is Float -> editor.putFloat(key, value)
                    is Boolean -> editor.putBoolean(key, value)
                }
            }
            check(editor.commit())
            audio.delete()
        }
    }
}
