package com.gxbriel.soundo.app

import com.gxbriel.soundo.backend.SharedUrlParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArchitectureIsolationTest {
    @Test fun sharedUrlParserExtractsSupportedUrlWithoutUiDependencies() {
        val url = SharedUrlParser.firstSupportedUrl("Check this https://soundcloud.com/artist/track?si=123")
        assertEquals("https://soundcloud.com/artist/track?si=123", url)
    }

    @Test fun sharedUrlParserReturnsNullForPlainText() {
        assertNull(SharedUrlParser.firstSupportedUrl("just some text without link"))
    }
}
