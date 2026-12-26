package com.gxbriel.soundo.pro

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Formats and parses plain-text backups for SounDo PRO recovery keys. */
object ProRecoveryTxtFormatter {
    private const val KEY_PREFIX = "RECOVERY_KEY="
    private const val FORMAT_VERSION_PREFIX = "FORMAT_VERSION="
    private const val LICENSE_TYPE_PREFIX = "LICENSE_TYPE="
    const val MAX_IMPORT_BYTES = 16 * 1024
    private val BASE32_TOKEN_REGEX = Regex("""\b[A-Z2-7]{32,64}\b""")
    private val RECOVERY_KEY_REGEX = Regex("""[A-Z2-7]{32}""")
    private val METADATA_LINE_REGEX = Regex("""[A-Za-z_][A-Za-z0-9_]*=.*""")
    private val ACTIVATED_AT_REGEX = Regex("""\d{4}-\d{2}-\d{2} \d{2}:\d{2} UTC""")

    fun formatRecoveryTxt(recoveryCode: String, activatedAtMs: Long? = null): String {
        val normalized = extractRecoveryCode(recoveryCode)
        val dateLine = activatedAtMs?.takeIf { it > 0L }?.let { ms ->
            val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm 'UTC'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            "ACTIVATED_AT=${fmt.format(Date(ms))}\n"
        }.orEmpty()
        return buildString {
            appendLine("СаунДо PRO — Ключ восстановления")
            appendLine("Разовая покупка (99 ₽). Бессрочная лицензия.")
            appendLine()
            appendLine("${FORMAT_VERSION_PREFIX}1")
            appendLine("${LICENSE_TYPE_PREFIX}PERPETUAL_PRO")
            appendLine("${KEY_PREFIX}$normalized")
            if (dateLine.isNotEmpty()) append(dateLine)
            appendLine()
            appendLine("Сохраните этот файл в безопасном месте.")
            appendLine("Он понадобится для восстановления PRO после переустановки приложения или смены устройства.")
            appendLine("Не передавайте ключ другим людям.")
        }
    }

    /** Reads at most [MAX_IMPORT_BYTES] and rejects malformed UTF-8 or oversized files. */
    fun readRecoveryTxt(input: InputStream): String? {
        val output = ByteArrayOutputStream(4 * 1024)
        val buffer = ByteArray(4 * 1024)
        var totalBytes = 0
        while (true) {
            val allowed = (MAX_IMPORT_BYTES + 1 - totalBytes).coerceAtMost(buffer.size)
            if (allowed <= 0) return null
            val count = input.read(buffer, 0, allowed)
            if (count < 0) break
            if (count == 0) {
                val singleByte = input.read()
                if (singleByte < 0) break
                if (++totalBytes > MAX_IMPORT_BYTES) return null
                output.write(singleByte)
                continue
            }
            totalBytes += count
            if (totalBytes > MAX_IMPORT_BYTES) return null
            output.write(buffer, 0, count)
        }
        return runCatching {
            StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(output.toByteArray()))
                .toString()
        }.getOrNull()
    }

    /** Parses current versioned exports and the legacy TXT format emitted before versioning. */
    fun parseRecoveryTxt(rawInput: String): String? {
        if (rawInput.length > MAX_IMPORT_BYTES) return null
        if (rawInput.toByteArray(StandardCharsets.UTF_8).size > MAX_IMPORT_BYTES) return null
        val lines = rawInput.removePrefix("\uFEFF").lineSequence().map(String::trim).toList()
        val metadata = lines.filter(METADATA_LINE_REGEX::matches)
        val allowedMetadata = setOf("RECOVERY_KEY", "FORMAT_VERSION", "LICENSE_TYPE", "ACTIVATED_AT")
        if (metadata.any { line -> line.substringBefore('=') !in allowedMetadata }) return null

        fun valuesFor(prefix: String): List<String> = lines
            .filter { it.startsWith(prefix) }
            .map { it.removePrefix(prefix) }

        val keyValues = valuesFor(KEY_PREFIX)
        val versions = valuesFor(FORMAT_VERSION_PREFIX)
        val licenseTypes = valuesFor(LICENSE_TYPE_PREFIX)
        val activationTimes = valuesFor("ACTIVATED_AT=")
        if (keyValues.size != 1 || versions.size > 1 || licenseTypes.size > 1 || activationTimes.size > 1) return null
        if (activationTimes.any { !ACTIVATED_AT_REGEX.matches(it) }) return null
        if (versions.isEmpty() != licenseTypes.isEmpty()) return null
        if (versions.isNotEmpty() && (versions.single() != "1" || licenseTypes.single() != "PERPETUAL_PRO")) {
            return null
        }

        val recoveryCode = keyValues.single().uppercase(Locale.ROOT)
        return recoveryCode.takeIf(RECOVERY_KEY_REGEX::matches)
    }

    /** Keeps manual/pasted recovery-code entry tolerant while TXT import stays strict. */
    fun extractRecoveryCode(rawInput: String): String {
        if (rawInput.isBlank()) return ""
        val upper = rawInput.uppercase(Locale.ROOT)
        val prefixed = upper.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.startsWith(KEY_PREFIX) }
            ?.removePrefix(KEY_PREFIX)
            ?.filter { it in "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567" }
            ?.take(64)
        if (!prefixed.isNullOrBlank() && prefixed.length >= 32) {
            return prefixed
        }
        val tokenMatch = BASE32_TOKEN_REGEX.find(upper)?.value
        if (!tokenMatch.isNullOrBlank()) {
            return tokenMatch.take(64)
        }
        return upper.filter { it in "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567" }.take(64)
    }
}
