package com.gxbriel.soundo.library

import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceTrackAccessTest {
    @Test fun retainedDeviceRowsAreHiddenImmediatelyWhenAccessIsDisabled() {
        val retained = listOf(
            TrackUiModel(
                id = "device", title = "Fixture", artist = "Test", artworkSource = null,
                durationText = "", durationMs = 1000, fileUri = "content://fixture/1", createdAt = 0,
                origin = TrackOrigin.DEVICE_AUDIO,
            ),
        )
        assertSame(retained, accessibleDeviceTracks(retained, true, true))
        assertTrue(accessibleDeviceTracks(retained, false, true).isEmpty())
        assertTrue(accessibleDeviceTracks(retained, true, false).isEmpty())
        assertTrue(accessibleDeviceTracks(retained, false, false).isEmpty())
    }
}
