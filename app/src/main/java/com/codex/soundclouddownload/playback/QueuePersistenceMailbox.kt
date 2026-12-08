package com.gxbriel.soundo.playback

import kotlinx.coroutines.channels.Channel

/** Ordered persistence commands with adjacent replaceable cursor writes coalesced. */
internal class QueuePersistenceMailbox<T>(private val isCursorOnly: (T) -> Boolean) {
    private val lock = Any()
    private val queue = ArrayDeque<T>()
    private val available = Channel<Unit>(Channel.CONFLATED)

    fun send(item: T) {
        synchronized(lock) {
            if (isCursorOnly(item) && queue.lastOrNull()?.let(isCursorOnly) == true) {
                queue.removeLast()
            }
            queue.addLast(item)
        }
        available.trySend(Unit)
    }

    suspend fun receive(): T {
        while (true) {
            val item = synchronized(lock) { queue.removeFirstOrNull() }
            if (item != null) return item
            available.receive()
        }
    }
}
