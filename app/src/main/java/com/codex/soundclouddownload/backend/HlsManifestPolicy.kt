package com.gxbriel.soundo.backend

/** Classifies unsupported manifests without exposing signed segment URLs. */
internal object HlsManifestPolicy {
    fun unsupportedReason(content: String): String? {
        val lines = content.lineSequence().map { it.trim() }.toList()
        if (lines.firstOrNull { it.isNotEmpty() } != "#EXTM3U") return "HEADER"
        if ("#EXT-X-ENDLIST" !in lines) return "INCOMPLETE"
        if (lines.any { it.startsWith("#EXT-X-STREAM-INF") }) return "MASTER"
        if (lines.any { it.startsWith("#EXT-X-BYTERANGE") }) return "BYTE_RANGE"
        val keys = lines.filter { it.startsWith("#EXT-X-KEY:") }
        val encrypted = keys.map { line -> line.substringAfter(':').split(',').map { it.trim() } }
            .filter { "METHOD=NONE" !in it }
        var identityAes = false
        if (encrypted.isNotEmpty()) {
            identityAes = encrypted.all { fields ->
                "METHOD=AES-128" in fields && fields.none {
                    it.startsWith("KEYFORMAT=") && it != "KEYFORMAT=\"identity\""
                }
            }
            if (!identityAes) return "ENCRYPTED"
        }
        if (lines.any { it.startsWith("#EXT-X-DISCONTINUITY") }) return "DISCONTINUITY"
        if (lines.any { it.startsWith("#EXT-X-MAP:") && it.contains("BYTERANGE", true) }) return "MAP_RANGE"
        if (lines.count { it.startsWith("#EXT-X-MAP:") } > 1) return "MULTIPLE_MAPS"
        return if (identityAes) "AES128_IDENTITY" else null
    }
}
