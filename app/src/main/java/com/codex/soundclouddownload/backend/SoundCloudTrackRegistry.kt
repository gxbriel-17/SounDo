package com.gxbriel.soundo.backend

import com.gxbriel.soundo.search.SoundCloudSearchTrack
import com.gxbriel.soundo.search.SoundCloudTranscoding
import java.util.concurrent.ConcurrentHashMap

/**
 * High-performance in-memory registry holding native [SoundCloudSearchTrack] objects
 * fetched by Search V2 or URL resolve.
 * Prevents redundant metadata fetching and duplicate network calls when a user
 * taps a search result for download or inspection.
 */
object SoundCloudTrackRegistry {
    private const val TAG = "SCTrackRegistry"

    private val trackById = ConcurrentHashMap<String, SoundCloudSearchTrack>()
    private val trackByCanonicalUrl = ConcurrentHashMap<String, SoundCloudSearchTrack>()

    fun register(track: SoundCloudSearchTrack) {
        trackById[track.id] = track
        if (track.canonicalUrl.isNotBlank()) {
            trackByCanonicalUrl[normalizeKey(track.canonicalUrl)] = track
        }
    }

    fun registerAll(tracks: Collection<SoundCloudSearchTrack>) {
        tracks.forEach { register(it) }
    }

    fun get(idOrUrl: String): SoundCloudSearchTrack? {
        val trimmed = idOrUrl.trim()
        if (trimmed.isBlank()) return null

        trackById[trimmed]?.let { return it }
        val normKey = normalizeKey(trimmed)
        trackByCanonicalUrl[normKey]?.let { return it }

        // Also check if idOrUrl ends with a permalink slug matching any track
        return trackByCanonicalUrl.values.firstOrNull {
            it.canonicalUrl.equals(trimmed, ignoreCase = true) ||
                    it.canonicalUrl.endsWith("/$trimmed", ignoreCase = true) ||
                    trimmed.endsWith(it.id, ignoreCase = true)
        }
    }

    fun toSoundCloudMetadata(track: SoundCloudSearchTrack): SoundCloudMetadata {
        val formats = buildFormatOptions(track.media?.transcodings.orEmpty())

        val displayArtist = track.uploader?.username
            ?.ifBlank { track.publisherMetadata?.artist }
            ?: track.publisherMetadata?.artist
            ?: "Музыка"

        val durationSec = ((track.durationMs ?: 0L) / 1000L).toInt()

        return SoundCloudMetadata(
            originalUrl = track.canonicalUrl,
            normalizedUrl = track.canonicalUrl,
            id = track.id,
            title = track.title,
            artist = displayArtist,
            uploaderId = track.uploader?.id,
            description = track.description,
            durationSeconds = durationSec,
            thumbnailUrl = track.artworkUrl,
            timestamp = null,
            releaseDate = track.publisherMetadata?.releaseTitle,
            genre = track.genre,
            album = track.publisherMetadata?.albumTitle,
            trackNumber = null,
            formats = formats,
            webpageUrl = track.canonicalUrl,
            sourceName = "Музыка",
            waveformUrl = track.waveformUrl,
        )
    }

    private fun buildFormatOptions(transcodings: List<SoundCloudTranscoding>): List<AudioFormatOption> {
        val sorted = transcodings.sortedByDescending { SoundCloudTranscodingSelector.scoreTranscoding(it) }
        return sorted.mapIndexed { index, tc ->
            val isProg = tc.format.protocol.equals("progressive", ignoreCase = true)
            val ext = if (tc.format.mimeType.contains("mp4", ignoreCase = true)) "m4a"
            else if (tc.format.mimeType.contains("ogg", ignoreCase = true) || tc.format.mimeType.contains("opus", ignoreCase = true)) "opus"
            else "mp3"

            val label = "${ext.uppercase()} ${tc.quality.uppercase()} (${if (isProg) "HTTP" else "HLS"})"
            AudioFormatOption(
                id = "sc_${tc.preset}_$index",
                label = label,
                formatExpression = tc.url,
                ext = ext,
                acodec = ext,
                protocol = tc.format.protocol,
                bitrate = if (tc.quality == "hq") 256000L else 128000L,
                fileSize = null,
                fileSizeApprox = null,
                sampleRate = 44100,
                isOriginal = index == 0,
                quality = tc.quality,
            )
        }
    }

    private fun normalizeKey(url: String): String {
        return url.trim()
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("www.")
            .removePrefix("m.")
            .substringBefore("?")
            .substringBefore("#")
            .trimEnd('/')
            .lowercase()
    }
}
