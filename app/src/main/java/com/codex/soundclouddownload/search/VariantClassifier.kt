package com.gxbriel.soundo.search

enum class VariantCategory(val defaultPenalty: Float, val requestedBonus: Float) {
    OFFICIAL_AUDIO(defaultPenalty = 0.0f, requestedBonus = 0.35f),
    OFFICIAL_VIDEO(defaultPenalty = 0.0f, requestedBonus = 0.35f),
    LYRICS(defaultPenalty = 0.10f, requestedBonus = 0.35f),
    REMIX(defaultPenalty = 0.35f, requestedBonus = 0.40f),
    COVER(defaultPenalty = 0.40f, requestedBonus = 0.40f),
    SLOWED(defaultPenalty = 0.45f, requestedBonus = 0.45f),
    SPED_UP(defaultPenalty = 0.45f, requestedBonus = 0.45f),
    NIGHTCORE(defaultPenalty = 0.45f, requestedBonus = 0.45f),
    TYPE_BEAT(defaultPenalty = 0.50f, requestedBonus = 0.50f),
    KARAOKE(defaultPenalty = 0.45f, requestedBonus = 0.40f),
    INSTRUMENTAL(defaultPenalty = 0.35f, requestedBonus = 0.40f),
    MASHUP(defaultPenalty = 0.40f, requestedBonus = 0.40f),
    EDIT(defaultPenalty = 0.35f, requestedBonus = 0.35f),
    ACOUSTIC(defaultPenalty = 0.25f, requestedBonus = 0.40f),
    LIVE(defaultPenalty = 0.25f, requestedBonus = 0.35f),
    LOOP(defaultPenalty = 0.45f, requestedBonus = 0.40f),
    EXTENDED(defaultPenalty = 0.20f, requestedBonus = 0.30f),
    REACTION(defaultPenalty = 0.55f, requestedBonus = 0.40f),
    OTHER_ALTERNATE_VERSION(defaultPenalty = 0.30f, requestedBonus = 0.35f),
}

data class DetectedVariant(
    val category: VariantCategory,
    val matchedToken: String,
)

data class VariantEvaluation(
    val detected: List<DetectedVariant>,
    val requested: Set<VariantCategory>,
    val unwanted: Set<VariantCategory>,
    val scoreDelta: Float,
)

object VariantClassifier {

    private data class CategoryPattern(
        val category: VariantCategory,
        val patterns: List<Regex>,
    )

