package com.gxbriel.soundo.search

object CandidateDiversifier {
    fun diversify(ranked: List<ScoredSearchCandidate>, intent: QueryIntentResult): List<ScoredSearchCandidate> {
        if (ranked.size < 3) return ranked
        val remaining = ranked.toMutableList()
        val output = mutableListOf(remaining.removeAt(0))
        val counts = mutableMapOf(output.first().track.source to 1)
        while (remaining.isNotEmpty()) {
            val best = remaining.first()
            val index = remaining.indexOfFirst { candidate ->
                best.finalScore - candidate.finalScore <= 0.06f &&
                    best.queryRelevance - candidate.queryRelevance <= 0.04f &&
                    counts.getOrDefault(candidate.track.source, 0) < counts.getOrDefault(best.track.source, 0)
            }.takeIf { it > 0 } ?: 0
            val next = remaining.removeAt(index)
            output += next
            counts[next.track.source] = counts.getOrDefault(next.track.source, 0) + 1
        }
        return output
    }
}
