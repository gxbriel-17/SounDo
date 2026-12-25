package com.codex.soundclouddownload.backend

import com.gxbriel.soundo.backend.DirectMp3DownloadSupport
import com.gxbriel.soundo.backend.SearchSource
import com.gxbriel.soundo.backend.SourceDetector
import com.gxbriel.soundo.backend.SupportedSource
import com.gxbriel.soundo.backend.lmusic.LmusicHtmlParser
import com.gxbriel.soundo.backend.muzofond.MuzofondHtmlParser
import com.gxbriel.soundo.backend.zvyki.ZvykiHtmlParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MuzofondAndLmusicParserTest {

    @Test
    fun muzofondParserExtractsTrackFieldsAndRejectsHttpUrls() {
        val html = """
            <ul>
              <li class="item" data-id="9967087" data-duration="162" data-img="/img/collections/410220_small.jpg">
                <div class="actions"><ul>
                  <li class="play" data-id="9967087" data-url="https://dl3s5.muzofond.fm/track.mp3"></li>
                </ul></div>
                <div class="desc">
                  <div class="trackTitle">
                    <span class="artist">Lofi &amp; Chill</span> —
                    <a href="https://muzofond.fm/track/14702848" data-trackLink>
                      <span class="track">ГОЛОГРАММА</span>
                    </a>
                  </div>
                </div>
              </li>
              <li class="item" data-id="111" data-duration="90">
                <div class="actions"><ul>
                  <li class="play" data-id="111" data-url="http://insecure.example/track.mp3"></li>
                </ul></div>
                <span class="artist">Insecure</span><span class="track">Skip</span>
              </li>
            </ul>
        """.trimIndent()

        val parsed = MuzofondHtmlParser.parseSearchPage(html)
        assertEquals(1, parsed.size)
        val track = parsed.first()
        assertEquals("9967087", track.id)
        assertEquals("Lofi & Chill", track.artist)
        assertEquals("ГОЛОГРАММА", track.title)
        assertEquals(162_000L, track.durationMs)
        assertEquals("https://muzofond.fm/img/collections/410220_large.jpg", track.artworkUrl)
        assertEquals("https://dl3s5.muzofond.fm/track.mp3", track.downloadUrl)
        assertEquals("https://muzofond.fm/track/14702848", track.sourcePageUrl)

        val searchResult = track.toTrackSearchResult()
        assertEquals(SearchSource.MUZOFOND, searchResult.source)
        assertEquals("muzofond_9967087", searchResult.id)
    }

    @Test
    fun lmusicParserExtractsCardAttributesAndUnescapesHtml() {
        val html = """
            <div class="c-list-mp3s">
              <div class="c-card-mp3 js-item-mp3" data-mp3_id="17613" data-artist_name="Баста" data-song_name="На заре &laquo;Альянс&raquo; cover" data-cover_url="https://s3.rs-cont.ru/cover.jpeg" data-url="/mp3/basta-na-zare/17613" data-src_url="/api/stream/17613" data-download_url="/api/download/17613"></div>
            </div>
        """.trimIndent()

        val parsed = LmusicHtmlParser.parseSearchPage(html)
        assertEquals(1, parsed.size)
        val track = parsed.first()
        assertEquals("17613", track.id)
        assertEquals("Баста", track.artist)
        assertEquals("На заре «Альянс» cover", track.title)
        assertEquals("https://s3.rs-cont.ru/cover.jpeg", track.artworkUrl)
        assertEquals("https://lmusic.kz/api/download/17613", track.downloadUrl)
        assertEquals("https://lmusic.kz/mp3/basta-na-zare/17613", track.sourcePageUrl)

        val searchResult = track.toTrackSearchResult()
        assertEquals(SearchSource.LMUSIC, searchResult.source)
        assertEquals("lmusic_17613", searchResult.id)
    }

    @Test
    fun sourceDetectorRecognizesMuzofondLmusicAndZvyki() {
        assertEquals(SupportedSource.MUZOFOND, SourceDetector.detect("https://muzofond.fm/track/14702848"))
        assertEquals(SupportedSource.LMUSIC, SourceDetector.detect("https://lmusic.kz/mp3/test/17613"))
        assertEquals(SupportedSource.ZVYKI, SourceDetector.detect("https://zvyki.com/song/211387446/Lofi_-_Vintage/"))
        assertNull(DirectMp3DownloadSupport.resolveHttpsUrl("http://example.com/a.mp3", "https://muzofond.fm"))
        assertTrue(DirectMp3DownloadSupport.unescapeHtml("A &#39;B&#39;").contains("'B'"))
    }

    @Test
    fun zvykiParserExtractsTrackFieldsAndDuration() {
        val html = """
            <ul class="playlist" id="playlist">
              <li class="track" data-index="0" data-id="211387446" data-mp3="https://data.zvyki.com/listen/211387446/token/Lofi_-_Vintage.mp3" data-duration="164000">
                <a href="/song/211387446/Lofi_-_Vintage/" class="playlist-down">скачать</a>
                <div class="playlist-title"><a href="/artist/1/"><span class="cartist">Lofi &amp; Co</span></a> - <a href="/song/211387446/Lofi_-_Vintage/"><span class="ctitle">Vintage</span></a></div>
              </li>
            </ul>
        """.trimIndent()

        val parsed = ZvykiHtmlParser.parseSearchPage(html)
        assertEquals(1, parsed.size)
        val track = parsed.first()
        assertEquals("211387446", track.id)
        assertEquals("Lofi & Co", track.artist)
        assertEquals("Vintage", track.title)
        assertEquals(164_000L, track.durationMs)
        assertEquals("https://data.zvyki.com/listen/211387446/token/Lofi_-_Vintage.mp3", track.downloadUrl)
        assertEquals("https://zvyki.com/song/211387446/Lofi_-_Vintage/", track.sourcePageUrl)

        val searchResult = track.toTrackSearchResult()
        assertEquals(SearchSource.ZVYKI, searchResult.source)
        assertEquals("zvyki_211387446", searchResult.id)
    }
}
