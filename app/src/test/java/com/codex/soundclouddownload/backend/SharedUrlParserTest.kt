package com.gxbriel.soundo.backend

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SharedUrlParserTest {
    @Test
    fun `extracts supported link from shared text and strips sentence punctuation`() {
        assertEquals(
            "https://soundcloud.com/artist/track?si=abc",
            SharedUrlParser.firstSupportedUrl("Listen here: https://soundcloud.com/artist/track?si=abc. Enjoy!"),
        )
    }

    @Test
    fun `skips unsupported links and selects first supported link`() {
        assertEquals(
            "https://rutube.ru/video/123",
            SharedUrlParser.firstSupportedUrl("https://example.com/a then https://rutube.ru/video/123 and https://hitmo.me/song/42"),
        )
    }

    @Test
    fun `does not accept lookalike or malformed hosts`() {
        assertNull(SharedUrlParser.firstSupportedUrl("https://evil.com/soundcloud.com/artist/track"))
        assertNull(SharedUrlParser.firstSupportedUrl("https://soundcloud.com.evil.example/artist/track"))
        assertNull(SharedUrlParser.firstSupportedUrl("https://soundcloud.com:bad/artist/track"))
    }

    @Test
    fun `returns null when share has no supported http URL`() {
        assertNull(SharedUrlParser.firstSupportedUrl("hello https://open.spotify.com/track/123"))
        assertNull(SharedUrlParser.firstSupportedUrl("no URL in this message"))
    }
}
