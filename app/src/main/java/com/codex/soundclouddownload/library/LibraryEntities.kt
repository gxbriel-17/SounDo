package com.gxbriel.soundo.library

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.compose.runtime.Immutable
import com.gxbriel.soundo.backend.SoundCloudTrackRegistry

const val FAVORITES_PLAYLIST_ID = "favorites"

@Entity(
    tableName = "tracks",
    indices = [Index(value = ["fileUri"], unique = true), Index(value = ["sourceUrl"]), Index(value = ["soundcloudId"]), Index(value = ["localArtworkUri"])],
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
    @androidx.room.ColumnInfo(defaultValue = "0") val metadataOverridden: Boolean = false,
)

object TrackOrigin {
    const val UNKNOWN = "UNKNOWN"
    const val SOUNDO_DOWNLOAD = "SOUNDO_DOWNLOAD"
    const val DEVICE_AUDIO = "DEVICE_AUDIO"
    const val SAF_REFERENCE = "SAF_REFERENCE"

    fun canDeleteFile(origin: String): Boolean = origin == SOUNDO_DOWNLOAD
}

/** Columns needed for storage reconciliation and artwork recovery. */
data class StorageTrackSnapshot(
    val id: String, val soundcloudId: String?, val title: String, val artist: String,
    val artworkUrl: String?, val localArtworkUri: String?, val fileUri: String,
    val displayName: String, val relativePath: String?, val bytes: Long, val durationMs: Long,
    val sourceUrl: String?, val downloadState: String, val origin: String,
    val updatedAt: Long, val metadataOverridden: Boolean,
)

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
    val origin: String = TrackOrigin.UNKNOWN,
    val storageKey: String? = null,
    val mediaStoreAliasUri: String? = null,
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
        origin = origin,
        storageKey = storageKey(
            relativePath = relativePath,
            displayName = displayName,
            volumeName = if (origin == TrackOrigin.SOUNDO_DOWNLOAD) "external_primary" else fileUriVolume(fileUri),
        ),
    )
}

fun DeviceAudioEntity.toTrackUiModel(): TrackUiModel {
    val seconds = durationMs / 1000L
    val itemUri = android.net.Uri.parse(contentUri)
    val mediaStoreAliasUri = if (
        volumeName == "external_primary" && itemUri.authority == "media" &&
        itemUri.pathSegments.firstOrNull() == "external_primary"
    ) {
        itemUri.lastPathSegment?.toLongOrNull()?.let { id ->
            android.content.ContentUris.withAppendedId(
                android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                id,
            ).toString()
        }
    } else null
    val stableId = deviceAudioStableId(contentUri)
    return TrackUiModel(
        id = "device_$stableId",
        title = normalizedDeviceAudioTitle(title),
        artist = normalizedDeviceAudioArtist(artist),
        artworkSource = artworkUri,
        durationText = if (seconds > 0L) "%d:%02d".format(seconds / 60L, seconds % 60L) else "",
        durationMs = durationMs,
        fileUri = contentUri,
        bytes = sizeBytes,
        createdAt = dateModifiedSeconds.takeIf { it > 0L }?.times(1_000L) ?: indexedAtMs,
        origin = TrackOrigin.DEVICE_AUDIO,
        storageKey = storageKey(relativePath, displayName, volumeName),
        mediaStoreAliasUri = mediaStoreAliasUri,
    )
}

internal fun normalizedDeviceAudioTitle(title: String): String =
    title.takeUnless { it.isBlank() || it.equals("<unknown>", ignoreCase = true) } ?: "Unknown title"

internal fun normalizedDeviceAudioArtist(artist: String): String =
    artist.trim().takeUnless {
        it.isEmpty() || it.equals("<unknown>", ignoreCase = true) || it.equals("unknown", ignoreCase = true)
    }.orEmpty()

/** Preserve the original 128-bit SHA-256 prefix and lowercase hexadecimal IDs. */
internal fun deviceAudioStableId(uri: String): String {
    val digest = java.security.MessageDigest.getInstance("SHA-256")
        .digest(uri.toByteArray(Charsets.UTF_8))
    val hex = "0123456789abcdef"
    return buildString(32) {
        for (index in 0 until 16) {
            val byte = digest[index].toInt() and 0xff
            append(hex[byte ushr 4])
            append(hex[byte and 15])
        }
    }
}

private fun storageKey(relativePath: String?, displayName: String?, volumeName: String?): String? {
    val directory = relativePath?.replace('\\', '/')?.trim('/')?.takeIf(String::isNotBlank) ?: return null
    val name = displayName?.trim()?.takeIf(String::isNotBlank) ?: return null
    val segments = directory.split('/').filter(String::isNotBlank)
    val absoluteStorageRoot = segments.firstOrNull() == "storage"
    val resolvedVolume: String
    val resolvedDirectory: String
    if (absoluteStorageRoot) {
        if (segments.size < 3) return null
        resolvedVolume = if (segments.getOrNull(1) == "emulated" && segments.getOrNull(2) == "0") {
            "external_primary"
        } else segments[1]
        val pathStart = if (segments.getOrNull(1) == "emulated" && segments.getOrNull(2) == "0") 3 else 2
        resolvedDirectory = segments.drop(pathStart).joinToString("/")
    } else {
        resolvedVolume = volumeName?.takeIf(String::isNotBlank) ?: return null
        resolvedDirectory = segments.joinToString("/")
    }
    return "$resolvedVolume/$resolvedDirectory/$name"
}

private fun fileUriVolume(fileUri: String): String? {
    val uri = android.net.Uri.parse(fileUri)
    if (uri.authority != "media") return null
    return uri.pathSegments.firstOrNull()?.takeUnless { it == "external" || it == "audio" }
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
    val artworkUri: String? = null,
    val displayName: String? = null,
    val relativePath: String? = null,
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
    val artworkUri: String? = null,
    val displayName: String? = null,
    val relativePath: String? = null,
    val durationMs: Long,
    val sizeBytes: Long,
    val mimeType: String?,
    val dateModifiedSeconds: Long,
    val generationModified: Long?,
    val indexedAtMs: Long,
)
@Entity(tableName = "playlists", indices = [Index(value = ["localCoverUri"])])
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

@Entity(tableName = "playlist_tracks", primaryKeys = ["playlistId", "position"], indices = [Index(value = ["playlistId", "trackId"])])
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
    val dismissedAt: Long? = null,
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


