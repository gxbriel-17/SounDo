package com.gxbriel.soundo.backend

/** Tracks user skip requests against active playlist items (supports concurrent workers). */
internal class PlaylistSkipController {
    private val activePositions = LinkedHashSet<Int>()
    private val requestedPositions = HashSet<Int>()
    private var skipNextWhenActive = false

    @Synchronized
    fun reset() {
        activePositions.clear()
        requestedPositions.clear()
        skipNextWhenActive = false
    }

    @Synchronized
    fun begin(position: Int) {
        activePositions.add(position)
        if (skipNextWhenActive) {
            requestedPositions.add(position)
            skipNextWhenActive = false
        }
    }

    @Synchronized
    fun requestCurrent() {
        val active = activePositions.firstOrNull()
        if (active == null) skipNextWhenActive = true else requestedPositions.add(active)
    }

    @Synchronized
    fun isRequested(position: Int): Boolean = position in requestedPositions

    @Synchronized
    fun finish(position: Int) {
        activePositions.remove(position)
        requestedPositions.remove(position)
    }
}
