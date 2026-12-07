package com.gxbriel.soundo.library

internal fun tracksMissingFromStorageScan(
    existingTrackIds: Set<String>,
    scannedTrackIds: Set<String>,
    scanComplete: Boolean,
): Set<String> = if (scanComplete) existingTrackIds - scannedTrackIds else emptySet()
