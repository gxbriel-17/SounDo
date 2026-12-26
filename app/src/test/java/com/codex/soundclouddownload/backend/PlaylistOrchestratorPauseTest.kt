package com.gxbriel.soundo.backend

import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistOrchestratorPauseTest {
    @Test fun awaitUnpausedOrCancelledWakesOnResumeWithoutPolling() = runBlocking {
        PlaylistDownloadOrchestrator.pauseDownload()
        val waiter = async {
            PlaylistDownloadOrchestrator.awaitUnpausedOrCancelled()
            true
        }
        delay(20)
        PlaylistDownloadOrchestrator.resumeDownload()
        assertTrue(waiter.await())
    }

    @Test fun awaitUnpausedOrCancelledWakesOnCancel() = runBlocking {
        PlaylistDownloadOrchestrator.pauseDownload()
        val waiter = async {
            PlaylistDownloadOrchestrator.awaitUnpausedOrCancelled()
            true
        }
        delay(20)
        PlaylistDownloadOrchestrator.cancelDownload()
        assertTrue(waiter.await())
        // Restore clean state for subsequent tests.
        PlaylistDownloadOrchestrator.resumeDownload()
    }
}
