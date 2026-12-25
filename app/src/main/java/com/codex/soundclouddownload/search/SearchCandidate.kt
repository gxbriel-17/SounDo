package com.gxbriel.soundo.search

import com.gxbriel.soundo.backend.TrackSearchResult
import kotlin.math.ln1p

data class CandidateArtist(val id: String, val username: String, val verified: Boolean = false)
data class CandidateRelease(val artist: String?, val albumTitle: String?, val isrc: String?,
    val cLine: String? = null, val pLine: String? = null)
data class CandidateArtistResolution(val candidateUser: CandidateArtist? = null, val confidence: Float = 0f)

/** Source-neutral ranking view; result retains the original download identity. */
data class SearchCandidate(val result: TrackSearchResult, val normalizedPopularity: Float) {
    val id get() = result.id
    val source get() = result.source
    val title get() = result.title
    val artist get() = result.artist
    val canonicalUrl get() = result.canonicalUrl
    val durationMs get() = result.durationMs
    val artworkUrl get() = result.artworkUrl
    val description get() = result.description
    val genre get() = result.genre ?: result.category
    val bitrateKbps get() = result.bitrateKbps
    val labelName get() = result.labelName
    val playbackCount get() = result.playbackCount
    val uploader get() = result.uploaderName?.takeIf { it.isNotBlank() }?.let {
        CandidateArtist(result.uploaderId.orEmpty(), it, result.verified)
    }
    val publisherMetadata get() = CandidateRelease(result.officialArtist, result.albumTitle, result.isrc)
    val reliabilityEvidence get() = when {
        result.verified && !result.isrc.isNullOrBlank() -> 1f
        result.verified || !result.isrc.isNullOrBlank() -> 0.5f
        else -> 0f
    }
    companion object {
        fun fromResults(results: List<TrackSearchResult>): List<SearchCandidate> {
            val maxima = results.groupBy { it.source }.mapValues { (_, rows) -> rows.maxOfOrNull { it.playbackCount.coerceAtLeast(0L) } ?: 0L }
            return results.map { row ->
                val max = maxima[row.source] ?: 0L
                SearchCandidate(row, if (max > 0 && row.playbackCount > 0)
                    (ln1p(row.playbackCount.toDouble()) / ln1p(max.toDouble())).toFloat() else 0f)
            }
        }
    }
}
data class ScoredSearchCandidate(val track: SearchCandidate, val queryRelevance: Float,
    val artistAffinity: Float, val releaseConfidence: Float, val metadataQuality: Float,
    val cappedPopularity: Float, val variantScoreDelta: Float, val noisePenalty: Float,
    val finalScore: Float, val debugSignals: List<String> = emptyList())

object CandidateArtistResolver {
    fun resolve(query: String, candidates: List<SearchCandidate>): CandidateArtistResolution {
        val normalized = TextNormalizer.compact(query)
        if (normalized.isBlank()) return CandidateArtistResolution()
        val matches = candidates.mapNotNull { candidate ->
            val name = candidate.result.officialArtist ?: candidate.artist
            val key = TextNormalizer.compact(name)
            if (key.length >= 3 && (key == normalized || normalized.startsWith(key) || normalized.endsWith(key))) name else null
        }.groupBy { TextNormalizer.compact(it) }
        val best = matches.entries.sortedWith(compareByDescending<Map.Entry<String, List<String>>> {
            it.key == normalized
        }.thenByDescending { it.value.size }.thenByDescending { it.key.length }.thenBy { it.key }).firstOrNull()
            ?: return CandidateArtistResolution()
        return CandidateArtistResolution(CandidateArtist("", best.value.first()), if (best.key == normalized) 0.8f else 0.55f)
    }
}
