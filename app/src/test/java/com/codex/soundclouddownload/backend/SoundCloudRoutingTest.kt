package com.gxbriel.soundo.backend

import com.gxbriel.soundo.network.DiagnosticReportExporter
import com.gxbriel.soundo.network.NetworkErrorClassifier
import com.gxbriel.soundo.network.NetworkFingerprint
import com.gxbriel.soundo.network.RouteLease
import com.gxbriel.soundo.network.SniSubstitutionProvider
import com.gxbriel.soundo.network.SoundCloudCapability
import com.gxbriel.soundo.network.StrategyCalibrationResult
import com.gxbriel.soundo.network.StrategyValidationRecord
import com.gxbriel.soundo.network.StrategyValidationState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ConnectException
import java.net.SocketTimeoutException
import javax.net.ssl.SSLHandshakeException

class SoundCloudRoutingTest {

    @Test
    fun trackLinkWithPlaylistContextNormalizesToTrackUrl() {
        val input = "https://soundcloud.com/milisa-jacobs/tell-me-what-you-think?in=milisa-jacobs/sets/sun-colored-eyes-mabisyo"
        assertEquals(
            "https://soundcloud.com/milisa-jacobs/tell-me-what-you-think",
            SoundCloudUrlNormalizer.normalize(input),
        )
    }

    @Test
    fun testPoolIntegrityAndDeduplication() {
        val pool = SoundCloudStrategyRegistry.SOUND_CLOUD_STRATEGY_POOL
        assertEquals("Pool must contain exactly 69 strategies (9 local + 60 ByeByeDPI)", 69, pool.size)

        // All IDs must be unique
        val ids = pool.map { it.id }
        assertEquals("Strategy IDs must be unique", 69, ids.distinct().size)

        // Verify legacy ID compatibility BYEDPI_SC_01..69
        for (i in 1..69) {
            val legacyId = String.format("BYEDPI_SC_%02d", i)
            val strat = SoundCloudStrategyRegistry.getById(legacyId)
            assertNotNull("Registry must resolve $legacyId", strat)
        }

        // All fingerprints must be unique and non-empty
        val fingerprints = pool.map { it.fingerprint }
        assertEquals("Fingerprints must be unique", 69, fingerprints.distinct().size)
        for (fp in fingerprints) {
            assertTrue("Fingerprint must be non-blank", fp.isNotBlank())
            assertEquals("Fingerprint should be 16 hex chars", 16, fp.length)
        }
    }

    @Test
    fun testSniSubstitutionIntegrity() {
        // Provider basic check
        val rawArgs = listOf("-n", "{sni}", "-Qr", "-f-204")
        assertTrue(SniSubstitutionProvider.hasSniPlaceholder(rawArgs))

        val substituted = SniSubstitutionProvider.substitute(rawArgs)
        assertFalse(SniSubstitutionProvider.hasSniPlaceholder(substituted))
        assertEquals(listOf("-n", "????.google.com", "-Qr", "-f-204"), substituted)

        // Verify that NO strategy in the 69-strategy pool retains literal {sni}
        val pool = SoundCloudStrategyRegistry.SOUND_CLOUD_STRATEGY_POOL
        for (strategy in pool) {
            assertFalse(
                "Strategy ${strategy.id} must NOT contain literal {sni}",
                SniSubstitutionProvider.hasSniPlaceholder(strategy.cliArgs)
            )
        }

        // Exactly 17 ByeByeDPI strategies required SNI substitution (15 SNI-only + 2 SNI & -S)
        val sniStrategies = pool.filter { it.requiresSni }
        assertEquals("Exactly 17 strategies in pool required SNI substitution", 17, sniStrategies.size)
        for (s in sniStrategies) {
            assertTrue(
                "Strategy ${s.id} with requiresSni must have SNI compat status",
                s.compatStatus == CompatStatus.SNI_SUBSTITUTED || s.compatStatus == CompatStatus.SNI_AND_MD5SIG_DEGRADED
            )
        }
    }

