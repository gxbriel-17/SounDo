package com.gxbriel.soundo.backend

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class PlaylistNotificationProgressTest {
    private fun item(state: TrackQueueState) = TrackQueueItem(
        position = 1,
        url = "https://example.com/track",
        title = null,
        artist = null,
        thumbnailUrl = null,
        durationSeconds = 0,
        downloadState = state,
    )

    @Test fun countsTerminalEntriesAndActiveTransfer() {
        val progress = PlaylistNotificationProgress.from(
            listOf(
                TrackQueueState.COMPLETED, TrackQueueState.SKIPPED_EXISTS,
                TrackQueueState.FAILED, TrackQueueState.DOWNLOADING, TrackQueueState.WAITING,
            ).map(::item)
        )
        assertEquals(3, progress.processed)
        assertEquals(1, progress.failed)
        assertEquals(70, progress.percent(50))
    }

    @Test fun ignoresStaleOrInvalidTransferProgress() {
        val waiting = PlaylistNotificationProgress.from(listOf(item(TrackQueueState.WAITING)))
        assertFalse(waiting.active)
        assertEquals(0, waiting.percent(90))
        val active = PlaylistNotificationProgress.from(listOf(item(TrackQueueState.DOWNLOADING)))
        assertEquals(99, active.percent(150))
        assertEquals(0, active.percent(-1))
    }

    @Test fun handlesEmptyAndFinishedPlaylists() {
        assertNull(PlaylistNotificationProgress.from(emptyList()).percent())
        val done = PlaylistNotificationProgress.from(listOf(item(TrackQueueState.COMPLETED)))
        assertEquals(100, done.percent(50))
    }
}
