package com.gxbriel.soundo.search

import com.gxbriel.soundo.backend.SearchSource

data class MusicConfidenceResult(
    val score: Float,
    val isConfidentMusic: Boolean,
    val reasons: List<String> = emptyList(),
)

object MusicCandidateConfidence {

    private val NON_MUSIC_TITLE_REGEX = Regex(
        """\b(новости|выпуск|погода|прогноз|обзор|прохождение|геймплей|рецепт|готовка|фильм|сериал|серия|эпизод|подкаст|интервью|влог|vlog|стрим|stream|шортс|shorts|шорт|news|gameplay|walkthrough|tutorial|гайд|обсуждение|аналитика)\b""",
        RegexOption.IGNORE_CASE
    )

    private val NON_MUSIC_CHANNEL_REGEX = Regex(
        """\b(news|новости|тв|tv|телеканал|радио|вещание|канал|шоу|show|gaming|игры|кулинария|kitchen|кино|фильмы|cinema|сериалы|авто|auto|спорт|sport|match)\b""",
        RegexOption.IGNORE_CASE
    )

    private val MUSIC_TITLE_KEYWORDS = Regex(
        """\b(feat|ft|featuring|prod|prod\.|prod\s*by|remix|slowed|sped\s*up|cover|official\s*audio|official\s*video|music\s*video|клип|audio|single|album|ep|трек|песня|премьера\s*клипа|премьера\s*трека|soundtrack|ost|lyric\s*video|lyrics)\b""",
        RegexOption.IGNORE_CASE
    )

    private val MUSIC_CHANNEL_KEYWORDS = Regex(
        """\b(music|records|sound|музыка|лейбл|label|audio|records|band|vevo|official|prod|beats)\b""",
        RegexOption.IGNORE_CASE
    )

    private val NON_MUSIC_GENRE_REGEX = Regex(
        """\b(новости|политика|игры|гейминг|кино|фильмы|сериалы|подкаст|интервью|юмор|спорт|кулинария|обучение|авто|путешествия|технологии|news|politics|gaming|podcast|audiobook|comedy|sports|education|vlog)\b""",
        RegexOption.IGNORE_CASE,
    )

    private val MUSIC_GENRE_REGEX = Regex(
        """\b(музыка|music|pop|rock|rap|hip[\s\-]?hop|electronic|dance|phonk|house|techno|indie|metal|jazz|classical|r&b|lo[\s\-]?fi|trap|edm|punk|synth|ambient|drum|bass)\b""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Evaluates the confidence [0.0..1.0] that a search candidate is a music audio track.
     */
    fun evaluate(
        title: String,
        author: String,
        durationMs: Long?,
        source: SearchSource,
        description: String? = null,
        genre: String? = null,
        containsMusic: Boolean? = null,
    ): MusicConfidenceResult {
        var score = 0.50f
        val reasons = mutableListOf<String>()

        // 1. Duration sanity check
        val dur = durationMs ?: 0L
        if (dur in 75_000L..480_000L) { // 1m15s - 8m (Typical music track)
            score += 0.15f
            reasons += "Standard music duration (${dur / 1000}s)"
        } else if (dur > 900_000L) { // > 15m (Likely podcast, full movie, gameplay or long broadcast)
            score -= 0.35f
            reasons += "Excessive duration penalty (${dur / 1000}s)"
        } else if (dur in 1..40_000L) { // < 40s (Likely clip, intro or short)
            score -= 0.25f
            reasons += "Very short clip penalty (${dur / 1000}s)"
        }

        // 2. Music-specific markers in title/author/description
        val titleHasMusicMarker = MUSIC_TITLE_KEYWORDS.containsMatchIn(title)
        if (titleHasMusicMarker) {
            score += 0.20f
            reasons += "Music title markers"
        } else if (!description.isNullOrBlank() && MUSIC_TITLE_KEYWORDS.containsMatchIn(description)) {
            score += 0.08f
            reasons += "Music description markers"
        }
        if (MUSIC_CHANNEL_KEYWORDS.containsMatchIn(author)) {
            score += 0.15f
            reasons += "Music channel/author keywords"
        }

        // 3. Genre / containsMusic metadata signals
        if (containsMusic == true) {
            score += 0.12f
            reasons += "ContainsMusic metadata flag"
        } else if (containsMusic == false) {
            score -= 0.25f
            reasons += "Explicit non-music flag"
        }
        if (!genre.isNullOrBlank()) {
            when {
                NON_MUSIC_GENRE_REGEX.containsMatchIn(genre) -> {
                    score -= 0.40f
                    reasons += "Non-music category/genre ($genre)"
                }
                MUSIC_GENRE_REGEX.containsMatchIn(genre) -> {
                    score += 0.15f
                    reasons += "Music genre/category ($genre)"
                }
            }
        }

        // 4. Structural "Artist - Title" format
        if (title.contains(" - ") || title.contains(" — ") || title.contains(" – ")) {
            score += 0.15f
            reasons += "Artist - Title delimiter formatting"
        }

        // 5. Non-music penalties (news, weather, recipes, game walkthroughs)
        if (NON_MUSIC_TITLE_REGEX.containsMatchIn(title)) {
            score -= 0.50f
            reasons += "Non-music title keywords (news/weather/gameplay/vlog)"
        } else if (!description.isNullOrBlank() && NON_MUSIC_TITLE_REGEX.containsMatchIn(description)) {
            score -= 0.25f
            reasons += "Non-music description keywords"
        }
        if (NON_MUSIC_CHANNEL_REGEX.containsMatchIn(author) && !MUSIC_CHANNEL_KEYWORDS.containsMatchIn(author)) {
            score -= 0.30f
            reasons += "Non-music channel profile"
        }

        val finalScore = score.coerceIn(0.0f, 1.0f)
        return MusicConfidenceResult(
            score = finalScore,
            isConfidentMusic = finalScore >= 0.40f,
            reasons = reasons,
        )
    }
}
