package com.gxbriel.soundo.backend

import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.After
import org.junit.Test

class PlaylistOrchestratorPauseTest {
    @Before @After fun resetControl() {
        PlaylistDownloadOrchestrator.beginControlSession()
    }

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

    @Test fun cancellationRemainsTerminalAcrossRapidCommands() = runBlocking {
        repeat(100) {
            PlaylistDownloadOrchestrator.pauseDownload()
            PlaylistDownloadOrchestrator.resumeDownload()
        }
        PlaylistDownloadOrchestrator.pauseDownload()
        val waiter = async { PlaylistDownloadOrchestrator.awaitUnpausedOrCancelled() }
        PlaylistDownloadOrchestrator.cancelDownload()
        PlaylistDownloadOrchestrator.resumeDownload()
        PlaylistDownloadOrchestrator.pauseDownload()
        withTimeout(1_000) { waiter.await() }
        assertTrue(SoundCloudDownloadEngine.isCancelled())
    }
}
