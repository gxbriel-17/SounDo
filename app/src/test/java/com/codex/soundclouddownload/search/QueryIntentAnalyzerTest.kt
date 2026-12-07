package com.gxbriel.soundo.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QueryIntentAnalyzerTest {

    @Test
    fun testStructuralDelimiterIntent() {
        val q1 = "Artist Name - Track Title"
        val res1 = QueryIntentAnalyzer.analyze(q1)
        assertEquals(QueryIntentType.TRACK_WITH_ARTIST, res1.type)
        assertEquals("Artist Name", res1.artistPart)
        assertEquals("Track Title", res1.trackPart)

        val q2 = "Исполнитель — Название трека"
        val res2 = QueryIntentAnalyzer.analyze(q2)
        assertEquals(QueryIntentType.TRACK_WITH_ARTIST, res2.type)
        assertEquals("Исполнитель", res2.artistPart)
        assertEquals("Название трека", res2.trackPart)
    }

    @Test
    fun testQuotedTrackIntent() {
        val q = "\"Never Gonna Give You Up\""
        val res = QueryIntentAnalyzer.analyze(q)
        assertEquals(QueryIntentType.TRACK_ONLY, res.type)
        assertEquals("Never Gonna Give You Up", res.trackPart)
    }

    @Test
    fun testRequestedVariantIntent() {
        val q = "skrillex bangarang slowed"
        val res = QueryIntentAnalyzer.analyze(q)
        assertEquals(QueryIntentType.VARIANT_LIKELY, res.type)
        assertTrue(res.requestedVariants.contains(VariantCategory.SLOWED))
    }

    @Test
    fun testArtistLikelyWithCandidates() {
        val q = "Local Unknown Band"
        val candidate = SoundCloudSearchUser(
            id = "123",
            username = "Local Unknown Band",
            trackCount = 5,
        )
        val res = QueryIntentAnalyzer.analyze(q, userCandidates = listOf(candidate))
        assertEquals(QueryIntentType.ARTIST_ONLY, res.type)
        assertTrue(res.confidence >= 0.70f)
    }

    @Test
    fun testAmbiguousSingleTokenQuery() {
        val q = "the"
        val res = QueryIntentAnalyzer.analyze(q)
        assertEquals(QueryIntentType.AMBIGUOUS_SINGLE_TOKEN, res.type)
    }

    @Test
    fun testSplitHypothesesGeneration() {
        val q = "madk1d ветер"
        val res = QueryIntentAnalyzer.analyze(q)
        assertEquals(2, res.splitHypotheses.size)
        val fwd = res.splitHypotheses.find { !it.isReverseOrder }
        val rev = res.splitHypotheses.find { it.isReverseOrder }
        assertEquals("madk1d", fwd?.artistPart)
        assertEquals("ветер", fwd?.titlePart)
        assertEquals("ветер", rev?.artistPart)
        assertEquals("madk1d", rev?.titlePart)
    }
}
