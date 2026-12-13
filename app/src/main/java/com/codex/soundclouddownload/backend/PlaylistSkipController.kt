package com.gxbriel.soundo.backend

/** Tracks a user skip request against the playlist item active when the control was pressed. */
internal class PlaylistSkipController {
    private var activePosition: Int? = null
    private var requestedPosition: Int? = null
    private var skipNextWhenActive = false

    @Synchronized
    fun reset() {
        activePosition = null
        requestedPosition = null
        skipNextWhenActive = false
    }

    @Synchronized
    fun begin(position: Int) {
        activePosition = position
        if (skipNextWhenActive) {
            requestedPosition = position
            skipNextWhenActive = false
        }
    }

    @Synchronized
    fun requestCurrent() {
        val active = activePosition
        if (active == null) skipNextWhenActive = true else requestedPosition = active
    }

    @Synchronized
    fun isRequested(position: Int): Boolean = requestedPosition == position

    @Synchronized
    fun finish(position: Int) {
        if (activePosition == position) activePosition = null
        if (requestedPosition == position) requestedPosition = null
    }
}
