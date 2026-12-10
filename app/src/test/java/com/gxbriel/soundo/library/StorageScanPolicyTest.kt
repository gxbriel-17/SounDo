package com.gxbriel.soundo.library

import org.junit.Assert.assertEquals
import org.junit.Test

class StorageScanPolicyTest {
    @Test
    fun incompleteScanNeverMarksExistingTracksForDeletion() {
        assertEquals(
            emptySet<String>(),
            tracksMissingFromStorageScan(
                existingTrackUpdatedAt = mapOf("track-a" to 10L, "track-b" to 20L),
                scannedTrackIds = emptySet(),
                scanComplete = false,
                scanStartedAtMs = 100L,
            ),
        )
    }

    @Test
    fun completeEmptyScanCanReconcileTracksThatWereActuallyRemoved() {
        assertEquals(
            setOf("track-a", "track-b"),
            tracksMissingFromStorageScan(
                existingTrackUpdatedAt = mapOf("track-a" to 10L, "track-b" to 20L),
                scannedTrackIds = emptySet(),
                scanComplete = true,
                scanStartedAtMs = 100L,
            ),
        )
    }

    @Test
    fun incompleteScanHasNoDeletionCandidatesEvenWhenItReturnsPartialRows() {
        assertEquals(
            emptySet<String>(),
            tracksMissingFromStorageScan(
                existingTrackUpdatedAt = mapOf("missing" to 10L, "present" to 20L),
                scannedTrackIds = setOf("present"),
                scanComplete = false,
                scanStartedAtMs = 100L,
            ),
        )
    }

    @Test
    fun staleIdsAreSplitIntoPositiveBoundedBatches() {
        val ids = (1..1_201).map { "track-$it" }
        val batches = staleTrackIdBatches(ids)

        assertEquals(listOf(500, 500, 201), batches.map { it.size })
        assertEquals(ids, batches.flatten())
        assertEquals(true, batches.all { batch -> batch.isNotEmpty() && batch.all(ids::contains) })
    }

    @Test
    fun concurrentDownloadUpdatedDuringScanIsNotDeletedByStaleReconcile() {
        assertEquals(
            setOf("removed-before-scan"),
            tracksMissingFromStorageScan(
                existingTrackUpdatedAt = mapOf(
                    "removed-before-scan" to 10L,
                    "updated-at-scan-boundary" to 100L,
                    "downloaded-during-scan" to 150L,
                    "still-present" to 20L,
                ),
                scannedTrackIds = setOf("still-present"),
                scanComplete = true,
                scanStartedAtMs = 100L,
            ),
        )
    }

    @Test
    fun mediaStoreGenerationMustMatchTheSnapshotTakenBeforeQuery() {
        val start = MediaStoreGenerationSnapshot("version-a", 50L)
        assertEquals(true, mediaStoreSnapshotStillMatches(start, start.copy()))
        assertEquals(false, mediaStoreSnapshotStillMatches(start, start.copy(generation = 51L)))
        assertEquals(false, mediaStoreSnapshotStillMatches(start, start.copy(version = "version-b")))
        assertEquals(false, mediaStoreSnapshotStillMatches(start, null))
    }
}
