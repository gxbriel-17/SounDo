package com.gxbriel.soundo.search

import com.gxbriel.soundo.backend.SearchSource
import kotlin.math.log10
import kotlin.math.max

data class SearchFeatureVector(
    val titleMatch: Float = 0.0f,
    val artistMatch: Float = 0.0f,
    val exactTitleMatch: Boolean = false,
    val exactArtistMatch: Boolean = false,
    val tokenCoverage: Float = 0.0f,
    val phraseMatch: Boolean = false,
    val queryOrderMatch: Float = 0.0f,
    val artistResolvedConfidence: Float = 0.0f,
    val musicCandidateConfidence: Float = 0.0f,
    val originalReleaseConfidence: Float = 0.0f,
    val metadataConfidence: Float = 0.0f,
    val popularitySignal: Float = 0.0f,
    val durationSanity: Float = 0.0f,
    val modifierMatchDelta: Float = 0.0f,
    val sourceConfidence: Float = 0.0f,
)

object UniversalSearchRanker {

    data class RankWeights(
        val titleMatch: Float,
        val artistMatch: Float,
        val exactEntityBonus: Float,
        val tokenCoverage: Float,
        val phraseMatch: Float,
        val artistResolvedConfidence: Float,
        val musicCandidateConfidence: Float,
        val originalReleaseConfidence: Float,
        val metadataConfidence: Float,
        val popularitySignal: Float,
        val durationSanity: Float,
    )

    private val WEIGHTS_ARTIST_ONLY = RankWeights(
        titleMatch = 0.10f,
        artistMatch = 0.40f,
        exactEntityBonus = 0.20f,
        tokenCoverage = 0.15f,
        phraseMatch = 0.05f,
        artistResolvedConfidence = 0.25f,
        musicCandidateConfidence = 0.15f,
        originalReleaseConfidence = 0.20f,
        metadataConfidence = 0.05f,
        popularitySignal = 0.05f,
        durationSanity = 0.05f,
    )

    private val WEIGHTS_TRACK_ONLY = RankWeights(
        titleMatch = 0.45f,
        artistMatch = 0.10f,
        exactEntityBonus = 0.25f,
        tokenCoverage = 0.20f,
        phraseMatch = 0.15f,
        artistResolvedConfidence = 0.10f,
        musicCandidateConfidence = 0.15f,
        originalReleaseConfidence = 0.20f,
        metadataConfidence = 0.10f,
        popularitySignal = 0.05f,
        durationSanity = 0.05f,
    )

    private val WEIGHTS_TRACK_WITH_ARTIST = RankWeights(
        titleMatch = 0.35f,
        artistMatch = 0.30f,
        exactEntityBonus = 0.20f,
        tokenCoverage = 0.20f,
        phraseMatch = 0.10f,
        artistResolvedConfidence = 0.15f,
        musicCandidateConfidence = 0.15f,
        originalReleaseConfidence = 0.20f,
        metadataConfidence = 0.08f,
        popularitySignal = 0.05f,
        durationSanity = 0.05f,
    )

    private val WEIGHTS_AMBIGUOUS_SINGLE_TOKEN = RankWeights(
        titleMatch = 0.40f,
        artistMatch = 0.25f,
        exactEntityBonus = 0.30f,
        tokenCoverage = 0.20f,
        phraseMatch = 0.15f,
        artistResolvedConfidence = 0.15f,
        musicCandidateConfidence = 0.20f,
        originalReleaseConfidence = 0.15f,
        metadataConfidence = 0.10f,
        popularitySignal = 0.05f,
        durationSanity = 0.05f,
    )

    private val WEIGHTS_AMBIGUOUS_MULTI = RankWeights(
        titleMatch = 0.30f,
        artistMatch = 0.25f,
        exactEntityBonus = 0.15f,
        tokenCoverage = 0.25f,
        phraseMatch = 0.10f,
        artistResolvedConfidence = 0.15f,
        musicCandidateConfidence = 0.15f,
        originalReleaseConfidence = 0.15f,
        metadataConfidence = 0.10f,
        popularitySignal = 0.05f,
        durationSanity = 0.05f,
    )

