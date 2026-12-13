package com.gxbriel.soundo.backend

/** Applies metadata-only worker results to the latest queue without restoring stale task state. */
internal object PlaylistQueueStateUpdates {
    fun withPrefetchedMetadata(
        current: List<TrackQueueItem>,
        trackUrl: String,
        metadata: SoundCloudMetadata,
    ): List<TrackQueueItem> {
        var updated: MutableList<TrackQueueItem>? = null
        current.forEachIndexed { index, item ->
            if (item.url != trackUrl || (item.metadataState == TrackQueueState.READY_METADATA && item.metadata != null)) {
                return@forEachIndexed
            }
            if (updated == null) updated = current.toMutableList()
            updated!![index] = item.copy(
                metadataState = TrackQueueState.READY_METADATA,
                metadata = metadata,
            )
        }
        return updated ?: current
    }
}
