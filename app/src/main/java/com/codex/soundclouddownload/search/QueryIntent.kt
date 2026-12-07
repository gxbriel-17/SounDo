package com.gxbriel.soundo.search

enum class QueryIntentType {
    ARTIST_ONLY,
    TRACK_ONLY,
    TRACK_WITH_ARTIST,
    LIKELY_ARTIST,
    LIKELY_TRACK,
    VARIANT_LIKELY,
    AMBIGUOUS,
    AMBIGUOUS_SINGLE_TOKEN,
    URL,

    // Legacy aliases for backward compatibility
    ARTIST_LIKELY,
    TRACK_LIKELY,
    ARTIST_AND_TRACK_LIKELY,
}

data class QueryVariants(
    val original: String,
    val normalized: String,
    val compact: String,
    val transliterated: String,
    val tokens: List<String>,
)

data class SplitHypothesis(
    val artistPart: String,
    val titlePart: String,
    val isReverseOrder: Boolean = false,
    val leftConfidence: Float = 0.5f,
    val rightConfidence: Float = 0.5f,
)

data class QueryIntentResult(
    val type: QueryIntentType,
    val confidence: Float,
    val artistPart: String? = null,
    val trackPart: String? = null,
    val requestedVariants: Set<VariantCategory> = emptySet(),
    val tokens: List<String> = emptyList(),
    val structuralDelimiter: String? = null,
    val variants: QueryVariants? = null,
    val splitHypotheses: List<SplitHypothesis> = emptyList(),
)

object QueryIntentAnalyzer {

    private val DELIMITERS = listOf(" — ", " - ", " – ", " : ", " / ", " | ")
    private val QUOTE_PATTERNS = listOf(
        Regex("""^"([^"]+)"$"""),
        Regex("""^«([^»]+)»$"""),
        Regex("""^'([^']+)'$"""),
    )
    private val FEAT_PATTERNS = Regex("""\b(feat|ft|featuring|prod\s*by|prod\.)\b""", RegexOption.IGNORE_CASE)
    private val URL_PATTERN = Regex("""^(https?://|www\.)[^\s]+$""", RegexOption.IGNORE_CASE)

    fun buildQueryVariants(query: String): QueryVariants {
        val trimmed = query.trim()
        val norm = TextNormalizer.normalizeForComparison(trimmed)
        val comp = TextNormalizer.compact(trimmed)
        val trans = TextNormalizer.transliterate(trimmed)
        val toks = TextNormalizer.tokenize(trimmed)
        return QueryVariants(
            original = trimmed,
            normalized = norm,
            compact = comp,
            transliterated = trans,
            tokens = toks,
        )
    }

    /**
     * Generates all plausible (Artist, Title) and (Title, Artist) split hypotheses for multi-token queries.
     */
    fun generateSplitHypotheses(tokens: List<String>): List<SplitHypothesis> {
        if (tokens.size < 2) return emptyList()
        val hypotheses = mutableListOf<SplitHypothesis>()

        for (splitPoint in 1 until tokens.size) {
            val left = tokens.subList(0, splitPoint).joinToString(" ")
            val right = tokens.subList(splitPoint, tokens.size).joinToString(" ")

            // Hypothesis 1: Left is Artist, Right is Title ("madk1d ветер", "bring me the horizon throne")
            hypotheses.add(
                SplitHypothesis(
                    artistPart = left,
                    titlePart = right,
                    isReverseOrder = false,
                )
            )

            // Hypothesis 2: Left is Title, Right is Artist ("ветер madk1d", "throne bring me the horizon")
            hypotheses.add(
                SplitHypothesis(
                    artistPart = right,
                    titlePart = left,
                    isReverseOrder = true,
                )
            )
        }

        return hypotheses
    }

