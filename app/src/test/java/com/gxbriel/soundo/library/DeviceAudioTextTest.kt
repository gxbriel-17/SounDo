package com.gxbriel.soundo.library

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.gxbriel.soundo.library.matchesDeviceAudioText

class DeviceAudioTextTest {
    @Test fun matchesDisplayTextWithoutUiProjection() {
        assertTrue(matchesDeviceAudioText("Song", " Artist ", "ARTIST"))
        assertTrue(matchesDeviceAudioText("", "<unknown>", "Unknown title"))
        assertFalse(matchesDeviceAudioText("Song", "unknown", "unknown"))
        assertTrue(matchesDeviceAudioText("", "", " "))
    }
}