    @Test
    fun testMd5SigDegradedClassification() {
        val pool = SoundCloudStrategyRegistry.SOUND_CLOUD_STRATEGY_POOL

        // Strategies containing -S must be marked as degraded because TCP MD5 signature is not operational on Android
        val degradedStrategies = pool.filter {
            it.compatStatus == CompatStatus.MD5SIG_ANDROID_DEGRADED || it.compatStatus == CompatStatus.SNI_AND_MD5SIG_DEGRADED
        }

        // From our programmatic audit: 5 only -S + 2 both = 7 total
        assertEquals("Exactly 7 strategies in pool must be marked as MD5SIG degraded", 7, degradedStrategies.size)
        for (s in degradedStrategies) {
            assertTrue(
                "Strategy ${s.id} marked as degraded must actually contain -S flag",
                s.cliArgs.any { it == "-S" || it == "--md5sig" }
            )
        }

        // Clean local strategies 1..9 must not be degraded
        for (i in 1..9) {
            val local = SoundCloudStrategyRegistry.getById(String.format("BYEDPI_SC_%02d", i))
            assertNotNull(local)
            assertEquals("Local strategy must have CompatStatus.FULL", CompatStatus.FULL, local!!.compatStatus)
            assertEquals("Local strategy must have StrategySource.LOCAL", StrategySource.LOCAL, local.source)
        }
    }

    @Test
    fun testFingerprintLookup() {
        val sc01 = SoundCloudStrategyRegistry.getById("BYEDPI_SC_01")
        assertNotNull(sc01)
        val byFp = SoundCloudStrategyRegistry.getByFingerprint(sc01!!.fingerprint)
        assertNotNull(byFp)
        assertEquals(sc01.id, byFp!!.id)
    }

    @Test
    fun testNetworkErrorClassifierTransportFailures() {
        // Handshake exception -> NETWORK_ROUTE (trigger fallback)
        val sslEx = SSLHandshakeException("SSLV3_ALERT_HANDSHAKE_FAILURE: handshake error")
        assertTrue(NetworkErrorClassifier.isNetworkRouteFailure(sslEx))
        assertFalse(NetworkErrorClassifier.isContentError(sslEx))
        assertEquals(NetworkErrorClassifier.ErrorKind.NETWORK_ROUTE, NetworkErrorClassifier.classify(sslEx))

        // Timeout -> NETWORK_ROUTE
        val timeoutEx = SocketTimeoutException("connect timed out")
        assertTrue(NetworkErrorClassifier.isNetworkRouteFailure(timeoutEx))
        assertFalse(NetworkErrorClassifier.isContentError(timeoutEx))

        // ConnectException to remote -> NETWORK_ROUTE
        val connectEx = ConnectException("Connection refused by peer")
        assertTrue(NetworkErrorClassifier.isNetworkRouteFailure(connectEx))
        assertFalse(NetworkErrorClassifier.isContentError(connectEx))
    }

    @Test
    fun testYtDlpSslAndClientIdClassification() {
        // Real-world error from device when DPI blocks soundcloud.com
        val sslv3Ex = RuntimeException("ERROR: Unable to download webpage: <urlopen error [SSL: SSLV3_ALERT_HANDSHAKE_FAILURE] sslv3 alert handshake failure (_ssl.c:1129)>")
        assertEquals(NetworkErrorClassifier.ErrorKind.NETWORK_ROUTE, NetworkErrorClassifier.classify(sslv3Ex))
        assertTrue(NetworkErrorClassifier.isNetworkRouteFailure(sslv3Ex))
        assertFalse(NetworkErrorClassifier.isContentError(sslv3Ex))

        // yt-dlp client_id extraction error with SSL failure is classified as NETWORK_ROUTE
        val clientIdEx = RuntimeException("ERROR: [SoundCloud] Unable to extract client_id: <urlopen error [SSL: SSLV3_ALERT_HANDSHAKE_FAILURE]>")
        assertEquals(NetworkErrorClassifier.ErrorKind.NETWORK_ROUTE, NetworkErrorClassifier.classify(clientIdEx))
        assertTrue(NetworkErrorClassifier.isNetworkRouteFailure(clientIdEx))
        assertFalse(NetworkErrorClassifier.isContentError(clientIdEx))
    }

    @Test
    fun testNetworkErrorClassifierContentErrors() {
        // 404 Not Found -> CONTENT_ERROR (DO NOT trigger fallback)
        val notFoundEx = RuntimeException("HTTP Error 404: Track Not Found")
        assertTrue(NetworkErrorClassifier.isContentError(notFoundEx))
        assertFalse(NetworkErrorClassifier.isNetworkRouteFailure(notFoundEx))
        assertEquals(NetworkErrorClassifier.ErrorKind.CONTENT_ERROR, NetworkErrorClassifier.classify(notFoundEx))

        // 403 Forbidden -> CONTENT_ERROR
        val forbiddenEx = RuntimeException("HTTP Error 403: Forbidden - track is private")
        assertTrue(NetworkErrorClassifier.isContentError(forbiddenEx))
        assertFalse(NetworkErrorClassifier.isNetworkRouteFailure(forbiddenEx))

        // 429 Rate limit -> CONTENT_ERROR
        val rateLimitEx = RuntimeException("429 Too Many Requests")
        assertTrue(NetworkErrorClassifier.isContentError(rateLimitEx))
        assertFalse(NetworkErrorClassifier.isNetworkRouteFailure(rateLimitEx))
    }

