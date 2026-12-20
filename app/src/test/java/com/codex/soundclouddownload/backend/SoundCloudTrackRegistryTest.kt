package com.gxbriel.soundo.backend

import com.gxbriel.soundo.search.SoundCloudSearchTrack
import com.gxbriel.soundo.search.SoundCloudMedia
import com.gxbriel.soundo.search.SoundCloudTranscoding
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class SoundCloudTrackRegistryTest {

    @Before
    @After
    fun reset() {
        SoundCloudTrackRegistry.clear()
    }

    private fun track(id: String, url: String) = SoundCloudSearchTrack(
        id = id,
        title = "Title $id",
        canonicalUrl = url,
    )

    @Test fun partialPlaylistEntriesDoNotReplaceDownloadDetails() {
        val partial = track("1", "https://soundcloud.com/a/song")
        val full = partial.copy(media = SoundCloudMedia(listOf(SoundCloudTranscoding("https://example.test/stream"))))
        org.junit.Assert.assertFalse(SoundCloudTrackRegistry.hasStreamDetails(partial))
        SoundCloudTrackRegistry.register(full)
        SoundCloudTrackRegistry.register(partial)
        assertEquals(full, SoundCloudTrackRegistry.get("1"))
        SoundCloudTrackRegistry.register(partial.copy(access = "blocked"))
        assertEquals("blocked", SoundCloudTrackRegistry.get("1")?.access)
    }

    @Test
    fun exactIdDoesNotMatchSuffixes() {
        SoundCloudTrackRegistry.register(track("12", "https://soundcloud.com/artist-a/song"))
        assertNotNull(SoundCloudTrackRegistry.get("12"))
        assertNull(SoundCloudTrackRegistry.get("312"))
        assertNull(SoundCloudTrackRegistry.get("song"))
    }

    @Test
    fun sameSlugDifferentArtistsDoNotCollide() {
        SoundCloudTrackRegistry.register(track("1", "https://soundcloud.com/artist-a/fade"))
        SoundCloudTrackRegistry.register(track("2", "https://soundcloud.com/artist-b/fade"))

        assertEquals("1", SoundCloudTrackRegistry.get("https://soundcloud.com/artist-a/fade")?.id)
        assertEquals("2", SoundCloudTrackRegistry.get("https://soundcloud.com/artist-b/fade")?.id)
    }

    @Test
    fun normalizesSchemeQueryFragmentAndTrailingSlash() {
        SoundCloudTrackRegistry.register(track("42", "https://soundcloud.com/user/track-name"))
        assertEquals("42", SoundCloudTrackRegistry.get("http://m.soundcloud.com/user/track-name/?utm=1#t=10")?.id)
        assertEquals("42", SoundCloudTrackRegistry.get("https://www.soundcloud.com/user/track-name/")?.id)
    }

    @Test
    fun reRegisteringWithNewUrlRemovesOldUrlMapping() {
        SoundCloudTrackRegistry.register(track("10", "https://soundcloud.com/a/old"))
        SoundCloudTrackRegistry.register(track("10", "https://soundcloud.com/a/new"))

        assertNull(SoundCloudTrackRegistry.get("https://soundcloud.com/a/old"))
        assertEquals("10", SoundCloudTrackRegistry.get("https://soundcloud.com/a/new")?.id)
    }

    @Test
    fun boundedLruEvictsOldestEntriesAndCleansUrlIndex() {
        val total = SoundCloudTrackRegistry.MAX_ENTRIES + 50
        for (i in 1..total) {
            SoundCloudTrackRegistry.register(track("$i", "https://soundcloud.com/a/track-$i"))
        }
        assertEquals(SoundCloudTrackRegistry.MAX_ENTRIES, SoundCloudTrackRegistry.size())
        assertNull(SoundCloudTrackRegistry.get("1"))
        assertNull(SoundCloudTrackRegistry.get("https://soundcloud.com/a/track-1"))
        assertNotNull(SoundCloudTrackRegistry.get("$total"))
    }

    @Test
    fun concurrentRegisterAndGetRemainsBoundedAndSafe() {
        val pool = Executors.newFixedThreadPool(4)
        for (t in 0 until 4) {
            pool.submit {
                for (i in 1..300) {
                    val id = "${t}_$i"
                    SoundCloudTrackRegistry.register(track(id, "https://soundcloud.com/u$t/s$i"))
                    SoundCloudTrackRegistry.get(id)
                }
            }
        }
        pool.shutdown()
        pool.awaitTermination(10, TimeUnit.SECONDS)
        assertEquals(SoundCloudTrackRegistry.MAX_ENTRIES, SoundCloudTrackRegistry.size())
    }
}
