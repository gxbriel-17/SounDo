package com.gxbriel.soundo.backend

import java.io.File
import java.net.URI
import java.security.MessageDigest

/** Redacted, stable values for local download diagnostics. Never returns URL paths or credentials. */
internal object DownloadDiagnostics {
    private val labelPattern = Regex("[^A-Za-z0-9._-]+")
    private val hostPattern = Regex("[a-z0-9.-]{1,253}")
    private val httpStatusPattern = Regex("\\bHTTP(?:\\s+Error)?(?:/\\d+(?:\\.\\d+)?)?\\s+(\\d{3})\\b", RegexOption.IGNORE_CASE)

    fun safeHost(value: String?): String {
        if (value.isNullOrBlank()) return "unknown"
        val host = runCatching { URI(value.trim()).host }.getOrNull()?.lowercase() ?: return "unknown"
        return host.takeIf { hostPattern.matches(it) && !it.startsWith('.') && !it.endsWith('.') } ?: "unknown"
    }

    fun safeLabel(value: String?, fallback: String = "unknown"): String {
        val raw = value.orEmpty()
        if (raw.contains("://") || raw.contains('?') || raw.contains('@') || raw.any(Char::isISOControl)) return fallback
        return raw.take(80).replace(labelPattern, "_").trim('_').ifBlank { fallback }
    }

    fun httpStatuses(value: String?): List<Int> = httpStatusPattern.findAll(value.orEmpty())
        .mapNotNull { it.groupValues.getOrNull(1)?.toIntOrNull()?.takeIf { status -> status in 100..599 } }
        .distinct()
        .take(5)
        .toList()

    fun httpStatuses(error: Throwable): List<Int> = generateSequence(error) { it.cause }
        .flatMap { httpStatuses(it.message).asSequence() }
        .distinct()
        .take(5)
        .toList()

    fun failureSummary(error: Throwable): String {
        val statuses = httpStatuses(error)
        return buildString {
            append(error.javaClass.simpleName.ifBlank { "UnknownError" })
            if (error is SoundCloudException) append(" category=${error.error.javaClass.simpleName}")
            if (statuses.isNotEmpty()) append(" httpStatuses=${statuses.joinToString(",")}")
        }
    }

    fun sha256(file: File): String? = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        digest.digest().joinToString(separator = "") { byte -> "%02x".format(byte.toInt() and 0xff) }
    }.getOrNull()
}