    /**
     * Ranks a list of candidate tracks based on Search V3 multi-feature vectors,
     * query intents, split hypotheses, and applies light result diversification.
     */
    fun rank(
        query: String,
        candidates: List<SoundCloudSearchTrack>,
        intent: QueryIntentResult = QueryIntentAnalyzer.analyze(query),
        resolution: ArtistResolution = ArtistResolution(null, 0.0f, CandidateSignals()),
    ): List<RankedCandidate> {
        if (candidates.isEmpty()) return emptyList()

        val weights = when (intent.type) {
            QueryIntentType.ARTIST_ONLY, QueryIntentType.LIKELY_ARTIST, QueryIntentType.ARTIST_LIKELY -> WEIGHTS_ARTIST_ONLY
            QueryIntentType.TRACK_ONLY, QueryIntentType.LIKELY_TRACK, QueryIntentType.TRACK_LIKELY -> WEIGHTS_TRACK_ONLY
            QueryIntentType.TRACK_WITH_ARTIST, QueryIntentType.ARTIST_AND_TRACK_LIKELY -> WEIGHTS_TRACK_WITH_ARTIST
            QueryIntentType.AMBIGUOUS_SINGLE_TOKEN -> WEIGHTS_AMBIGUOUS_SINGLE_TOKEN
            QueryIntentType.VARIANT_LIKELY, QueryIntentType.AMBIGUOUS, QueryIntentType.URL -> WEIGHTS_AMBIGUOUS_MULTI
        }

        val queryVariants = intent.variants ?: QueryIntentAnalyzer.buildQueryVariants(query)
        val queryTokens = queryVariants.tokens

        val ranked = candidates.map { track ->
            evaluateTrack(query, queryVariants, queryTokens, track, intent, resolution, weights)
        }

        val sorted = ranked
            .sortedWith(
                compareByDescending<RankedCandidate> { it.finalScore }
                    .thenByDescending { it.releaseConfidence }
                    .thenByDescending { it.queryRelevance }
                    .thenBy { it.track.title.lowercase() },
            )
            .distinctBy { it.track.canonicalUrl }

        // Apply Search V3 result diversification
        return ResultDiversifier.diversify(sorted, intent)
    }

