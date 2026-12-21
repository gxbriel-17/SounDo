package com.gxbriel.soundo.waveform

internal object WaveformDecodeCoverage {
    fun isComplete(durationUs: Long, frames: Long, sampleRate: Int): Boolean {
        if (durationUs <= 0 || frames <= 0 || sampleRate <= 0) return false
        val decodedUs = frames * 1_000_000L / sampleRate
        // Container duration and decoded samples may differ by encoder padding.
        val toleranceUs = maxOf(50_000L, minOf(1_000_000L, durationUs / 50))
        return decodedUs >= durationUs - toleranceUs
    }
}
