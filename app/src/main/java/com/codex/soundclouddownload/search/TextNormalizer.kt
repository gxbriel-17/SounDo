package com.gxbriel.soundo.search

import java.text.Normalizer
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

object TextNormalizer {

    private val DIACRITICS_REGEX = Regex("\\p{Mn}+")
    private val TOKEN_DELIMITER_REGEX = Regex("[^\\p{L}\\p{N}]+")
    private val MULTIPLE_SPACES_REGEX = Regex("\\s+")

    /**
     * Fully normalizes a string for deterministic comparison:
     * 1. Unicode NFKC normalization
     * 2. Lowercasing
     * 3. Cyrillic ё/Ё -> е
     * 4. Diacritics stripping (accents, umlauts)
     * 5. Non-alphanumeric characters replaced with spaces
     * 6. Trimmed and single-spaced
     */
    fun normalizeForComparison(text: String): String {
        if (text.isBlank()) return ""
        val nfkc = Normalizer.normalize(text, Normalizer.Form.NFKC)
        val lower = nfkc.lowercase(Locale.ROOT)
            .replace('ё', 'е')
            .replace('Ё', 'е')

        // Decompose to separate base letters from diacritics, then strip diacritics
        val decomposed = Normalizer.normalize(lower, Normalizer.Form.NFD)
        val stripped = DIACRITICS_REGEX.replace(decomposed, "")

        // Replace punctuation/delimiters with space
        val cleaned = TOKEN_DELIMITER_REGEX.replace(stripped, " ")
        return MULTIPLE_SPACES_REGEX.replace(cleaned, " ").trim()
    }

    /**
     * Preserves original letters but cleans redundant whitespace and normalizes Unicode.
     */
    fun cleanWhitespace(text: String): String {
        return MULTIPLE_SPACES_REGEX.replace(Normalizer.normalize(text, Normalizer.Form.NFKC), " ").trim()
    }

    /**
     * Tokenizes a text into distinct normalized words using Unicode character categories.
     * Supports Cyrillic, Latin, Greek, Asian scripts, digits, etc.
     */
    fun tokenize(text: String): List<String> {
        val normalized = normalizeForComparison(text)
        if (normalized.isBlank()) return emptyList()
        return normalized.split(MULTIPLE_SPACES_REGEX).filter { it.isNotBlank() }
    }

    /**
     * Computes Normalized Levenshtein similarity between two strings in range [0.0, 1.0].
     */
    fun similarity(s1: String, s2: String): Float {
        val norm1 = normalizeForComparison(s1)
        val norm2 = normalizeForComparison(s2)
        if (norm1 == norm2) return 1.0f
        if (norm1.isEmpty() || norm2.isEmpty()) return 0.0f

        val maxLen = max(norm1.length, norm2.length)
        val distance = levenshteinDistance(norm1, norm2)
        return (1.0f - distance.toFloat() / maxLen).coerceIn(0.0f, 1.0f)
    }

    /**
     * Standard Levenshtein edit distance.
     */
    fun levenshteinDistance(s1: String, s2: String): Int {
        val m = s1.length
        val n = s2.length
        if (m == 0) return n
        if (n == 0) return m

        var prev = IntArray(n + 1) { it }
        var curr = IntArray(n + 1)

        for (i in 1..m) {
            curr[0] = i
            val c1 = s1[i - 1]
            for (j in 1..n) {
                val c2 = s2[j - 1]
                val cost = if (c1 == c2) 0 else 1
                curr[j] = min(
                    min(curr[j - 1] + 1, prev[j] + 1),
                    prev[j - 1] + cost,
                )
            }
            val temp = prev
            prev = curr
            curr = temp
        }
        return prev[n]
    }

    /**
     * Calculates Jaccard token overlap similarity between two token sets [0.0, 1.0].
     */
    fun tokenJaccardSimilarity(tokens1: Collection<String>, tokens2: Collection<String>): Float {
        val set1 = tokens1.toSet()
        val set2 = tokens2.toSet()
        if (set1.isEmpty() || set2.isEmpty()) return 0.0f
        val intersection = set1.intersect(set2).size
        val union = set1.union(set2).size
        return if (union == 0) 0.0f else intersection.toFloat() / union.toFloat()
    }

    /**
     * Measures what fraction of [queryTokens] are matched in [targetTokens].
     * Can match either exact tokens or fuzzy tokens with high similarity (>= 0.85).
     */
    fun tokenCoverage(queryTokens: List<String>, targetTokens: List<String>): Float {
        if (queryTokens.isEmpty()) return 0.0f
        if (targetTokens.isEmpty()) return 0.0f

        var matched = 0
        for (qToken in queryTokens) {
            val found = targetTokens.any { tToken ->
                qToken == tToken ||
                    (qToken.length >= 4 && tToken.length >= 4 && similarity(qToken, tToken) >= 0.85f) ||
                    (qToken.length >= 3 && (tToken.startsWith(qToken) || qToken.startsWith(tToken)))
            }
            if (found) matched++
        }
        return (matched.toFloat() / queryTokens.size.toFloat()).coerceIn(0.0f, 1.0f)
    }

