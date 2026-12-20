package com.gxbriel.soundo.backend

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HlsTransferMetricsTest {
    @Test fun timeoutsPermitHttp1FallbackButHttpErrorsDoNot() {
        assertTrue(HlsSegmentRetry.shouldUseHttp1(java.net.SocketTimeoutException()))
        org.junit.Assert.assertFalse(HlsSegmentRetry.shouldUseHttp1(HlsHttpException(429)))
        org.junit.Assert.assertFalse(HlsSegmentRetry.shouldUseHttp1(HlsHttpException(403)))
    }

    @Test fun measuresMediaSeparatelyFromInitAndRouteSwitch() {
        var now = 100L
        val metrics = HlsTransferMetrics { now }
        now = 110; metrics.firstByte(true)
        now = 140; metrics.firstByte(false); metrics.switched()
        now = 165; metrics.routeResponded(); metrics.retry()
        listOf(10L, 20L, 30L).forEach(metrics::segment)
        assertEquals("firstInitMs=10 firstMediaMs=40 segmentP50Ms=20 segmentP95Ms=20 retries=1 routeSwitchMs=25", metrics.summary())
    }

    @Test fun sharesLimitAcrossWorkersAndReleasesOnFailure() {
        val budget = HlsRequestBudget(2)
        val pool = Executors.newFixedThreadPool(6)
        val active = AtomicInteger()
        val peak = AtomicInteger()
        val firstTwo = CountDownLatch(2)
        val release = CountDownLatch(1)
        try {
            val jobs = (0 until 6).map { pool.submit {
                budget.withPermit {
                    val n = active.incrementAndGet()
                    peak.updateAndGet { maxOf(it, n) }
                    firstTwo.countDown()
                    try { check(release.await(5, TimeUnit.SECONDS)) } finally { active.decrementAndGet() }
                }
            } }
            assertTrue(firstTwo.await(5, TimeUnit.SECONDS))
            release.countDown()
            jobs.forEach { it.get(5, TimeUnit.SECONDS) }
            assertEquals(2, peak.get())
            runCatching { budget.withPermit<Unit> { error("failure") } }
            budget.withPermit { assertEquals(0, active.get()) }
        } finally { release.countDown(); pool.shutdownNow() }
    }
}
