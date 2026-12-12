package com.gxbriel.soundo.backend

/** Pure validation shared by all providers. Metadata must never substitute for inspected audio. */
internal object DownloadIntegrity {
    /** Keep catalog duration as a floor; clamp before narrowing to avoid an overflowing reference. */
    fun expectedDurationSeconds(providerSeconds: Int, catalogMs: Long?): Int {
        val catalogSeconds = ((catalogMs ?: 0L).coerceAtLeast(0L) / 1000L)
            .coerceAtMost(Int.MAX_VALUE.toLong())
        return maxOf(providerSeconds.coerceAtLeast(0), catalogSeconds.toInt())
    }

    fun expectedDurationMs(
        providerSeconds: Int,
        catalogMs: Long? = null,
        resolvedTrackMs: Long? = null,
    ): Long = maxOf(
        expectedDurationSeconds(providerSeconds, catalogMs).toLong() * 1000L,
        resolvedTrackMs?.coerceAtLeast(0L) ?: 0L,
    )

    fun isTooShort(actualMs: Long, expectedMs: Long): Boolean {
        // Without an independent reference duration, an inspected container duration cannot prove completeness.
        if (expectedMs <= 0L) return true
        if (actualMs <= 0L) return true
        // Allow provider rounding, encoder padding and small container discrepancies.
        val tolerance = (expectedMs / 20L).coerceIn(1_000L, 10_000L)
        return actualMs < expectedMs - tolerance
    }

    fun failure(mime: String?, actualMs: Long, expectedMs: Long, bytes: Long): String? = when {
        bytes <= 0L -> "Получен пустой аудиофайл"
        mime?.startsWith("audio/") != true -> "Полученный файл не содержит распознанной аудиодорожки"
        expectedMs <= 0L -> "Не удалось подтвердить полноту трека: сервис не сообщил ожидаемую длительность"
        actualMs <= 0L -> "Не удалось проверить длительность аудиофайла"
        isTooShort(actualMs, expectedMs) -> "Получен неполный трек: ${actualMs / 1000} с вместо ${expectedMs / 1000} с"
        else -> null
    }

    fun canReuse(mime: String?, actualMs: Long, expectedMs: Long, bytes: Long): Boolean {
        if (expectedMs <= 0L || failure(mime, actualMs, expectedMs, bytes) != null) return false
        val tolerance = (expectedMs / 20L).coerceIn(1_000L, 5_000L)
        return kotlin.math.abs(actualMs - expectedMs) <= tolerance
    }

    fun isPreviewFormat(value: String): Boolean =
        value.contains("preview", ignoreCase = true) || value.contains("snip", ignoreCase = true)
}
