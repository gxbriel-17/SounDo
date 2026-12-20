package com.gxbriel.soundo.backend

import com.gxbriel.soundo.library.PlaylistDownloadTaskEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistReconciliationTest {
    @Test fun retryUsesLatestPersistedStateForMatchingTracks() {
        val task = PlaylistDownloadTaskEntity("session", 1, "a", null, "A", null, null, 100, "COMPLETED", null, "content://audio/a", 42, 1)
        val stale = TrackQueueItem(1, "a", "A", null, null, 100, downloadState = TrackQueueState.FAILED)
        assertEquals(TrackQueueState.COMPLETED, PlaylistSessionRecovery.withPersistedState(stale, task).downloadState)
        assertEquals(TrackQueueState.FAILED, PlaylistSessionRecovery.withPersistedState(stale, task.copy(trackUrl = "other")).downloadState)
        assertEquals(TrackQueueState.FAILED, PlaylistSessionRecovery.withPersistedState(stale, null).downloadState)
    }

    @Test fun restoresMissingTracksWithoutLosingCompletedFiles() {
        val old = PlaylistDownloadTaskEntity("session", 1, "a", null, "A", null, null, 100, "COMPLETED", null, "content://audio/a", 42, 1)
        val fresh = listOf("missing", "a", "b").mapIndexed { index, url ->
            old.copy(position = index + 1, trackUrl = url, status = "QUEUED", fileUri = null, bytes = null)
        }
        val result = PlaylistSessionRecovery.reconcileTasks(fresh, listOf(old))
        assertEquals(listOf("QUEUED", "COMPLETED", "QUEUED"), result.map { it.status })
        assertEquals("content://audio/a", result[1].fileUri)
        assertEquals(2, result[1].position)
    }
}
