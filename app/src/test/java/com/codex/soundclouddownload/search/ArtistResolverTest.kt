package com.gxbriel.soundo.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtistResolverTest {

    @Test
    fun testResolvesPopularArtist() {
        val query = "Popular Star"
        val candidates = listOf(
            SoundCloudSearchUser(id = "1", username = "Popular Star", verified = true, followersCount = 1_500_000L, trackCount = 42),
            SoundCloudSearchUser(id = "2", username = "Popular Star Fanclub", verified = false, followersCount = 120L, trackCount = 1),
        )
        val resolution = ArtistResolver.resolve(query, candidates)

        assertTrue(resolution.isConfident)
        assertNotNull(resolution.candidateUser)
        assertEquals("1", resolution.candidateUser?.id)
        assertTrue(resolution.confidence >= 0.80f)
    }

    @Test
    fun testResolvesSmallUndergroundArtistWithoutVerified() {
        val query = "Underground Sound Maker"
        val candidates = listOf(
            SoundCloudSearchUser(id = "100", username = "Underground Sound Maker", verified = false, followersCount = 1_200L, trackCount = 15),
            SoundCloudSearchUser(id = "200", username = "Some Other Person", verified = true, followersCount = 500_000L, trackCount = 100),
        )
        val resolution = ArtistResolver.resolve(query, candidates)

        assertTrue(resolution.isConfident)
        assertNotNull(resolution.candidateUser)
        assertEquals("100", resolution.candidateUser?.id)
        assertTrue(resolution.confidence >= 0.65f)
    }

    @Test
    fun testResolvesCyrillicMultiWordArtist() {
        val query = "Неизвестный Ансамбль"
        val candidates = listOf(
            SoundCloudSearchUser(id = "300", username = "Неизвестный Ансамбль", verified = false, followersCount = 450L, trackCount = 6),
        )
        val resolution = ArtistResolver.resolve(query, candidates)

        assertTrue(resolution.isConfident)
        assertEquals("300", resolution.candidateUser?.id)
    }

    @Test
    fun testAmbiguousQueryDoesNotBlindlySelectUsersZero() {
        val query = "water"
        // Two totally unrelated candidate profiles sharing common single word with no exact dominant winner
        val candidates = listOf(
            SoundCloudSearchUser(id = "10", username = "water drops", verified = false, followersCount = 20L, trackCount = 0),
            SoundCloudSearchUser(id = "20", username = "water flowing", verified = false, followersCount = 25L, trackCount = 0),
        )
        val resolution = ArtistResolver.resolve(query, candidates)

        // Neither is an exact artist match nor has tracks/publisher consistency -> confidence must be low / unconfident
        assertFalse("Resolution should not be confident for ambiguous generic word with weak candidates", resolution.isConfident)
    }
}
