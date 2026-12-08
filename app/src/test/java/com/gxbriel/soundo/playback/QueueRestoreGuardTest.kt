package com.gxbriel.soundo.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueRestoreGuardTest {
    @Test
    fun clearOrNewPlaybackInvalidatesAnInFlightRestoreSnapshot() {
        val guard = QueueRestoreGuard()
        val restoreSnapshot = guard.snapshot()

        guard.invalidate()

        assertFalse(guard.isCurrent(restoreSnapshot))
        assertTrue(guard.isCurrent(guard.snapshot()))
    }
}
