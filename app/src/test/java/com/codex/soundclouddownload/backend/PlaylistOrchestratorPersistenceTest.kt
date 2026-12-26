package com.gxbriel.soundo.backend

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistOrchestratorPersistenceTest {

    private fun item(
        position: Int,
        state: TrackQueueState = TrackQueueState.WAITING,
        error: String? = null,
    ) = TrackQueueItem(
        position = position,
        url = "https://soundcloud.com/artist/track-$position",
        title = "Track $position",
        artist = "Artist",
        durationSeconds = 180,
        thumbnailUrl = null,
        downloadState = state,
        error = error,
    )

    @Test
    fun queueProgressCountersTrackCompletedFailedSkippedAndSkippedExists() {
        val items = listOf(
            item(1, TrackQueueState.COMPLETED),
            item(2, TrackQueueState.SKIPPED_EXISTS),
            item(3, TrackQueueState.SKIPPED),
            item(4, TrackQueueState.FAILED, error = "network"),
            item(5, TrackQueueState.WAITING),
        )

        val counters = PlaylistDownloadOrchestrator.QueueProgressCounters(items)

        assertEquals(1, counters.completed)
        assertEquals(1, counters.failed)
        assertEquals(2, counters.skipped)
        assertEquals(1, counters.skippedExists)

        // Transition FAILED -> WAITING -> COMPLETED
        counters.onStateChanged(TrackQueueState.FAILED, TrackQueueState.WAITING)
        assertEquals(0, counters.failed)
        counters.onStateChanged(TrackQueueState.WAITING, TrackQueueState.COMPLETED)
        assertEquals(2, counters.completed)

        // Transition SKIPPED_EXISTS -> WAITING decrements both skipped and skippedExists
        counters.onStateChanged(TrackQueueState.SKIPPED_EXISTS, TrackQueueState.WAITING)
        assertEquals(1, counters.skipped)
        assertEquals(0, counters.skippedExists)

        // Same-state transition is a no-op
        counters.onStateChanged(TrackQueueState.COMPLETED, TrackQueueState.COMPLETED)
        assertEquals(2, counters.completed)
    }

    @Test
    fun updateItemSkipsEmissionWhenItemUnchangedAndEmitsWhenChanged() = runBlocking {
        val items = mutableListOf(
            item(1, TrackQueueState.WAITING),
            item(2, TrackQueueState.WAITING),
        )
        val counters = PlaylistDownloadOrchestrator.QueueProgressCounters(items)
        val emissions = mutableListOf<List<TrackQueueItem>>()

        // Unchanged item: should not emit or change counters
        PlaylistDownloadOrchestrator.updateItem(
            items = items,
            index = 0,
            item = item(1, TrackQueueState.WAITING),
            onQueueUpdate = { emissions.add(it) },
            counters = counters,
            emitDispatcher = Dispatchers.Unconfined,
        )
        assertEquals(0, emissions.size)
        assertEquals(0, counters.completed)

        // Changed item: should emit snapshot and update counters
        PlaylistDownloadOrchestrator.updateItem(
            items = items,
            index = 0,
            item = item(1, TrackQueueState.COMPLETED),
            onQueueUpdate = { emissions.add(it) },
            counters = counters,
            emitDispatcher = Dispatchers.Unconfined,
        )
        assertEquals(1, emissions.size)
        assertEquals(TrackQueueState.COMPLETED, emissions[0][0].downloadState)
        assertEquals(1, counters.completed)
    }
}
