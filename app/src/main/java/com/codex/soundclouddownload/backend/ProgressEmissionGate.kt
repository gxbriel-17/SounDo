package com.gxbriel.soundo.backend

/** Limit replaceable progress updates while delivering phase changes immediately. */
internal class ProgressEmissionGate(private val clockMs: () -> Long = { System.nanoTime() / 1_000_000 }) {
    private var last: DownloadProgress? = null
    private var lastAt = 0L

    @Synchronized
    fun shouldEmit(progress: DownloadProgress): Boolean {
        val now = clockMs()
        val previous = last
        val elapsed = now - lastAt
        if (previous != null && previous.phase == progress.phase && previous.trackId == progress.trackId &&
            elapsed < 1_000 && (previous.percent == progress.percent || elapsed < 200)
        ) return false
        last = progress
        lastAt = now
        return true
    }
}
