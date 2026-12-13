package com.codex.soundclouddownload.backend

import com.gxbriel.soundo.backend.AudioCodecInspector
import kotlinx.coroutines.Job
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
        assertFalse(AudioCodecInspector.isSuspiciouslyShort(208_000L, 215_000L))
    }

    @Test
    fun completeShortTracksPassDurationCheck() {
        assertFalse(AudioCodecInspector.isSuspiciouslyShort(20_000L, 20_000L))
    }

    @Test
    fun audioInspectionObservesCoroutineAndDownloaderCancellation() {
        val job = Job()
        assertFalse(AudioCodecInspector.isCancellationRequested(job) { false })

        job.cancel()
        assertTrue(AudioCodecInspector.isCancellationRequested(job) { false })
        assertTrue(AudioCodecInspector.isCancellationRequested(Job()) { true })
    }
}
