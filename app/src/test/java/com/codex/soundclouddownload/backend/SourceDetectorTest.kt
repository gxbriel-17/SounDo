package com.gxbriel.soundo.backend

import org.junit.Assert.assertEquals
import org.junit.Test

class SourceDetectorTest {

    @Test
    fun testRutubeUrls() {
        assertEquals(
            SupportedSource.RUTUBE,
            SourceDetector.detect("https://rutube.ru/video/bb8f17c3c0e17a69d136ec83df042d20/")
        )
        assertEquals(
            SupportedSource.RUTUBE,
            SourceDetector.detect("http://rutube.ru/video/e914ca79976739c075348f89700fa9f0/?r=wd")
        )
        assertEquals(
            SupportedSource.RUTUBE,
            SourceDetector.detect("rutube.ru/video/0cb6046274992af4e05f531c67cd1918/")
        )
        assertEquals(
            SupportedSource.RUTUBE,
            SourceDetector.detect("https://studio.rutube.ru/videos")
        )
        assertEquals(
            SupportedSource.RUTUBE,
            SourceDetector.detect("https://rutube.video/12345")
        )
    }

    @Test
    fun testSoundCloudUrls() {
        assertEquals(
            SupportedSource.SOUNDCLOUD,
            SourceDetector.detect("https://soundcloud.com/hymbeats/why-u-mad")
        )
        assertEquals(
            SupportedSource.SOUNDCLOUD,
            SourceDetector.detect("https://on.soundcloud.com/12345")
        )
        assertEquals(
            SupportedSource.SOUNDCLOUD,
            SourceDetector.detect("https://m.soundcloud.com/artist/track")
        )
        assertEquals(
            SupportedSource.SOUNDCLOUD,
            SourceDetector.detect("scsearch:alan walker fade")
        )
    }

    @Test
    fun testHitmoUrls() {
        assertEquals(
            SupportedSource.HITMO,
            SourceDetector.detect("https://eu.hitmoz.com/song/53473653")
        )
        assertEquals(
            SupportedSource.HITMO,
            SourceDetector.detect("https://ru.hitmoz.org/get/cuts/12/83/test.mp3")
        )
        assertEquals(
            SupportedSource.HITMO,
            SourceDetector.detect("https://hitmo.me/song/1234")
        )
    }

    @Test
    fun testUnsupportedUrls() {
        assertEquals(
            SupportedSource.UNSUPPORTED,
            SourceDetector.detect("https://open.spotify.com/track/4cOdK2wGLETKBW3PvgPWqT")
        )
        assertEquals(
            SupportedSource.UNSUPPORTED,
            SourceDetector.detect("https://vk.com/audio12345")
        )
        assertEquals(
            SupportedSource.UNSUPPORTED,
            SourceDetector.detect("https://evil.com/?q=rutube.ru")
        )
        assertEquals(
            SupportedSource.UNSUPPORTED,
            SourceDetector.detect("https://phishing.com/soundcloud.com/test")
        )
        assertEquals(
            SupportedSource.UNSUPPORTED,
            SourceDetector.detect("")
        )
        assertEquals(
            SupportedSource.UNSUPPORTED,
            SourceDetector.detect("   ")
        )
    }
}
