package com.gxbriel.soundo.waveform

import android.media.AudioFormat
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Exact, allocation-free PCM accumulator producing a 1024-bucket raw profile
 * (`peak`, `sumSq`, `sampleCount`) over `[0, durationUs)`.
 */
internal class WaveformPcmAccumulator(
    val durationUs: Long,
    val bucketCount: Int = CANONICAL_BUCKETS,
) {
    init {
        require(durationUs > 0L) { "durationUs must be positive" }
        require(bucketCount > 0) { "bucketCount must be positive" }
    }

    val peaks = FloatArray(bucketCount)
    val sumSq = DoubleArray(bucketCount)
    val sampleCounts = LongArray(bucketCount)
    var validFrameCount: Long = 0L
        private set
    var maxCoveredPtsUs: Long = 0L
        private set

    fun processBuffer(
        buffer: ByteBuffer,
        byteCount: Int,
        ptsUs: Long,
        sampleRate: Int,
        channelCount: Int,
        pcmEncoding: Int,
    ) {
        if (byteCount <= 0 || sampleRate <= 0 || channelCount <= 0) return
        val bytesPerSample = bytesPerSample(pcmEncoding)
        val frameBytes = bytesPerSample * channelCount
        val totalFrames = byteCount / frameBytes
        if (totalFrames <= 0) return

        val dup = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val basePos = dup.position()

        // Skip frames before t = 0
        var frameIndex = if (ptsUs < 0L) {
            val skip = ceil((-ptsUs) * sampleRate.toDouble() / 1_000_000.0).toInt()
            skip.coerceAtLeast(0)
        } else {
            0
        }
        if (frameIndex >= totalFrames) return

        // Stop before frames at or after durationUs
        val maxEndFrame = run {
            val limit = ceil((durationUs - ptsUs) * sampleRate.toDouble() / 1_000_000.0).toLong()
            min(totalFrames.toLong(), limit).toInt()
        }
        if (frameIndex >= maxEndFrame) return

        while (frameIndex < maxEndFrame) {
            val framePtsUs = ptsUs.toDouble() + (frameIndex.toDouble() * 1_000_000.0) / sampleRate.toDouble()
            if (framePtsUs < 0.0) {
                frameIndex++
                continue
            }
            if (framePtsUs >= durationUs.toDouble()) break

            val bucket = floor((framePtsUs * bucketCount) / durationUs.toDouble())
                .toInt()
                .coerceIn(0, bucketCount - 1)

            val nextBucketStartUs = ((bucket + 1.0) * durationUs.toDouble()) / bucketCount.toDouble()
            val nextBucketFrame = ceil((nextBucketStartUs - ptsUs.toDouble()) * sampleRate.toDouble() / 1_000_000.0)
                .toLong()
                .coerceAtLeast(frameIndex.toLong() + 1L)
            val rangeEnd = min(maxEndFrame.toLong(), nextBucketFrame).toInt()

            var bPeak = peaks[bucket]
            var bSumSq = sumSq[bucket]
            var bSamples = sampleCounts[bucket]

            if (pcmEncoding == AudioFormat.ENCODING_PCM_16BIT) {
                var maxAbsInt = 0
                var sumSqInt = 0L
                val startByte = basePos + frameIndex * frameBytes
                val endByte = basePos + rangeEnd * frameBytes
                var pos = startByte
                while (pos < endByte) {
                    val s = dup.getShort(pos).toInt()
                    val absInt = if (s < 0) -s else s
                    if (absInt > maxAbsInt) maxAbsInt = absInt
                    sumSqInt += absInt.toLong() * absInt.toLong()
                    pos += 2
                }
                val blockPeak = (maxAbsInt / 32_768f).coerceAtMost(1f)
                if (blockPeak > bPeak) bPeak = blockPeak
                bSumSq += sumSqInt.toDouble() * INV_PCM16_SQ
                val framesInRange = (rangeEnd - frameIndex).toLong()
                bSamples += framesInRange * channelCount.toLong()
                validFrameCount += framesInRange
            } else {
                for (f in frameIndex until rangeEnd) {
                    var frameOffset = basePos + f * frameBytes
                    var frameValid = false
                    for (ch in 0 until channelCount) {
                        val sample = readNormalizedSample(dup, frameOffset, pcmEncoding)
                        frameOffset += bytesPerSample
                        if (sample.isFinite()) {
                            val absSample = abs(sample).coerceAtMost(1f)
                            if (absSample > bPeak) bPeak = absSample
                            val d = absSample.toDouble()
                            bSumSq += d * d
                            bSamples++
                            frameValid = true
                        }
                    }
                    if (frameValid) {
                        validFrameCount++
                    }
                }
            }

            peaks[bucket] = bPeak
            sumSq[bucket] = bSumSq
            sampleCounts[bucket] = bSamples
            val lastProcessedPts = ptsUs + ((rangeEnd - 1L) * 1_000_000L) / sampleRate
            if (lastProcessedPts > maxCoveredPtsUs) {
                maxCoveredPtsUs = lastProcessedPts
            }
            frameIndex = rangeEnd
        }
    }

    fun toProfile(durationMs: Long): WaveformRawProfile? {
        if (validFrameCount <= 0L) return null
        return WaveformRawProfile(
            durationMs = durationMs.coerceAtLeast(1L),
            peaks = peaks.copyOf(),
            sumSq = sumSq.copyOf(),
            sampleCounts = sampleCounts.copyOf(),
        )
    }

    private fun readNormalizedSample(
        buffer: ByteBuffer,
        offset: Int,
        pcmEncoding: Int,
    ): Float = when (pcmEncoding) {
        AudioFormat.ENCODING_PCM_8BIT -> {
            val unsigned = buffer.get(offset).toInt() and 0xFF
            (unsigned - 128) / 128f
        }
        AudioFormat.ENCODING_PCM_16BIT -> buffer.getShort(offset) / 32_768f
        PCM_24BIT_PACKED -> {
            val b0 = buffer.get(offset).toInt() and 0xFF
            val b1 = buffer.get(offset + 1).toInt() and 0xFF
            val b2 = buffer.get(offset + 2).toInt() // signed high byte
            ((b2 shl 16) or (b1 shl 8) or b0) / 8_388_608f
        }
        PCM_32BIT -> buffer.getInt(offset) / 2_147_483_648f
        AudioFormat.ENCODING_PCM_FLOAT -> buffer.getFloat(offset)
        else -> Float.NaN
    }

    companion object {
        const val CANONICAL_BUCKETS = 1024
        const val DISPLAY_BARS = 256
        const val PCM_24BIT_PACKED = 21
        const val PCM_32BIT = 22
        private const val INV_PCM16_SQ = 1.0 / (32_768.0 * 32_768.0)

        fun bytesPerSample(pcmEncoding: Int): Int = when (pcmEncoding) {
            AudioFormat.ENCODING_PCM_8BIT -> 1
            AudioFormat.ENCODING_PCM_16BIT -> 2
            PCM_24BIT_PACKED -> 3
            PCM_32BIT, AudioFormat.ENCODING_PCM_FLOAT -> 4
            else -> 2
        }
    }
}

