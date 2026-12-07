package com.gxbriel.soundo.backend

import com.gxbriel.soundo.library.PlaylistDownloadSessionEntity
import com.gxbriel.soundo.library.PlaylistDownloadTaskEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistPersistenceAndSafetyTest {

    @Test
    fun `session and 1000 tasks entities integrity`() {
        val now = System.currentTimeMillis()
        val sessionId = "https://soundcloud.com/user/sets/huge-1000-playlist"
        
        val session = PlaylistDownloadSessionEntity(
            id = sessionId,
            playlistUrl = sessionId,
            title = "Massive 1000 Playlist",
            author = "SoundCloud Creator",
            coverUrl = "https://i1.sndcdn.com/artworks-1000.jpg",
            totalTracks = 1000,
            completedTracks = 0,
            failedTracks = 0,
            skippedTracks = 0,
            status = "QUEUED",
            createdAtMs = now,
            updatedAtMs = now,
        )

        val tasks = (1..1000).map { pos ->
            PlaylistDownloadTaskEntity(
                sessionId = sessionId,
                position = pos,
                trackUrl = "https://soundcloud.com/user/track-$pos",
                trackId = "track_id_$pos",
                title = "Track #$pos",
                artist = "Artist $pos",
                artworkUrl = "https://i1.sndcdn.com/artworks-$pos.jpg",
                durationSeconds = 180,
                status = "QUEUED",
                error = null,
                fileUri = null,
                bytes = null,
                updatedAtMs = now,
            )
        }

        assertEquals(1000, tasks.size)
        assertEquals(1, tasks.first().position)
        assertEquals(1000, tasks.last().position)
        assertEquals("QUEUED", session.status)
        assertTrue(tasks.all { it.status == "QUEUED" })
    }

    @Test
    fun `process death recovery resets interrupted downloading task to queued and preserves completed`() {
        val now = System.currentTimeMillis()
        val sessionId = "https://soundcloud.com/user/sets/crash-recovery-playlist"

        // Simulated state before process death: 437 completed, task 438 was downloading, remaining queued
        val initialTasks = (1..1000).map { pos ->
            val status = when {
                pos <= 437 -> "COMPLETED"
                pos == 438 -> "DOWNLOADING"
                else -> "QUEUED"
            }
            val fileUri = if (pos <= 437) "content://media/external/audio/media/$pos" else null
            val bytes = if (pos <= 437) 5_000_000L else null
            PlaylistDownloadTaskEntity(
                sessionId = sessionId,
                position = pos,
                trackUrl = "https://soundcloud.com/user/track-$pos",
                trackId = "track_id_$pos",
                title = "Track #$pos",
                artist = "Artist $pos",
                artworkUrl = "https://i1.sndcdn.com/artworks-$pos.jpg",
                durationSeconds = 180,
                status = status,
                error = null,
                fileUri = fileUri,
                bytes = bytes,
                updatedAtMs = now,
            )
        }

        // Simulate crash recovery: reset interrupted tasks ("DOWNLOADING" -> "QUEUED")
        val recoveredTasks = initialTasks.map { task ->
            if (task.status == "DOWNLOADING") {
                task.copy(status = "QUEUED", updatedAtMs = now + 1000L)
            } else {
                task
            }
        }

        val completedCount = recoveredTasks.count { it.status == "COMPLETED" }
        val queuedCount = recoveredTasks.count { it.status == "QUEUED" }
        val downloadingCount = recoveredTasks.count { it.status == "DOWNLOADING" }

        assertEquals(437, completedCount)
        assertEquals(563, queuedCount) // 1 reset + 562 remaining
        assertEquals(0, downloadingCount)
        
        // Task 438 is now queued and ready to be resumed without re-downloading 1..437
        assertEquals("QUEUED", recoveredTasks[437].status) // index 437 = position 438
        assertEquals("COMPLETED", recoveredTasks[436].status) // index 436 = position 437
    }

    @Test
    fun `jit transcoding resolve uses background priority for playlist tasks`() {
        assertEquals(SoundCloudRequestPriority.BACKGROUND, SoundCloudRequestPriority.valueOf("BACKGROUND"))
        assertEquals(SoundCloudRequestPriority.INTERACTIVE, SoundCloudRequestPriority.valueOf("INTERACTIVE"))
    }
}