    /**
     * Performs structural and contextual intent analysis of a search query for Search V3.
     */
    fun analyze(query: String, userCandidates: List<SoundCloudSearchUser> = emptyList()): QueryIntentResult {
        val trimmed = query.trim()
        if (trimmed.isBlank()) {
            return QueryIntentResult(
                type = QueryIntentType.AMBIGUOUS,
                confidence = 0.0f,
                tokens = emptyList(),
                variants = buildQueryVariants(""),
            )
        }

        val qVariants = buildQueryVariants(trimmed)
        val tokens = qVariants.tokens
        val requestedVariants = VariantClassifier.detectRequestedVariants(trimmed)
        val splits = generateSplitHypotheses(tokens)

        // 0. Check URL intent
        if (URL_PATTERN.containsMatchIn(trimmed)) {
            return QueryIntentResult(
                type = QueryIntentType.URL,
                confidence = 1.0f,
                tokens = tokens,
                variants = qVariants,
            )
        }

        // 1. Check if user wrapped query in quotes -> Explicit track/exact title intent
        for (pattern in QUOTE_PATTERNS) {
            val match = pattern.find(trimmed)
            if (match != null) {
                val quoted = match.groupValues[1].trim()
                return QueryIntentResult(
                    type = QueryIntentType.TRACK_ONLY,
                    confidence = 0.95f,
                    trackPart = quoted,
                    requestedVariants = requestedVariants,
                    tokens = tokens,
                    variants = qVariants,
                    splitHypotheses = splits,
                )
            }
        }

        // 2. Check for explicit structural delimiters: "Artist - Track"
        for (delim in DELIMITERS) {
            if (trimmed.contains(delim)) {
                val parts = trimmed.split(delim, limit = 2)
                val part1 = parts.getOrNull(0)?.trim().orEmpty()
                val part2 = parts.getOrNull(1)?.trim().orEmpty()
                if (part1.isNotBlank() && part2.isNotBlank()) {
                    return QueryIntentResult(
                        type = QueryIntentType.TRACK_WITH_ARTIST,
                        confidence = 0.90f,
                        artistPart = part1,
                        trackPart = part2,
                        requestedVariants = requestedVariants,
                        tokens = tokens,
                        structuralDelimiter = delim,
                        variants = qVariants,
                        splitHypotheses = splits,
                    )
                }
            }
        }

        // 3. Check for explicit requested variants (e.g. "ветер slowed", "madk1d remix")
        if (requestedVariants.isNotEmpty()) {
            val cleanQueryWithoutVariants = tokens.filter { token ->
                VariantClassifier.detectVariants(token).isEmpty()
            }.joinToString(" ")

            return QueryIntentResult(
                type = QueryIntentType.VARIANT_LIKELY,
                confidence = 0.88f,
                trackPart = cleanQueryWithoutVariants.ifBlank { trimmed },
                requestedVariants = requestedVariants,
                tokens = tokens,
                variants = qVariants,
                splitHypotheses = splits,
            )
        }

        // 4. If user candidates are provided from sources, verify against split hypotheses
        if (userCandidates.isNotEmpty() && tokens.isNotEmpty()) {
            // Check 4a: Full query exact match against an artist
            for (user in userCandidates.take(5)) {
                val usernameSim = TextNormalizer.similarity(trimmed, user.username)
                val usernameCompactMatch = TextNormalizer.compact(trimmed) == TextNormalizer.compact(user.username)
                val fullNameSim = user.fullName?.let { TextNormalizer.similarity(trimmed, it) } ?: 0.0f
                val bestSim = maxOf(usernameSim, fullNameSim)

                if (usernameCompactMatch || bestSim >= 0.88f) {
                    if (tokens.size == 1) {
                        // Single-token query matching artist: still keep AMBIGUOUS_SINGLE_TOKEN candidate consideration
                        return QueryIntentResult(
                            type = QueryIntentType.AMBIGUOUS_SINGLE_TOKEN,
                            confidence = 0.85f,
                            artistPart = user.username,
                            requestedVariants = requestedVariants,
                            tokens = tokens,
                            variants = qVariants,
                        )
                    } else {
                        return QueryIntentResult(
                            type = QueryIntentType.ARTIST_ONLY,
                            confidence = (0.80f + (bestSim - 0.85f)).coerceIn(0.80f, 0.95f),
                            artistPart = user.username,
                            requestedVariants = requestedVariants,
                            tokens = tokens,
                            variants = qVariants,
                        )
                    }
                }
            }

            // Check 4b: Split hypotheses verified against artist candidate profiles
            for (hyp in splits) {
                for (user in userCandidates.take(8)) {
                    val simUser = TextNormalizer.similarity(hyp.artistPart, user.username)
                    val compactUserMatch = TextNormalizer.compact(hyp.artistPart) == TextNormalizer.compact(user.username)
                    if (compactUserMatch || simUser >= 0.88f) {
                        return QueryIntentResult(
                            type = QueryIntentType.TRACK_WITH_ARTIST,
                            confidence = 0.92f,
                            artistPart = user.username,
                            trackPart = hyp.titlePart,
                            requestedVariants = requestedVariants,
                            tokens = tokens,
                            variants = qVariants,
                            splitHypotheses = splits,
                        )
                    }
                }
            }
        }

        // 5. Single-token query without verified artist -> AMBIGUOUS_SINGLE_TOKEN
        if (tokens.size == 1) {
            return QueryIntentResult(
                type = QueryIntentType.AMBIGUOUS_SINGLE_TOKEN,
                confidence = 0.70f,
                artistPart = trimmed,
                trackPart = trimmed,
                tokens = tokens,
                variants = qVariants,
            )
        }

        // 6. Multi-token queries with feat/prod markers
        if (FEAT_PATTERNS.containsMatchIn(trimmed)) {
            return QueryIntentResult(
                type = QueryIntentType.TRACK_WITH_ARTIST,
                confidence = 0.75f,
                requestedVariants = requestedVariants,
                tokens = tokens,
                variants = qVariants,
                splitHypotheses = splits,
            )
        }

        // 7. General multi-token query -> AMBIGUOUS with multi-token split hypotheses
        return QueryIntentResult(
            type = QueryIntentType.AMBIGUOUS,
            confidence = 0.60f,
            trackPart = trimmed,
            tokens = tokens,
            variants = qVariants,
            splitHypotheses = splits,
        )
    }
}

