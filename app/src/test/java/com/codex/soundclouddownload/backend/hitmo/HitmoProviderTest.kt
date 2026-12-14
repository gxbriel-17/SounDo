package com.codex.soundclouddownload.backend.hitmo

import com.gxbriel.soundo.backend.SearchSource
import com.gxbriel.soundo.backend.hitmo.HitmoDownloadResponse
import com.gxbriel.soundo.backend.hitmo.HitmoHtmlParser
import com.gxbriel.soundo.backend.hitmo.HitmoTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HitmoProviderTest {

    @Test
    fun testParseDurationToMs() {
        assertEquals(225_000L, HitmoHtmlParser.parseDurationToMs("03:45"))
        assertEquals(150_000L, HitmoHtmlParser.parseDurationToMs("02:30"))
        assertEquals(3_723_000L, HitmoHtmlParser.parseDurationToMs("01:02:03"))
        assertNull(HitmoHtmlParser.parseDurationToMs(""))
        assertNull(HitmoHtmlParser.parseDurationToMs("invalid"))
    }

    @Test
    fun testNormalizeUrl() {
        val base = "https://eu.hitmoz.com"
        assertEquals(
            "https://eu.hitmoz.com/get/music/test.mp3",
            HitmoHtmlParser.normalizeUrl("/get/music/test.mp3", base)
        )
        assertEquals(
            "https://statcore.hitmcdn.com/cover/1.jpg",
            HitmoHtmlParser.normalizeUrl("//statcore.hitmcdn.com/cover/1.jpg", base)
        )
        assertEquals(
            "https://ru.hitmoz.org/get/cuts/1/song.mp3",
            HitmoHtmlParser.normalizeUrl("https://ru.hitmoz.org/get/cuts/1/song.mp3", base)
        )
        assertNull(HitmoHtmlParser.normalizeUrl("javascript:alert(1)", base))
        assertNull(HitmoHtmlParser.normalizeUrl("data:text/html,test", base))
        assertNull(HitmoHtmlParser.normalizeUrl("file:///etc/passwd", base))
    }

    @Test
    fun testParseSearchPage_ValidTracks() {
        val sampleHtml = """
            <!DOCTYPE html>
            <html>
            <body>
            <ul class="tracks__list">
            <li class="tracks__item track mustoggler" data-musid="track-id-53473653" data-musmeta='{"artist":"Crystal Castles","title":"Plague","url":"https:\/\/ru.hitmoz.org\/get\/cuts\/12\/83\/1283ab796a5537fd0f6d8bbd7707115d\/53473653\/Crystal_Castles_-_Plague_b128f0d298.mp3","img":"https:\/\/statcore.hitmcdn.com\/covers\/a\/f16\/d06\/130915.jpg","id":"track-id-53473653"}'>
                <div class="track__img" style="background-image: url('https://statcore.hitmcdn.com/covers/a/f16/d06/130915.jpg');"></div>
                <div class="track__info">
                    <a href="/song/53473653" class="track__info-l">
                        <div class="track__title">Plague</div>
                        <div class="track__desc">Crystal Castles</div>
                    </a>
                    <div class="track__info-r">
                        <div class="track__time">
                            <div class="track__fulltime">04:58</div>
                        </div>
                        <a data-nopjax href="/get/music/20170905/Crystal_Castles_-_Plague_53473653.mp3" class="track__download-btn"></a>
                    </div>
                </div>
            </li>
            <li class="tracks__item track mustoggler" data-musid="track-id-79525438" data-musmeta='{"artist":"Crystal Castles","title":"Crimewave","url":"\/get\/music\/20250822\/Crystal_Castles_-_Crimewave_79525438.mp3","img":"https:\/\/statcore.hitmcdn.com\/cover\/ef6\/805\/189210.jpg","id":"track-id-79525438"}'>
                <div class="track__info">
                    <div class="track__time">
                        <div class="track__fulltime">02:30</div>
                    </div>
                </div>
            </li>
            </ul>
            </body>
            </html>
        """.trimIndent()

        val tracks = HitmoHtmlParser.parseSearchPage(sampleHtml, "https://eu.hitmoz.com")
        assertEquals(2, tracks.size)

        val track1 = tracks[0]
        assertEquals("53473653", track1.id)
        assertEquals("Crystal Castles", track1.artist)
        assertEquals("Plague", track1.title)
        // Must prioritize full /get/music/... download link over preview /get/cuts/
        assertEquals("https://eu.hitmoz.com/get/music/20170905/Crystal_Castles_-_Plague_53473653.mp3", track1.downloadUrl)
        assertEquals("https://statcore.hitmcdn.com/covers/a/f16/d06/130915.jpg", track1.artworkUrl)
        assertEquals(298_000L, track1.durationMs)
        assertEquals("https://eu.hitmoz.com/song/53473653", track1.sourcePageUrl)

        val track2 = tracks[1]
        assertEquals("79525438", track2.id)
        assertEquals("Crystal Castles", track2.artist)
        assertEquals("Crimewave", track2.title)
        assertEquals("https://eu.hitmoz.com/get/music/20250822/Crystal_Castles_-_Crimewave_79525438.mp3", track2.downloadUrl)
        assertEquals(150_000L, track2.durationMs)
    }

    @Test
    fun testParseSearchPage_CorruptHtml_ReturnsEmptyList() {
        val tracks = HitmoHtmlParser.parseSearchPage("<html><body>No tracks here</body></html>")
        assertTrue(tracks.isEmpty())

        val corruptJsonHtml = """<li class="tracks__item track" data-musid="1" data-musmeta='{invalid json'></li>"""
        val corruptTracks = HitmoHtmlParser.parseSearchPage(corruptJsonHtml)
        assertTrue(corruptTracks.isEmpty())
    }

    @Test
    fun previewOnlyHitmoEntriesAreNotReturnedAsDownloadableTracks() {
        val html = """
            <li class="tracks__item track mustoggler"
                data-musmeta='{"artist":"Artist","title":"Preview","url":"https://ru.hitmoz.org/get/cuts/12/preview.mp3","id":"track-id-12345678"}'>
                <div class="track__title">Preview</div>
                <div class="track__desc">Artist</div>
                <div class="track__fulltime">03:45</div>
                <a class="track__download-btn" href="https://ru.hitmoz.org/get/cuts/12/preview.mp3"></a>
            </li>
        """.trimIndent()

        assertTrue(HitmoHtmlParser.parseSearchPage(html).isEmpty())
    }

    @Test
    fun genericDownloadButtonParsesHrefRegardlessOfAttributeOrder() {
        val html = """
            <li class="tracks__item track">
                <div class="track__title">First</div><div class="track__desc">Artist</div>
                <a href="/stream?id=first" class="track__download-btn"></a>
            </li>
            <li class="tracks__item track">
                <div class="track__title">Second</div><div class="track__desc">Artist</div>
                <a class="track__download-btn" href="/stream?id=second"></a>
            </li>
        """.trimIndent()

        val tracks = HitmoHtmlParser.parseSearchPage(html)

        assertEquals(2, tracks.size)
        assertEquals("https://eu.hitmoz.com/stream?id=first", tracks[0].downloadUrl)
        assertEquals("https://eu.hitmoz.com/stream?id=second", tracks[1].downloadUrl)
    }

    @Test
    fun isPreviewAudioUrlDetectsPreviewPathsCaseInsensitively() {
        assertTrue(HitmoHtmlParser.isPreviewAudioUrl("https://eu.hitmoz.com/get/cuts/1/demo.mp3"))
        assertTrue(HitmoHtmlParser.isPreviewAudioUrl("https://cdn.example.test/Preview/audio"))
        assertFalse(HitmoHtmlParser.isPreviewAudioUrl("https://eu.hitmoz.com/get/music/track.mp3"))
    }

    @Test
    fun httpDownloadMustMatchDeclaredLengthAndRejectEmptyBody() {
        assertTrue(HitmoDownloadResponse.isComplete(128L, 128L))
        assertFalse(HitmoDownloadResponse.isComplete(128L, 127L))
        assertFalse(HitmoDownloadResponse.isComplete(128L, 129L))
        assertFalse(HitmoDownloadResponse.isComplete(128L, 0L))
    }

    @Test
    fun httpDownloadWithoutLengthStillRequiresNonEmptyBody() {
        assertTrue(HitmoDownloadResponse.isComplete(-1L, 1L))
        assertFalse(HitmoDownloadResponse.isComplete(-1L, 0L))
    }

    @Test
    fun testHitmoTrack_Conversion() {
        val hitmoTrack = HitmoTrack(
            id = "53473653",
            title = "Plague",
            artist = "Crystal Castles",
            durationMs = 298_000L,
            artworkUrl = "https://statcore.hitmcdn.com/cover.jpg",
            downloadUrl = "https://eu.hitmoz.com/get/music/song.mp3",
            sourcePageUrl = "https://eu.hitmoz.com/song/53473653",
        )

        val searchResult = hitmoTrack.toTrackSearchResult()
        assertEquals("hitmo_53473653", searchResult.id)
        assertEquals(SearchSource.HITMO, searchResult.source)
        assertEquals("Plague", searchResult.title)
        assertEquals("Crystal Castles", searchResult.artist)
        assertEquals(298_000L, searchResult.durationMs)
        assertEquals("https://eu.hitmoz.com/song/53473653", searchResult.canonicalUrl)

        val metadata = hitmoTrack.toSoundCloudMetadata()
        assertEquals("Hitmo", metadata.sourceName)
        assertEquals("hitmo_53473653", metadata.id)
        assertEquals(298, metadata.durationSeconds)
        assertEquals("https://eu.hitmoz.com/get/music/song.mp3", metadata.normalizedUrl)
        assertEquals(1, metadata.formats.size)
        assertEquals("mp3", metadata.formats[0].ext)
    }
}
