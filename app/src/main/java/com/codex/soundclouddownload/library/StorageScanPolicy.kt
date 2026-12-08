package com.gxbriel.soundo.library

internal fun tracksMissingFromStorageScan(
    existingTrackUpdatedAt: Map<String, Long>,
    scannedTrackIds: Set<String>,
    scanComplete: Boolean,
    scanStartedAtMs: Long,
): Set<String> = if (scanComplete) {
    existingTrackUpdatedAt
        .asSequence()
        .filter { (trackId, updatedAt) -> trackId !in scannedTrackIds && updatedAt < scanStartedAtMs }
        .map { it.key }
        .toSet()
} else {
    emptySet()
}

internal data class MediaStoreGenerationSnapshot(val version: String, val generation: Long)

internal fun mediaStoreSnapshotStillMatches(
    scanStart: MediaStoreGenerationSnapshot?,
    current: MediaStoreGenerationSnapshot?,
): Boolean = scanStart != null && scanStart == current
