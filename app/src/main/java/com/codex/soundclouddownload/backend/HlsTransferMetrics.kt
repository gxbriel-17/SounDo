package com.gxbriel.soundo.backend

import java.util.concurrent.Semaphore
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/** Share a request ceiling across simultaneous tracks. Waiting workers remain interruptible. */
internal class HlsRequestBudget(permits: Int) {
    private val semaphore = Semaphore(permits.also { require(it > 0) }, true)

    fun <T> withPermit(block: () -> T): T {
        semaphore.acquire()
        return try { block() } finally { semaphore.release() }
    }
}

/** Per-transfer measurements contain durations and counts only. */
internal class HlsTransferMetrics(private val nowMs: () -> Long = { System.nanoTime() / 1_000_000 }) {
    private val started = nowMs()
    private val firstInit = AtomicLong(-1)
    private val firstMedia = AtomicLong(-1)
    private val switchedAt = AtomicLong(-1)
    private val switchDelay = AtomicLong(-1)
    private val retries = AtomicInteger()
    private val samples = ArrayList<Long>()

    fun firstByte(init: Boolean) {
        (if (init) firstInit else firstMedia).compareAndSet(-1, nowMs() - started)
    }
    fun switched() { switchedAt.compareAndSet(-1, nowMs()) }
    fun routeResponded() {
        val at = switchedAt.get()
        if (at >= 0) switchDelay.compareAndSet(-1, nowMs() - at)
    }
    fun retry() { retries.incrementAndGet() }
    @Synchronized fun segment(ms: Long) { if (samples.size < 4096) samples.add(ms) }
    @Synchronized fun summary(): String {
        val sorted = samples.sorted()
        fun percentile(p: Double) = if (sorted.isEmpty()) -1L else sorted[((sorted.size - 1) * p).toInt()]
        return "firstInitMs=${firstInit.get()} firstMediaMs=${firstMedia.get()} segmentP50Ms=${percentile(.50)} " +
            "segmentP95Ms=${percentile(.95)} retries=${retries.get()} routeSwitchMs=${switchDelay.get()}"
    }
}
