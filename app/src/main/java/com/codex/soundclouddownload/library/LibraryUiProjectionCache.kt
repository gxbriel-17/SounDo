package com.gxbriel.soundo.library

/**
 * Reuses projections for unchanged rows across database emissions. Only rows in the
 * latest snapshot are retained. The caller chooses whether a row is safe to reuse.
 */
internal class LibraryUiProjectionCache<E : Any, U>(
    private val keyOf: (E) -> String,
    private val canReuse: (E) -> Boolean = { true },
    private val project: (E) -> U,
) {
    private var previous = emptyMap<String, Pair<E, U>>()

    @Synchronized
    fun projectAll(rows: List<E>): List<U> {
        val next = HashMap<String, Pair<E, U>>(rows.size)
        val result = ArrayList<U>(rows.size)
        for (row in rows) {
            val key = keyOf(row)
            val cached = previous[key]
            val value = if (cached != null && cached.first == row && canReuse(row)) {
                cached.second
            } else {
                project(row)
            }
            next[key] = row to value
            result.add(value)
        }
        previous = next
        return result
    }

    @Synchronized
    fun clear() {
        previous = emptyMap()
    }
}
