package com.gxbriel.soundo.backend

import com.gxbriel.soundo.library.PlaylistDownloadSessionEntity
import com.gxbriel.soundo.library.PlaylistDownloadTaskEntity

data class RestoredPlaylistSession(
    val sessionId: String,
    val queue: PlaylistQueue,
    val status: String,
    val completedCount: Int,
    val failedCount: Int,
    val totalCount: Int,
    val isDismissed: Boolean,
)

internal object PlaylistSessionRecovery {
    fun reconcileTasks(
        fresh: List<PlaylistDownloadTaskEntity>,
        previous: List<PlaylistDownloadTaskEntity>,
    ): List<PlaylistDownloadTaskEntity> {
        val byUrl = previous.groupBy { it.trackUrl }.mapValues { (_, tasks) -> ArrayDeque(tasks) }
        return fresh.map { task ->
            val old = byUrl[task.trackUrl]?.removeFirstOrNull()
            if (old != null && old.status in setOf("COMPLETED", "SKIPPED_EXISTS")) task.copy(
                status = old.status, fileUri = old.fileUri, bytes = old.bytes,
                trackId = old.trackId, updatedAtMs = old.updatedAtMs,
            ) else task
        }
    }

    fun libraryTrackUris(
        tasks: List<PlaylistDownloadTaskEntity>,
        existingTrackUris: List<String>,
        sessionCompleted: Boolean,
    ): List<String> {
        val available = tasks
            .asSequence()
            .filter { it.status == "COMPLETED" || it.status == "SKIPPED_EXISTS" }
            .sortedBy { it.position }
            .mapNotNull { task ->
                task.fileUri?.takeIf { it.isNotBlank() }
                    ?: if (sessionCompleted) existingTrackUris.getOrNull(task.position - 1)?.takeIf { it.isNotBlank() } else null
            }
            .toList()
        if (sessionCompleted) return available

        // Rebuild in source order when every existing occurrence belongs to this
        // session. Otherwise preserve unknown links and append only new occurrences.
        val remaining = existingTrackUris.groupingBy { it }.eachCount().toMutableMap()
        val additions = available.filter { uri ->
            val count = remaining[uri] ?: 0
            if (count > 0) { remaining[uri] = count - 1; false } else true
        }
        val merged = if (remaining.values.all { it == 0 }) available else existingTrackUris + additions
        return if (merged == existingTrackUris) emptyList() else merged
    }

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

    fun withPersistedState(item: TrackQueueItem, task: PlaylistDownloadTaskEntity?): TrackQueueItem {
        if (task == null || task.position != item.position || task.trackUrl != item.url) return item
        val restored = toQueueItem(task)
        return item.copy(downloadState = restored.downloadState, error = restored.error)
    }

    fun toQueueItem(task: PlaylistDownloadTaskEntity): TrackQueueItem = TrackQueueItem(
        position = task.position,
        url = task.trackUrl,
        title = task.title,
        artist = task.artist,
        thumbnailUrl = task.artworkUrl,
        durationSeconds = task.durationSeconds,
        downloadState = when (task.status) {
            "COMPLETED" -> TrackQueueState.COMPLETED
            "SKIPPED" -> TrackQueueState.SKIPPED
            "SKIPPED_EXISTS" -> TrackQueueState.SKIPPED_EXISTS
            "FAILED" -> TrackQueueState.FAILED
            else -> TrackQueueState.WAITING
        },
        error = task.error,
    )

    fun statusAfterRun(items: List<TrackQueueItem>, cancelled: Boolean = false): String {
        if (cancelled) return "CANCELLED"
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

    fun toRestoredSession(
        session: PlaylistDownloadSessionEntity,
        tasks: List<PlaylistDownloadTaskEntity>,
        effectiveStatus: String,
    ): RestoredPlaylistSession {
        val queue = toQueue(session, tasks)
        val completed = queue.items.count {
            it.downloadState == TrackQueueState.COMPLETED ||
                it.downloadState == TrackQueueState.SKIPPED ||
                it.downloadState == TrackQueueState.SKIPPED_EXISTS
        }
        val failed = queue.items.count { it.downloadState == TrackQueueState.FAILED }
        val total = session.totalTracks.coerceAtLeast(queue.items.size)
        return RestoredPlaylistSession(
            sessionId = session.id,
            queue = queue,
            status = effectiveStatus,
            completedCount = completed,
            failedCount = failed,
            totalCount = total,
            isDismissed = session.dismissedAt != null,
        )
    }
}
