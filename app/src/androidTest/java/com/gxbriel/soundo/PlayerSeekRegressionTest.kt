package com.gxbriel.soundo

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gxbriel.soundo.playback.PlayableTrack
import com.gxbriel.soundo.playback.PlayerRepository
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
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
    fun seekOnDownloadedLibraryTracks() {
        assumeTrue("Requires explicit library playback opt-in", InstrumentationRegistry.getArguments().getString("runLibrarySeek") == "true")
        val projection = arrayOf(
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.SIZE, MediaStore.MediaColumns.VOLUME_NAME,
        )
        val tracks = context.contentResolver.query(
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL), projection,
            "${MediaStore.MediaColumns.RELATIVE_PATH} IN (?, ?) AND ${MediaStore.Audio.Media.DURATION} > 0 AND ${MediaStore.Audio.Media.SIZE} > 0",
            arrayOf("Music/SaunDo/", "Music/SounDo-Release-QA/"), "${MediaStore.Audio.Media._ID} ASC",
        )?.use { cursor ->
            buildList {
                while (size < 3 && cursor.moveToNext()) {
                    val id = cursor.getLong(0)
                    val volume = cursor.getString(5)
                    add(PlayableTrack(
                        id = "library-seek-$volume-$id", title = cursor.getString(1).orEmpty(),
                        artist = cursor.getString(2).orEmpty(),
                        uri = ContentUris.withAppendedId(MediaStore.Audio.Media.getContentUri(volume), id),
                        durationMs = cursor.getLong(3), bytes = cursor.getLong(4),
                    ))
                }
            }
        }.orEmpty()
        assumeTrue("At least one non-empty downloaded track with a reported duration is required", tracks.isNotEmpty())
        try {
            tracks.forEachIndexed { trackIndex, track ->
                Log.i("PlayerSeekLibrary", "trackIndex=$trackIndex durationMs=${track.durationMs}")
                instrumentation.runOnMainSync { PlayerRepository.playQueue(context, listOf(track)) }
                await("downloaded track becomes seekable") {
                    val progress = PlayerRepository.playerProgressState.value
                    progress.isSeekable && progress.durationMs > 0L && progress.mediaId == track.id &&
                        progress.mediaUri == track.uri.toString()
                }
                val durationMs = PlayerRepository.playerProgressState.value.durationMs
                val lastSeekableMs = (durationMs - 1L).coerceAtLeast(0L)
                listOf(0.25, 0.50, 0.75, 0.90, 0.25)
                    .map { ratio -> (durationMs * ratio).toLong().coerceIn(0L, lastSeekableMs) }
                    .distinct()
                    .forEach { target ->
                        instrumentation.runOnMainSync {
                            assertTrue(PlayerRepository.seekTo(target, track.id, track.uri.toString(), 0))
                        }
                        awaitPosition(track.id, target, mediaItemIndex = 0)
                        val actualMs = PlayerRepository.playerProgressState.value.positionMs
                        Log.i("PlayerSeekLibrary", "trackIndex=$trackIndex targetMs=$target actualMs=$actualMs")
                    }
            }
        } finally {
            instrumentation.runOnMainSync { PlayerRepository.clearQueue(context) }
        }
    }

    @Test
    fun seekOnRealVariableBitrateMp3UsesMediaStoreContentUri() {
        val track = queryOwnerMp3Fixture("fixture-03.mp3")
        assumeTrue("Owner-provided fixture-03.mp3 is not indexed", track != null)
        val fixture = checkNotNull(track)
        assertTrue("Expected a MediaStore content URI, got ${fixture.uri}", fixture.uri.scheme == "content")
        assertTrue("Expected a long MP3 fixture, duration=${fixture.durationMs}", fixture.durationMs > 180_000L)

        try {
            instrumentation.runOnMainSync { PlayerRepository.playQueue(context, listOf(fixture)) }
            await("real MP3 becomes seekable") {
                val progress = PlayerRepository.playerProgressState.value
                PlayerRepository.state.value.currentTrack?.id == fixture.id && progress.isSeekable &&
                    progress.mediaId == fixture.id && progress.mediaUri == fixture.uri.toString()
            }

            instrumentation.runOnMainSync { assertTrue(PlayerRepository.seekTo(10_000L, fixture.id, fixture.uri.toString(), 0)) }
            awaitPosition(fixture.id, 10_000L, mediaItemIndex = 0)
            instrumentation.runOnMainSync { assertTrue(PlayerRepository.seekTo(60_000L, fixture.id, fixture.uri.toString(), 0)) }
            awaitPosition(fixture.id, 60_000L, mediaItemIndex = 0)
            instrumentation.runOnMainSync { assertTrue(PlayerRepository.seekTo(90_000L, fixture.id, fixture.uri.toString(), 0)) }
            awaitPosition(fixture.id, 90_000L, mediaItemIndex = 0)
        } finally {
            instrumentation.runOnMainSync { PlayerRepository.clearQueue(context) }
        }
    }

    @Test
    fun seekOnRealConstantBitrateMp3UsesMediaStoreContentUri() {
        val track = queryOwnerMp3Fixture("fixture-01.mp3")
        assumeTrue("Owner-provided fixture-01.mp3 is not indexed", track != null)
        val fixture = checkNotNull(track)
        assertTrue("Expected a MediaStore content URI, got ${fixture.uri}", fixture.uri.scheme == "content")
        assertTrue("Expected a seekable MP3 fixture, duration=${fixture.durationMs}", fixture.durationMs > 30_000L)

        try {
            instrumentation.runOnMainSync { PlayerRepository.playQueue(context, listOf(fixture)) }
            await("real CBR MP3 becomes seekable") {
                val progress = PlayerRepository.playerProgressState.value
                PlayerRepository.state.value.currentTrack?.id == fixture.id && progress.isSeekable &&
                    progress.mediaId == fixture.id && progress.mediaUri == fixture.uri.toString()
            }
            instrumentation.runOnMainSync { assertTrue(PlayerRepository.seekTo(10_000L, fixture.id, fixture.uri.toString(), 0)) }
            awaitPosition(fixture.id, 10_000L, mediaItemIndex = 0)
            instrumentation.runOnMainSync { assertTrue(PlayerRepository.seekTo(30_000L, fixture.id, fixture.uri.toString(), 0)) }
            awaitPosition(fixture.id, 30_000L, mediaItemIndex = 0)
        } finally {
            instrumentation.runOnMainSync { PlayerRepository.clearQueue(context) }
        }
    }

    @Test
    fun media3SeekTargetsPlayTheirDistinctAudioMarkers() = runBlocking {
        val audio = createMarkedWav(context, "seek-audible-markers.wav")
        val track = PlayableTrack(
            id = "seek-audible-markers",
            title = "Seek audible markers",
            artist = "SounDo test fixture",
            uri = Uri.fromFile(audio),
            durationMs = 55_000L,
        )
        try {
            instrumentation.runOnMainSync { PlayerRepository.playQueue(context, listOf(track)) }
            await("marked WAV becomes seekable") {
                val progress = PlayerRepository.playerProgressState.value
                PlayerRepository.state.value.currentTrack?.id == track.id && progress.isSeekable
            }
            delay(600L)

            listOf(10_000L, 30_000L, 40_000L).forEach { targetMs ->
                val requestElapsedMs = SystemClock.elapsedRealtime()
                instrumentation.runOnMainSync {
                    assertTrue(PlayerRepository.seekTo(targetMs, track.id, track.uri.toString(), 0))
                }
                Log.i("PlayerSeekAudioMarkers", "marker_seek targetMs=$targetMs requestElapsedMs=$requestElapsedMs")
                await("Media3 approaches marker at ${targetMs}ms", timeoutMs = 2_000L) {
                    val progress = PlayerRepository.playerProgressState.value
                    progress.mediaId == track.id && progress.mediaItemIndex == 0 &&
                        progress.positionMs in targetMs..(targetMs + 900L)
                }
                // The 3 s tone lets host playback capture identify output after each real seek.
                delay(1_500L)
            }
        } finally {
            instrumentation.runOnMainSync { PlayerRepository.clearQueue(context) }
            audio.delete()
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

    private fun createMarkedWav(context: Context, name: String): File {
        val sampleRate = 8_000
        val durationSeconds = 55
        val dataSize = sampleRate * 2 * durationSeconds
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(dataSize + 36).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1.toShort()).putShort(1.toShort()).putInt(sampleRate)
            .putInt(sampleRate * 2).putShort(2.toShort()).putShort(16.toShort())
            .put("data".toByteArray()).putInt(dataSize).array()
        val file = File(context.cacheDir, name)
        file.outputStream().use { output ->
            output.write(header)
            val pcm = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
            for (sampleIndex in 0 until sampleRate * durationSeconds) {
                val frequency = when {
                    sampleIndex in sampleRate..<(sampleRate * 4) -> 250.0
                    sampleIndex in (sampleRate * 10)..<(sampleRate * 13) -> 440.0
                    sampleIndex in (sampleRate * 30)..<(sampleRate * 33) -> 880.0
                    sampleIndex in (sampleRate * 40)..<(sampleRate * 43) -> 1_320.0
                    else -> null
                }
                val sample = frequency?.let {
                    (12_000.0 * kotlin.math.sin(2.0 * Math.PI * it * sampleIndex / sampleRate)).toInt()
                } ?: 0
                pcm.putShort(sample.toShort())
            }
            output.write(pcm.array())
        }
        return file
    }
}
