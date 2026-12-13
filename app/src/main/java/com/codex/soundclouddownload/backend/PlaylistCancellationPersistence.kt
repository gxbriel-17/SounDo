package com.gxbriel.soundo.backend

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Persists resumable task/session state even when the playlist caller is cancelled. */
internal suspend fun persistPlaylistCancellationState(
    persistTask: suspend () -> Unit,
    persistSession: suspend () -> Unit,
) = withContext(NonCancellable) {
    var failure: Throwable? = null
    try {
        persistTask()
    } catch (error: Throwable) {
        failure = error
    }
    try {
        persistSession()
    } catch (error: Throwable) {
        if (failure == null) failure = error else if (error !== failure) failure.addSuppressed(error)
    }
    failure?.let { throw it }
}
