package com.gxbriel.soundo.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VariantClassifierTest {

    @Test
    fun testDetectAllVariantCategoriesInRussianAndEnglish() {
        val testCases = mapOf(
            "Song (Club Remix 2024)" to VariantCategory.REMIX,
            "Песня (Официальный ремикс)" to VariantCategory.REMIX,
            "Track (Acoustic Cover)" to VariantCategory.COVER,
            "Песня (Кавер на гитаре)" to VariantCategory.COVER,
            "Track (Slowed + Reverb)" to VariantCategory.SLOWED,
            "Песня (Замедленная версия)" to VariantCategory.SLOWED,
            "Track (Sped Up Version)" to VariantCategory.SPED_UP,
            "Песня (Ускоренная)" to VariantCategory.SPED_UP,
            "Track (Nightcore Mix)" to VariantCategory.NIGHTCORE,
            "Drake Type Beat (Prod by Alex)" to VariantCategory.TYPE_BEAT,
            "Тайп бит 2024" to VariantCategory.TYPE_BEAT,
            "Track (Karaoke Version)" to VariantCategory.KARAOKE,
            "Track (Instrumental)" to VariantCategory.INSTRUMENTAL,
            "Песня (Инструментал минус)" to VariantCategory.INSTRUMENTAL,
            "Eminem vs 50 Cent Mashup" to VariantCategory.MASHUP,
            "Track (TikTok Edit)" to VariantCategory.EDIT,
            "Track (Live at Wembley)" to VariantCategory.LIVE,
            "Песня (Концерт в Москве)" to VariantCategory.LIVE,
            "Track 1 Hour Loop" to VariantCategory.LOOP,
            "Track (Extended Mix)" to VariantCategory.EXTENDED,
            "Track (Bass Boosted 8D Audio)" to VariantCategory.OTHER_ALTERNATE_VERSION,
        )

        for ((text, expectedCategory) in testCases) {
            val detected = VariantClassifier.detectVariants(text)
            assertTrue("Expected $expectedCategory in \"$text\"", detected.any { it.category == expectedCategory })
        }
    }

    @Test
    fun testDetectRequestedVariantsFromQuery() {
        val q1 = "alan walker faded remix"
        val req1 = VariantClassifier.detectRequestedVariants(q1)
        assertTrue(req1.contains(VariantCategory.REMIX))

        val q2 = "bladee be nice 2 me slowed"
        val req2 = VariantClassifier.detectRequestedVariants(q2)
        assertTrue(req2.contains(VariantCategory.SLOWED))

        val q3 = "just an original song title"
        val req3 = VariantClassifier.detectRequestedVariants(q3)
        assertTrue(req3.isEmpty())
    }

    @Test
    fun testEvaluateRequestedVsUnwantedBonusAndPenalty() {
        val trackText = "Cool Artist - Awesome Song (Remix)"

        // Case A: User searched for normal song (remix not requested) -> Penalty
        val evalUnwanted = VariantClassifier.evaluate(trackText, requestedVariants = emptySet())
        assertTrue(evalUnwanted.unwanted.contains(VariantCategory.REMIX))
        assertTrue(evalUnwanted.scoreDelta < 0.0f)

        // Case B: User specifically searched for remix -> Bonus!
        val evalRequested = VariantClassifier.evaluate(trackText, requestedVariants = setOf(VariantCategory.REMIX))
        assertTrue(evalRequested.requested.contains(VariantCategory.REMIX))
        assertFalse(evalRequested.unwanted.contains(VariantCategory.REMIX))
        assertTrue(evalRequested.scoreDelta > 0.0f)
    }
}
