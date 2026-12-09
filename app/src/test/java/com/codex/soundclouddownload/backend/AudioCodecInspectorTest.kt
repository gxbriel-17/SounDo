package com.codex.soundclouddownload.backend

import com.gxbriel.soundo.backend.AudioCodecInspector
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioCodecInspectorTest {
    @Test
    fun highBitratePreviewIsRejectedByDuration() {
        // A 30-second preview can exceed 500 KB; byte size must not hide truncation.
        assertTrue(AudioCodecInspector.isSuspiciouslyShort(30_000L, 215_000L))
    }

    @Test
    fun nearFullTrackPassesDurationCheck() {
        assertFalse(AudioCodecInspector.isSuspiciouslyShort(180_000L, 215_000L))
    }

    @Test
    fun shortTracksAreNotRejectedByTheMinimumLengthHeuristic() {
        assertFalse(AudioCodecInspector.isSuspiciouslyShort(10_000L, 20_000L))
    }
}
