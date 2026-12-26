package com.gxbriel.soundo.library

/** Bounds failed artwork lookups and allows changed files or permissions to be retried. */
internal class ExpiringNegativeCache(
    private val capacity: Int = 512,
    private val ttlMs: Long = 10 * 60 * 1000L,
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000L },
) {
    init {
        require(capacity > 0 && ttlMs > 0)
    }

    private val entries = object : LinkedHashMap<String, Long>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean =
            size > capacity
    }

    @Synchronized
    fun contains(key: String): Boolean {
        val inserted = entries[key] ?: return false
        if (nowMs() - inserted >= ttlMs) {
            entries.remove(key)
            return false
        }
        return true
    }

    @Synchronized
    fun put(key: String) {
        entries[key] = nowMs()
    }

    @Synchronized
    fun clear() = entries.clear()
}
