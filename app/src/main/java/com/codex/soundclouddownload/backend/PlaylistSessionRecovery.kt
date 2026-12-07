package com.gxbriel.soundo.backend

import com.gxbriel.soundo.library.PlaylistDownloadSessionEntity
import com.gxbriel.soundo.library.PlaylistDownloadTaskEntity

internal object PlaylistSessionRecovery {
    fun toQueue(
        session: PlaylistDownloadSessionEntity,
        tasks: List<PlaylistDownloadTaskEntity>,
    ): PlaylistQueue = PlaylistQueue(
        title = session.title,
        author = session.author,
        trackCount = session.totalTracks,
        sourceUrl = session.playlistUrl,
        artworkUrl = session.coverUrl,
        items = tasks.map(::toQueueItem),
        route = null,
    )

    fun toQueueItem(task: PlaylistDownloadTaskEntity): TrackQueueItem = TrackQueueItem(
        position = task.position,
        url = task.trackUrl,
        title = task.title,
        artist = task.artist,
        thumbnailUrl = task.artworkUrl,
        durationSeconds = task.durationSeconds,
        downloadState = when (task.status) {
            "COMPLETED" -> TrackQueueState.COMPLETED
            "SKIPPED_EXISTS" -> TrackQueueState.SKIPPED_EXISTS
            "FAILED" -> TrackQueueState.FAILED
            else -> TrackQueueState.WAITING
        },
        error = task.error,
    )

    fun statusAfterRun(items: List<TrackQueueItem>): String {
        val hasPending = items.any {
            it.downloadState == TrackQueueState.WAITING ||
                it.downloadState == TrackQueueState.DOWNLOADING ||
                it.downloadState == TrackQueueState.PREFETCHING ||
                it.downloadState == TrackQueueState.READY_METADATA
        }
        return when {
            hasPending -> "PAUSED"
            items.any { it.downloadState == TrackQueueState.FAILED } -> "FAILED"
            else -> "COMPLETED"
        }
    }
}
