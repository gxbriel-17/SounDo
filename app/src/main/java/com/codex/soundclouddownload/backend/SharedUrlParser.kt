package com.gxbriel.soundo.backend

import java.net.URI

/** Extracts the first valid URL for a source already supported by the app. */
internal object SharedUrlParser {
    private val urlPattern = Regex("https?://[^\\s<>\\\"']+", RegexOption.IGNORE_CASE)

    fun firstSupportedUrl(sharedText: String): String? =
        urlPattern.findAll(sharedText).firstNotNullOfOrNull { match ->
            val candidate = match.value.trimEndPunctuation()
            candidate.takeIf(::isValidSupportedHttpUrl)
        }

    private fun String.trimEndPunctuation(): String = trimEnd { it in ".,;!)]}" }

    private fun isValidSupportedHttpUrl(candidate: String): Boolean {
        val uri = runCatching { URI(candidate) }.getOrNull() ?: return false
        if (uri.scheme?.lowercase() !in setOf("http", "https") || uri.host.isNullOrBlank()) return false
        return SourceDetector.detect(candidate) != SupportedSource.UNSUPPORTED
    }
}
