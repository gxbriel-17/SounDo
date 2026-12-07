package com.gxbriel.soundo.search

import kotlin.math.log10
import kotlin.math.max
import java.util.Locale

object ArtistResolver {

    private const val MIN_CONFIDENCE_THRESHOLD = 0.45f
    private const val HIGH_CONFIDENCE_THRESHOLD = 0.75f

    /**
     * Data-driven, 100% generic artist resolution.
     * Evaluates candidate users against the search query and track candidates.
     */
    fun resolve(
        query: String,
        userCandidates: List<SoundCloudSearchUser>,
        trackCandidates: List<SoundCloudSearchTrack> = emptyList(),
        intent: QueryIntentResult? = null,
    ): ArtistResolution {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank() || userCandidates.isEmpty()) {
            return ArtistResolution(
                candidateUser = null,
                confidence = 0.0f,
                signals = CandidateSignals(),
                notes = listOf("Empty query or candidate pool"),
            )
        }

        val targetArtistQuery = intent?.artistPart?.takeIf { it.isNotBlank() } ?: cleanQuery
        val queryTokens = TextNormalizer.tokenize(targetArtistQuery)
        val scoredCandidates = userCandidates.map { user ->
            evaluateCandidate(targetArtistQuery, queryTokens, user, trackCandidates)
        }.sortedByDescending { it.signals.rawScore }

        val best = scoredCandidates.firstOrNull() ?: return ArtistResolution(
            candidateUser = null,
            confidence = 0.0f,
            signals = CandidateSignals(),
            notes = listOf("No evaluable candidates"),
        )

        // Ambiguity guard: check if second candidate has a nearly identical score
        var finalConfidence = best.signals.rawScore
        val notes = mutableListOf<String>()

        if (best.signals.exactMatch) {
            notes += "Exact normalized match on username/fullname"
        }

        if (scoredCandidates.size > 1) {
            val second = scoredCandidates[1]
            val scoreDiff = best.signals.rawScore - second.signals.rawScore
            if (scoreDiff < 0.06f && !best.signals.exactMatch && best.signals.publisherConsistencyScore == 0.0f) {
                // Ambiguous candidate match without decisive exactness or publisher metadata
                finalConfidence *= 0.75f
                notes += "Ambiguous query: multiple close candidate profiles (diff=${String.format(Locale.US, "%.2f", scoreDiff)})"
            }
        }

        if (finalConfidence < MIN_CONFIDENCE_THRESHOLD) {
            notes += "Confidence below threshold ($MIN_CONFIDENCE_THRESHOLD)"
            return ArtistResolution(
                candidateUser = null,
                confidence = finalConfidence,
                signals = best.signals,
                notes = notes,
            )
        }

        return ArtistResolution(
            candidateUser = best.user,
            confidence = finalConfidence.coerceIn(0.0f, 1.0f),
            signals = best.signals,
            notes = notes,
        )
    }

    private data class ScoredCandidate(
        val user: SoundCloudSearchUser,
        val signals: CandidateSignals,
    )

    private fun evaluateCandidate(
        query: String,
        queryTokens: List<String>,
        user: SoundCloudSearchUser,
        tracks: List<SoundCloudSearchTrack>,
    ): ScoredCandidate {
        val usernameSim = TextNormalizer.similarity(query, user.username)
        val fullNameSim = user.fullName?.let { TextNormalizer.similarity(query, it) } ?: 0.0f
        val permalinkSim = user.permalink?.let { TextNormalizer.similarity(query, it) } ?: 0.0f
        val stringSim = maxOf(usernameSim, fullNameSim, permalinkSim)

        val normQuery = TextNormalizer.normalizeForComparison(query)
        val compactQuery = TextNormalizer.compact(query)
        val normUsername = TextNormalizer.normalizeForComparison(user.username)
        val compactUsername = TextNormalizer.compact(user.username)
        val normFullName = user.fullName?.let { TextNormalizer.normalizeForComparison(it) }.orEmpty()
        val compactFullName = user.fullName?.let { TextNormalizer.compact(it) }.orEmpty()
        val normPermalink = user.permalink?.let { TextNormalizer.normalizeForComparison(it) }.orEmpty()

        val exactMatch = (normQuery.isNotBlank() && (normQuery == normUsername || normQuery == normFullName || normQuery == normPermalink)) ||
            (compactQuery.isNotBlank() && (compactQuery == compactUsername || compactQuery == compactFullName))

        val userTokens = (TextNormalizer.tokenize(user.username) +
            TextNormalizer.tokenize(user.fullName.orEmpty())).distinct()
        val tokenCov = TextNormalizer.tokenCoverage(queryTokens, userTokens)

        val verifiedBonus = if (user.verified) 0.12f else 0.0f

        // Capped logarithmic followers score: ensures indie artists with 500-10k followers
        // can still be confidently resolved without being eclipsed by massive follower numbers.
        val cappedFollowers = if (user.followersCount > 0) {
            val logVal = log10(max(10.0, user.followersCount.toDouble()))
            // log10(100) = 2 -> 0.034, log10(100_000) = 5 -> 0.085, log10(10_000_000) = 7 -> 0.12 (capped)
            ((logVal / 7.0) * 0.12).toFloat().coerceIn(0.0f, 0.12f)
        } else {
            0.0f
        }

        val hasTracksBonus = if (user.trackCount > 0) 0.08f else 0.0f

        // Check consistency with tracks found in search
        var publisherScore = 0.0f
        val hasTrackByUploader = tracks.any { it.uploader?.id == user.id || it.uploader?.username.equals(user.username, ignoreCase = true) }
        val hasPublisherArtistMatch = tracks.any { track ->
            val pubArtist = track.publisherMetadata?.artist
            pubArtist != null && (
                TextNormalizer.similarity(pubArtist, user.username) >= 0.85f ||
                (TextNormalizer.compact(pubArtist) == compactUsername && compactUsername.isNotEmpty())
            )
        }
        if (hasTrackByUploader) publisherScore += 0.10f
        if (hasPublisherArtistMatch) publisherScore += 0.10f

        var raw = (stringSim * 0.40f) +
            (tokenCov * 0.20f) +
            (if (exactMatch) 0.25f else 0.0f) +
            verifiedBonus +
            cappedFollowers +
            hasTracksBonus +
            publisherScore


        raw = raw.coerceIn(0.0f, 1.0f)

        val signals = CandidateSignals(
            stringSimilarity = stringSim,
            exactMatch = exactMatch,
            tokenCoverage = tokenCov,
            verifiedBonus = verifiedBonus,
            cappedFollowersScore = cappedFollowers,
            hasTracksBonus = hasTracksBonus,
            publisherConsistencyScore = publisherScore,
            rawScore = raw,
        )

        return ScoredCandidate(user, signals)
    }
}
