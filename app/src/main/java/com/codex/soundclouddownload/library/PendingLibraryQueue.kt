package com.gxbriel.soundo.library

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Owned by the library UI thread. A newer action supersedes an unfinished queue load. */
internal class PendingLibraryQueue {
    private var job: Job? = null

    fun cancel() {
        job?.cancel()
        job = null
    }

    fun launch(scope: CoroutineScope, action: suspend () -> Unit) {
        cancel()
        job = scope.launch { action() }
    }
}