    private fun evaluateTrack(
        rawQuery: String,
        queryVariants: QueryVariants,
        queryTokens: List<String>,
        track: SoundCloudSearchTrack,
        intent: QueryIntentResult,
        resolution: ArtistResolution,
        weights: RankWeights,
    ): RankedCandidate {
        val debugSignals = mutableListOf<String>()

        val uploaderName = track.uploader?.username.orEmpty()
        val publisherArtist = track.publisherMetadata?.artist.orEmpty()
        val effectiveArtist = uploaderName.ifBlank { publisherArtist }

        val trackTitle = track.title
        val normTitle = TextNormalizer.normalizeForComparison(trackTitle)
        val compactTitle = TextNormalizer.compact(trackTitle)
        val normArtist = TextNormalizer.normalizeForComparison(effectiveArtist)
        val compactArtist = TextNormalizer.compact(effectiveArtist)

        val queryNorm = queryVariants.normalized
        val queryCompact = queryVariants.compact
        val queryTranslit = queryVariants.transliterated

        // --- 1. TITLE MATCH & EXACT TITLE MATCH ---
        val titleSim = TextNormalizer.similarity(rawQuery, trackTitle)
        val titleTranslitSim = if (queryTranslit.isNotBlank()) TextNormalizer.similarity(queryTranslit, trackTitle) else 0.0f
        val compactTitleMatch = queryCompact.isNotEmpty() && compactTitle == queryCompact

        val exactTitle = (queryNorm.isNotEmpty() && normTitle == queryNorm) || compactTitleMatch
        val rawTitleSim = maxOf(titleSim, titleTranslitSim)
        val titleMatchScore = when {
            compactTitleMatch -> 0.95f
            rawTitleSim >= 0.50f -> rawTitleSim
            else -> 0.0f
        }

        // --- 2. ARTIST MATCH & EXACT ARTIST MATCH ---
        val artistSim = maxOf(
            TextNormalizer.similarity(rawQuery, effectiveArtist),
            if (publisherArtist.isNotBlank()) TextNormalizer.similarity(rawQuery, publisherArtist) else 0.0f
        )
        val compactArtistMatch = queryCompact.isNotEmpty() && (compactArtist == queryCompact || TextNormalizer.compact(publisherArtist) == queryCompact)
        val exactArtist = (queryNorm.isNotEmpty() && (normArtist == queryNorm || TextNormalizer.normalizeForComparison(publisherArtist) == queryNorm)) || compactArtistMatch
        val artistMatchScore = when {
            compactArtistMatch -> 0.95f
            artistSim >= 0.55f -> artistSim
            else -> 0.0f
        }

        // --- 3. TOKEN COVERAGE & PHRASE MATCH ---
        val titleTokens = TextNormalizer.tokenize(trackTitle)
        val artistTokens = TextNormalizer.tokenize(effectiveArtist)
        val fullTokens = (titleTokens + artistTokens).distinct()

        val tokenCov = TextNormalizer.tokenCoverage(queryTokens, fullTokens)
        val tokenSeqSim = TextNormalizer.tokenSequenceSimilarity(queryTokens, fullTokens)
        val phraseMatch = TextNormalizer.containsExactPhrase(trackTitle, rawQuery) ||
            TextNormalizer.containsExactPhrase("$effectiveArtist - $trackTitle", rawQuery) ||
            TextNormalizer.containsExactPhrase("$trackTitle - $effectiveArtist", rawQuery)

        // --- 4. SPLIT HYPOTHESES EVALUATION (e.g. "madk1d ветер" or "ветер madk1d") ---
        var splitBestScore = 0.0f
        var matchedSplitHypothesis: SplitHypothesis? = null

        val allSplits = intent.splitHypotheses.ifEmpty { QueryIntentAnalyzer.generateSplitHypotheses(queryTokens) }
        for (hyp in allSplits) {
            val hypArtistCompact = TextNormalizer.compact(hyp.artistPart)
            val hypTitleCompact = TextNormalizer.compact(hyp.titlePart)

            val aMatch = (compactArtist.isNotEmpty() && compactArtist == hypArtistCompact) ||
                TextNormalizer.similarity(hyp.artistPart, effectiveArtist) >= 0.85f ||
                (publisherArtist.isNotBlank() && TextNormalizer.compact(publisherArtist) == hypArtistCompact)

            val tMatch = (compactTitle.isNotEmpty() && compactTitle == hypTitleCompact) ||
                TextNormalizer.similarity(hyp.titlePart, trackTitle) >= 0.85f ||
                TextNormalizer.containsNormalized(trackTitle, hyp.titlePart)

            if (aMatch && tMatch) {
                val score = if (compactArtist == hypArtistCompact && compactTitle == hypTitleCompact) 1.0f else 0.90f
                if (score > splitBestScore) {
                    splitBestScore = score
                    matchedSplitHypothesis = hyp
                }
            }
        }

        if (matchedSplitHypothesis != null) {
            debugSignals += "Split verified: Artist=\"${matchedSplitHypothesis.artistPart}\" Title=\"${matchedSplitHypothesis.titlePart}\" (rev=${matchedSplitHypothesis.isReverseOrder})"
        }

        // --- 5. ARTIST RESOLVER CONFIDENCE ---
        var artistAffinity = 0.0f
        val candidateUser = resolution.candidateUser
        if (candidateUser != null && resolution.confidence >= 0.45f) {
            val isUploader = track.uploader?.id == candidateUser.id ||
                track.uploader?.username.equals(candidateUser.username, ignoreCase = true) ||
                (compactArtist.isNotEmpty() && compactArtist == TextNormalizer.compact(candidateUser.username))
            val isPubArtist = track.publisherMetadata?.artist?.let {
                TextNormalizer.similarity(it, candidateUser.username) >= 0.85f ||
                (TextNormalizer.compact(it).isNotEmpty() && TextNormalizer.compact(it) == TextNormalizer.compact(candidateUser.username))
            } ?: false
            val inTitle = TextNormalizer.containsNormalized(track.title, candidateUser.username)

            artistAffinity = when {
                isUploader -> 1.0f * resolution.confidence
                isPubArtist -> 0.90f * resolution.confidence
                inTitle -> 0.70f * resolution.confidence
                else -> 0.0f
            }
        }

        // --- 6. MUSIC CANDIDATE CONFIDENCE ---
        val musicEval = MusicCandidateConfidence.evaluate(
            title = trackTitle,
            author = effectiveArtist,
            durationMs = track.durationMs,
            source = SearchSource.SOUNDCLOUD,
            description = track.description,
        )
        val musicCandidateConf = musicEval.score

        // --- 7. ORIGINAL RELEASE CONFIDENCE ---
        val releaseEvaluation = OriginalReleaseConfidence.evaluate(track, candidateUser, rawQuery)
        val releaseConf = releaseEvaluation.score
        debugSignals += releaseEvaluation.signals

        // --- 8. METADATA CONFIDENCE ---
        var metaScore = 0.0f
        if (!track.artworkUrl.isNullOrBlank()) metaScore += 0.25f
        if (!track.publisherMetadata?.isrc.isNullOrBlank()) metaScore += 0.35f
        if ((track.durationMs ?: 0L) > 0L) metaScore += 0.20f
        if (!track.description.isNullOrBlank() || !track.genre.isNullOrBlank()) metaScore += 0.10f
        if (track.title.isNotBlank() && track.uploader != null) metaScore += 0.10f
        val metadataQuality = metaScore.coerceIn(0.0f, 1.0f)

        // --- 9. POPULARITY (CAPPED TIE-BREAKER) ---
        val cappedPop = if (track.playbackCount > 0) {
            val logPlays = log10(max(10.0, track.playbackCount.toDouble()))
            (logPlays / 7.0).toFloat().coerceIn(0.0f, 1.0f)
        } else {
            0.0f
        }

        // --- 10. VARIANT CLASSIFICATION ---
        val fullSearchableText = "$trackTitle ${track.description.orEmpty()}"
        val variantEvaluation = VariantClassifier.evaluate(fullSearchableText, intent.requestedVariants)
        val variantDelta = variantEvaluation.scoreDelta

        // --- 11. DURATION SANITY & NOISE PENALTY ---
        var noisePenalty = 0.0f
        val durationMs = track.durationMs ?: 0L
        val isLongIntent = queryTokens.any { it in setOf("album", "альбом", "mix", "микс", "concert", "концерт", "playlist", "плейлист", "live") }
        if (durationMs in 1..40_000L) {
            noisePenalty += 0.30f
        } else if (!isLongIntent && durationMs > 900_000L) {
            noisePenalty += 0.25f
        }

        val durationSanity = if (durationMs in 75_000L..480_000L) 1.0f else 0.5f

        // Exact entity bonus
        val exactEntityBonus = when {
            exactTitle && exactArtist -> 1.0f
            exactTitle || exactArtist -> 0.75f
            splitBestScore > 0f -> splitBestScore
            else -> 0.0f
        }

        // Aggregate query relevance
        val baseRelevance = maxOf(
            (tokenCov * 0.50f) + (titleMatchScore * 0.50f),
            splitBestScore,
            if (phraseMatch) 0.90f else 0.0f,
        )

        // Calculate weighted score
        val baseScore = (titleMatchScore * weights.titleMatch) +
            (artistMatchScore * weights.artistMatch) +
            (exactEntityBonus * weights.exactEntityBonus) +
            (maxOf(tokenCov, tokenSeqSim) * weights.tokenCoverage) +
            (if (phraseMatch) 1.0f else 0.0f) * weights.phraseMatch +
            (artistAffinity * weights.artistResolvedConfidence) +
            (musicCandidateConf * weights.musicCandidateConfidence) +
            (releaseConf * weights.originalReleaseConfidence) +
            (metadataQuality * weights.metadataConfidence) +
            (cappedPop * weights.popularitySignal) +
            (durationSanity * weights.durationSanity)

        val finalScore = baseScore + variantDelta - noisePenalty

        return RankedCandidate(
            track = track,
            queryRelevance = baseRelevance,
            artistAffinity = artistAffinity,
            releaseConfidence = releaseConf,
            metadataQuality = metadataQuality,
            cappedPopularity = cappedPop,
            variantScoreDelta = variantDelta,
            noisePenalty = noisePenalty,
            finalScore = finalScore,
            debugSignals = debugSignals,
        )
    }
}

