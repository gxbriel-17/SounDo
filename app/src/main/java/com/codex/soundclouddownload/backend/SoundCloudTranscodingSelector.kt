package com.gxbriel.soundo.backend

import com.gxbriel.soundo.search.SoundCloudMedia
import com.gxbriel.soundo.search.SoundCloudTranscoding

/**
 * Intelligent transcoding selector implementing SoundCloud format selection policy:
 * - Rejects short preview snippets (snipped=true) when full audio streams exist.
 * - Prioritizes high quality progressive HTTP MP3 / AAC streams for direct download speed.
 * - Falls back cleanly to HLS (MP3 / AAC / Opus) streams.
 */
object SoundCloudTranscodingSelector {
    private const val TAG = "SCTranscodingSelector"

    fun isSnippet(tc: SoundCloudTranscoding): Boolean {
        return tc.snipped ||
            tc.url.contains("/preview/", ignoreCase = true) ||
            tc.preset.contains("preview", ignoreCase = true) ||
            tc.preset.contains("snip", ignoreCase = true)
    }

    fun selectBest(media: SoundCloudMedia?): SoundCloudTranscoding? {
        val all = media?.transcodings.orEmpty()
        if (all.isEmpty()) return null

        // Never silently turn a preview transcoding into the downloaded track.
        val candidates = all.filterNot(::isSnippet)
        if (candidates.isEmpty()) {
            AppLogger.w(TAG, "No full-length transcoding available; refusing preview-only media")
            return null
        }

        // 2. Score and sort candidates
        return candidates.maxByOrNull { scoreTranscoding(it) }
    }

    fun selectMatching(media: SoundCloudMedia?, targetUrlOrPreset: String?): SoundCloudTranscoding? {
        if (targetUrlOrPreset.isNullOrBlank()) return selectBest(media)
        val all = media?.transcodings.orEmpty()
        val fullLength = all.filterNot(::isSnippet)

        return fullLength.firstOrNull { it.url == targetUrlOrPreset || it.preset == targetUrlOrPreset }
            ?: fullLength.maxByOrNull { scoreTranscoding(it) }
    }

    fun scoreTranscoding(tc: SoundCloudTranscoding): Int {
        var score = 0

        val protocol = tc.format.protocol.lowercase()
        val mime = tc.format.mimeType.lowercase()
        val quality = tc.quality.lowercase()
        val snipped = isSnippet(tc)

        // Full track gets huge bonus, snippet is deprioritized
        if (!snipped) score += 5000 else score -= 5000

        // HQ bonus
        if (quality == "hq") score += 200

        // Prefer direct full-length progressive streams when SoundCloud exposes them.
        if (protocol == "progressive") {
            if (!snipped) {
                score += 1200
                if (mime.contains("mpeg") || mime.contains("mp3")) score += 200
                else if (mime.contains("mp4") || mime.contains("aac")) score += 150
                else score += 50
            } else {
                score += 100
            }
        } else if (protocol == "hls") {
            score += 1000
            if (mime.contains("mp4") || mime.contains("aac") || tc.preset.contains("aac")) score += 300
            else if (mime.contains("opus") || mime.contains("ogg") || tc.preset.contains("opus")) score += 250
            else if (mime.contains("mpeg") || mime.contains("mp3")) score += 200
            else score += 100
        }

        return score
    }
}