    @Test
    fun testTieredOrderingCleanBeforeDegraded() {
        val pool = SoundCloudStrategyRegistry.SOUND_CLOUD_STRATEGY_POOL

        // Find the index of the first degraded -S strategy in the pool
        val firstDegradedIndex = pool.indexOfFirst {
            it.compatStatus == CompatStatus.MD5SIG_ANDROID_DEGRADED || it.compatStatus == CompatStatus.SNI_AND_MD5SIG_DEGRADED
        }
        assertTrue("There must be degraded strategies in pool", firstDegradedIndex >= 0)

        // Local strategies 1..9 are at indices 0..8 and are all clean
        for (i in 0..8) {
            assertEquals(CompatStatus.FULL, pool[i].compatStatus)
        }
    }

    @Test
    fun testFingerprintStability() {
        // Strategy fingerprint must remain identical across repeated calls
        val sc01 = SoundCloudStrategyRegistry.getById("BYEDPI_SC_01")!!
        val sc10 = SoundCloudStrategyRegistry.getById("BYEDPI_SC_10")!!
        val sc14 = SoundCloudStrategyRegistry.getById("BYEDPI_SC_14")!!

        assertEquals("e66057db55c2cf66", sc01.fingerprint)
        assertEquals("629b068423fc4509", sc10.fingerprint)
        assertEquals("ef7f077fee6d16c7", sc14.fingerprint)
    }

    @Test
    fun testNetworkFingerprintPrivacyAndFallback() {
        val fb = NetworkFingerprint.fallbackForTransport("wifi")
        assertTrue("Fallback profile ID must start with FB_", fb.profileId.startsWith("FB_"))
        assertEquals("wifi", fb.transport)
        assertFalse(fb.isVpn)
        assertTrue(fb.dnsList.isEmpty())

        val vpnFb = NetworkFingerprint.fallbackForTransport("vpn")
        assertTrue(vpnFb.isVpn)
    }

    @Test
    fun testStrategyValidationRecordScoring() {
        val recordA = StrategyValidationRecord(
            strategyId = "BYEDPI_SC_37",
            strategyFingerprint = "ff8be4b1eed714af",
            successCount = 12,
            networkFailureCount = 1,
            consecutiveFailures = 0,
            lastSuccessAt = System.currentTimeMillis(),
            avgRealOperationLatencyMs = 1200L,
            validatedCapabilities = setOf(SoundCloudCapability.METADATA, SoundCloudCapability.SEARCH),
            state = StrategyValidationState.VALIDATED,
        )

        val recordB = StrategyValidationRecord(
            strategyId = "BYEDPI_SC_12",
            strategyFingerprint = "bf30b58a9bd722ad",
            successCount = 2,
            networkFailureCount = 1,
            consecutiveFailures = 0,
            lastSuccessAt = System.currentTimeMillis() - (48 * 3600 * 1000L),
            avgRealOperationLatencyMs = 2500L,
            validatedCapabilities = setOf(SoundCloudCapability.METADATA),
            state = StrategyValidationState.VALIDATED,
        )

        val scoreA = recordA.computeScore()
        val scoreB = recordB.computeScore()

        assertTrue("Record A (12 successes, recent) must score higher than Record B", scoreA > scoreB)

        // Capability bonus check
        val searchScoreA = recordA.computeScore(SoundCloudCapability.SEARCH)
        val searchScoreB = recordB.computeScore(SoundCloudCapability.SEARCH)
        assertTrue("Record A with confirmed SEARCH capability must have higher SEARCH score", searchScoreA > searchScoreB)
    }

