package com.gxbriel.soundo.backend

/** Counts terminal playlist entries separately from the active track's transfer. */
internal data class PlaylistNotificationProgress(
    val total: Int,
    val processed: Int,
    val failed: Int,
    val active: Boolean,
) {
    fun percent(trackPercent: Int? = null): Int? {
        if (total == 0) return null
        val fraction = if (active && processed < total) trackPercent?.coerceIn(0, 99) ?: 0 else 0
        return ((processed * 100L + fraction) / total).toInt().coerceIn(0, 100)
    }

    companion object {
        fun from(items: List<TrackQueueItem>): PlaylistNotificationProgress {
            var processed = 0
            var failed = 0
            var active = false
            for (item in items) {
                when (item.downloadState) {
                    TrackQueueState.COMPLETED, TrackQueueState.SKIPPED, TrackQueueState.SKIPPED_EXISTS -> processed++
                    TrackQueueState.FAILED -> { processed++; failed++ }
                    TrackQueueState.DOWNLOADING -> active = true
                    else -> Unit
                }
            }
            return PlaylistNotificationProgress(items.size, processed, failed, active)
        }
    }
}
