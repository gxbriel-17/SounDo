package com.gxbriel.soundo.backend

/** Classifies unsupported manifests without exposing signed segment URLs. */
internal object HlsManifestPolicy {
    fun unsupportedReason(content: String): String? {
        val lines = content.lineSequence().map { it.trim() }.toList()
        if (lines.firstOrNull { it.isNotEmpty() } != "#EXTM3U") return "HEADER"
        if ("#EXT-X-ENDLIST" !in lines) return "INCOMPLETE"
        if (lines.any { it.startsWith("#EXT-X-STREAM-INF") }) return "MASTER"
        if (lines.any { it.startsWith("#EXT-X-BYTERANGE") }) return "BYTE_RANGE"
        if (lines.any { it.startsWith("#EXT-X-KEY:") &&
            !it.substringAfter(':').split(',').any { field -> field.trim() == "METHOD=NONE" } }) return "ENCRYPTED"
        if (lines.any { it.startsWith("#EXT-X-DISCONTINUITY") }) return "DISCONTINUITY"
        if (lines.any { it.startsWith("#EXT-X-MAP:") && it.contains("BYTERANGE", true) }) return "MAP_RANGE"
        if (lines.count { it.startsWith("#EXT-X-MAP:") } > 1) return "MULTIPLE_MAPS"
        return null
    }
}
