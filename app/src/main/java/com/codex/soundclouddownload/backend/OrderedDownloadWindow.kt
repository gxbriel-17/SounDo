package com.gxbriel.soundo.backend

import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/** Keeps only a bounded number of downloads in flight, consuming them in source order. */
internal suspend fun <T> orderedDownloadWindow(
    count: Int,
    window: Int,
    fetch: suspend (Int) -> T,
    consume: suspend (T) -> Unit,
) = coroutineScope {
    require(count >= 0 && window > 0)
    val pending = ArrayDeque<Deferred<T>>()
    var next = 0
    fun schedule() {
        val index = next++
        pending.addLast(async(Dispatchers.IO) { fetch(index) })
    }
    repeat(minOf(count, window)) { schedule() }
    while (pending.isNotEmpty()) {
        consume(pending.removeFirst().await())
        if (next < count) schedule()
    }
}
