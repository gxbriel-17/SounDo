package com.gxbriel.soundo.waveform

internal object WaveformDecodeCoverage {
    fun toleranceUs(durationUs: Long): Long =
        minOf(durationUs / 10, maxOf(50_000L, minOf(1_000_000L, durationUs / 50)))

    fun isComplete(durationUs: Long, frames: Long, sampleRate: Int): Boolean {
        if (durationUs <= 0 || frames <= 0 || sampleRate <= 0) return false
        val decodedUs = frames * 1_000_000L / sampleRate
        // Container duration and decoded samples may differ by encoder padding.
        val tolerance = toleranceUs(durationUs)
        return decodedUs in (durationUs - tolerance)..(durationUs + tolerance)
    }
}

/** Container metadata can describe only the first fragment of an audio stream. */
internal fun waveformDecodeDurationUs(reportedUs: Long, lastSampleUs: Long): Long {
    if (lastSampleUs <= 0 || lastSampleUs <= reportedUs + WaveformDecodeCoverage.toleranceUs(reportedUs)) {
        return reportedUs
    }
    // The final sample timestamp denotes its start. Coverage tolerance accounts
    // for the final frame's duration.
    return lastSampleUs
}
