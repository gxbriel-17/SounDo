package com.gxbriel.soundo.search

object ResultDiversifier {

    /**
     * Diversifies top ranked candidates for ambiguous queries:
     * - Allows top 1-2 matches from primary artist/identity.
     * - Ensures other distinct valid interpretations/artists appear in Top-3..Top-5.
     * - Never lowers a perfect exact match (#1).
     */
    fun diversify(
        ranked: List<RankedCandidate>,
        intent: QueryIntentResult,
        maxPerCluster: Int = 2,
    ): List<RankedCandidate> {
        if (ranked.size <= 3) return ranked

        // Only apply strong diversification to AMBIGUOUS and AMBIGUOUS_SINGLE_TOKEN queries
        val shouldDiversify = intent.type == QueryIntentType.AMBIGUOUS ||
            intent.type == QueryIntentType.AMBIGUOUS_SINGLE_TOKEN

        if (!shouldDiversify) return ranked

        val primaryClusterCounts = mutableMapOf<String, Int>()
        val topPicks = mutableListOf<RankedCandidate>()
        val postponed = mutableListOf<RankedCandidate>()

        for ((idx, candidate) in ranked.withIndex()) {
            val uploaderKey = TextNormalizer.compact(
                candidate.track.uploader?.username.orEmpty().ifBlank { candidate.track.publisherMetadata?.artist.orEmpty() }
            )
            val titleKey = TextNormalizer.compact(candidate.track.title)
            val clusterKey = if (uploaderKey.isNotBlank()) uploaderKey else titleKey

            val currentCount = primaryClusterCounts.getOrDefault(clusterKey, 0)

            // #1 is always preserved intact
            if (idx == 0 || currentCount < maxPerCluster) {
                primaryClusterCounts[clusterKey] = currentCount + 1
                topPicks.add(candidate)
            } else {
                postponed.add(candidate)
            }
        }

        return topPicks + postponed
    }
}