internal class WaveformRawProfile(
    val durationMs: Long,
    val peaks: FloatArray,
    val sumSq: DoubleArray,
    val sampleCounts: LongArray,
) {
    val count: Int get() = peaks.size

    /** Exact 1024 -> 256 grouping in groups of 4: peak = max, rms = sqrt(sum(sumSq) / sum(n)). */
    fun toDisplayPeaks(targetBars: Int = WaveformPcmAccumulator.DISPLAY_BARS): FloatArray {
        if (count == WaveformPcmAccumulator.CANONICAL_BUCKETS && targetBars == WaveformPcmAccumulator.DISPLAY_BARS) {
            return FloatArray(WaveformPcmAccumulator.DISPLAY_BARS) { bar ->
                val base = bar * 4
                var p = 0f
                for (i in base until base + 4) {
                    p = max(p, peaks[i])
                }
                p.coerceIn(0f, 1f)
            }
        }
        return FloatArray(targetBars) { bar ->
            val start = (bar.toLong() * count / targetBars).toInt()
            val end = max(start + 1, ((bar + 1L) * count / targetBars).toInt()).coerceAtMost(count)
            var p = 0f
            for (i in start until end) {
                p = max(p, peaks[i])
            }
            p.coerceIn(0f, 1f)
        }
    }

    fun groupRms1024To256(): FloatArray {
        val out = FloatArray(WaveformPcmAccumulator.DISPLAY_BARS)
        for (bar in 0 until WaveformPcmAccumulator.DISPLAY_BARS) {
            val base = bar * 4
            var sq = 0.0
            var n = 0L
            for (i in base until base + 4) {
                sq += sumSq[i]
                n += sampleCounts[i]
            }
            out[bar] = if (n > 0L) sqrt(sq / n.toDouble()).toFloat().coerceIn(0f, 1f) else 0f
        }
        return out
    }
}
