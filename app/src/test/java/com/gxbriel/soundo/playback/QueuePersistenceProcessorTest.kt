package com.gxbriel.soundo.playback

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QueuePersistenceProcessorTest {
    private data class Request(val name: String, val barrier: Boolean = false)

    @Test
    fun barrierFailsWhenEarlierWriterFailedAndResetsFailureWindow() = runBlocking {
        val processor = QueuePersistenceProcessor<Request>(Request::barrier) { request ->
            request.name != "failed-write"
        }

        assertFalse(processor.process(Request("failed-write")))
        assertFalse(processor.process(Request("restore-barrier", barrier = true)))
        assertTrue(processor.process(Request("next-success")))
        assertTrue(processor.process(Request("next-barrier", barrier = true)))
    }

    @Test
    fun slowWriterDoesNotAcknowledgeBeforeDurableCompletion() = runBlocking {
        val writeStarted = CompletableDeferred<Unit>()
        val releaseWrite = CompletableDeferred<Boolean>()
        val processor = QueuePersistenceProcessor<Request>(Request::barrier) { request ->
            if (request.name == "slow-clear") {
                writeStarted.complete(Unit)
                releaseWrite.await()
            } else true
        }

        val clear = async { processor.process(Request("slow-clear")) }
        writeStarted.await()
        assertFalse(clear.isCompleted)
        releaseWrite.complete(true)
        assertTrue(clear.await())
        assertTrue(processor.process(Request("restore-barrier", barrier = true)))
    }
}
