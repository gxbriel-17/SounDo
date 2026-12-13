package com.codex.soundclouddownload.backend

import com.gxbriel.soundo.backend.PlaylistSkipController
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistSkipControllerTest {
    @Test
    fun `skip request targets the active item and clears when it finishes`() {
        val controller = PlaylistSkipController()
        controller.begin(3)

        controller.requestCurrent()

        assertTrue(controller.isRequested(3))
        assertFalse(controller.isRequested(4))
        controller.finish(3)
        assertFalse(controller.isRequested(3))
    }

    @Test
    fun `skip requested between items applies to the next item`() {
        val controller = PlaylistSkipController()
        controller.requestCurrent()
        controller.begin(1)

        assertTrue(controller.isRequested(1))
        controller.finish(1)
        controller.begin(2)
        assertFalse(controller.isRequested(2))
    }

    @Test
    fun `reset removes stale skip requests`() {
        val controller = PlaylistSkipController()
        controller.begin(1)
        controller.requestCurrent()

        controller.reset()
        controller.begin(1)

        assertFalse(controller.isRequested(1))
    }
}
