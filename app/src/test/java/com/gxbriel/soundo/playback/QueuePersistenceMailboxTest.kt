package com.gxbriel.soundo.playback

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class QueuePersistenceMailboxTest {
    private data class Request(val value: String, val cursorOnly: Boolean)

    @Test
    fun coalescesAdjacentCursorWritesToLatestValue() = runBlocking {
        val mailbox = QueuePersistenceMailbox<Request> { it.cursorOnly }
        mailbox.send(Request("cursor-1", cursorOnly = true))
        mailbox.send(Request("cursor-2", cursorOnly = true))
        mailbox.send(Request("cursor-3", cursorOnly = true))

        assertEquals(Request("cursor-3", cursorOnly = true), mailbox.receive())
    }

    @Test
    fun cursorWritesDoNotCoalesceAcrossTopologyOrBarrierCommands() = runBlocking {
        val mailbox = QueuePersistenceMailbox<Request> { it.cursorOnly }
        mailbox.send(Request("cursor-before", cursorOnly = true))
        mailbox.send(Request("topology", cursorOnly = false))
        mailbox.send(Request("cursor-after-1", cursorOnly = true))
        mailbox.send(Request("cursor-after-2", cursorOnly = true))

        assertEquals(Request("cursor-before", cursorOnly = true), mailbox.receive())
        assertEquals(Request("topology", cursorOnly = false), mailbox.receive())
        assertEquals(Request("cursor-after-2", cursorOnly = true), mailbox.receive())
    }
}
