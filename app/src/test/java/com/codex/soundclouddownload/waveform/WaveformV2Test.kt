package com.gxbriel.soundo.waveform

import android.media.AudioFormat
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.io.File
import kotlin.math.sqrt

class WaveformV2Test {

    @Test
    fun impulseAtBoundaryFramesMapsToExactBucketsAndExcludesTail() {
        val sampleRate = 1024
        val durationUs = 1_000_000L // 1 second -> 1 frame == 1 bucket
        val acc = WaveformPcmAccumulator(durationUs, 1024)

        val buf = ByteBuffer.allocate(1030 * 2).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(0, 16_384) // frame 0 -> bucket 0 (0.5)
        buf.putShort(10 * 2, 8_192) // frame 10 -> bucket 10 (0.25)
        buf.putShort(1023 * 2, 32_767) // frame 1023 -> bucket 1023 (~1.0)
        buf.putShort(1024 * 2, 32_767) // frame 1024 (t == durationUs) -> excluded
        buf.putShort(1029 * 2, 32_767) // tail -> excluded
        buf.position(0)

        acc.processBuffer(buf, 1030 * 2, 0L, sampleRate, 1, AudioFormat.ENCODING_PCM_16BIT)

        assertEquals(0.5f, acc.peaks[0], 1e-4f)
        assertEquals(0.25f, acc.peaks[10], 1e-4f)
        assertEquals(0f, acc.peaks[11], 1e-6f)
        assertTrue(acc.peaks[1023] > 0.99f)
        assertEquals(1024L, acc.validFrameCount)
    }

    @Test
    fun splitDecoderBuffersProduceIdenticalProfile() {
        val sampleRate = 4000
        val durationUs = 1_000_000L
        val totalFrames = 4000
        val samples = ShortArray(totalFrames) { i -> ((i * 137) % 30_000 - 15_000).toShort() }

        val fullAcc = WaveformPcmAccumulator(durationUs, 1024)
        val fullBuf = ByteBuffer.allocate(totalFrames * 2).order(ByteOrder.LITTLE_ENDIAN)
        samples.forEach { fullBuf.putShort(it) }
        fullBuf.position(0)
        fullAcc.processBuffer(fullBuf, totalFrames * 2, 0L, sampleRate, 1, AudioFormat.ENCODING_PCM_16BIT)

        val splitAcc = WaveformPcmAccumulator(durationUs, 1024)
        var offset = 0
        val chunkSizes = intArrayOf(113, 512, 777, 1024, 1670)
        for (chunk in chunkSizes) {
            val count = minOf(chunk, totalFrames - offset)
            if (count <= 0) break
            val b = ByteBuffer.allocate(count * 2).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until count) b.putShort(samples[offset + i])
            b.position(0)
            val ptsUs = (offset.toLong() * 1_000_000L) / sampleRate
            splitAcc.processBuffer(b, count * 2, ptsUs, sampleRate, 1, AudioFormat.ENCODING_PCM_16BIT)
            offset += count
        }

