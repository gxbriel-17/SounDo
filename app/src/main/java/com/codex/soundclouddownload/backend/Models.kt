package com.gxbriel.soundo.backend

import android.net.Uri
import androidx.compose.runtime.Immutable

// ── Error Types ──

sealed interface SoundCloudError {
    data class NetworkUnavailable(val message: String = "Нет подключения к интернету") : SoundCloudError
    data class SoundCloudUnreachable(val message: String = "Сервис музыки недоступен. Пробуем альтернативные варианты подключения...") : SoundCloudError
    data class DnsError(val message: String = "Ошибка DNS") : SoundCloudError
    data class Timeout(val message: String = "Превышено время ожидания") : SoundCloudError
    data class Http401(val message: String = "Требуется авторизация") : SoundCloudError
    data class Http403(val message: String = "Доступ запрещён") : SoundCloudError
    data class Http404(val message: String = "Трек не найден") : SoundCloudError
    data class Http429(val message: String = "Слишком много запросов. Попробуйте позже") : SoundCloudError
    data class ClientIdError(val message: String = "Ошибка подключения к музыкальному сервису") : SoundCloudError
    data class TrackNotFound(val message: String = "Трек не найден") : SoundCloudError
    data class TrackNotStreamable(val message: String = "Трек недоступен для воспроизведения") : SoundCloudError
    data class TrackRegionRestricted(val message: String = "Трек ограничен по региону") : SoundCloudError
    data class FormatUnavailable(val message: String = "Нет доступных форматов") : SoundCloudError
    data class DrmOrProtected(val message: String = "Контент защищён DRM") : SoundCloudError
    data class YtDlpError(val message: String) : SoundCloudError
    data class StorageError(val message: String = "Ошибка сохранения файла") : SoundCloudError
    data class DownloadCancelled(val message: String = "Загрузка отменена") : SoundCloudError
    data class BackendInitializationFailure(val message: String = "Не удалось запустить модуль загрузки") : SoundCloudError
    data class Extraction(val message: String) : SoundCloudError
    data class Download(val message: String) : SoundCloudError
}

class SoundCloudException(val error: SoundCloudError) : Exception(error.asMessage())

fun SoundCloudError.asMessage(): String = when (this) {
    is SoundCloudError.NetworkUnavailable -> message
    is SoundCloudError.SoundCloudUnreachable -> message
    is SoundCloudError.DnsError -> message
    is SoundCloudError.Timeout -> message
    is SoundCloudError.Http401 -> message
    is SoundCloudError.Http403 -> message
    is SoundCloudError.Http404 -> message
    is SoundCloudError.Http429 -> message
    is SoundCloudError.ClientIdError -> message
    is SoundCloudError.TrackNotFound -> message
    is SoundCloudError.TrackNotStreamable -> message
    is SoundCloudError.TrackRegionRestricted -> message
    is SoundCloudError.FormatUnavailable -> message
    is SoundCloudError.DrmOrProtected -> message
    is SoundCloudError.YtDlpError -> message
    is SoundCloudError.StorageError -> message
    is SoundCloudError.DownloadCancelled -> message
    is SoundCloudError.BackendInitializationFailure -> message
    is SoundCloudError.Extraction -> message
    is SoundCloudError.Download -> message
}

/** Returns true if this error indicates a network-level SoundCloud block (DPI/DNS/firewall). */
fun SoundCloudError.isNetworkBlock(): Boolean = when (this) {
    is SoundCloudError.SoundCloudUnreachable -> true
    is SoundCloudError.DnsError -> true
    is SoundCloudError.Timeout -> true
    is SoundCloudError.NetworkUnavailable -> false // no internet at all, don't try proxy
    is SoundCloudError.Http401 -> false
    is SoundCloudError.Http403 -> false // might be SC auth, not DPI
    is SoundCloudError.Http404 -> false
    is SoundCloudError.Http429 -> false
    is SoundCloudError.ClientIdError -> false
    is SoundCloudError.TrackNotFound -> false
    is SoundCloudError.TrackNotStreamable -> false
    is SoundCloudError.TrackRegionRestricted -> false
    is SoundCloudError.FormatUnavailable -> false
    is SoundCloudError.DrmOrProtected -> false
    is SoundCloudError.YtDlpError -> false
    is SoundCloudError.StorageError -> false
    is SoundCloudError.DownloadCancelled -> false
    is SoundCloudError.BackendInitializationFailure -> false
    is SoundCloudError.Extraction -> {
        val msg = message.lowercase()
        msg.contains("timed out") || msg.contains("connection refused") ||
        msg.contains("unreachable") || msg.contains("reset") ||
        msg.contains("name or service not known") || msg.contains("unable to resolve")
    }
    is SoundCloudError.Download -> {
        val msg = message.lowercase()
        msg.contains("timed out") || msg.contains("connection refused") ||
        msg.contains("unreachable") || msg.contains("reset")
    }
}

// ── Download Models ──

enum class DownloadMediaType {
    AUDIO,
}

enum class TrackQueueState {
    WAITING,
    PREFETCHING,
    READY_METADATA,
    DOWNLOADING,
    COMPLETED,
    SKIPPED,
    SKIPPED_EXISTS,
    FAILED,
}

enum class AudioOutputFormat {
    ORIGINAL,
    M4A,
    MP3,
    OPUS,
}

@Immutable
data class AudioFormatOption(
    val id: String,
    val label: String,
    val formatExpression: String,
    val ext: String,
    val acodec: String?,
    val protocol: String?,
    val bitrate: Long?,
    val fileSize: Long?,
    val fileSizeApprox: Long?,
    val sampleRate: Int?,
    val isOriginal: Boolean = false,
    val quality: String = "",
)

