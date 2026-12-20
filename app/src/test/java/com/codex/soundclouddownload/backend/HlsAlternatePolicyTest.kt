package com.gxbriel.soundo.backend

import java.io.IOException
import java.net.SocketTimeoutException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HlsAlternatePolicyTest {
    @Test fun permitsUnsupportedManifestAndTransientFailuresOnly() {
        assertTrue(HlsSegmentRetry.canUseAlternate(HlsUnsupportedManifestException("ENCRYPTED")))
        assertTrue(HlsSegmentRetry.canUseAlternate(SocketTimeoutException()))
        assertFalse(HlsSegmentRetry.canUseAlternate(HlsHttpException(403)))
        assertFalse(HlsSegmentRetry.canUseAlternate(HlsHttpException(429)))
        assertFalse(HlsSegmentRetry.canUseAlternate(IOException("Invalid audio")))
    }
}
