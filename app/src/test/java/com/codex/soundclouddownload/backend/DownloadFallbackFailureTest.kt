package com.gxbriel.soundo.backend

import java.net.SocketException
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadFallbackFailureTest {
    @Test fun preservesMissingFullFormatWhenFallbackIsGeneric() {
        val native = SoundCloudException(SoundCloudError.FormatUnavailable())
        val fallback = SoundCloudException(SoundCloudError.Download("failed"))
        assertSame(native, downloadFallbackFailure(native, fallback))
        assertSame(native, downloadFallbackFailure(native, RuntimeException("failed")))
    }
    @Test fun preservesTransportFailureForBoundedRetry() {
        val native = SocketException("connection reset")
        val fallback = RuntimeException("opaque extractor failure")
        assertSame(native, downloadFallbackFailure(native, fallback))
        assertTrue(native.suppressed.contains(fallback))
    }

    @Test fun doesNotRetryRateLimitOrContentFailure() {
        val native = SocketException("connection reset")
        val limited = RuntimeException("HTTP Error 429")
        val unavailable = RuntimeException("HTTP Error 403")
        assertSame(limited, downloadFallbackFailure(native, limited))
        assertSame(unavailable, downloadFallbackFailure(native, unavailable))
    }
}
