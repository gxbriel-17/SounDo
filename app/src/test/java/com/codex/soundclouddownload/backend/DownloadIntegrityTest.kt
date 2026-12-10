package com.gxbriel.soundo.backend

import com.gxbriel.soundo.search.SoundCloudMedia
import com.gxbriel.soundo.search.SoundCloudTranscoding
import org.junit.Assert.*
import org.junit.Test

class DownloadIntegrityTest {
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
    @Test fun duplicateRequiresVerifiedMatchingDuration() {
        assertFalse(DownloadIntegrity.canReuse("audio/mpeg", 30_000, 180_000, 1_200_000))
        assertFalse(DownloadIntegrity.canReuse("audio/mpeg", 180_000, 0, 1_200_000))
        assertFalse(DownloadIntegrity.canReuse(null, 180_000, 180_000, 1_200_000))
        assertFalse(DownloadIntegrity.canReuse("audio/mpeg", 240_000, 180_000, 1_200_000))
        assertTrue(DownloadIntegrity.canReuse("audio/mpeg", 179_500, 180_000, 1_200_000))
    }
}
