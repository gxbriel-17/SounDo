package com.gxbriel.soundo.pro

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Formats and parses plain-text (.txt) backup files for SounDo PRO recovery keys.
 * Keeps user-facing instructions clear while allowing reliable extraction even if
 * the entire TXT file content is pasted into the restore field.
 */
object ProRecoveryTxtFormatter {
    private const val KEY_PREFIX = "RECOVERY_KEY="
    private val BASE32_TOKEN_REGEX = Regex("""\b[A-Z2-7]{32,64}\b""")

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
            appendLine("${KEY_PREFIX}$normalized")
            if (dateLine.isNotEmpty()) append(dateLine)
            appendLine()
            appendLine("Сохраните этот файл в безопасном месте.")
            appendLine("Он понадобится для восстановления PRO после переустановки приложения или смены устройства.")
            appendLine("Не передавайте ключ другим людям.")
        }
    }

    fun extractRecoveryCode(rawInput: String): String {
        if (rawInput.isBlank()) return ""
        val upper = rawInput.uppercase()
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
