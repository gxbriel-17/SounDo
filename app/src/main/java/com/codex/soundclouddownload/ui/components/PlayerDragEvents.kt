package com.gxbriel.soundo.ui.components

import kotlinx.coroutines.channels.Channel

internal sealed interface PlayerDragEvent {
    data class Delta(val pixels: Float) : PlayerDragEvent
    data class Stop(val velocity: Float) : PlayerDragEvent
}

/** Coalesces adjacent deltas while preserving the ordering of gesture endings. */
internal class PlayerDragEvents {
    private val pending = ArrayDeque<PlayerDragEvent>()
    private val wake = Channel<Unit>(Channel.CONFLATED)

    fun delta(pixels: Float) {
        synchronized(pending) {
            val last = pending.lastOrNull() as? PlayerDragEvent.Delta
            if (last == null) pending.addLast(PlayerDragEvent.Delta(pixels))
            else {
                pending.removeLast()
                pending.addLast(PlayerDragEvent.Delta(last.pixels + pixels))
            }
        }
        wake.trySend(Unit)
    }

    fun stop(velocity: Float) {
        synchronized(pending) { pending.addLast(PlayerDragEvent.Stop(velocity)) }
        wake.trySend(Unit)
    }

    suspend fun receive(): List<PlayerDragEvent> {
        wake.receive()
        return synchronized(pending) {
            pending.toList().also { pending.clear() }
        }
    }
}
