package com.gxbriel.soundo.backend

/** Briefly defer a failing direct CDN route, then probe it again after bounded backoff. */
internal class DirectCdnCooldown(private val nowMs: () -> Long = { System.nanoTime() / 1_000_000 }) {
    private data class Failure(val untilMs: Long, val count: Int)
    private val failures = LinkedHashMap<String, Failure>(16, 0.75f, true)
    private var network: String? = null

    @Synchronized fun clear() { failures.clear() }
    @Synchronized fun clearHost(host: String) { failures.remove(host) }

    @Synchronized fun networkChanged(identity: String?) {
        if (network != identity) {
            failures.clear()
            network = identity
        }
    }

    @Synchronized fun available(host: String): Boolean = (failures[host]?.untilMs ?: Long.MIN_VALUE) <= nowMs()

    @Synchronized fun failed(host: String) {
        val count = ((failures[host]?.count ?: 0) + 1).coerceAtMost(3)
        val delayMs = 30_000L * (1L shl (count - 1))
        failures[host] = Failure(nowMs() + delayMs, count)
        if (failures.size > 32) failures.entries.iterator().apply { next(); remove() }
    }

    @Synchronized fun succeeded(host: String) { failures.remove(host) }
}
