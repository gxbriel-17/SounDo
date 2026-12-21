package com.gxbriel.soundo.backend

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SingleDownloadCacheTest {
    @Test
    fun identitiesKeepCaseSensitivePathsQueriesAndProviderScopedIds() {
        val canonical = SingleDownloadIdentity.keys("AbC", "https://SoundCloud.com/Artist/Track?id=One")
        val sameUrlDifferentHostCase = SingleDownloadIdentity.keys("AbC", "https://soundcloud.com/Artist/Track?id=One")
        val differentPathCase = SingleDownloadIdentity.keys("AbC", "https://soundcloud.com/artist/Track?id=One")
        val differentQuery = SingleDownloadIdentity.keys("AbC", "https://soundcloud.com/Artist/Track?id=Two")
        val otherProvider = SingleDownloadIdentity.keys("AbC", "https://rutube.ru/Artist/Track?id=One")

        assertEquals(canonical, sameUrlDifferentHostCase)
        assertNotEquals(canonical, differentPathCase)
        assertNotEquals(canonical, differentQuery)
        assertTrue(canonical.intersect(otherProvider).isEmpty())
        assertTrue(canonical.contains("id:soundcloud.com:AbC"))
        assertFalse(canonical.contains("id:soundcloud.com:abc"))
    }

    @Test
    fun searchAndDetailsUrlsShareActiveDownloadIdentity() {
        val searchKeys = SingleDownloadIdentity.keys("123", "https://soundcloud.com/Artist/Track")
        val detailsKeys = SingleDownloadIdentity.keys("456", "https://soundcloud.com/Artist/Track/")

        assertTrue(SingleDownloadIdentity.intersects(searchKeys, detailsKeys))
        assertFalse(SingleDownloadIdentity.intersects(searchKeys, SingleDownloadIdentity.keys("789", "https://hitmo.me/Artist/Track")))
    }

    @Test
    fun cacheIsBoundedAndEvictsOldAliases() {
        val initial = emptyMap<String, String>()
        val afterFirst = CompletedSingleDownloadCache.remember(initial, setOf("a1", "a2"), "first", maxEntries = 3)
        val afterSecond = CompletedSingleDownloadCache.remember(afterFirst, setOf("b1", "b2"), "second", maxEntries = 3)

        assertEquals(3, afterSecond.size)
        assertFalse(afterSecond.containsKey("a1"))
        assertTrue(afterSecond.containsKey("a2"))
        assertEquals("second", afterSecond["b2"])
    }

    @Test
    fun deletingTrackInvalidatesEveryCachedAliasAndAllowsRedownload() {
        data class Result(val uri: String, val filename: String)

        val first = Result("content://audio/a", "a.mp3")
        val second = Result("content://audio/b", "b.mp3")
        val cached = CompletedSingleDownloadCache.remember(
            CompletedSingleDownloadCache.remember(emptyMap(), setOf("a-url", "a-id"), first),
            setOf("b-url", "b-id"),
            second,
        )
        val afterDelete = CompletedSingleDownloadCache.withoutIdentity(cached, "content://audio/a") { it.uri }
        val afterRedownload = CompletedSingleDownloadCache.remember(afterDelete, setOf("a-url", "a-id"), first.copy(filename = "a-new.mp3"))

        assertFalse(afterDelete.containsKey("a-url"))
        assertFalse(afterDelete.containsKey("a-id"))
        assertEquals(second, afterDelete["b-url"])
        assertEquals("a-new.mp3", afterRedownload["a-id"]?.filename)
    }

    @Test
    fun deletingEvictedTrackDoesNotInvalidateOtherDownloads() {
        var cache = emptyMap<String, String>()
        repeat(150) { index ->
            cache = CompletedSingleDownloadCache.remember(cache, setOf("url-$index", "id-$index"), "file-$index")
        }
        val afterDelete = CompletedSingleDownloadCache.withoutIdentity(cache, "file-0") { it }
        assertFalse(afterDelete.containsKey("url-0"))
        assertEquals("file-149", afterDelete["url-149"])
        assertTrue(afterDelete.size <= CompletedSingleDownloadCache.MAX_ENTRIES)
    }
}