    private val CATEGORY_PATTERNS: List<CategoryPattern> = listOf(
        CategoryPattern(
            VariantCategory.OFFICIAL_AUDIO,
            listOf(
                Regex("""\b(official\s*audio|официальное\s*аудио|audio\s*track|original\s*mix)\b""", RegexOption.IGNORE_CASE),
            ),
        ),
        CategoryPattern(
            VariantCategory.OFFICIAL_VIDEO,
            listOf(
                Regex("""\b(official\s*video|official\s*music\s*video|официальный\s*клип|клип|music\s*video|visualizer)\b""", RegexOption.IGNORE_CASE),
            ),
        ),
        CategoryPattern(
            VariantCategory.LYRICS,
            listOf(
                Regex("""\b(lyrics|lyric\s*video|текст\s*песни|слова\s*песни|караоке\s*текст)\b""", RegexOption.IGNORE_CASE),
            ),
        ),
        CategoryPattern(
            VariantCategory.REACTION,
            listOf(
                Regex("""\b(reaction|реакция|reacts|слушает\s*впервые|first\s*time\s*hearing)\b""", RegexOption.IGNORE_CASE),
            ),
        ),
        CategoryPattern(
            VariantCategory.REMIX,
            listOf(
                Regex("""\b(remix|ремикс|rmx|bootleg|бутлег|flip|vip|dub mix|club mix|dance mix)\b""", RegexOption.IGNORE_CASE),
                Regex("""\b([a-zA-Z0-9_\-а-яА-ЯёЁ\s]+)\s+remix\b""", RegexOption.IGNORE_CASE),
            ),
        ),
        CategoryPattern(
            VariantCategory.COVER,
            listOf(
                Regex("""\b(cover|кавер|tribute|acoustic cover|live cover|piano cover|guitar cover)\b""", RegexOption.IGNORE_CASE),
            ),
        ),
        CategoryPattern(
            VariantCategory.SLOWED,
            listOf(
                Regex("""\b(slowed|замедленн[аяоеый]+|slowed\s*\+\s*reverb|slowed\s*and\s*reverb|slowed\s*down|chopped)\b""", RegexOption.IGNORE_CASE),
            ),
        ),
        CategoryPattern(
            VariantCategory.SPED_UP,
            listOf(
                Regex("""\b(sped\s*up|speed\s*up|spedup|ускоренн[аяоеый]+|fast\s*version)\b""", RegexOption.IGNORE_CASE),
            ),
        ),
        CategoryPattern(
            VariantCategory.NIGHTCORE,
            listOf(
                Regex("""\b(nightcore|найткор|daycore)\b""", RegexOption.IGNORE_CASE),
            ),
        ),
        CategoryPattern(
            VariantCategory.TYPE_BEAT,
            listOf(
                Regex("""\b(type\s*beat|тайп\s*бит|free\s*beat|beat\s*instrumental|prod\s*by|prod\.)\b""", RegexOption.IGNORE_CASE),
            ),
        ),
        CategoryPattern(
            VariantCategory.KARAOKE,
            listOf(
                Regex("""\b(karaoke|караоке|sing\s*along|минусовка)\b""", RegexOption.IGNORE_CASE),
            ),
        ),
        CategoryPattern(
            VariantCategory.INSTRUMENTAL,
            listOf(
                Regex("""\b(instrumental|инструментал|инструментальн[аяоеый]+|inst|off\s*vocal|no\s*vocals|acapella|акапелла)\b""", RegexOption.IGNORE_CASE),
            ),
        ),
        CategoryPattern(
            VariantCategory.MASHUP,
            listOf(
                Regex("""\b(mashup|мэшап|мешап|mash\s*up|blend)\b""", RegexOption.IGNORE_CASE),
            ),
        ),
        CategoryPattern(
            VariantCategory.EDIT,
            listOf(
                Regex("""\b(edit|эдит|tiktok\s*edit|tik\s*tok\s*edit|short\s*version|audio\s*edit)\b""", RegexOption.IGNORE_CASE),
            ),
        ),
        CategoryPattern(
            VariantCategory.ACOUSTIC,
            listOf(Regex("""\b(acoustic|unplugged|\u0430\u043a\u0443\u0441\u0442\u0438\u043a\w*)\b""", RegexOption.IGNORE_CASE)),
        ),
        CategoryPattern(
            VariantCategory.LIVE,
            listOf(
                Regex("""\b(live|live\s*at|live\s*in|концерт|живое\s*выступление|live\s*session|live\s*acoustic)\b""", RegexOption.IGNORE_CASE),
            ),
        ),
        CategoryPattern(
            VariantCategory.LOOP,
            listOf(
                Regex("""\b(loop|1\s*hour|10\s*hours|1\s*час|10\s*часов|looped|1hr|10hr)\b""", RegexOption.IGNORE_CASE),
            ),
        ),
        CategoryPattern(
            VariantCategory.EXTENDED,
            listOf(
                Regex("""\b(extended|extended\s*mix|full\s*version|long\s*version)\b""", RegexOption.IGNORE_CASE),
            ),
        ),
        CategoryPattern(
            VariantCategory.OTHER_ALTERNATE_VERSION,
            listOf(
                Regex("""\b(reverb|реверб|bass\s*boosted|басс|8d\s*audio|8d|pitch\s*shifted)\b""", RegexOption.IGNORE_CASE),
            ),
        ),
    )


    /**
     * Detects all variant categories present in a text.
     */
    fun detectVariants(text: String): List<DetectedVariant> {
        if (text.isBlank()) return emptyList()
        val normalized = TextNormalizer.cleanWhitespace(text)
        val results = mutableListOf<DetectedVariant>()

        for (item in CATEGORY_PATTERNS) {
            for (pattern in item.patterns) {
                val match = pattern.find(normalized)
                if (match != null) {
                    results.add(DetectedVariant(item.category, match.value))
                    break
                }
            }
        }
        return results
    }

    /**
     * Detects if user specifically requested any variant categories in their search query.
     */
    fun detectRequestedVariants(query: String): Set<VariantCategory> {
        return detectVariants(query).map { it.category }.toSet()
    }

    /**
     * Evaluates a track's text against requested query variants.
     * - If track has a requested variant -> positive boost.
     * - If track has an unrequested variant -> penalty.
     * - If track has no variants -> neutral (0.0).
     */
    fun evaluate(trackText: String, requestedVariants: Set<VariantCategory>): VariantEvaluation {
        val detected = detectVariants(trackText)
        val detectedCategories = detected.map { it.category }.toSet()

        val requestedMatches = detectedCategories.intersect(requestedVariants)
        val unwantedMatches = detectedCategories.subtract(requestedVariants)

        var delta = 0.0f
        for (req in requestedMatches) {
            delta += req.requestedBonus
        }
        for (unw in unwantedMatches) {
            delta -= unw.defaultPenalty
        }

        return VariantEvaluation(
            detected = detected,
            requested = requestedMatches,
            unwanted = unwantedMatches,
            scoreDelta = delta,
        )
    }
}
