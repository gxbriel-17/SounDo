package com.gxbriel.soundo.backend.hitmo

/** Validates the byte count reported by an HTTP audio response. */
internal object HitmoDownloadResponse {
    fun isComplete(expectedBytes: Long, receivedBytes: Long): Boolean =
        receivedBytes > 0L && (expectedBytes < 0L || receivedBytes == expectedBytes)
}
