package com.gxbriel.soundo.backend

import com.gxbriel.soundo.search.SoundCloudSearchTrack
import com.gxbriel.soundo.search.SoundCloudTranscoding

/**
 * Bounded, thread-safe in-memory registry holding native [SoundCloudSearchTrack] objects
 * fetched by Search V2 or URL resolve.
 * Prevents redundant metadata fetching and duplicate network calls when a user
 * taps a search result for download or inspection.
 */
object SoundCloudTrackRegistry {
    private const val TAG = "SCTrackRegistry"
    internal const val MAX_ENTRIES = 512

    private val lock = Any()
    private val urlToId = HashMap<String, String>()
    private val idToUrl = HashMap<String, String>()
    private val trackById = object : LinkedHashMap<String, SoundCloudSearchTrack>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SoundCloudSearchTrack>): Boolean {
            if (size <= MAX_ENTRIES) return false
            val evictedId = eldest.key
            val oldUrl = idToUrl.remove(evictedId)
            if (oldUrl != null && urlToId[oldUrl] == evictedId) {
                urlToId.remove(oldUrl)
            }
            return true
        }
    }

    fun register(track: SoundCloudSearchTrack) {
        synchronized(lock) {
            registerLocked(track)
        }
    }

    fun registerAll(tracks: Collection<SoundCloudSearchTrack>) {
        if (tracks.isEmpty()) return
        synchronized(lock) {
            for (track in tracks) {
                registerLocked(track)
            }
        }
    }

    private fun registerLocked(track: SoundCloudSearchTrack) {
        val id = track.id.trim()
        if (id.isEmpty()) return
        val previous = trackById[id]
        if (previous != null && hasStreamDetails(previous) && !hasStreamDetails(track)) return
        val newUrl = normalizeKey(track.canonicalUrl)
        val previousUrl = idToUrl[id]
        if (previousUrl != null && previousUrl != newUrl && urlToId[previousUrl] == id) {
            urlToId.remove(previousUrl)
        }
        if (newUrl.isNotEmpty()) {
            urlToId[newUrl] = id
            idToUrl[id] = newUrl
        } else {
            idToUrl.remove(id)
        }
        trackById[id] = track
    }

    fun get(idOrUrl: String): SoundCloudSearchTrack? {
        val trimmed = idOrUrl.trim()
        if (trimmed.isEmpty()) return null
        val normKey = normalizeKey(trimmed)
        synchronized(lock) {
            trackById[trimmed]?.let { return it }
            if (normKey.isEmpty()) return null
            val mappedId = urlToId[normKey] ?: return null
            return trackById[mappedId]
        }
    }

    internal fun size(): Int = synchronized(lock) { trackById.size }

    /** Playlist/search entries may omit media; they cannot drive a download without resolving again. */
    internal fun hasStreamDetails(track: SoundCloudSearchTrack): Boolean =
        !track.media?.transcodings.isNullOrEmpty() ||
            track.access.equals("preview", true) || track.access.equals("blocked", true)

    internal fun clear() {
        synchronized(lock) {
            trackById.clear()
            urlToId.clear()
            idToUrl.clear()
        }
    }

    fun toSoundCloudMetadata(track: SoundCloudSearchTrack): SoundCloudMetadata {
        val formats = if (track.access.equals("preview", true) || track.access.equals("blocked", true)) emptyList()
        else buildFormatOptions(track.media?.transcodings.orEmpty().filter {
            SoundCloudTranscodingSelector.isSupportedTransport(it) &&
                SoundCloudTranscodingSelector.isFullCandidate(it, track.durationMs ?: 0L)
        })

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
        val sorted = transcodings
            .filterNot(SoundCloudTranscodingSelector::isSnippet)
            .sortedByDescending { SoundCloudTranscodingSelector.scoreTranscoding(it) }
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
