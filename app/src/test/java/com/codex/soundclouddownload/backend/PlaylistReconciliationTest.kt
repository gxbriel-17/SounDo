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

    @Test fun partialDownloadLinksOnlyAvailableFilesAndKeepsPreviousOrder() {
        val first = PlaylistDownloadTaskEntity("session", 1, "a", null, "A", null, null, 100, "COMPLETED", null, "content://a", 42, 1)
        val tasks = listOf(
            first.copy(position = 5, status = "SKIPPED_EXISTS", fileUri = "content://e"),
            first.copy(position = 2, status = "FAILED", fileUri = "content://failed"),
            first.copy(position = 3, status = "QUEUED", fileUri = "content://pending"),
            first.copy(position = 4, status = "SKIPPED", fileUri = "content://skipped"),
            first,
            first.copy(position = 6),
        )
        assertEquals(
            listOf("content://a", "content://e", "content://a"),
            PlaylistSessionRecovery.libraryTrackUris(tasks, emptyList(), sessionCompleted = false),
        )
        assertEquals(
            listOf("content://old", "content://a", "content://e", "content://a"),
            PlaylistSessionRecovery.libraryTrackUris(tasks, listOf("content://old", "content://a"), sessionCompleted = false),
        )
        assertEquals(
            listOf("content://a", "content://e", "content://a"),
            PlaylistSessionRecovery.libraryTrackUris(tasks, listOf("content://old"), sessionCompleted = true),
        )
    }

    @Test fun completedPlaylistPreservesRepeatedOccurrences() {
        val a = PlaylistDownloadTaskEntity("session", 1, "a", null, "A", null, null, 100, "COMPLETED", null, "content://a", 42, 1)
        val b = a.copy(position = 2, trackUrl = "b", fileUri = "content://b")
        val again = a.copy(position = 3, status = "SKIPPED_EXISTS")
        assertEquals(listOf("content://a", "content://b", "content://a"),
            PlaylistSessionRecovery.libraryTrackUris(listOf(a, b, again), emptyList(), true))
        assertEquals(listOf("content://a", "content://b", "content://a"),
            PlaylistSessionRecovery.libraryTrackUris(listOf(a, b, again), listOf("content://a", "content://b"), false))
    }

    @Test fun resumedPartialPlaylistInsertsRecoveredOccurrencesInSourceOrder() {
        val a = PlaylistDownloadTaskEntity("session", 1, "a", null, "A", null, null, 100, "COMPLETED", null, "content://a", 42, 1)
        val b = a.copy(position = 2, trackUrl = "b", fileUri = "content://b", status = "SKIPPED_EXISTS")
        val again = a.copy(position = 3, status = "SKIPPED_EXISTS")
        val pending = a.copy(position = 4, trackUrl = "pending", status = "FAILED", fileUri = null)
        assertEquals(listOf("content://a", "content://b", "content://a"),
            PlaylistSessionRecovery.libraryTrackUris(listOf(a, b, again, pending), listOf("content://a", "content://a"), false))
        assertEquals(listOf("content://unknown", "content://a", "content://a", "content://b"),
            PlaylistSessionRecovery.libraryTrackUris(listOf(a, b, again, pending), listOf("content://unknown", "content://a", "content://a"), false))
    }
}
