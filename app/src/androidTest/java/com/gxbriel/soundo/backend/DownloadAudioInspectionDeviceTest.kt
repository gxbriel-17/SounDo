package com.gxbriel.soundo.backend

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/** Exercises the production MediaExtractor/MediaCodec validator with generated, silent audio only. */
@RunWith(AndroidJUnit4::class)
class DownloadAudioInspectionDeviceTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun decodedPreviewCannotPassForLongResolvedTrackAndLegitimateShortTrackPasses() {
        val file = copyFixture("qa-silent-30s.mp3", "qa-audio-integrity-30s.mp3")
        try {
            val inspection = AudioCodecInspector.inspectAudioFile(context, file)
            assertEquals("audio/mpeg", inspection.actualMimeType)
            assertTrue("Decoded duration was ${inspection.durationMs} ms", abs(inspection.durationMs - 30_000L) < 2_000L)

            val longTrackExpectedMs = DownloadIntegrity.expectedDurationMs(
                providerSeconds = 30,
                resolvedTrackMs = 215_000L,
            )
            assertNotNull(
                "A decoded 30-second preview must not satisfy a 215-second resolved duration",
                DownloadIntegrity.failure(inspection.actualMimeType, inspection.durationMs, longTrackExpectedMs, file.length()),
            )

            AudioCodecInspector.requireCompleteAudio(inspection, expectedDurationMs = 30_000L, fileSizeBytes = file.length())
        } finally {
            file.delete()
        }
    }

    @Test
    fun physicallyTruncatedFixtureIsRejectedAfterFullDecode() {
        val source = copyFixture("qa-silent-30s.mp3", "qa-audio-integrity-source.mp3")
        val truncated = File(context.cacheDir, "qa-audio-integrity-truncated.mp3")
        try {
            source.inputStream().use { input ->
                truncated.outputStream().use { output ->
                    val remaining = source.length() / 2L
                    val buffer = ByteArray(16 * 1024)
                    var left = remaining
                    while (left > 0L) {
                        val read = input.read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        left -= read
                    }
                }
            }

            val inspection = AudioCodecInspector.inspectAudioFile(context, truncated)
            val failure = DownloadIntegrity.failure(
                inspection.actualMimeType,
                inspection.durationMs,
                expectedMs = 30_000L,
                bytes = truncated.length(),
            )
            assertNotNull("A half-file MP3 must not validate as complete", failure)
        } finally {
            source.delete()
            truncated.delete()
        }
    }

    private fun copyFixture(asset: String, name: String): File = File(context.cacheDir, name).also { target ->
        InstrumentationRegistry.getInstrumentation().context.assets.open(asset).use { input ->
            target.outputStream().use(input::copyTo)
        }
    }
}
