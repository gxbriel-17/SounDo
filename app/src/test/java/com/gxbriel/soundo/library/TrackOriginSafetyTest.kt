package com.gxbriel.soundo.library

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackOriginSafetyTest {
    @Test fun onlyConfirmedSoundoDownloadsCanBePhysicallyDeleted() {
        assertTrue(TrackOrigin.canDeleteFile(TrackOrigin.SOUNDO_DOWNLOAD))
        assertFalse(TrackOrigin.canDeleteFile(TrackOrigin.UNKNOWN))
        assertFalse(TrackOrigin.canDeleteFile(TrackOrigin.DEVICE_AUDIO))
        assertFalse(TrackOrigin.canDeleteFile(TrackOrigin.SAF_REFERENCE))
    }
}
