package com.gxbriel.soundo.backend

import com.gxbriel.soundo.search.SoundCloudMedia
import com.gxbriel.soundo.search.SoundCloudTranscoding

/**
 * Intelligent transcoding selector implementing SoundCloud format selection policy:
 * - Never selects preview snippets for full downloads.
 * - Prioritizes high quality progressive HTTP MP3 / AAC streams for direct download speed.
 * - Falls back cleanly to HLS (MP3 / AAC / Opus) streams.
 */
object SoundCloudTranscodingSelector {
    private const val TAG = "SCTranscodingSelector"

    fun isSnippet(tc: SoundCloudTranscoding): Boolean {
        return tc.snipped ||
            tc.url.substringBefore("?").split("/").any { it.equals("preview", ignoreCase = true) } ||
            tc.preset.contains("preview", ignoreCase = true) ||
            tc.preset.contains("snip", ignoreCase = true)
    }

    fun selectBest(media: SoundCloudMedia?, expectedDurationMs: Long = 0L): SoundCloudTranscoding? {
        val all = media?.transcodings.orEmpty()
        if (all.isEmpty()) return null

        val candidates = all.filter { isSupportedTransport(it) && isFullCandidate(it, expectedDurationMs) }

        // 2. Score and sort candidates
        return candidates.maxByOrNull { scoreTranscoding(it) }
    }

    fun isFullCandidate(tc: SoundCloudTranscoding, expectedDurationMs: Long): Boolean =
        !isSnippet(tc) && (
            expectedDurationMs <= 0L ||
                tc.durationMs == null ||
                !DownloadIntegrity.isTooShort(tc.durationMs, expectedDurationMs)
            )

    /** Only identity AES-128 CBC can be handled by the native HLS downloader. */
    internal fun isSupportedTransport(tc: SoundCloudTranscoding): Boolean =
        tc.format.protocol.equals("cbc-encrypted-hls", true) ||
            tc.format.protocol.lowercase().split('-').none { it == "encrypted" }

    internal fun isHls(tc: SoundCloudTranscoding): Boolean =
        tc.format.protocol.equals("hls", true) || tc.format.protocol.equals("cbc-encrypted-hls", true)

    fun selectMatching(media: SoundCloudMedia?, targetUrlOrPreset: String?, expectedDurationMs: Long = 0L): SoundCloudTranscoding? {
        if (targetUrlOrPreset.isNullOrBlank()) return selectBest(media, expectedDurationMs)
        val all = media?.transcodings.orEmpty()
        val matches = all.filter { it.url == targetUrlOrPreset || it.preset == targetUrlOrPreset }
        if (matches.isNotEmpty()) {
            return matches.filter { isSupportedTransport(it) && isFullCandidate(it, expectedDurationMs) }.maxByOrNull { scoreTranscoding(it) }
        }
        return selectBest(media, expectedDurationMs)
    }

    /** Other complete streams, ordered by preference, for transport failures only. */
    fun alternatives(media: SoundCloudMedia?, selected: SoundCloudTranscoding, expectedDurationMs: Long): List<SoundCloudTranscoding> =
        media?.transcodings.orEmpty()
            .filter { it.url != selected.url && it.quality.equals(selected.quality, true) && isSupportedTransport(it) && isFullCandidate(it, expectedDurationMs) }
            .distinctBy { it.url }
            .sortedByDescending { scoreTranscoding(it) }

    fun scoreTranscoding(tc: SoundCloudTranscoding): Int {
        var score = 0

        val protocol = tc.format.protocol.lowercase()
        val mime = tc.format.mimeType.lowercase()
        val quality = tc.quality.lowercase()
        val snipped = isSnippet(tc)

        // Full track gets huge bonus, snippet is deprioritized
        if (!snipped) score += 5000 else score -= 5000

        // HQ bonus
        if (quality == "hq") score += 1000

        // Prefer direct full-length progressive streams when SoundCloud exposes them.
        if (protocol == "progressive") {
            if (!snipped) {
                score += 1600
                if (mime.contains("mpeg") || mime.contains("mp3")) score += 200
                else if (mime.contains("mp4") || mime.contains("aac")) score += 150
                else score += 50
            } else {
                score += 100
            }
        } else if (isHls(tc)) {
            score += 1000
            if (protocol == "cbc-encrypted-hls") score -= 50
            if (mime.contains("mp4") || mime.contains("aac") || tc.preset.contains("aac")) score += 300
            else if (mime.contains("opus") || mime.contains("ogg") || tc.preset.contains("opus")) score += 250
            else if (mime.contains("mpeg") || mime.contains("mp3")) score += 200
            else score += 100
        }

        return score
    }
}
