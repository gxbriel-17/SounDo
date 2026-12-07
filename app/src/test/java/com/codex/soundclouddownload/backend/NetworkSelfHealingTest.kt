package com.gxbriel.soundo.backend

import com.gxbriel.soundo.network.NetworkErrorClassifier
import com.gxbriel.soundo.network.NetworkErrorClassifier.ErrorKind
import com.gxbriel.soundo.network.NetworkRetryPolicy
import com.gxbriel.soundo.network.preserveCancellation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.net.ConnectException
import java.net.SocketTimeoutException
import javax.net.ssl.SSLHandshakeException
import kotlinx.coroutines.CancellationException

class NetworkSelfHealingTest {

    @Test
    fun transientNetworkErrorsClassifyAsRetryableRouteFailures() {
        assertEquals(ErrorKind.NETWORK_ROUTE, NetworkErrorClassifier.classify(SocketTimeoutException("timeout")))
        assertEquals(ErrorKind.NETWORK_ROUTE, NetworkErrorClassifier.classify(SSLHandshakeException("handshake failed")))
        assertEquals(ErrorKind.PROXY_LOCAL, NetworkErrorClassifier.classify(ConnectException("Failed to connect to 127.0.0.1:1080")))
    }

    @Test
    fun contentRateLimitAndUnknownErrorsDoNotTriggerRouteFallback() {
        assertEquals(ErrorKind.CONTENT_ERROR, NetworkErrorClassifier.classify(RuntimeException("HTTP Error 404: Not Found")))
        assertEquals(ErrorKind.CONTENT_ERROR, NetworkErrorClassifier.classify(RuntimeException("Unable to download webpage: HTTP Error 404: Not Found")))
        assertEquals(ErrorKind.CONTENT_ERROR, NetworkErrorClassifier.classify(RuntimeException("HTTP Error 403: Forbidden")))
        assertEquals(ErrorKind.CONTENT_ERROR, NetworkErrorClassifier.classify(RuntimeException("This track is private")))
        assertEquals(ErrorKind.CONTENT_ERROR, NetworkErrorClassifier.classify(RuntimeException("Geo restriction")))
        assertEquals(ErrorKind.RATE_LIMIT, NetworkErrorClassifier.classify(RuntimeException("429 Too Many Requests")))
        assertEquals(ErrorKind.UNKNOWN, NetworkErrorClassifier.classify(IllegalStateException("unexpected internal state")))
        assertEquals(ErrorKind.CANCELLATION, NetworkErrorClassifier.classify(CancellationException("cancelled")))
    }

    @Test
    fun productionPolicyFallsBackOnlyForTransportFailures() {
        val routes = listOf("PRIMARY", "BACKUP_1", "BACKUP_2")
        assertEquals(listOf("BACKUP_1", "BACKUP_2"), NetworkRetryPolicy.candidatesAfterFailure(routes, 0, SocketTimeoutException("primary timed out")))
        assertTrue(NetworkRetryPolicy.candidatesAfterFailure(routes, 0, RuntimeException("wrapped HTTP 404 not found")).isEmpty())
        assertTrue(NetworkRetryPolicy.candidatesAfterFailure(routes, 0, RuntimeException("429 Too Many Requests")).isEmpty())
        assertTrue(NetworkRetryPolicy.candidatesAfterFailure(routes, 0, IllegalStateException("bug")).isEmpty())
    }

    @Test
    fun cancellationDoesNotAdvanceRetryPolicyOrRecordFailure() {
        assertTrue(NetworkRetryPolicy.candidatesAfterFailure(listOf("A", "B"), 0, CancellationException()).isEmpty())
    }

    @Test
    fun resultWrappersRethrowCancellationAndInterruption() {
        val cancelled = CancellationException("cancelled while starting proxy")
        try {
            Result.failure<Unit>(cancelled).preserveCancellation()
            fail("Cancellation must escape Result wrappers")
        } catch (actual: CancellationException) {
            assertSame(cancelled, actual)
        }

        val interrupted = InterruptedException("interrupted while starting proxy")
        try {
            Result.failure<Unit>(interrupted).preserveCancellation()
            fail("Interruption must escape Result wrappers")
        } catch (actual: InterruptedException) {
            assertSame(interrupted, actual)
        }

        val ordinaryFailure = IllegalStateException("engine failed")
        assertSame(ordinaryFailure, Result.failure<Unit>(ordinaryFailure).preserveCancellation().exceptionOrNull())
    }

    @Test
    fun retryPolicyCapsAttemptsAndPreservesRouteOrder() {
        val routes = listOf("PRIMARY", "BACKUP_1", "BACKUP_2", "BACKUP_3")
        assertEquals(listOf("BACKUP_1", "BACKUP_2"), NetworkRetryPolicy.candidatesAfterFailure(routes, 0, SSLHandshakeException("blocked")))
        assertTrue(NetworkRetryPolicy.candidatesAfterFailure(routes, 2, SocketTimeoutException("timeout")).isEmpty())
        assertNotEquals(routes, NetworkRetryPolicy.candidatesAfterFailure(routes, 0, SSLHandshakeException("blocked")))
    }
}
