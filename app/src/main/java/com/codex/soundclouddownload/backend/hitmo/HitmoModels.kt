package com.gxbriel.soundo.backend.hitmo

import androidx.compose.runtime.Immutable
import com.gxbriel.soundo.backend.AudioFormatOption
import com.gxbriel.soundo.backend.SearchSource
import com.gxbriel.soundo.backend.SoundCloudMetadata
import com.gxbriel.soundo.backend.TrackSearchResult

@Immutable
data class HitmoTrack(
    val id: String,
    val title: String,
    val artist: String,
    val durationMs: Long?,
    val artworkUrl: String?,
    val downloadUrl: String,
    val sourcePageUrl: String?,
) {
    fun toTrackSearchResult(): TrackSearchResult {
        return TrackSearchResult(
            id = if (id.startsWith("hitmo_")) id else "hitmo_$id",
            source = SearchSource.HITMO,
            title = title,
            artist = artist,
            durationMs = durationMs,
            artworkUrl = artworkUrl,
            canonicalUrl = sourcePageUrl ?: downloadUrl,
            downloadUrl = downloadUrl,
            metadataOrigin = "Hitmo",
        )
    }

    fun toSoundCloudMetadata(): SoundCloudMetadata {
        val durationSec = ((durationMs ?: 0L) / 1000L).toInt()
        val formatOption = AudioFormatOption(
            id = "hitmo_mp3",
            label = "MP3 (320 kbps — Hitmo Direct)",
            formatExpression = downloadUrl,
            ext = "mp3",
            acodec = "mp3",
            protocol = "https",
            bitrate = 320_000L,
            fileSize = null,
            fileSizeApprox = null,
            sampleRate = 44100,
            isOriginal = true,
            quality = "320k",
        )
        return SoundCloudMetadata(
            originalUrl = sourcePageUrl ?: downloadUrl,
            normalizedUrl = downloadUrl,
            id = if (id.startsWith("hitmo_")) id else "hitmo_$id",
            title = title,
            artist = artist,
            uploaderId = artist,
            description = null,
            durationSeconds = durationSec,
            thumbnailUrl = artworkUrl,
            timestamp = null,
            releaseDate = null,
            genre = null,
            album = null,
            trackNumber = null,
            formats = listOf(formatOption),
            webpageUrl = sourcePageUrl,
            sourceName = "Hitmo",
        )
    }
}
