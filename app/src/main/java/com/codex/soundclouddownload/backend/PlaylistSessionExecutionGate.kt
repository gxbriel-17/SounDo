package com.gxbriel.soundo.backend

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Serializes playlist runs because the downloader and cancellation flags are process-wide. */
internal class PlaylistSessionExecutionGate {
    private val mutex = Mutex()

    suspend fun <T> runExclusive(block: suspend () -> T): T = mutex.withLock { block() }
}
