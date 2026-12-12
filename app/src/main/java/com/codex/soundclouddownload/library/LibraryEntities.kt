package com.gxbriel.soundo.library

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.compose.runtime.Immutable
import com.gxbriel.soundo.backend.SoundCloudTrackRegistry

const val FAVORITES_PLAYLIST_ID = "favorites"

@Entity(
    tableName = "tracks",
    indices = [Index(value = ["fileUri"], unique = true)],
)
@Immutable
data class TrackEntity(
    @PrimaryKey val id: String,
    val soundcloudId: String?,
    val title: String,
    val artist: String,
    val artworkUrl: String?,
    val localArtworkUri: String?,
    val fileUri: String,
    val displayName: String,
    val relativePath: String?,
    val bytes: Long,
    val durationMs: Long,
    val sourceUrl: String?,
    val downloadState: String,
    /** Provenance used to gate destructive actions; migrated legacy rows remain UNKNOWN. */
    val origin: String = TrackOrigin.UNKNOWN,
    val createdAt: Long,
    val updatedAt: Long,
)

object TrackOrigin {
    const val UNKNOWN = "UNKNOWN"
    const val SOUNDO_DOWNLOAD = "SOUNDO_DOWNLOAD"
    const val DEVICE_AUDIO = "DEVICE_AUDIO"
    const val SAF_REFERENCE = "SAF_REFERENCE"

    fun canDeleteFile(origin: String): Boolean = origin == SOUNDO_DOWNLOAD
}

data class TrackUpdateStamp(val id: String, val updatedAt: Long, val origin: String)

@Immutable
data class TrackUiModel(
    val id: String,
    val title: String,
    val artist: String,
    val artworkSource: String?,
    val artworkUrl: String? = null,
    val durationText: String,
    val durationMs: Long,
    val fileUri: String,
    val bytes: Long = 0L,
    val createdAt: Long,
    val waveformUrl: String? = null,
)

fun TrackEntity.toTrackUiModel(): TrackUiModel {
    val sec = durationMs / 1000L
    val durationText = if (sec > 0L) "%d:%02d".format(sec / 60L, sec % 60L) else ""
    return TrackUiModel(
        id = id,
        title = title,
        artist = artist,
        artworkSource = localArtworkUri ?: artworkUrl,
        artworkUrl = artworkUrl,
        durationText = durationText,
        durationMs = durationMs,
        fileUri = fileUri,
        bytes = bytes,
        createdAt = createdAt,
        waveformUrl = soundcloudId?.let { SoundCloudTrackRegistry.get(it)?.waveformUrl },
    )
}

fun TrackUiModel.toPlayableTrack(): com.gxbriel.soundo.playback.PlayableTrack =
    com.gxbriel.soundo.playback.PlayableTrack(
        id = id,
        title = title,
        artist = artist,
        uri = android.net.Uri.parse(fileUri),
        artworkUri = artworkSource?.takeIf { it.isNotBlank() }?.let(android.net.Uri::parse),
        artworkUrl = artworkUrl,
        durationMs = durationMs,
        bytes = bytes,
        waveformUrl = waveformUrl,
    )

/** Read-only snapshot of user media; deliberately separate from managed downloads. */
@Entity(tableName = "device_audio_index", indices = [Index(value = ["title", "contentUri"])])
@Immutable
data class DeviceAudioEntity(
    @PrimaryKey val contentUri: String,
    val volumeName: String?,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val mimeType: String?,
    val dateModifiedSeconds: Long,
    val generationModified: Long?,
    val indexedAtMs: Long,
)
@Entity(tableName = "device_audio_scan_staging", primaryKeys = ["scanId", "contentUri"])
@Immutable
data class DeviceAudioScanStageEntity(
    val scanId: String,
    val contentUri: String,
    val volumeName: String?,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val mimeType: String?,
    val dateModifiedSeconds: Long,
    val generationModified: Long?,
    val indexedAtMs: Long,
)
@Entity(tableName = "playlists")
@Immutable
data class PlaylistEntity(
    @PrimaryKey val id: String,
    val title: String,
    val coverUrl: String?,
    val localCoverUri: String?,
    val trackCount: Int,
    val succeeded: Int,
    val failed: Int,
    val previewTracksJson: String,
    val updatedAtMs: Long,
)

@Entity(tableName = "playlist_tracks", primaryKeys = ["playlistId", "trackId"])
@Immutable
data class PlaylistTrackEntity(
    val playlistId: String,
    val trackId: String,
    val position: Int,
)

@Entity(tableName = "download_history")
@Immutable
data class DownloadHistoryEntity(
    @PrimaryKey val id: String,
    val kind: String,
    val title: String,
    val sourceUrl: String?,
    val status: String,
    val total: Int,
    val downloaded: Int,
    val skipped: Int,
    val failed: Int,
    val failureReason: String?,
    val createdAtMs: Long,
    val completedAtMs: Long?,
)

@Entity(tableName = "playlist_download_sessions")
data class PlaylistDownloadSessionEntity(
    @PrimaryKey val id: String,
    val playlistUrl: String,
    val title: String,
    val author: String?,
    val coverUrl: String?,
    val totalTracks: Int,
    val completedTracks: Int,
    val failedTracks: Int,
    val skippedTracks: Int,
    val status: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
)

@Entity(
    tableName = "playlist_download_tasks",
    primaryKeys = ["sessionId", "position"]
)
data class PlaylistDownloadTaskEntity(
    val sessionId: String,
    val position: Int,
    val trackUrl: String,
    val trackId: String?,
    val title: String,
    val artist: String?,
    val artworkUrl: String?,
    val durationSeconds: Int,
    val status: String,
    val error: String?,
    val fileUri: String?,
    val bytes: Long?,
    val updatedAtMs: Long,
)


