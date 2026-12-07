package com.gxbriel.soundo.search

import com.gxbriel.soundo.network.NetworkErrorClassifier
import com.gxbriel.soundo.network.NetworkErrorClassifier.ErrorKind.NETWORK_ROUTE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException

class SoundCloudSearchFallbackTest {
    @Test
    fun apiAndYtDlpTransportFailuresPropagateAsRouteFailure() {
        val apiError = SocketTimeoutException("API timeout")
        val ytDlpError = SocketTimeoutException("yt-dlp timeout")

        val thrown = try {
            SoundCloudSearchEngine.resolveYtDlpFallback<List<String>>(apiError, Result.failure(ytDlpError))
            throw AssertionError("Expected both failed transports to propagate")
        } catch (error: Throwable) {
            error
        }

        assertEquals(NETWORK_ROUTE, NetworkErrorClassifier.classify(thrown))
        assertEquals("API timeout", thrown.message)
    }

    @Test
    fun successfulEmptyYtDlpResponseRemainsAValidEmptySearch() {
        val results = SoundCloudSearchEngine.resolveYtDlpFallback(
            SocketTimeoutException("API timeout"),
            Result.success(emptyList<String>()),
        )

        assertTrue(results.isEmpty())
    }

    @Test
    fun networkFailureIsNotHiddenByUnknownYtDlpFailure() {
        val thrown = try {
            SoundCloudSearchEngine.resolveYtDlpFallback(
                SocketTimeoutException("API timeout"),
                Result.failure<List<String>>(IllegalStateException("unexpected parser state")),
            )
            throw AssertionError("Expected failed attempts to propagate")
        } catch (error: Throwable) {
            error
        }

        assertEquals(NETWORK_ROUTE, NetworkErrorClassifier.classify(thrown))
    }
}