        assertArrayEquals(fullAcc.peaks, splitAcc.peaks, 1e-6f)
        assertArrayEquals(fullAcc.sampleCounts, splitAcc.sampleCounts)
    }

    @Test
    fun stereoAntiphaseDoesNotCancel() {
        val acc = WaveformPcmAccumulator(1_000_000L, 1024)
        val buf = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(26_214) // +0.8
        buf.putShort((-26_214).toShort()) // -0.8
        buf.position(0)

        acc.processBuffer(buf, 4, 0L, 1024, 2, AudioFormat.ENCODING_PCM_16BIT)
        assertTrue(acc.peaks[0] > 0.79f)
        assertEquals(2L, acc.sampleCounts[0])
        assertEquals(1L, acc.validFrameCount)
    }

    @Test
    fun allSupportedPcmEncodingsAndNonFiniteFloatHandled() {
        val acc8 = WaveformPcmAccumulator(1_000_000L, 1024)
        val b8 = ByteBuffer.wrap(byteArrayOf(0)) // -1.0
        acc8.processBuffer(b8, 1, 0L, 1024, 1, AudioFormat.ENCODING_PCM_8BIT)
        assertEquals(1.0f, acc8.peaks[0], 1e-4f)

        val acc24 = WaveformPcmAccumulator(1_000_000L, 1024)
        val b24 = ByteBuffer.wrap(byteArrayOf(0x00, 0x00, 0x40)) // +0.5
        acc24.processBuffer(b24, 3, 0L, 1024, 1, WaveformPcmAccumulator.PCM_24BIT_PACKED)
        assertEquals(0.5f, acc24.peaks[0], 1e-4f)

        val accFloat = WaveformPcmAccumulator(1_000_000L, 1024)
        val bFloat = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        bFloat.putFloat(Float.NaN)
        bFloat.putFloat(-0.75f)
        bFloat.position(0)
        accFloat.processBuffer(bFloat, 8, 0L, 1024, 1, AudioFormat.ENCODING_PCM_FLOAT)
        assertEquals(0.75f, accFloat.peaks[1], 1e-4f)
        assertEquals(1L, accFloat.validFrameCount)
    }

    @Test
    fun group1024To256ComputesExactMaxPeakAndWeightedRms() {
        val peaks = FloatArray(1024)
        val sumSq = DoubleArray(1024)
        val counts = LongArray(1024)
        peaks[0] = 0.2f
        peaks[1] = 0.9f
        sumSq[0] = 0.04 * 10
        counts[0] = 10L
        sumSq[1] = 0.81 * 10
        counts[1] = 10L

        val profile = WaveformRawProfile(10_000L, peaks, sumSq, counts)
        val display = profile.toDisplayPeaks(256)
        val rms = profile.groupRms1024To256()

        assertEquals(256, display.size)
        assertEquals(0.9f, display[0], 1e-6f)
        assertEquals(sqrt((0.4 + 8.1) / 20.0).toFloat(), rms[0], 1e-5f)
    }

    @Test
    fun swf2DiskCacheEncodeDecodeAndCorruptionRejection() {
        val digest = ByteArray(32) { it.toByte() }
        val profile = WaveformRawProfile(
            durationMs = 123_456L,
            peaks = FloatArray(1024) { (it % 100) / 100f },
            sumSq = DoubleArray(1024) { 0.25 },
            sampleCounts = LongArray(1024) { 42L },
        )

        val encoded = WaveformDiskCache.encode(digest, profile)
        val decoded = WaveformDiskCache.decode(encoded, digest)
        assertNotNull(decoded)
        assertEquals(123_456L, decoded!!.durationMs)
        assertArrayEquals(profile.peaks, decoded.peaks, 1e-6f)

        // Wrong digest -> null
        val wrongDigest = ByteArray(32) { 99 }
        assertNull(WaveformDiskCache.decode(encoded, wrongDigest))

        // Corrupted CRC / payload -> null
        val corrupted = encoded.copyOf()
        corrupted[corrupted.size - 1] = (corrupted.last().toInt() xor 0xFF).toByte()
        assertNull(WaveformDiskCache.decode(corrupted, digest))
    }

    @Test
    fun localFileRevisionSeparatesEqualMetadataFilesWithoutPersistingTheirPaths() {
        val directory = kotlin.io.path.createTempDirectory("soundo-waveform-revision").toFile()
        try {
            val first = File(directory, "first.mp3").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
            val second = File(directory, "second.mp3").apply { writeBytes(byteArrayOf(4, 3, 2, 1)) }
            val sameModifiedTime = 1_700_000_000_000L
            assertTrue(first.setLastModified(sameModifiedTime))
            assertTrue(second.setLastModified(sameModifiedTime))
            assertEquals(first.length(), second.length())
            assertEquals(first.lastModified(), second.lastModified())

            val firstIdentity = WaveformDiskCache.fileRevisionIdentity(first, 10_000L)
            val secondIdentity = WaveformDiskCache.fileRevisionIdentity(second, 10_000L)
            assertNotNull(firstIdentity)
            assertNotNull(secondIdentity)
            val firstDigest = WaveformDiskCache.revisionDigest(firstIdentity!!)
            val secondDigest = WaveformDiskCache.revisionDigest(secondIdentity!!)
            assertFalse(firstDigest.contentEquals(secondDigest))
            assertFalse(WaveformDiskCache.cacheKeyHex(firstDigest).contains(directory.canonicalPath))

            val changedFileIdentity = WaveformDiskCache.fileRevisionIdentity(first, 10_000L)
            assertTrue(first.setLastModified(sameModifiedTime + 2_000L))
            assertFalse(
                WaveformDiskCache.revisionDigest(changedFileIdentity!!).contentEquals(
                    WaveformDiskCache.revisionDigest(WaveformDiskCache.fileRevisionIdentity(first, 10_000L)!!),
                ),
            )
        } finally {
            directory.deleteRecursively()
        }
    }
}
