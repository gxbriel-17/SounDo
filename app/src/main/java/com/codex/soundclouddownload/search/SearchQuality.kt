package com.gxbriel.soundo.search

import com.gxbriel.soundo.backend.TrackSearchResult
import com.gxbriel.soundo.backend.SearchSource

/** Offline evaluation uses caller-supplied relevance labels. No query text is recorded. */
data class SearchQuality(
    val precisionAt5: Double, val precisionAt15: Double, val recallAt15: Double,
    val top1Correct: Boolean, val duplicateRate: Double, val providerCoverage: Int,
    val latencyMs: Long, val candidatesBefore: Int, val groupsAfter: Int,
    val missingDurationRate: Double, val incompleteMetadataRate: Double,
) {
    companion object {
        fun evaluate(rows: List<TrackSearchResult>, relevant: (TrackSearchResult) -> Boolean,
            relevantTotal: Int, candidatesBefore: Int, latencyMs: Long): SearchQuality {
            val top = rows.take(15)
            fun precision(k: Int) = top.take(k).count(relevant).toDouble() / k
            val hits = top.count(relevant)
            val duplicates = top.size - CrossSourceDeduplicator.deduplicate(top).size
            val count = top.size.coerceAtLeast(1)
            return SearchQuality(precision(5), precision(15),
                if (relevantTotal > 0) hits.toDouble() / relevantTotal else 0.0,
                top.firstOrNull()?.let(relevant) ?: false,
                duplicates.toDouble() / count, top.map { it.source }.distinct().size,
                latencyMs, candidatesBefore, rows.size,
                top.count { (it.durationMs ?: 0) <= 0 }.toDouble() / count,
                top.count { it.artist.isBlank() || it.artworkUrl.isNullOrBlank() }.toDouble() / count)
        }
    }
}
