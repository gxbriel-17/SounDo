package com.gxbriel.soundo.backend

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/** Coalesces replaceable progress snapshots while preserving delivery of the latest snapshot. */
internal class ConflatedProgressDispatcher<T>(
    scope: CoroutineScope,
    private val dispatch: (T) -> Unit,
) {
    private val channel = Channel<T>(Channel.CONFLATED)
    private val consumer = scope.launch {
        for (value in channel) dispatch(value)
    }

    fun emit(value: T) {
        channel.trySend(value)
    }

    suspend fun closeAndJoin() {
        channel.close()
        consumer.join()
    }
}
