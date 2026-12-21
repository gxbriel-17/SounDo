package com.gxbriel.soundo.backend

import org.junit.Assert.*
import org.junit.Test

class HlsMediaRouteSpeedPolicyTest {
    private val host = "cf-hls-media.sndcdn.com"
    private val proxy = Any()
    private val size = 60 * 1024L
    private val slowTime = 1_000_000_000L
    private fun HlsMediaRouteSpeedPolicy.slow() {
        val c = choose(host, proxy)
        assertFalse(c.useProxy)
        completed(c, size, slowTime)
    }
    private fun HlsMediaRouteSpeedPolicy.probe(time: Long): HlsMediaRouteSpeedPolicy.Comparison? {
        val c = choose(host, proxy)
        assertTrue(c.useProxy)
        return completed(c, size, time)
    }

    @Test fun fasterProxyWinsOnlyAfterTwoSamplesOnEachRoute() {
        val policy = HlsMediaRouteSpeedPolicy()
        policy.slow()
        policy.slow()
        assertNull(policy.probe(500_000_000L))
        val result = policy.probe(500_000_000L)!!
        assertEquals(60 * 1024L, result.directBytesPerSec)
        assertEquals(120 * 1024L, result.proxyBytesPerSec)
        assertTrue(result.proxyWins)
        assertTrue(policy.choose(host, proxy).useProxy)
    }

    @Test fun equallySlowProxyDoesNotWinAndIsRecheckedLater() {
        var now = 0L
        val policy = HlsMediaRouteSpeedPolicy { now }
        repeat(2) { policy.slow() }
        policy.probe(slowTime)
        assertFalse(policy.probe(slowTime)!!.proxyWins)
        repeat(5) { policy.slow() }
        now = 120_001L
        repeat(2) { policy.slow() }
        assertTrue(policy.choose(host, proxy).useProxy)
    }

    @Test fun fastAndTinySegmentsDoNotTriggerProbe() {
        val policy = HlsMediaRouteSpeedPolicy()
        policy.slow()
        policy.completed(policy.choose(host, proxy), size, 100_000_000L)
        policy.slow()
        repeat(6) { policy.completed(policy.choose(host, proxy), 1024, slowTime) }
        assertFalse(policy.choose(host, proxy).useProxy)
    }

    @Test fun concurrentAndLateSamplesDoNotConsumeMultipleProbeSlots() {
        val policy = HlsMediaRouteSpeedPolicy()
        val late = policy.choose(host, proxy)
        repeat(2) { policy.slow() }
        val first = policy.choose(host, proxy)
        assertTrue(first.useProxy)
        assertFalse(policy.choose(host, proxy).useProxy)
        policy.completed(late, size, 100_000_000L)
        policy.completed(first, size, 500_000_000L)
        val second = policy.choose(host, proxy)
        assertTrue(second.useProxy)
        policy.release(first)
        assertFalse(policy.choose(host, proxy).useProxy)
        assertTrue(policy.completed(second, size, 500_000_000L)!!.proxyWins)
    }

    @Test fun abortedProbesAreBoundedAndDoNotLeaveSlotsOccupied() {
        val policy = HlsMediaRouteSpeedPolicy()
        repeat(2) { policy.slow() }
        repeat(4) {
            val probe = policy.choose(host, proxy)
            assertTrue(probe.useProxy)
            policy.release(probe)
        }
        assertFalse(policy.choose(host, proxy).useProxy)
    }

    @Test fun proxyFailureAndNetworkOrProxyChangeResetPreference() {
        var now = 0L
        val policy = HlsMediaRouteSpeedPolicy { now }
        repeat(2) { policy.slow() }
        policy.probe(500_000_000L)
        policy.probe(500_000_000L)
        assertFalse(policy.choose("other.sndcdn.com", proxy).useProxy)
        assertFalse(policy.choose(host, Any()).useProxy)
        val selected = policy.choose(host, proxy)
        assertTrue(selected.useProxy)
        policy.proxyTransportFailed(selected)
        assertFalse(policy.choose(host, proxy).useProxy)
        now += 120_001
        repeat(2) { policy.slow() }
        val old = policy.choose(host, proxy)
        assertTrue(old.useProxy)
        policy.networkChanged("wifi")
        assertNull(policy.completed(old, size, 500_000_000L))
        assertFalse(policy.choose(host, proxy).useProxy)
    }

    @Test fun winningPreferenceExpiresAndExplicitClearInvalidatesInFlightSamples() {
        var now = 0L
        val policy = HlsMediaRouteSpeedPolicy { now }
        repeat(2) { policy.slow() }
        repeat(2) { policy.probe(500_000_000L) }
        assertTrue(policy.choose(host, proxy).useProxy)
        now = 600_001
        assertFalse(policy.choose(host, proxy).useProxy)
        val stale = policy.choose(host, proxy)
        policy.clear()
        assertNull(policy.completed(stale, size, slowTime))
        policy.slow()
        assertFalse(policy.choose(host, proxy).useProxy)
    }
}
