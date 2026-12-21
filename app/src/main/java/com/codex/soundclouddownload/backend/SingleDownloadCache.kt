package com.gxbriel.soundo.backend

import java.net.URI

internal object SingleDownloadIdentity {
    fun keys(trackId: String?, vararg urls: String?): Set<String> = buildSet {
        urls.filterNotNull().forEach { value ->
            val uri = runCatching { URI(value) }.getOrNull() ?: return@forEach
            val host = uri.host?.lowercase() ?: return@forEach
            val authority = host + if (uri.port >= 0) ":${uri.port}" else ""
            val path = uri.rawPath.orEmpty().trimEnd('/')
            val query = uri.rawQuery?.let { "?$it" }.orEmpty()
            add("url:$authority$path$query")
            trackId?.trim()?.takeIf(String::isNotEmpty)?.let { add("id:$authority:$it") }
        }
    }

    fun intersects(activeKeys: Set<String>, candidateKeys: Set<String>): Boolean = candidateKeys.any(activeKeys::contains)
}

internal object CompletedSingleDownloadCache {
    const val MAX_ENTRIES = 128

    fun <T> remember(
        current: Map<String, T>,
        keys: Set<String>,
        value: T,
        maxEntries: Int = MAX_ENTRIES,
    ): Map<String, T> {
        if (keys.isEmpty() || maxEntries <= 0) return current
        val updated = LinkedHashMap(current)
        keys.forEach { key ->
            updated.remove(key)
            updated[key] = value
        }
        while (updated.size > maxEntries) updated.remove(updated.keys.first())
        return updated
    }

    fun <T> withoutIdentity(
        current: Map<String, T>,
        identity: String,
        resultIdentity: (T) -> String?,
    ): Map<String, T> = current.filterValues { resultIdentity(it) != identity }
}
