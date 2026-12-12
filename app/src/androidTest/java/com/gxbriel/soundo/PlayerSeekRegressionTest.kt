package com.gxbriel.soundo

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gxbriel.soundo.playback.PlayableTrack
import com.gxbriel.soundo.playback.PlayerRepository
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlayerSeekRegressionTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test
    fun seekStaysBoundToCurrentMediaItemAndUsesItsConfirmedPosition() {
        val audio = createSilentWav(context, "seek-regression-fixture.wav", durationSeconds = 180)
        val uri = Uri.fromFile(audio)
        val first = PlayableTrack("seek-first", "First", "Test", uri, durationMs = 180_000L)
        val second = PlayableTrack("seek-second", "Second", "Test", uri, durationMs = 180_000L)

        try {
            instrumentation.runOnMainSync { PlayerRepository.playQueue(context, listOf(first, second)) }
            await("first fixture becomes seekable") {
                val progress = PlayerRepository.playerProgressState.value
                PlayerRepository.state.value.currentTrack?.id == first.id && progress.isSeekable &&
                    progress.mediaItemIndex == 0 && progress.mediaId == first.id && progress.mediaUri == uri.toString()
            }

            instrumentation.runOnMainSync {
                assertFalse(PlayerRepository.seekTo(10_000L, second.id, uri.toString(), 1))
                assertTrue(PlayerRepository.seekTo(12_000L, first.id, uri.toString(), 0))
            }
            awaitPosition(first.id, 12_000L)

            instrumentation.runOnMainSync { PlayerRepository.next() }
            await("second fixture becomes current") {
                val progress = PlayerRepository.playerProgressState.value
                PlayerRepository.state.value.currentTrack?.id == second.id && progress.isSeekable &&
                    progress.mediaItemIndex == 1 && progress.mediaId == second.id && progress.mediaUri == uri.toString()
            }
            instrumentation.runOnMainSync {
                assertFalse(PlayerRepository.seekTo(10_000L, first.id, uri.toString(), 0))
                assertTrue(PlayerRepository.seekTo(40_000L, second.id, uri.toString(), 1))
            }
            awaitPosition(second.id, 40_000L)
        } finally {
            instrumentation.runOnMainSync { PlayerRepository.clearQueue(context) }
            audio.delete()
        }
    }

    @Test
    fun seekDistinguishesRepeatedQueueOccurrenceWithSameIdAndUri() {
        val audio = createSilentWav(context, "seek-duplicate-occurrence-fixture.wav", durationSeconds = 180)
        val uri = Uri.fromFile(audio)
        val repeated = PlayableTrack("seek-repeated", "Repeated", "Test", uri, durationMs = 180_000L)

        try {
            instrumentation.runOnMainSync { PlayerRepository.playQueue(context, listOf(repeated, repeated)) }
            await("first repeated occurrence becomes seekable") {
                val progress = PlayerRepository.playerProgressState.value
                progress.isSeekable && progress.mediaItemIndex == 0 && progress.mediaId == repeated.id &&
                    progress.mediaUri == uri.toString()
            }
            instrumentation.runOnMainSync {
                assertFalse(PlayerRepository.seekTo(10_000L, repeated.id, uri.toString(), 1))
                assertTrue(PlayerRepository.seekTo(18_000L, repeated.id, uri.toString(), 0))
            }
            awaitPosition(repeated.id, 18_000L, mediaItemIndex = 0)

            instrumentation.runOnMainSync { PlayerRepository.next() }
            await("second repeated occurrence becomes current") {
                val progress = PlayerRepository.playerProgressState.value
                progress.isSeekable && progress.mediaItemIndex == 1 && progress.mediaId == repeated.id &&
                    progress.mediaUri == uri.toString()
            }
            instrumentation.runOnMainSync {
                assertFalse(PlayerRepository.seekTo(10_000L, repeated.id, uri.toString(), 0))
                assertTrue(PlayerRepository.seekTo(42_000L, repeated.id, uri.toString(), 1))
            }
            awaitPosition(repeated.id, 42_000L, mediaItemIndex = 1)
        } finally {
            instrumentation.runOnMainSync { PlayerRepository.clearQueue(context) }
            audio.delete()
        }
    }

    @Test
    fun seekOnRealVariableBitrateMp3UsesMediaStoreContentUri() {
        val track = queryOwnerMp3Fixture("fixture-03.mp3") ?: return
        assertTrue("Expected a MediaStore content URI, got ${track.uri}", track.uri.scheme == "content")
        assertTrue("Expected a long MP3 fixture, duration=${track.durationMs}", track.durationMs > 180_000L)

        try {
            instrumentation.runOnMainSync { PlayerRepository.playQueue(context, listOf(track)) }
            await("real MP3 becomes seekable") {
                val progress = PlayerRepository.playerProgressState.value
                PlayerRepository.state.value.currentTrack?.id == track.id && progress.isSeekable &&
                    progress.mediaId == track.id && progress.mediaUri == track.uri.toString()
            }

            instrumentation.runOnMainSync { assertTrue(PlayerRepository.seekTo(10_000L, track.id, track.uri.toString(), 0)) }
            awaitPosition(track.id, 10_000L, mediaItemIndex = 0)
            instrumentation.runOnMainSync { assertTrue(PlayerRepository.seekTo(90_000L, track.id, track.uri.toString(), 0)) }
            awaitPosition(track.id, 90_000L, mediaItemIndex = 0)
        } finally {
            instrumentation.runOnMainSync { PlayerRepository.clearQueue(context) }
        }
    }

    @Test
    fun seekOnRealConstantBitrateMp3UsesMediaStoreContentUri() {
        val track = queryOwnerMp3Fixture("fixture-01.mp3") ?: return
        assertTrue("Expected a MediaStore content URI, got ${track.uri}", track.uri.scheme == "content")
        assertTrue("Expected a seekable MP3 fixture, duration=${track.durationMs}", track.durationMs > 30_000L)

        try {
            instrumentation.runOnMainSync { PlayerRepository.playQueue(context, listOf(track)) }
            await("real CBR MP3 becomes seekable") {
                val progress = PlayerRepository.playerProgressState.value
                PlayerRepository.state.value.currentTrack?.id == track.id && progress.isSeekable &&
                    progress.mediaId == track.id && progress.mediaUri == track.uri.toString()
            }
            instrumentation.runOnMainSync { assertTrue(PlayerRepository.seekTo(10_000L, track.id, track.uri.toString(), 0)) }
            awaitPosition(track.id, 10_000L, mediaItemIndex = 0)
            instrumentation.runOnMainSync { assertTrue(PlayerRepository.seekTo(30_000L, track.id, track.uri.toString(), 0)) }
            awaitPosition(track.id, 30_000L, mediaItemIndex = 0)
        } finally {
            instrumentation.runOnMainSync { PlayerRepository.clearQueue(context) }
        }
    }

    private fun queryOwnerMp3Fixture(displayName: String): PlayableTrack? {
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.MediaColumns.VOLUME_NAME,
        )
        val selection = "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND ${MediaStore.MediaColumns.RELATIVE_PATH} = ?"
        val cursor = context.contentResolver.query(
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL),
            projection,
            selection,
            arrayOf(displayName, "Music/SounDo-Release-QA/"),
            null,
        ) ?: return null
        cursor.use { c ->
            assumeTrue("Owner-provided Music/SounDo-Release-QA/$displayName is not installed", c.moveToFirst())
            val id = c.getLong(c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID))
            val volume = c.getString(c.getColumnIndexOrThrow(MediaStore.MediaColumns.VOLUME_NAME))
            val itemUri = ContentUris.withAppendedId(MediaStore.Audio.Media.getContentUri(volume), id)
            return PlayableTrack(
                id = "device-$volume-$id",
                title = c.getString(c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)).orEmpty(),
                artist = c.getString(c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)).orEmpty(),
                uri = itemUri,
                durationMs = c.getLong(c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)),
                bytes = c.getLong(c.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)),
            )
        }
    }

    private fun awaitPosition(mediaId: String, targetMs: Long, mediaItemIndex: Int = -1) {
        // Let the pending visual target expire, then assert the position Media3 reports.
        Thread.sleep(900L)
        await("Media3 confirms the requested seek position") {
            val progress = PlayerRepository.playerProgressState.value
            progress.mediaId == mediaId && progress.isSeekable &&
                (mediaItemIndex == -1 || progress.mediaItemIndex == mediaItemIndex) &&
                progress.positionMs in (targetMs - 1_000L)..(targetMs + 4_000L)
        }
    }

    private fun await(description: String, timeoutMs: Long = 15_000L, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return
            Thread.sleep(25L)
        }
        assertTrue("Timed out waiting for $description", condition())
    }

    private fun createSilentWav(context: Context, name: String, durationSeconds: Int): File {
        val sampleRate = 8_000
        val dataSize = sampleRate * 2 * durationSeconds
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(dataSize + 36).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1.toShort()).putShort(1.toShort()).putInt(sampleRate)
            .putInt(sampleRate * 2).putShort(2.toShort()).putShort(16.toShort())
            .put("data".toByteArray()).putInt(dataSize).array()
        val file = File(context.cacheDir, name)
        file.outputStream().use { output ->
            output.write(header)
            val silence = ByteArray(sampleRate * 2)
            repeat(durationSeconds) { output.write(silence) }
        }
        return file
    }
}
