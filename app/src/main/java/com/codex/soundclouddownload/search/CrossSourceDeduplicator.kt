package com.gxbriel.soundo.search

import com.gxbriel.soundo.backend.SearchSource
import com.gxbriel.soundo.backend.TrackSearchResult
import kotlin.math.abs

object CrossSourceDeduplicator {

    data class DedupIdentity(
        val compactArtist: String,
        val compactTitle: String,
        val distinctVariants: Set<VariantCategory>,
        val durationSeconds: Long?,
    )

    private val TITLE_CLEANUP_REGEX = Regex(
        """\b(official\s*audio|official\s*video|music\s*video|клип|lyrics|lyric\s*video|премьера|audio|single|hq|hd|remastered)\b""",
        RegexOption.IGNORE_CASE,
    )

    private val NON_DISTINCT_VARIANTS = setOf(
        VariantCategory.OFFICIAL_AUDIO,
        VariantCategory.OFFICIAL_VIDEO,
        VariantCategory.LYRICS,
    )

    fun cleanCanonicalTitle(title: String): String {
        // Strip out noise words (official audio, clip, lyric video, hd)
        var clean = TITLE_CLEANUP_REGEX.replace(title, " ")
        clean = clean.replace(Regex("""\[\s*\]|\(\s*\)"""), " ")
        // Also if title is in format "Artist - Track", extract the track part
        if (clean.contains(" - ") || clean.contains(" — ") || clean.contains(" – ")) {
            val parts = clean.split(Regex("""\s+[-—–]\s+"""), limit = 2)
            if (parts.size == 2 && parts[1].isNotBlank()) {
                clean = parts[1]
            }
        }
        return TextNormalizer.normalizeForComparison(clean)
    }

    fun deriveIdentity(track: TrackSearchResult): DedupIdentity {
        val cleanTitle = cleanCanonicalTitle(track.title)
        val cleanArtist = TextNormalizer.compact(track.artist)
        val compactTitle = TextNormalizer.compact(cleanTitle)
        val durSec = track.durationMs?.let { it / 1000 }
        val distinctVariants = VariantClassifier.detectVariants(track.title)
            .map { it.category }
            .filter { it !in NON_DISTINCT_VARIANTS }
            .toSet()

        return DedupIdentity(
            compactArtist = cleanArtist,
            compactTitle = compactTitle,
            distinctVariants = distinctVariants,
            durationSeconds = durSec,
        )
    }

    /**
     * Deduplicates search results from multiple sources (SoundCloud + RuTube)
     * keeping the highest quality candidate for verified matches.
     */
    fun deduplicate(results: List<TrackSearchResult>): List<TrackSearchResult> {
        if (results.size <= 1) return results

        val merged = mutableListOf<TrackSearchResult>()
        val seenIdentities = mutableListOf<Pair<DedupIdentity, TrackSearchResult>>()

        for (candidate in results) {
            val identity = deriveIdentity(candidate)
            var matchedIndex = -1

            if (identity.compactTitle.isNotBlank() && identity.compactArtist.isNotBlank()) {
                for ((idx, pair) in seenIdentities.withIndex()) {
                    val (seenId, seenTrack) = pair

                    val variantsMatch = identity.distinctVariants == seenId.distinctVariants
                    val artistMatch = identity.compactArtist == seenId.compactArtist ||
                        TextNormalizer.similarity(identity.compactArtist, seenId.compactArtist) >= 0.88f
                    val titleMatch = identity.compactTitle == seenId.compactTitle ||
                        TextNormalizer.similarity(identity.compactTitle, seenId.compactTitle) >= 0.88f

                    val dur1 = identity.durationSeconds
                    val dur2 = seenId.durationSeconds
                    val durationMatch = if (dur1 != null && dur2 != null) {
                        abs(dur1 - dur2) <= 12L // within 12 seconds
                    } else {
                        false
                    }

                    if (variantsMatch && artistMatch && titleMatch && durationMatch) {
                        matchedIndex = idx
                        break
                    }
                }
            }

            if (matchedIndex != -1) {
                // If existing is RuTube and candidate is SoundCloud or Hitmo, prioritize audio-specific metadata
                val (existingId, existingTrack) = seenIdentities[matchedIndex]
                if (existingTrack.source == SearchSource.RUTUBE &&
                    (candidate.source == SearchSource.SOUNDCLOUD ||
                        candidate.source == SearchSource.HITMO ||
                        candidate.source == SearchSource.MUZOFOND ||
                        candidate.source == SearchSource.LMUSIC ||
                        candidate.source == SearchSource.ZVYKI)
                ) {
                    seenIdentities[matchedIndex] = identity to candidate
                    val mergedIdx = merged.indexOf(existingTrack)
                    if (mergedIdx >= 0) {
                        merged[mergedIdx] = candidate
                    }
                }
            } else {
                seenIdentities.add(identity to candidate)
                merged.add(candidate)
            }
        }

        return merged
    }
}
