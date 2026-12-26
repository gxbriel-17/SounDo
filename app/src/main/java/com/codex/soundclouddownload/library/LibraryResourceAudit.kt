package com.gxbriel.soundo.library

import com.gxbriel.soundo.BuildConfig
import java.util.concurrent.atomic.AtomicLong

/** Explicit benchmark windows only. SQL text and media identities are never retained. */
internal object LibraryResourceAudit {
    private class Window {
        val queries = AtomicLong()
        val trackRows = AtomicLong()
        val stampRows = AtomicLong()
        val retrievers = AtomicLong()
        @Volatile var syncFinished = false
        @Volatile var syncComplete = false
    }

    @Volatile private var window: Window? = null

    @Synchronized fun begin() {
        check(BuildConfig.BUILD_TYPE == "benchmark")
        check(window == null)
        window = Window()
    }

    fun query() { window?.queries?.incrementAndGet() }
    fun tracks(count: Int) { window?.trackRows?.addAndGet(count.toLong()) }
    fun stamps(count: Int) { window?.stampRows?.addAndGet(count.toLong()) }
    fun retriever() { window?.retrievers?.incrementAndGet() }
    fun syncFinished(complete: Boolean) {
        window?.let {
            it.syncComplete = complete
            it.syncFinished = true
        }
    }

    @Synchronized fun finish(): String {
        val current = checkNotNull(window)
        check(current.syncFinished) { "Sync has not finished" }
        window = null
        return "complete=${current.syncComplete} queries=${current.queries.get()} trackRows=${current.trackRows.get()} " +
            "stampRows=${current.stampRows.get()} retrievers=${current.retrievers.get()}"
    }
}