@Immutable
data class SoundCloudMetadata(
    val originalUrl: String,
    val normalizedUrl: String,
    val id: String,
    val title: String,
    val artist: String?,
    val uploaderId: String?,
    val description: String?,
    val durationSeconds: Int,
    val thumbnailUrl: String?,
    val timestamp: Long?,
    val releaseDate: String?,
    val genre: String?,
    val album: String?,
    val trackNumber: Int?,
    val formats: List<AudioFormatOption>,
    val webpageUrl: String?,
    val sourceName: String = "Музыка",
    val waveformUrl: String? = null,
)

@Immutable
data class TrackQueueItem(
    val position: Int,
    val url: String,
    val title: String?,
    val artist: String?,
    val thumbnailUrl: String?,
    val durationSeconds: Int,
    val metadataState: TrackQueueState = TrackQueueState.WAITING,
    val downloadState: TrackQueueState = TrackQueueState.WAITING,
    val metadata: SoundCloudMetadata? = null,
    val error: String? = null,
)

@Immutable
data class PlaylistQueue(
    val title: String,
    val author: String? = null,
    val trackCount: Int = 0,
    val sourceUrl: String? = null,
    val artworkUrl: String? = null,
    val items: List<TrackQueueItem>,
    val route: com.gxbriel.soundo.network.ActiveRoute? = null,
    val prefetchGeneration: Long = 0L,
)

enum class DownloadStatus {
    QUEUED,
    RESOLVING,
    PREPARING,
    DOWNLOADING,
    COMPLETED,
    SKIPPED,
    SKIPPED_EXISTS,
    FAILED,
}

@Immutable
data class DownloadTask(
    val id: String,
    val playlistId: String?,
    val routeStrategyId: String? = null,
    val routeProxyUrl: String? = null,
    val title: String,
    val artist: String?,
    val artworkUrl: String?,
    val status: DownloadStatus,
    val progress: Float,
    val downloadedBytes: Long?,
    val totalBytes: Long?,
    val error: DownloadError? = null,
    val errorMessage: String?,
)

@Immutable
data class DownloadError(
    val code: String,
    val message: String,
)

@Immutable
data class SoundCloudPlaylistEntry(
    val title: String,
    val url: String,
    val id: String? = null,
    val artist: String? = null,
    val artworkUrl: String? = null,
    val durationSeconds: Int = 0,
)

@Immutable
data class PlaylistDownloadResult(
    val playlistTitle: String,
    val total: Int,
    val succeeded: Int,
    val failed: Int,
    val savedFiles: List<DownloadResult>,
)

@Immutable
data class DownloadRequestOptions(
    val audioFormatId: String? = null,
    val audioOutputFormat: AudioOutputFormat = AudioOutputFormat.ORIGINAL,
)

@Immutable
data class DownloadResult(
    val uri: Uri,
    val displayName: String,
    val bytes: Long,
    val trackId: String?,
    val relativePath: String? = null,
    val durationMs: Long = 0L,
    /** True only when this save operation created the MediaStore entry. Existing files are not owned by inference. */
    val createdByThisSave: Boolean = false,
)

sealed class SaveResult {
    abstract val audio: SavedAudioFile

    data class Created(override val audio: SavedAudioFile) : SaveResult()
    data class Existing(override val audio: SavedAudioFile) : SaveResult()

    fun toDownloadResult(trackId: String? = null): DownloadResult =
        DownloadResult(
            uri = audio.uri,
            displayName = audio.displayName,
            bytes = audio.bytes,
            trackId = trackId,
            relativePath = audio.relativePath,
            durationMs = audio.durationMs,
            createdByThisSave = this is Created,
        )
}

enum class DownloadPhase {
    PREPARING,
    DOWNLOADING,
    PROCESSING,
    SAVING,
    PAUSED,
    COMPLETED,
}

@Immutable
data class DownloadProgress(
    val trackId: String? = null,
    val phase: DownloadPhase = DownloadPhase.PREPARING,
    val percent: Int? = null,
    val speedBytesPerSec: Long? = null,
    val etaSeconds: Long? = null,
    val downloadedBytes: Long? = null,
    val totalBytes: Long? = null,
    val statusText: String = "",
)

@Immutable
data class DownloadSnapshot(
    val url: String = "",
    val isBusy: Boolean = false,
    val progressPercent: Int = -1,
    val downloadProgress: DownloadProgress = DownloadProgress(),
    val statusLine: String = "",
    val metadata: SoundCloudMetadata? = null,
    val selectedFormatId: String? = null,
    val lastSavedUri: Uri? = null,
    val lastSavedName: String? = null,
    val backendVersion: String = "неизвестно",
    val error: SoundCloudError? = null,
    val activeEngine: String = "DIRECT",
    val activeStrategy: String? = null,
)

@Immutable
data class SavedAudioFile(
    val uri: Uri,
    val displayName: String,
    val bytes: Long = 0L,
    val relativePath: String? = null,
    val dateAddedSeconds: Long = 0L,
    val durationMs: Long = 0L,
    val thumbnailUrl: String? = null,
)

@Immutable
data class SavedPlaylist(
    val id: String,
    val title: String,
    val coverUrl: String? = null,
    val trackCount: Int = 0,
    val succeeded: Int = 0,
    val failed: Int = 0,
    val previewTracks: List<String> = emptyList(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

fun formatDuration(seconds: Int): String {
    val m = seconds / 60
    val s = seconds % 60
    return "%d:%02d".format(m, s)
}

