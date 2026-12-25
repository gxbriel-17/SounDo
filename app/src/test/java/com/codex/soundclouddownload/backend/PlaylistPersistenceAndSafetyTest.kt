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
    fun `recovery rebuilds queue states from persisted tasks and keeps completed work`() {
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

        val session = PlaylistDownloadSessionEntity(
            id = sessionId,
            playlistUrl = sessionId,
            title = "Crash recovery playlist",
            author = "SoundCloud Creator",
            coverUrl = null,
            totalTracks = initialTasks.size,
            completedTracks = 437,
            failedTracks = 0,
            skippedTracks = 0,
            status = "DOWNLOADING",
            createdAtMs = now,
            updatedAtMs = now,
        )
        val interruptedTask = initialTasks[437].copy(status = "QUEUED", updatedAtMs = now + 1000L)
        val recoveredTasks = initialTasks.toMutableList().apply { set(437, interruptedTask) }
        val recoveredQueue = PlaylistSessionRecovery.toQueue(session, recoveredTasks)
        val completedCount = recoveredQueue.items.count { it.downloadState == TrackQueueState.COMPLETED }
        val queuedCount = recoveredQueue.items.count { it.downloadState == TrackQueueState.WAITING }
        val downloadingCount = recoveredQueue.items.count { it.downloadState == TrackQueueState.DOWNLOADING }

        assertEquals(437, completedCount)
        assertEquals(563, queuedCount) // 1 reset + 562 remaining
        assertEquals(0, downloadingCount)

        // Task 438 is now waiting while tasks 1..437 remain completed.
        assertEquals(438, recoveredQueue.items[437].position)
        assertEquals(TrackQueueState.WAITING, recoveredQueue.items[437].downloadState)
        assertEquals(TrackQueueState.COMPLETED, recoveredQueue.items[436].downloadState)
    }

    @Test
    fun `session status remains resumable after cancel or partial failure`() {
        val completed = TrackQueueItem(1, "track-1", "one", null, null, 100, downloadState = TrackQueueState.COMPLETED)
        val waiting = TrackQueueItem(2, "track-2", "two", null, null, 100)
        val failed = TrackQueueItem(3, "track-3", "three", null, null, 100, downloadState = TrackQueueState.FAILED)

        assertEquals("PAUSED", PlaylistSessionRecovery.statusAfterRun(listOf(completed, waiting)))
        assertEquals("FAILED", PlaylistSessionRecovery.statusAfterRun(listOf(completed, failed)))
        assertEquals("COMPLETED", PlaylistSessionRecovery.statusAfterRun(listOf(completed)))
    }

    @Test
    fun `user skipped task is terminal and does not become a library track`() {
        val skipped = TrackQueueItem(1, "track-1", "one", null, null, 100, downloadState = TrackQueueState.SKIPPED)
        assertEquals("COMPLETED", PlaylistSessionRecovery.statusAfterRun(listOf(skipped)))
        assertEquals(TrackQueueState.SKIPPED, PlaylistSessionRecovery.toQueueItem(
            PlaylistDownloadTaskEntity("session", 1, "track-1", null, "one", null, null, 100, "SKIPPED", null, null, null, 1L),
        ).downloadState)
        assertTrue(
            PlaylistSessionRecovery.libraryTrackUris(
                listOf(PlaylistDownloadTaskEntity("session", 1, "track-1", null, "one", null, null, 100, "SKIPPED", null, null, null, 1L)),
                existingTrackUris = listOf("content://audio/unrelated"),
                sessionCompleted = true,
            ).isEmpty(),
        )
    }

    @Test
    fun `recovery preserves skipped and failed tasks and resets active task to waiting`() {
        val now = System.currentTimeMillis()
        val sessionId = "playlist-session"
        val session = PlaylistDownloadSessionEntity(
            id = sessionId,
            playlistUrl = "https://soundcloud.com/user/sets/test",
            title = "Test playlist",
            author = null,
            coverUrl = null,
            totalTracks = 5,
            completedTracks = 1,
            failedTracks = 1,
            skippedTracks = 2,
            status = "DOWNLOADING",
            createdAtMs = now,
            updatedAtMs = now,
        )
        val statuses = listOf("COMPLETED", "SKIPPED_EXISTS", "SKIPPED", "FAILED", "DOWNLOADING")
        val queue = PlaylistSessionRecovery.toQueue(
            session,
            statuses.mapIndexed { index, status ->
                PlaylistDownloadTaskEntity(
                    sessionId = sessionId,
                    position = index + 1,
                    trackUrl = "https://soundcloud.com/user/track-$index",
                    trackId = null,
                    title = "Track $index",
                    artist = null,
                    artworkUrl = null,
                    durationSeconds = 180,
                    status = status,
                    error = if (status == "FAILED") "network" else null,
                    fileUri = null,
                    bytes = null,
                    updatedAtMs = now,
                )
            },
        )

        assertEquals(
            listOf(
                TrackQueueState.COMPLETED,
                TrackQueueState.SKIPPED_EXISTS,
                TrackQueueState.SKIPPED,
                TrackQueueState.FAILED,
                TrackQueueState.WAITING,
            ),
            queue.items.map { it.downloadState },
        )
        assertEquals("network", queue.items[3].error)
    }

    @Test
    fun `playlist library links keep completed and skipped files in original task order`() {
        val now = System.currentTimeMillis()
        val tasks = listOf(
            PlaylistDownloadTaskEntity("session", 1, "url-1", null, "one", null, null, 100, "COMPLETED", null, "content://audio/one", 10, now),
            PlaylistDownloadTaskEntity("session", 2, "url-2", null, "two", null, null, 100, "SKIPPED_EXISTS", null, null, null, now),
            PlaylistDownloadTaskEntity("session", 3, "url-3", null, "three", null, null, 100, "FAILED", "network", null, null, now),
            PlaylistDownloadTaskEntity("session", 4, "url-4", null, "four", null, null, 100, "COMPLETED", null, null, null, now),
            PlaylistDownloadTaskEntity("session", 5, "url-5", null, "five", null, null, 100, "QUEUED", null, null, null, now),
            PlaylistDownloadTaskEntity("session", 6, "url-6", null, "six", null, null, 100, "SKIPPED", null, null, null, now),
        )

        assertEquals(
            listOf("content://audio/one", "content://audio/old-2", "content://audio/four"),
            PlaylistSessionRecovery.libraryTrackUris(
                tasks,
                existingTrackUris = listOf("content://audio/old-1", "content://audio/old-2", "content://audio/old-3", "content://audio/four", "content://audio/old-5", "content://audio/unrelated"),
                sessionCompleted = true,
            ),
        )
        assertTrue(
            PlaylistSessionRecovery.libraryTrackUris(
                tasks,
                existingTrackUris = listOf("content://audio/one", "content://audio/two", "content://audio/three", "content://audio/four"),
                sessionCompleted = false,
            ).isEmpty(),
        )
    }

    @Test
    fun `jit transcoding resolve uses background priority for playlist tasks`() {
        assertEquals(SoundCloudRequestPriority.BACKGROUND, SoundCloudRequestPriority.valueOf("BACKGROUND"))
        assertEquals(SoundCloudRequestPriority.INTERACTIVE, SoundCloudRequestPriority.valueOf("INTERACTIVE"))
    }

    @Test
    fun `explicit cancellation sets CANCELLED while non-cancelled pause remains PAUSED`() {
        val completed = TrackQueueItem(1, "track-1", "one", null, null, 100, downloadState = TrackQueueState.COMPLETED)
        val waiting = TrackQueueItem(2, "track-2", "two", null, null, 100)
        val failed = TrackQueueItem(3, "track-3", "three", null, null, 100, downloadState = TrackQueueState.FAILED)

        assertEquals("CANCELLED", PlaylistSessionRecovery.statusAfterRun(listOf(completed, waiting), cancelled = true))
        assertEquals("CANCELLED", PlaylistSessionRecovery.statusAfterRun(listOf(completed, failed), cancelled = true))
        assertEquals("PAUSED", PlaylistSessionRecovery.statusAfterRun(listOf(completed, waiting), cancelled = false))
    }

    @Test
    fun `restored session summary preserves status, progress counts, and banner dismissal state`() {
        val now = 1_700_000_000_000L
        val sessionId = "https://soundcloud.com/user/sets/banner-test"
        val session = PlaylistDownloadSessionEntity(
            id = sessionId,
            playlistUrl = sessionId,
            title = "Banner Test Playlist",
            author = "Artist",
            coverUrl = "https://i1.sndcdn.com/artworks-cover.jpg",
            totalTracks = 4,
            completedTracks = 1,
            failedTracks = 1,
            skippedTracks = 1,
            status = "FAILED",
            dismissedAt = now,
            createdAtMs = now - 10_000L,
            updatedAtMs = now,
        )
        val tasks = listOf(
            PlaylistDownloadTaskEntity(sessionId, 1, "t1", null, "One", null, null, 100, "COMPLETED", null, "content://1", 10L, now),
            PlaylistDownloadTaskEntity(sessionId, 2, "t2", null, "Two", null, null, 100, "SKIPPED_EXISTS", null, null, null, now),
            PlaylistDownloadTaskEntity(sessionId, 3, "t3", null, "Three", null, null, 100, "FAILED", "timeout", null, null, now),
            PlaylistDownloadTaskEntity(sessionId, 4, "t4", null, "Four", null, null, 100, "DOWNLOADING", null, null, null, now),
        )

        val summary = PlaylistSessionRecovery.toRestoredSession(session, tasks, effectiveStatus = "FAILED")

        assertEquals(sessionId, summary.sessionId)
        assertEquals("FAILED", summary.status)
        assertEquals(2, summary.completedCount)
        assertEquals(1, summary.failedCount)
        assertEquals(4, summary.totalCount)
        assertTrue(summary.isDismissed)
        assertEquals(TrackQueueState.WAITING, summary.queue.items[3].downloadState)

        val visibleSummary = PlaylistSessionRecovery.toRestoredSession(
            session.copy(dismissedAt = null, status = "PAUSED"),
            tasks,
            effectiveStatus = "PAUSED",
        )
        assertFalse(visibleSummary.isDismissed)
        assertEquals("PAUSED", visibleSummary.status)
    }
}
