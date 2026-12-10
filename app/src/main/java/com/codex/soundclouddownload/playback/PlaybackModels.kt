package com.gxbriel.soundo.playback

import android.content.Context
import android.net.Uri
import android.text.format.Formatter
import androidx.compose.runtime.Immutable
import com.gxbriel.soundo.backend.SavedAudioFile

@Immutable
data class PlayableTrack(
    val id: String,
    val title: String,
    val artist: String,
    val uri: Uri,
    val artworkUri: Uri? = null,
    val artworkUrl: String? = null,
    val durationMs: Long = 0L,
    val bytes: Long = 0L,
    val waveformUrl: String? = null,
) {
    fun formatBadgeText(context: Context): String {
        val ext = when {
            uri.toString().endsWith(".m4a", ignoreCase = true) -> "AAC"
            uri.toString().endsWith(".mp3", ignoreCase = true) -> "MP3"
            uri.toString().endsWith(".opus", ignoreCase = true) -> "OPUS"
            else -> "AUDIO"
        }
        val sizeText = if (bytes > 0L) {
            " • ${Formatter.formatShortFileSize(context, bytes)}"
        } else ""
        return "$ext$sizeText"
    }
}

@Immutable
data class CurrentTrackState(
    val currentTrack: PlayableTrack? = null,
    val isPlaying: Boolean = false,
) {
    val trackId: String? get() = currentTrack?.id
}

@Immutable
data class PlayerProgressState(
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val mediaItemIndex: Int = -1,
    val mediaId: String? = null,
    val mediaUri: String? = null,
    val isSeekable: Boolean = false,
)

@Immutable
data class PlaybackControlsState(
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val playbackSpeed: Float = 1.0f,
)

@Immutable
data class PlayerUiState(
    val currentTrack: PlayableTrack? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val queueSize: Int = 0,
    val currentIndex: Int = -1,
    val queue: List<PlayableTrack> = emptyList(),
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val playbackSpeed: Float = 1.0f,
    val sleepTimerMinutes: Int? = null,
    val sleepTimerRemainingSeconds: Int? = null,
    val sleepTimerEndOfTrack: Boolean = false,
)

enum class RepeatMode {
    OFF,
    ALL,
    ONE,
}

fun SavedAudioFile.toPlayableTrack(): PlayableTrack {
    val clean = displayName
        .removeSuffix(".m4a")
        .removeSuffix(".mp3")
        .removeSuffix(".opus")
    val parts = clean.split(" - ", limit = 2)
    val artist = parts.getOrNull(0).takeIf { parts.size == 2 }.orEmpty()
    val title = if (parts.size == 2) parts[1] else clean
    return PlayableTrack(
        id = uri.toString(),
        title = title,
        artist = artist,
        uri = uri,
        artworkUri = thumbnailUrl?.takeIf { it.isNotBlank() }?.let(Uri::parse),
        durationMs = durationMs,
        bytes = bytes,
    )
}

