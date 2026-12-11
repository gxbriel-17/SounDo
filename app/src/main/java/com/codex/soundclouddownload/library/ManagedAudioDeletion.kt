package com.gxbriel.soundo.library

import kotlinx.coroutines.CancellationException

/** Deletes only explicitly managed downloads and keeps the index row when file deletion fails. */
internal suspend fun deleteManagedAudioTracks(
    tracks: List<TrackEntity>,
    deleteAudio: suspend (TrackEntity) -> Boolean,
    deleteTrack: suspend (TrackEntity) -> Unit,
    onDeleted: suspend (TrackEntity) -> Unit = {},
): Int {
    var deletedCount = 0
    for (track in tracks) {
        if (!TrackOrigin.canDeleteFile(track.origin)) continue

        val deleted = try {
            deleteAudio(track)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
        if (!deleted) continue

        deleteTrack(track)
        onDeleted(track)
        deletedCount++
    }
    return deletedCount
}