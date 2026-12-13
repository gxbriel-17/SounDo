package com.codex.soundclouddownload.backend

import com.gxbriel.soundo.backend.persistPlaylistCancellationState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistCancellationPersistenceTest {
    @Test
    fun `caller cancellation still persists task then resumable session`() = runBlocking {
        val persisted = mutableListOf<String>()
        val callbacksRanInActiveContext = mutableListOf<Boolean>()
        val started = CompletableDeferred<Unit>()
        val job = launch {
            try {
                started.complete(Unit)
                awaitCancellation()
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                persistPlaylistCancellationState(
                    persistTask = {
                        persisted += "task-queued"
                        callbacksRanInActiveContext += currentCoroutineContext()[Job]?.isActive == true
                    },
                    persistSession = {
                        persisted += "session-paused"
                        callbacksRanInActiveContext += currentCoroutineContext()[Job]?.isActive == true
                    },
                )
                throw cancelled
            }
        }

        started.await()
        job.cancelAndJoin()

        assertTrue(job.isCancelled)
        assertEquals(listOf("task-queued", "session-paused"), persisted)
        assertEquals(listOf(true, true), callbacksRanInActiveContext)
    }
}
