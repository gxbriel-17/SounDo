package com.gxbriel.soundo.search

import kotlin.math.log10
import kotlin.math.max

object OriginalReleaseConfidence {

    private val REUPLOAD_NOISE_REGEX = Regex(
        """\b(reupload|перезалив|free\s*download|скачать|full\s*bass|bass\s*boosted|100%\s*real|leaked|слив)\b""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Evaluates the confidence [0.0..1.0] that [track] is an original/official release
     * corresponding to [resolvedArtist] or the user's intended search target.
     */
    fun evaluate(
        track: SoundCloudSearchTrack,
        resolvedArtist: SoundCloudSearchUser?,
        query: String,
    ): ReleaseConfidence {
        var score = 0.0f
        val signals = mutableListOf<String>()

        // 1. Uploader profile match with resolved artist
        if (resolvedArtist != null && track.uploader != null) {
            val sameId = track.uploader.id.isNotBlank() && track.uploader.id == resolvedArtist.id
            val simUser = TextNormalizer.similarity(track.uploader.username, resolvedArtist.username)
            val compactMatch = TextNormalizer.compact(track.uploader.username) == TextNormalizer.compact(resolvedArtist.username) &&
                TextNormalizer.compact(resolvedArtist.username).isNotEmpty()
            if (sameId || compactMatch || simUser >= 0.90f) {
                score += 0.35f
                signals += "Uploader is resolved artist"
            }
        }

        // 2. Publisher metadata artist match
        val pubArtist = track.publisherMetadata?.artist
        if (pubArtist != null) {
            val compactPub = TextNormalizer.compact(pubArtist)
            val matchArtist = resolvedArtist?.username?.let {
                TextNormalizer.similarity(pubArtist, it) >= 0.85f || (compactPub == TextNormalizer.compact(it) && compactPub.isNotEmpty())
            } ?: false
            val matchQuery = TextNormalizer.similarity(pubArtist, query) >= 0.85f ||
                (compactPub == TextNormalizer.compact(query) && compactPub.isNotEmpty())
            if (matchArtist || matchQuery) {
                score += 0.30f
                signals += "Publisher metadata artist matches ($pubArtist)"
            }
        }


        // 3. ISRC code present (Strong indicator of digital distribution via DSP/Distributor)
        if (!track.publisherMetadata?.isrc.isNullOrBlank()) {
            score += 0.20f
            signals += "ISRC code present (${track.publisherMetadata?.isrc})"
        }

        // 4. Label name or copyright metadata present
        val hasLabel = !track.labelName.isNullOrBlank() ||
            !track.publisherMetadata?.albumTitle.isNullOrBlank() ||
            !track.publisherMetadata?.cLine.isNullOrBlank() ||
            !track.publisherMetadata?.pLine.isNullOrBlank()
        if (hasLabel) {
            score += 0.10f
            signals += "Label/Distributor metadata present"
        }

        // 5. Uploader verified badge
        if (track.uploader?.verified == true) {
            score += 0.10f
            signals += "Uploader verified"
        }

        // 6. Title cleanliness
        val hasNoise = REUPLOAD_NOISE_REGEX.containsMatchIn(track.title) ||
            track.description?.let { REUPLOAD_NOISE_REGEX.containsMatchIn(it) } == true
        if (!hasNoise) {
            score += 0.10f
            signals += "Clean title formatting"
        } else {
            score -= 0.15f
            signals += "Contains reupload/spam keywords"
        }

        // 7. Normal track duration (75s - 480s)
        val durationMs = track.durationMs ?: 0L
        if (durationMs in 75_000L..480_000L) {
            score += 0.05f
            signals += "Standard track duration (${durationMs / 1000}s)"
        }

        // 8. Capped logarithmic playback engagement (max 0.05)
        if (track.playbackCount > 0) {
            val logPlays = log10(max(10.0, track.playbackCount.toDouble()))
            val playScore = ((logPlays / 7.0) * 0.05).toFloat().coerceIn(0.0f, 0.05f)
            score += playScore
            signals += "Engagement score: +${String.format(java.util.Locale.US, "%.3f", playScore)}"
        }

        return ReleaseConfidence(
            score = score.coerceIn(0.0f, 1.0f),
            signals = signals,
        )
    }
}
