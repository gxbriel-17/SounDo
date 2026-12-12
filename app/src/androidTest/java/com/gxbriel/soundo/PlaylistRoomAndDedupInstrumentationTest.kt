package com.gxbriel.soundo

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gxbriel.soundo.backend.PlaylistSessionRecovery
import com.gxbriel.soundo.backend.SaveResult
import com.gxbriel.soundo.backend.StorageManager
import com.gxbriel.soundo.backend.TrackQueueState
import com.gxbriel.soundo.library.PlaylistDownloadSessionEntity
import com.gxbriel.soundo.library.PlaylistDownloadTaskEntity
import com.gxbriel.soundo.library.SoundoDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class PlaylistRoomAndDedupInstrumentationTest {

    @Test
    fun roomPersists1000TaskSessionAndRecoversAfterReopen() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dbName = "playlist_recovery_scale_${System.nanoTime()}.db"
        val sessionId = "https://soundcloud.com/test-user/sets/scale-1000"
        val now = System.currentTimeMillis()

        val db1 = Room.databaseBuilder(context, SoundoDatabase::class.java, dbName).build()
        try {
            val tasks = (1..1000).map { pos ->
                val status = when {
                    pos <= 437 -> "COMPLETED"
                    pos == 438 -> "DOWNLOADING"
                    pos in 439..448 -> "FAILED"
                    else -> "QUEUED"
                }
                PlaylistDownloadTaskEntity(
                    sessionId = sessionId,
                    position = pos,
                    trackUrl = "https://soundcloud.com/test-user/track-$pos",
                    trackId = "scale_track_$pos",
                    title = "Scale Track $pos",
                    artist = "Scale Artist",
                    artworkUrl = null,
                    durationSeconds = 180,
                    status = status,
                    error = if (status == "FAILED") "network timeout" else null,
                    fileUri = if (status == "COMPLETED") "content://media/external/audio/media/$pos" else null,
                    bytes = if (status == "COMPLETED") 1_000_000L else null,
                    updatedAtMs = now,
                )
            }
            val session = PlaylistDownloadSessionEntity(
                id = sessionId,
                playlistUrl = sessionId,
                title = "Scale 1000",
                author = "Scale Artist",
                coverUrl = null,
                totalTracks = 1000,
                completedTracks = 437,
                failedTracks = 10,
                skippedTracks = 0,
                status = "DOWNLOADING",
                createdAtMs = now,
                updatedAtMs = now,
            )
            db1.libraryDao().replacePlaylistSession(session, tasks)
        } finally {
            db1.close()
        }

        // Simulate process restart by opening a fresh Room instance on the same DB file
        val db2 = Room.databaseBuilder(context, SoundoDatabase::class.java, dbName).build()
        try {
            val dao = db2.libraryDao()
            dao.resetInterruptedTasks(sessionId)
            val active = dao.getActivePlaylistSessions()
            assertTrue(active.any { it.id == sessionId })

            val recoveredSession = dao.getPlaylistSession(sessionId)
            assertNotNull(recoveredSession)
            val recoveredTasks = dao.getTasksForSession(sessionId)
            assertEquals(1000, recoveredTasks.size)

            val queue = PlaylistSessionRecovery.toQueue(recoveredSession!!, recoveredTasks)
            assertEquals(437, queue.items.count { it.downloadState == TrackQueueState.COMPLETED })
            assertEquals(10, queue.items.count { it.downloadState == TrackQueueState.FAILED })
            assertEquals(553, queue.items.count { it.downloadState == TrackQueueState.WAITING })
            assertEquals(0, queue.items.count { it.downloadState == TrackQueueState.DOWNLOADING })
            assertEquals(TrackQueueState.WAITING, queue.items[437].downloadState)
        } finally {
            db2.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun mediaStoreDeduplicationPreventsPhysicalDuplicates() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val temp = File(context.cacheDir, "playlist-dedup-fixture-${System.nanoTime()}.wav")
        writeShortWav(temp, durationMs = 2_000L)

        val fileName = "SounDo QA Dedup - Fixture Track.wav"
        var createdUri: android.net.Uri? = null
        try {
            val first = StorageManager.saveAudioFileAtomic(
                context = context,
                sourceFile = temp,
                desiredFileName = fileName,
                mimeType = "audio/wav",
                artist = "SounDo QA Dedup",
                title = "Fixture Track",
                durationMs = 2_000L,
                sourceTrackId = "qa_playlist_dedup_fixture_1",
            )
            assertTrue(first is SaveResult.Created)
            createdUri = first.audio.uri

            val second = StorageManager.saveAudioFileAtomic(
                context = context,
                sourceFile = temp,
                desiredFileName = fileName,
                mimeType = "audio/wav",
                artist = "SounDo QA Dedup",
                title = "Fixture Track",
                durationMs = 2_000L,
                sourceTrackId = "qa_playlist_dedup_fixture_1",
            )
            assertTrue(second is SaveResult.Existing)
            assertEquals(first.audio.uri, second.audio.uri)
        } finally {
            temp.delete()
            createdUri?.let { StorageManager.deleteSavedAudio(context, it) }
        }
    }

    private fun writeShortWav(file: File, durationMs: Long) {
        val sampleRate = 8_000
        val sampleCount = (sampleRate * durationMs / 1_000L).toInt()
        val dataSize = sampleCount * 2
        val header = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(dataSize + 36).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1.toShort()).putShort(1.toShort()).putInt(sampleRate)
            .putInt(sampleRate * 2).putShort(2.toShort()).putShort(16.toShort())
            .put("data".toByteArray()).putInt(dataSize).array()
        file.outputStream().use { output ->
            output.write(header)
            output.write(ByteArray(dataSize))
        }
    }
}
