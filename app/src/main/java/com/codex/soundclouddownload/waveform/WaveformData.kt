package com.gxbriel.soundo.waveform

import org.json.JSONObject
import kotlin.math.max

/** Platform independent parser and max-preserving peak resampler. */
internal object WaveformData {
    const val MAX_JSON_BYTES = 512 * 1024
    const val DEFAULT_PEAK_COUNT = 144
    private const val MAX_SOURCE_SAMPLES = 32_768

    fun parse(json: String, targetCount: Int = DEFAULT_PEAK_COUNT): FloatArray? {
        if (json.toByteArray(Charsets.UTF_8).size > MAX_JSON_BYTES || targetCount !in 24..256) return null
        return try {
            val root = JSONObject(json)
            val samples = root.optJSONArray("samples") ?: return null
            val height = root.optDouble("height", 1.0).toFloat()
            if (!height.isFinite() || height <= 0f || samples.length() !in 1..MAX_SOURCE_SAMPLES) return null

            val source = FloatArray(samples.length())
            for (index in 0 until samples.length()) {
                val value = samples.optDouble(index, Double.NaN).toFloat()
                if (!value.isFinite() || value < 0f) return null
                source[index] = (value / height).coerceIn(0f, 1f)
            }
            resampleMax(source, targetCount)
        } catch (_: Exception) {
            null
        }
    }

    fun resampleMax(source: FloatArray, targetCount: Int): FloatArray? {
        if (source.isEmpty() || targetCount !in 24..256 || source.size > MAX_SOURCE_SAMPLES) return null
        return FloatArray(targetCount) { bucket ->
            val start = (bucket.toLong() * source.size / targetCount).toInt()
            val end = max(start + 1, ((bucket + 1L) * source.size / targetCount).toInt()).coerceAtMost(source.size)
            var peak = 0f
            for (i in start until end) {
                val value = source[i]
                if (!value.isFinite() || value < 0f) return null
                peak = max(peak, value)
            }
            peak.coerceIn(0f, 1f)
        }
    }
}
