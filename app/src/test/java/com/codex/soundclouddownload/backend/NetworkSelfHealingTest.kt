package com.gxbriel.soundo.backend

import com.gxbriel.soundo.network.NetworkErrorClassifier
import com.gxbriel.soundo.network.NetworkErrorClassifier.ErrorKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
    fun contentAndPermissionErrorsDoNotTriggerRouteFallback() {
        assertEquals(ErrorKind.CONTENT_ERROR, NetworkErrorClassifier.classify(RuntimeException("HTTP Error 404: Not Found")))
        assertEquals(ErrorKind.CONTENT_ERROR, NetworkErrorClassifier.classify(RuntimeException("HTTP Error 403: Forbidden")))
        assertEquals(ErrorKind.CONTENT_ERROR, NetworkErrorClassifier.classify(RuntimeException("This track is private")))
        assertEquals(ErrorKind.CONTENT_ERROR, NetworkErrorClassifier.classify(RuntimeException("Geo restriction")))
    }

    @Test
    fun simulatedPrimaryFailureFallsBackToBackupRoute() {
        val routes = listOf("PRIMARY", "BACKUP_1", "BACKUP_2")
        var attempts = 0
        var succeededRoute: String? = null

        for (route in routes) {
            attempts++
            if (route == "PRIMARY") {
                val err = SocketTimeoutException("primary timed out")
                if (NetworkErrorClassifier.classify(err) == ErrorKind.CONTENT_ERROR) break
                continue
            }
            succeededRoute = route
            break
        }

        assertEquals("BACKUP_1", succeededRoute)
        assertEquals(2, attempts)
    }

    @Test
    fun simulatedExhaustionStopsAfterBoundedAttempts() {
        val routes = listOf("PRIMARY", "BACKUP_1", "BACKUP_2")
        var attempts = 0
        var succeededRoute: String? = null

        for (route in routes) {
            attempts++
            val err = SSLHandshakeException("blocked")
            if (NetworkErrorClassifier.classify(err) == ErrorKind.CONTENT_ERROR) break
        }

        assertEquals(null, succeededRoute)
        assertEquals(3, attempts)
        assertNotEquals(0, attempts)
    }
}