    @Test
    fun testLatencyExcludedFromRankingAndScoring() {
        // High latency strategy with 10 successes and 100% success rate
        val highLatencyProven = StrategyValidationRecord(
            strategyId = "BYEDPI_SC_10",
            strategyFingerprint = "629b068423fc4509",
            successCount = 10,
            networkFailureCount = 0,
            consecutiveFailures = 0,
            lastSuccessAt = System.currentTimeMillis(),
            avgRealOperationLatencyMs = 9999L,
            avgProbeLatencyMs = 8888L,
            lastCompatibilityScore = 90,
            validatedCapabilities = setOf(SoundCloudCapability.SEARCH, SoundCloudCapability.DOWNLOAD_INIT),
            state = StrategyValidationState.VALIDATED,
        )

        // Ultra low latency strategy with 1 success and 2 failures
        val lowLatencyUnreliable = StrategyValidationRecord(
            strategyId = "BYEDPI_SC_01",
            strategyFingerprint = "e66057db55c2cf66",
            successCount = 1,
            networkFailureCount = 2,
            consecutiveFailures = 2,
            lastSuccessAt = System.currentTimeMillis(),
            avgRealOperationLatencyMs = 20L,
            avgProbeLatencyMs = 15L,
            lastCompatibilityScore = 90,
            validatedCapabilities = setOf(SoundCloudCapability.SEARCH, SoundCloudCapability.DOWNLOAD_INIT),
            state = StrategyValidationState.VALIDATED,
        )

        val scoreProven = highLatencyProven.computeScore()
        val scoreUnreliable = lowLatencyUnreliable.computeScore()

        assertTrue(
            "Proven strategy with high latency ($scoreProven) must outscore faster unreliable strategy ($scoreUnreliable)",
            scoreProven > scoreUnreliable
        )

        // Two records identical in everything except latency must produce EXACT same computeScore
        val identicalRecord1 = highLatencyProven.copy(avgRealOperationLatencyMs = 100L, avgProbeLatencyMs = 50L)
        val identicalRecord2 = highLatencyProven.copy(avgRealOperationLatencyMs = 4500L, avgProbeLatencyMs = 3800L)
        assertEquals(
            "Score must be mathematically identical regardless of latency variation",
            identicalRecord1.computeScore(),
            identicalRecord2.computeScore(),
            0.0001
        )
    }

    @Test
    fun testStrategyCalibrationResultScoring() {
        val criticalPass = StrategyCalibrationResult(
            strategyId = "BYEDPI_SC_37",
            strategyFingerprint = "ff8be4b1eed714af",
            pathResults = mapOf(
                SoundCloudCapability.CANONICAL_URL to com.gxbriel.soundo.network.PathProbeStatus.PASS,
                SoundCloudCapability.METADATA to com.gxbriel.soundo.network.PathProbeStatus.PASS,
                SoundCloudCapability.SEARCH to com.gxbriel.soundo.network.PathProbeStatus.PASS,
                SoundCloudCapability.SHORT_LINK to com.gxbriel.soundo.network.PathProbeStatus.PASS,
                SoundCloudCapability.DOWNLOAD_INIT to com.gxbriel.soundo.network.PathProbeStatus.PASS,
            ),
            totalLatencyMs = 2400L,
            validatedCapabilities = setOf(
                SoundCloudCapability.CANONICAL_URL,
                SoundCloudCapability.METADATA,
                SoundCloudCapability.SEARCH,
                SoundCloudCapability.SHORT_LINK,
                SoundCloudCapability.DOWNLOAD_INIT,
            ),
        )
        assertTrue(criticalPass.fullChainValidated)
        assertTrue(criticalPass.isCriticalSuccess)
        assertEquals(100, criticalPass.scorePercentage)

        val partialPass = StrategyCalibrationResult(
            strategyId = "BYEDPI_SC_51",
            strategyFingerprint = "16ceb912779fd29e",
            pathResults = mapOf(
                SoundCloudCapability.CANONICAL_URL to com.gxbriel.soundo.network.PathProbeStatus.PASS,
                SoundCloudCapability.METADATA to com.gxbriel.soundo.network.PathProbeStatus.PASS,
                SoundCloudCapability.SEARCH to com.gxbriel.soundo.network.PathProbeStatus.HARD_FAIL,
            ),
            totalLatencyMs = 3100L,
            validatedCapabilities = setOf(SoundCloudCapability.CANONICAL_URL, SoundCloudCapability.METADATA),
        )
        assertFalse(partialPass.fullChainValidated)
        assertTrue(partialPass.hasAnyPass)
    }

    @Test
    fun testRouteLeaseModel() {
        val sc37 = SoundCloudStrategyRegistry.getById("BYEDPI_SC_37")!!
        val lease = RouteLease(
            strategy = sc37,
            proxyUrl = "socks5h://127.0.0.1:10800",
            profileId = "A17C3D5E9812",
        )
        assertEquals(sc37.id, lease.strategyId)
        assertEquals("socks5h://127.0.0.1:10800", lease.proxyUrl)
        assertEquals("A17C3D5E9812", lease.profileId)
    }
}
