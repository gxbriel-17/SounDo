package com.gxbriel.soundo.backend

import com.gxbriel.soundo.library.LibraryDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy
import java.util.concurrent.atomic.AtomicInteger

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

    @Test fun rapidPauseResumeCancelKeepsControlStateConsistent() = runBlocking {
        withTimeout(5_000) {
            coroutineScope {
                repeat(4) { workerIndex ->
                    launch(Dispatchers.Default) {
                        repeat(50) { step ->
                            when ((workerIndex + step) % 3) {
                                0 -> PlaylistDownloadOrchestrator.pauseDownload()
                                1 -> PlaylistDownloadOrchestrator.resumeDownload()
                                else -> PlaylistDownloadOrchestrator.cancelDownload()
                            }
                        }
                    }
                }
            }
            PlaylistDownloadOrchestrator.resumeDownload()
            PlaylistDownloadOrchestrator.awaitUnpausedOrCancelled()
        }
    }

    @Test fun persistProgressSkipsDuplicateRoomWritesOnStablePause() = runBlocking {
        val writeCount = AtomicInteger(0)
        val fakeDao = Proxy.newProxyInstance(
            LibraryDao::class.java.classLoader,
            arrayOf(LibraryDao::class.java),
        ) { _, method, _ ->
            if (method.name == "updatePlaylistSessionProgress") {
                writeCount.incrementAndGet()
            }
            Unit
        } as LibraryDao

        PlaylistDownloadOrchestrator.resetProgressCacheForTest()
        PlaylistDownloadOrchestrator.pauseDownload()
        try {
            repeat(5) {
                PlaylistDownloadOrchestrator.persistProgress(
                    dao = fakeDao,
                    sessionId = "session-stable-pause",
                    items = emptyList(),
                    status = "PAUSED",
                )
            }
            assertEquals(1, writeCount.get())
        } finally {
            PlaylistDownloadOrchestrator.resumeDownload()
            PlaylistDownloadOrchestrator.resetProgressCacheForTest()
        }
    }
}
