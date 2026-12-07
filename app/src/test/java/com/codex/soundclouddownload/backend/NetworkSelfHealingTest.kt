package com.gxbriel.soundo.backend

import com.gxbriel.soundo.network.InMemoryRouteProfileStore
import com.gxbriel.soundo.network.NetworkErrorClassifier
import com.gxbriel.soundo.network.NetworkErrorClassifier.ErrorKind
import com.gxbriel.soundo.network.NetworkRetryPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ConnectException
import java.net.SocketTimeoutException
import javax.net.ssl.SSLHandshakeException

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
    fun retryPolicyCapsAttemptsAndPreservesRouteOrder() {
        val routes = listOf("PRIMARY", "BACKUP_1", "BACKUP_2", "BACKUP_3")
        assertEquals(listOf("BACKUP_1", "BACKUP_2"), NetworkRetryPolicy.candidatesAfterFailure(routes, 0, SSLHandshakeException("blocked")))
        assertTrue(NetworkRetryPolicy.candidatesAfterFailure(routes, 2, SocketTimeoutException("timeout")).isEmpty())
        assertNotEquals(routes, NetworkRetryPolicy.candidatesAfterFailure(routes, 0, SSLHandshakeException("blocked")))
    }

    @Test
    fun executeWithRouteRetryPersistsPreferredRoutePerProfileAndRecoversFromPrimaryFailure() = runBlocking {
        val store = InMemoryRouteProfileStore()
        val pool = listOf("PRIMARY", "BACKUP_1", "BACKUP_2")
        val attemptedA = mutableListOf<String>()

        val resultA = NetworkRetryPolicy.executeWithRouteRetry(
            profileId = "wifi_home",
            defaultPool = pool,
            profilePort = store,
            operation = { routeId ->
                attemptedA += routeId
                if (routeId == "PRIMARY") throw SocketTimeoutException("primary timeout")
                "ok_$routeId"
            },
        )

        assertEquals("ok_BACKUP_1", resultA)
        assertEquals(listOf("PRIMARY", "BACKUP_1"), attemptedA)
        assertEquals("BACKUP_1", store.preferredRoute("wifi_home"))
        assertEquals(1, store.failureCount("wifi_home", "PRIMARY"))
        assertEquals(1, store.successCount("wifi_home", "BACKUP_1"))

        // Second request on same profile must start directly with persisted BACKUP_1
        val secondRun = mutableListOf<String>()
        NetworkRetryPolicy.executeWithRouteRetry(
            profileId = "wifi_home",
            defaultPool = pool,
            profilePort = store,
            operation = { routeId ->
                secondRun += routeId
                "ok_$routeId"
            },
        )
        assertEquals(listOf("BACKUP_1"), secondRun)

        // Profile B must stay isolated and still start with PRIMARY
        val attemptedB = mutableListOf<String>()
        NetworkRetryPolicy.executeWithRouteRetry(
            profileId = "lte_mobile",
            defaultPool = pool,
            profilePort = store,
            operation = { routeId ->
                attemptedB += routeId
                "ok_$routeId"
            },
        )
        assertEquals(listOf("PRIMARY"), attemptedB)
        assertEquals("PRIMARY", store.preferredRoute("lte_mobile"))
    }

    @Test
    fun executeWithRouteRetryStopsImmediatelyOnContent429AndUnknownErrors() = runBlocking {
        val store = InMemoryRouteProfileStore()
        val pool = listOf("PRIMARY", "BACKUP_1", "BACKUP_2")

        val nonRetryErrors = listOf(
            RuntimeException("HTTP Error 403: Forbidden"),
            RuntimeException("Unable to download webpage: HTTP Error 404: Not Found"),
            RuntimeException("429 Too Many Requests"),
            IllegalStateException("internal error"),
        )

        for (err in nonRetryErrors) {
            val attempts = mutableListOf<String>()
            var caught: Throwable? = null
            try {
                NetworkRetryPolicy.executeWithRouteRetry(
                    profileId = "p1",
                    defaultPool = pool,
                    profilePort = store,
                    operation = { routeId ->
                        attempts += routeId
                        throw err
                    },
                )
            } catch (t: Throwable) {
                caught = t
            }
            assertEquals(err, caught)
            assertEquals(listOf("PRIMARY"), attempts)
            assertEquals(0, store.failureCount("p1", "PRIMARY"))
        }
    }

    @Test
    fun executeWithRouteRetryCancellationReleasesLeaseAndDoesNotCorruptStats() = runBlocking {
        val store = InMemoryRouteProfileStore()
        val pool = listOf("PRIMARY", "BACKUP_1")
        var leaseClosed = false
        var cancelled = false

        try {
            NetworkRetryPolicy.executeWithRouteRetry(
                profileId = "p_cancel",
                defaultPool = pool,
                profilePort = store,
                acquireLease = { AutoCloseable { leaseClosed = true } },
                operation = { throw CancellationException("user cancelled") },
            )
        } catch (_: CancellationException) {
            cancelled = true
        }

        assertTrue(cancelled)
        assertTrue("Lease must be released on cancellation", leaseClosed)
        assertEquals(0, store.failureCount("p_cancel", "PRIMARY"))
        assertEquals(0, store.successCount("p_cancel", "PRIMARY"))
    }

    @Test
    fun executeWithRouteRetryRespectsTimeBudget() = runBlocking {
        val store = InMemoryRouteProfileStore()
        val pool = listOf("PRIMARY", "BACKUP_1", "BACKUP_2")
        var now = 1_000L
        val attempted = mutableListOf<String>()
        var exhausted = false

        try {
            NetworkRetryPolicy.executeWithRouteRetry(
                profileId = "p_budget",
                defaultPool = pool,
                profilePort = store,
                budgetMs = 5_000L,
                clockMs = { now },
                operation = { routeId ->
                    attempted += routeId
                    now += 6_000L
                    throw SSLHandshakeException("blocked")
                },
            )
        } catch (_: SSLHandshakeException) {
            exhausted = true
        }

        assertTrue(exhausted)
        assertEquals(listOf("PRIMARY"), attempted)
        assertFalse(attempted.contains("BACKUP_1"))
    }
}