    /**
     * Compact representation: removes all whitespace and non-alphanumeric characters.
     * Useful for matching artist aliases: "mad k1d", "mad-k1d", "mad_k1d" -> "madk1d".
     */
    fun compact(text: String): String {
        val normalized = normalizeForComparison(text)
        return normalized.replace(Regex("[^\\p{L}\\p{N}]"), "")
    }

    private val CYRILLIC_TO_LATIN = mapOf(
        "а" to "a", "б" to "b", "в" to "v", "г" to "g", "д" to "d", "е" to "e", "ё" to "e",
        "ж" to "zh", "з" to "z", "и" to "i", "й" to "y", "к" to "k", "л" to "l", "м" to "m",
        "н" to "n", "о" to "o", "п" to "p", "р" to "r", "с" to "s", "т" to "t", "у" to "u",
        "ф" to "f", "х" to "kh", "ц" to "ts", "ч" to "ch", "ш" to "sh", "щ" to "shch",
        "ъ" to "", "ы" to "y", "ь" to "", "э" to "e", "ю" to "yu", "я" to "ya"
    )

    private val LATIN_TO_CYRILLIC_MULTI = listOf(
        "shch" to "щ", "sch" to "щ", "ch" to "ч", "sh" to "ш", "zh" to "ж",
        "kh" to "х", "ts" to "ц", "yu" to "ю", "ya" to "я", "yo" to "е", "ye" to "е"
    )

    private val LATIN_TO_CYRILLIC_SINGLE = mapOf(
        'a' to 'а', 'b' to 'б', 'v' to 'в', 'w' to 'в', 'g' to 'г', 'd' to 'д', 'e' to 'е',
        'z' to 'з', 'i' to 'и', 'j' to 'й', 'y' to 'и', 'k' to 'к', 'l' to 'л', 'm' to 'м',
        'n' to 'н', 'o' to 'о', 'p' to 'п', 'r' to 'р', 's' to 'с', 't' to 'т', 'u' to 'у',
        'f' to 'ф', 'h' to 'х', 'c' to 'к', 'x' to 'х', 'q' to 'к'
    )

    /**
     * Transliterates text (Cyrillic to Latin and vice versa) as a recall signal.
     * Note: Used only as a supplementary ranking signal, never as an absolute proof of identity.
     */
    fun transliterate(text: String): String {
        val norm = normalizeForComparison(text)
        if (norm.isBlank()) return ""

        val hasCyrillic = norm.any { it in '\u0400'..'\u04FF' }
        return if (hasCyrillic) {
            val sb = StringBuilder()
            for (ch in norm) {
                val s = ch.toString()
                sb.append(CYRILLIC_TO_LATIN[s] ?: s)
            }
            sb.toString()
        } else {
            var s = norm
            for ((lat, cyr) in LATIN_TO_CYRILLIC_MULTI) {
                s = s.replace(lat, cyr)
            }
            val sb = StringBuilder()
            for (ch in s) {
                sb.append(LATIN_TO_CYRILLIC_SINGLE[ch] ?: ch)
            }
            sb.toString()
        }
    }

    /**
     * Checks if normalized target contains normalized substring or phrase.
     */
    fun containsNormalized(target: String, query: String): Boolean {
        val nTarget = normalizeForComparison(target)
        val nQuery = normalizeForComparison(query)
        if (nQuery.isBlank()) return false
        return nTarget.contains(nQuery)
    }

    /**
     * Checks if normalized target contains query as an exact whole word/token sequence.
     */
    fun containsExactPhrase(target: String, query: String): Boolean {
        val targetTokens = tokenize(target)
        val queryTokens = tokenize(query)
        if (queryTokens.isEmpty() || targetTokens.size < queryTokens.size) return false

        val qSize = queryTokens.size
        for (i in 0..targetTokens.size - qSize) {
            val sub = targetTokens.subList(i, i + qSize)
            if (sub == queryTokens) return true
        }
        return false
    }

    /**
     * Computes best fuzzy token similarity between two token sequences.
     */
    fun tokenSequenceSimilarity(qTokens: List<String>, tTokens: List<String>): Float {
        if (qTokens.isEmpty() || tTokens.isEmpty()) return 0.0f
        var totalSim = 0.0f
        for (q in qTokens) {
            val bestMatch = tTokens.maxOfOrNull { t ->
                if (q == t) 1.0f
                else if (compact(q) == compact(t) && compact(q).isNotEmpty()) 0.95f
                else similarity(q, t)
            } ?: 0.0f
            totalSim += bestMatch
        }
        return (totalSim / qTokens.size).coerceIn(0.0f, 1.0f)
    }
}

