package com.gxbriel.soundo.backend

import com.gxbriel.soundo.search.SoundCloudMedia
import com.gxbriel.soundo.search.SoundCloudTranscoding
import org.junit.Assert.*
import org.junit.Test

class DownloadIntegrityTest {
    @Test fun catalogDurationFloorRejectsProviderPreviewAndShortDuplicate() {
        val expectedMs = DownloadIntegrity.expectedDurationSeconds(20, 180_000L).toLong() * 1000L
        assertEquals(180_000L, expectedMs)
        assertNotNull(DownloadIntegrity.failure("audio/mpeg", 20_000L, expectedMs, 1_000_000L))
        assertFalse(DownloadIntegrity.canReuse("audio/mpeg", 20_000L, expectedMs, 1_000_000L))
    }

    @Test fun durationFloorPreservesProviderAndHandlesMissingOrInvalidCatalog() {
        assertEquals(200, DownloadIntegrity.expectedDurationSeconds(200, 180_000L))
        assertEquals(20, DownloadIntegrity.expectedDurationSeconds(20, null))
        assertEquals(20, DownloadIntegrity.expectedDurationSeconds(20, -1L))
        assertEquals(0, DownloadIntegrity.expectedDurationSeconds(-1, null))
        assertFalse(DownloadIntegrity.canReuse("audio/mpeg", 20_000L, 0L, 100_000L))
    }

    @Test fun resolvedSoundCloudDurationAlsoConstrainsFallbackValidation() {
        assertEquals(
            215_000L,
            DownloadIntegrity.expectedDurationMs(
                providerSeconds = 30,
                resolvedTrackMs = 215_000L,
            ),
        )
        assertEquals(
            180_000L,
            DownloadIntegrity.expectedDurationMs(
                providerSeconds = 30,
                catalogMs = 180_000L,
            ),
        )
        assertNotNull(
            DownloadIntegrity.failure(
                mime = "audio/mpeg",
                actualMs = 30_000L,
                expectedMs = DownloadIntegrity.expectedDurationMs(30, resolvedTrackMs = 215_000L),
                bytes = 1_200_000L,
            ),
        )
    }

    @Test fun catalogDurationFloorCannotOverflowInt() {
        assertEquals(Int.MAX_VALUE, DownloadIntegrity.expectedDurationSeconds(20, Long.MAX_VALUE))
    }

    @Test fun highBitratePreviewCannotPassBySize() {
        assertNotNull(DownloadIntegrity.failure("audio/mpeg", 30_000, 180_000, 1_200_000))
        assertNotNull(DownloadIntegrity.failure("audio/mpeg", 10_000, 180_000, 600_000))
        assertTrue(AudioCodecInspector.isSuspiciouslyShort(30_000, 180_000, 1_200_000))
    }

    @Test fun fullAndLegitimatelyShortTracksPass() {
        assertNull(DownloadIntegrity.failure("audio/mpeg", 179_500, 180_000, 5_000_000))
        assertNull(DownloadIntegrity.failure("audio/mpeg", 10_000, 10_000, 40_000))
        assertNotNull(DownloadIntegrity.failure("audio/mp4a-latm", 25_000, 0, 80_000))
    }

    @Test fun shortTracksDoNotGetOneSecondOfFreeTruncationTolerance() {
        assertNotNull(DownloadIntegrity.failure("audio/mpeg", 100, 5_000, 4_000))
        assertNotNull(DownloadIntegrity.failure("audio/mpeg", 2_000, 10_000, 20_000))
        assertNull(DownloadIntegrity.failure("audio/mpeg", 9_500, 10_000, 20_000))
        assertFalse(DownloadIntegrity.canReuse("audio/mpeg", 100, 5_000, 4_000))
        assertTrue(DownloadIntegrity.canReuse("audio/mpeg", 4_750, 5_000, 20_000))
    }

    @Test fun rejectUnknownDurationEmptyAndNonAudio() {
        assertNotNull(DownloadIntegrity.failure("audio/mpeg", 0, 180_000, 5_000_000))
        assertNotNull(DownloadIntegrity.failure(null, 180_000, 180_000, 5_000_000))
        assertNotNull(DownloadIntegrity.failure("text/html", 180_000, 180_000, 5_000_000))
        assertNotNull(DownloadIntegrity.failure("audio/mpeg", 180_000, 180_000, 0))
    }

    @Test fun unknownReferenceDurationCannotProveACompleteDownload() {
        assertNotNull(DownloadIntegrity.failure("audio/mpeg", 215_000, 0, 500_000))
        assertTrue(AudioCodecInspector.isSuspiciouslyShort(215_000, 0, 500_000))
    }

    @Test fun snippetsNeverSelectedEvenWhenOnlyOption() {
        val preview = SoundCloudTranscoding("https://example.test/preview", snipped = true, durationMs = 30_000)
        val full = SoundCloudTranscoding("https://example.test/full", durationMs = 180_000)
        val media = SoundCloudMedia(listOf(preview, full))
        assertNull(SoundCloudTranscodingSelector.selectBest(SoundCloudMedia(listOf(preview)), 180_000))
        assertNull(SoundCloudTranscodingSelector.selectMatching(media, preview.url, 180_000))
        assertEquals(full, SoundCloudTranscodingSelector.selectBest(media, 180_000))
    }

    @Test fun previewUrlAndDurationAreIndependentSignals() {
        val preview = SoundCloudTranscoding("https://example.test/preview?x=1", durationMs = 180_000)
        val truncated = SoundCloudTranscoding("https://example.test/audio", durationMs = 30_000)
        assertTrue(SoundCloudTranscodingSelector.isSnippet(preview))
        assertNull(SoundCloudTranscodingSelector.selectBest(SoundCloudMedia(listOf(preview, truncated)), 180_000))
    }

    @Test fun unknownExpectedDurationDoesNotDiscardNonPreviewTranscodings() {
        val full = SoundCloudTranscoding("https://example.test/audio", durationMs = 180_000)
        val preview = SoundCloudTranscoding("https://example.test/preview", durationMs = 30_000)
        val media = SoundCloudMedia(listOf(preview, full))

        assertEquals(full, SoundCloudTranscodingSelector.selectBest(media))
        assertEquals(full, SoundCloudTranscodingSelector.selectMatching(media, full.url))
    }
    @Test fun duplicateRequiresVerifiedMatchingDuration() {
        assertFalse(DownloadIntegrity.canReuse("audio/mpeg", 30_000, 180_000, 1_200_000))
        assertFalse(DownloadIntegrity.canReuse("audio/mpeg", 180_000, 0, 1_200_000))
        assertFalse(DownloadIntegrity.canReuse(null, 180_000, 180_000, 1_200_000))
        assertFalse(DownloadIntegrity.canReuse("audio/mpeg", 240_000, 180_000, 1_200_000))
        assertTrue(DownloadIntegrity.canReuse("audio/mpeg", 179_500, 180_000, 1_200_000))
    }
}
