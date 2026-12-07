package com.gxbriel.soundo.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextNormalizerTest {

    @Test
    fun testCyrillicYoNormalization() {
        val s1 = "Егор Крид"
        val s2 = "егор крид"
        val s3 = "Ёлка"
        val s4 = "елка"

        assertEquals("егор крид", TextNormalizer.normalizeForComparison(s1))
        assertEquals("егор крид", TextNormalizer.normalizeForComparison(s2))
        assertEquals("елка", TextNormalizer.normalizeForComparison(s3))
        assertEquals("елка", TextNormalizer.normalizeForComparison(s4))
        assertEquals(1.0f, TextNormalizer.similarity(s3, s4), 0.001f)
    }

    @Test
    fun testDiacriticsAndAccentsStripping() {
        val accented = "Café René Beyoncé Mötley Crüe"
        val normalized = TextNormalizer.normalizeForComparison(accented)
        assertEquals("cafe rene beyonce motley crue", normalized)
    }

    @Test
    fun testMultilingualTokenization() {
        val mixed = "Alan Walker - Faded (Remix 2024) [Кириллица & English] #1"
        val tokens = TextNormalizer.tokenize(mixed)

        assertTrue(tokens.contains("alan"))
        assertTrue(tokens.contains("walker"))
        assertTrue(tokens.contains("faded"))
        assertTrue(tokens.contains("remix"))
        assertTrue(tokens.contains("2024"))
        assertTrue(tokens.contains("кириллица"))
        assertTrue(tokens.contains("english"))
        assertTrue(tokens.contains("1"))
    }

    @Test
    fun testSimilarityMetrics() {
        assertEquals(1.0f, TextNormalizer.similarity("Crystal Castles", "crystal castles"), 0.001f)
        assertEquals(1.0f, TextNormalizer.similarity("Crystal Castles", "Crystal   Castles!"), 0.001f)

        val simClose = TextNormalizer.similarity("Bladee", "Blade")
        assertTrue(simClose >= 0.80f)

        val simDifferent = TextNormalizer.similarity("Alan Walker", "The Beatles")
        assertTrue(simDifferent < 0.35f)
    }

    @Test
    fun testTokenCoverage() {
        val queryTokens = listOf("alan", "walker", "faded")
        val titleTokens = listOf("alan", "walker", "faded", "official", "video")
        val coverage = TextNormalizer.tokenCoverage(queryTokens, titleTokens)
        assertEquals(1.0f, coverage, 0.001f)

        val partialTokens = listOf("alan", "spectre")
        val partialCoverage = TextNormalizer.tokenCoverage(queryTokens, partialTokens)
        assertEquals(0.333f, partialCoverage, 0.01f)
    }

    @Test
    fun testLevenshteinDistance() {
        assertEquals(0, TextNormalizer.levenshteinDistance("test", "test"))
        assertEquals(1, TextNormalizer.levenshteinDistance("test", "tent"))
        assertEquals(3, TextNormalizer.levenshteinDistance("kitten", "sitting"))
    }
}
