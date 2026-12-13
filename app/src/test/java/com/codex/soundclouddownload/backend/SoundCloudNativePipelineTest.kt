package com.codex.soundclouddownload.backend

import com.gxbriel.soundo.backend.*
import com.gxbriel.soundo.search.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class SoundCloudNativePipelineTest {

    @Before
    fun setup() {
        // Clear any previous state
    }

    @Test
    fun testTrackJsonParsing_FullTranscodings() {
        val rawJson = """
        {
            "id": 123456789,
            "title": "Test Track",
            "permalink_url": "https://soundcloud.com/artist/test-track",
            "duration": 215000,
            "artwork_url": "https://i1.sndcdn.com/artworks-1234-large.jpg",
            "waveform_url": "https://wave.sndcdn.com/1234.json",
            "track_authorization": "auth_token_xyz",
            "user": {
                "id": 98765,
                "username": "ArtistName",
                "avatar_url": "https://i1.sndcdn.com/avatars-large.jpg",
                "verified": true
            },
            "publisher_metadata": {
                "artist": "ArtistName",
                "album_title": "Test Album",
                "isrc": "USRC12345678"
            },
            "media": {
                "transcodings": [
                    {
                        "url": "https://api-v2.soundcloud.com/media/soundcloud:tracks:12345/preview/stream/hls",
                        "preset": "mp3_0_0",
                        "duration": 30000,
                        "snipped": true,
                        "format": { "protocol": "hls", "mime_type": "audio/mpeg" },
                        "quality": "sq"
                    },
                    {
                        "url": "https://api-v2.soundcloud.com/media/soundcloud:tracks:12345/full_hls/stream/hls",
                        "preset": "opus_0_0",
                        "duration": 215000,
                        "snipped": false,
                        "format": { "protocol": "hls", "mime_type": "audio/ogg; codecs=\"opus\"" },
                        "quality": "sq"
                    },
                    {
                        "url": "https://api-v2.soundcloud.com/media/soundcloud:tracks:12345/full_prog/stream/progressive",
                        "preset": "mp3_0_0",
                        "duration": 215000,
                        "snipped": false,
                        "format": { "protocol": "progressive", "mime_type": "audio/mpeg" },
                        "quality": "sq"
                    }
                ]
            }
        }
        """.trimIndent()

        val track = SoundCloudNativeResolver.parseTrackJson(JSONObject(rawJson))

        assertEquals("123456789", track.id)
        assertEquals("Test Track", track.title)
        assertEquals("ArtistName", track.uploader?.username)
        assertTrue(track.uploader?.verified == true)
        assertEquals("USRC12345678", track.publisherMetadata?.isrc)
        assertEquals("auth_token_xyz", track.trackAuth)
        assertNotNull(track.media)
        assertEquals(3, track.media?.transcodings?.size)
    }

    @Test
    fun testTrackRegistry_Reuse() {
        val track = SoundCloudSearchTrack(
            id = "999888",
            title = "Bohemian Rhapsody",
            canonicalUrl = "https://soundcloud.com/queen/bohemian-rhapsody",
            durationMs = 354000L,
            artworkUrl = "https://i1.sndcdn.com/artworks-test.jpg",
            waveformUrl = "https://wave.sndcdn.com/queen_m.json",
            uploader = SoundCloudSearchUser(id = "111", username = "Queen", verified = true),
            media = SoundCloudMedia(
                transcodings = listOf(
                    SoundCloudTranscoding(
                        url = "https://api-v2.soundcloud.com/media/test/stream/progressive",
                        preset = "mp3_0_0",
                        snipped = false,
                        format = SoundCloudTranscodingFormat("progressive", "audio/mpeg")
                    )
                )
            )
        )

        SoundCloudTrackRegistry.register(track)

        val retrievedById = SoundCloudTrackRegistry.get("999888")
        assertNotNull(retrievedById)
        assertEquals("Bohemian Rhapsody", retrievedById?.title)

        val retrievedByUrl = SoundCloudTrackRegistry.get("https://soundcloud.com/queen/bohemian-rhapsody")
        assertNotNull(retrievedByUrl)
        assertEquals("999888", retrievedByUrl?.id)

        val metadata = SoundCloudTrackRegistry.toSoundCloudMetadata(track)
        assertEquals("Bohemian Rhapsody", metadata.title)
        assertEquals("Queen", metadata.artist)
        assertEquals("https://wave.sndcdn.com/queen_m.json", metadata.waveformUrl)
        assertEquals(354, metadata.durationSeconds)
        assertEquals(1, metadata.formats.size)
        assertEquals("MP3 SQ (HTTP)", metadata.formats[0].label)
    }

    @Test
    fun testTranscodingSelector_Priority_And_SnippetRejection() {
        val media = SoundCloudMedia(
            transcodings = listOf(
                SoundCloudTranscoding(
                    url = "https://api-v2.soundcloud.com/preview",
                    preset = "preview_mp3",
                    snipped = true,
                    format = SoundCloudTranscodingFormat("progressive", "audio/mpeg")
                ),
                SoundCloudTranscoding(
                    url = "https://api-v2.soundcloud.com/hls_opus",
                    preset = "opus_0_0",
                    snipped = false,
                    format = SoundCloudTranscodingFormat("hls", "audio/ogg; codecs=\"opus\"")
                ),
                SoundCloudTranscoding(
                    url = "https://api-v2.soundcloud.com/progressive_mp3",
                    preset = "mp3_0_0",
                    snipped = false,
                    format = SoundCloudTranscodingFormat("progressive", "audio/mpeg")
                )
            )
        )

        val best = SoundCloudTranscodingSelector.selectBest(media)
        assertNotNull(best)
        assertFalse("Must not select snipped variant", best!!.snipped)
        assertEquals("https://api-v2.soundcloud.com/progressive_mp3", best.url)
        assertEquals("progressive", best.format.protocol)
    }

    @Test
    fun previewOnlyTranscodingsAreNeverSelected() {
        val preview = SoundCloudTranscoding(
            url = "https://api-v2.soundcloud.com/media/test/preview/stream/hls",
            preset = "preview_mp3",
            snipped = true,
            format = SoundCloudTranscodingFormat("hls", "audio/mpeg"),
        )
        val media = SoundCloudMedia(transcodings = listOf(preview))

        assertNull(SoundCloudTranscodingSelector.selectBest(media))
        assertNull(SoundCloudTranscodingSelector.selectMatching(media, preview.url))
    }

    @Test
    fun previewFormatsAreNotExposedAsDownloadChoices() {
        val track = SoundCloudSearchTrack(
            id = "preview-only",
            title = "Preview",
            canonicalUrl = "https://soundcloud.com/artist/preview",
            durationMs = 215_000L,
            media = SoundCloudMedia(
                transcodings = listOf(
                    SoundCloudTranscoding(
                        url = "https://api-v2.soundcloud.com/media/test/preview/stream/hls",
                        preset = "preview_mp3",
                        snipped = true,
                        format = SoundCloudTranscodingFormat("hls", "audio/mpeg"),
                    ),
                ),
            ),
        )

        assertTrue(SoundCloudTrackRegistry.toSoundCloudMetadata(track).formats.isEmpty())
    }

    @Test
    fun nonPreviewFormatsRemainAvailableWhenTrackDurationIsUnknown() {
        val full = SoundCloudTranscoding(
            url = "https://api-v2.soundcloud.com/media/test/stream/hls",
            durationMs = 180_000L,
            format = SoundCloudTranscodingFormat("hls", "audio/mpeg"),
        )
        val track = SoundCloudSearchTrack(
            id = "unknown-duration",
            title = "Track",
            canonicalUrl = "https://soundcloud.com/artist/track",
            durationMs = null,
            media = SoundCloudMedia(listOf(full)),
        )

        assertEquals(1, SoundCloudTrackRegistry.toSoundCloudMetadata(track).formats.size)
        assertEquals(full.url, SoundCloudTranscodingSelector.selectMatching(track.media, null)?.url)
    }
}
