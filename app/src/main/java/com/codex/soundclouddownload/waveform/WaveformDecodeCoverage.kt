package com.gxbriel.soundo.waveform

internal object WaveformDecodeCoverage {
    fun toleranceUs(durationUs: Long): Long =
        minOf(durationUs / 10, maxOf(50_000L, minOf(1_000_000L, durationUs / 50)))

    fun isComplete(durationUs: Long, frames: Long, sampleRate: Int): Boolean {
        if (durationUs <= 0 || frames <= 0 || sampleRate <= 0) return false
        val decodedUs = frames * 1_000_000L / sampleRate
        // Container duration and decoded samples may differ by encoder padding.
        return decodedUs >= durationUs - toleranceUs(durationUs)
    }
}
