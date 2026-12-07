package com.gxbriel.soundo.library

import org.junit.Assert.assertEquals
import org.junit.Test

class StorageScanPolicyTest {
    @Test
    fun incompleteScanNeverMarksExistingTracksForDeletion() {
        assertEquals(
            emptySet<String>(),
            tracksMissingFromStorageScan(
                existingTrackIds = setOf("track-a", "track-b"),
                scannedTrackIds = emptySet(),
                scanComplete = false,
            ),
        )
    }

    @Test
    fun completeEmptyScanCanReconcileTracksThatWereActuallyRemoved() {
        assertEquals(
            setOf("track-a", "track-b"),
            tracksMissingFromStorageScan(
                existingTrackIds = setOf("track-a", "track-b"),
                scannedTrackIds = emptySet(),
                scanComplete = true,
            ),
        )
    }
}
