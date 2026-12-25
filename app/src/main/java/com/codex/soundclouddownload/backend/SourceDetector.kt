package com.gxbriel.soundo.backend

import java.net.URI

enum class SupportedSource {
    SOUNDCLOUD,
    RUTUBE,
    HITMO,
    MUZOFOND,
    LMUSIC,
    ZVYKI,
    UNSUPPORTED
}

object SourceDetector {
    private const val TAG = "SourceDetector"

    fun detect(input: String): SupportedSource {
        val trimmed = input.trim()
        if (trimmed.isBlank()) {
            AppLogger.i(TAG, "SOURCE_DETECT source=UNSUPPORTED input=\"$trimmed\" reason=blank")
            return SupportedSource.UNSUPPORTED
        }

        // Handle SoundCloud search syntax
        if (trimmed.startsWith("scsearch:", ignoreCase = true)) {
            AppLogger.i(TAG, "SOURCE_DETECT source=MUSIC_SERVICE input=\"$trimmed\" type=scsearch")
            return SupportedSource.SOUNDCLOUD
        }

        val host = extractHost(trimmed)
        if (host == null) {
            AppLogger.i(TAG, "SOURCE_DETECT source=UNSUPPORTED host=null input=\"$trimmed\"")
            return SupportedSource.UNSUPPORTED
        }

        val source = when {
            isRutubeHost(host) -> SupportedSource.RUTUBE
            isHitmoHost(host) -> SupportedSource.HITMO
            isMuzofondHost(host) -> SupportedSource.MUZOFOND
            isLmusicHost(host) -> SupportedSource.LMUSIC
            isZvykiHost(host) -> SupportedSource.ZVYKI
            isSoundCloudHost(host) -> SupportedSource.SOUNDCLOUD
            else -> SupportedSource.UNSUPPORTED
        }

        AppLogger.i(TAG, "SOURCE_DETECT source=$source host=$host input=\"$trimmed\"")
        return source
    }

    private fun extractHost(input: String): String? {
        val urlString = when {
            input.startsWith("http://", ignoreCase = true) || input.startsWith("https://", ignoreCase = true) -> input
            input.contains("://") -> input
            else -> "https://$input"
        }
        return runCatching {
            val uri = URI(urlString)
            uri.host?.lowercase()
        }.getOrNull() ?: runCatching {
            val withoutScheme = urlString.substringAfter("://").substringBefore("/").substringBefore("?").substringBefore("#")
            withoutScheme.substringBefore(":").lowercase().takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    private fun isRutubeHost(host: String): Boolean {
        return host == "rutube.ru" ||
                host.endsWith(".rutube.ru") ||
                host == "rutube.video" ||
                host.endsWith(".rutube.video")
    }

    private fun isHitmoHost(host: String): Boolean {
        return host == "hitmoz.com" ||
                host.endsWith(".hitmoz.com") ||
                host == "hitmoz.org" ||
                host.endsWith(".hitmoz.org") ||
                host == "hitmo.me" ||
                host.endsWith(".hitmo.me") ||
                host == "hitmcdn.com" ||
                host.endsWith(".hitmcdn.com")
    }

    private fun isMuzofondHost(host: String): Boolean {
        return host == "muzofond.fm" || host.endsWith(".muzofond.fm")
    }

    private fun isLmusicHost(host: String): Boolean {
        return host == "lmusic.kz" || host.endsWith(".lmusic.kz")
    }

    private fun isZvykiHost(host: String): Boolean {
        return host == "zvyki.com" || host.endsWith(".zvyki.com")
    }

    private fun isSoundCloudHost(host: String): Boolean {
        return host == "soundcloud.com" ||
                host.endsWith(".soundcloud.com") ||
                host == "snd.sc" ||
                host.endsWith(".snd.sc")
    }
}
