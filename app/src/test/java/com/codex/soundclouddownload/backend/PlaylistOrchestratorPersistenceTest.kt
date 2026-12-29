package com.gxbriel.soundo.backend

import com.gxbriel.soundo.library.LibraryDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.lang.reflect.Proxy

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

    private fun recordingDao(calls: MutableList<Pair<String, Int>>): LibraryDao {
        return Proxy.newProxyInstance(
            LibraryDao::class.java.classLoader,
            arrayOf(LibraryDao::class.java),
        ) { _, method, args ->
            when (method.name) {
                "updatePlaylistSessionProgress" -> if (args != null && args.size >= 5) {
                    val completed = args[1] as Int
                    val status = args[4] as String
                    calls.add(status to completed)
                }
                "updatePlaylistSessionStatus" -> if (args != null && args.size >= 2) {
                    val status = args[1] as String
                    calls.add("STATUS:$status" to -1)
                }
            }
            Unit
        } as LibraryDao
    }

    @Test
    fun persistProgressSkipsDuplicateWritesOnStablePause() = runBlocking {
        PlaylistDownloadOrchestrator.beginControlSession()
        val calls = mutableListOf<Pair<String, Int>>()
        val dao = recordingDao(calls)
        val counters = PlaylistDownloadOrchestrator.QueueProgressCounters(
            listOf(item(1, TrackQueueState.COMPLETED), item(2, TrackQueueState.WAITING)),
        )
        val sessionId = "https://soundcloud.com/artist/sets/stable-pause-${System.nanoTime()}"

        PlaylistDownloadOrchestrator.pauseDownload()
        PlaylistDownloadOrchestrator.persistProgress(dao, sessionId, counters, "PAUSED")
        PlaylistDownloadOrchestrator.persistProgress(dao, sessionId, counters, "PAUSED")
        PlaylistDownloadOrchestrator.persistProgress(dao, sessionId, counters, "PAUSED")

        assertEquals(listOf("PAUSED" to 1), calls)
        PlaylistDownloadOrchestrator.beginControlSession()
    }

    @Test
    fun pauseResumePausePersistsSecondPauseWithoutSkippingDbWrite() = runBlocking {
        PlaylistDownloadOrchestrator.beginControlSession()
        val calls = mutableListOf<Pair<String, Int>>()
        val dao = recordingDao(calls)
        val counters = PlaylistDownloadOrchestrator.QueueProgressCounters(
            listOf(item(1, TrackQueueState.COMPLETED), item(2, TrackQueueState.WAITING)),
        )
        val sessionId = "https://soundcloud.com/artist/sets/pause-resume-pause-${System.nanoTime()}"
        PlaylistDownloadOrchestrator.activeSessionId = sessionId
        try {
            PlaylistDownloadOrchestrator.pauseDownload()
            PlaylistDownloadOrchestrator.persistProgress(dao, sessionId, counters, "PAUSED")

            PlaylistDownloadOrchestrator.resumeDownload()
            PlaylistDownloadOrchestrator.persistPauseState(dao, sessionId, paused = false)

            PlaylistDownloadOrchestrator.pauseDownload()
            PlaylistDownloadOrchestrator.persistProgress(dao, sessionId, counters, "PAUSED")

            assertEquals(
                listOf("PAUSED" to 1, "STATUS:DOWNLOADING" to -1, "PAUSED" to 1),
                calls,
            )
        } finally {
            PlaylistDownloadOrchestrator.activeSessionId = null
            PlaylistDownloadOrchestrator.beginControlSession()
        }
    }

    @Test
    fun workerCompletionRacingWithPausePersistsPausedStatusAndSkipsRedundantWrite() = runBlocking {
        PlaylistDownloadOrchestrator.beginControlSession()
        val calls = mutableListOf<Pair<String, Int>>()
        val dao = recordingDao(calls)
        val counters = PlaylistDownloadOrchestrator.QueueProgressCounters(
            listOf(item(1, TrackQueueState.WAITING), item(2, TrackQueueState.WAITING)),
        )
        val sessionId = "https://soundcloud.com/artist/sets/race-pause-${System.nanoTime()}"

        // Pause happens while worker is finishing a track and calls persistProgress with "DOWNLOADING"
        PlaylistDownloadOrchestrator.pauseDownload()
        counters.onStateChanged(TrackQueueState.WAITING, TrackQueueState.COMPLETED)
        PlaylistDownloadOrchestrator.persistProgress(dao, sessionId, counters, "DOWNLOADING")

        // Subsequent stable pause check at top of worker loop must be a no-op
        PlaylistDownloadOrchestrator.persistProgress(dao, sessionId, counters, "PAUSED")

        assertEquals(listOf("PAUSED" to 1), calls)
        PlaylistDownloadOrchestrator.beginControlSession()
    }
}
