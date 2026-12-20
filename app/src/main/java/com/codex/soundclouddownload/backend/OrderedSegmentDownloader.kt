package com.gxbriel.soundo.backend

import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.Future

/** Fetch a bounded read-ahead window concurrently and consume in playlist order. */
internal object OrderedSegmentDownloader {
    fun download(
        count: Int,
        parallelism: Int = 3,
        fetch: (Int) -> ByteArray,
        consume: (Int, ByteArray) -> Unit,
    ) {
        require(count >= 0 && parallelism > 0)
        if (count == 0) return
        val pool = Executors.newFixedThreadPool(minOf(count, parallelism))
        val pending = mutableMapOf<Int, Future<ByteArray>>()
        try {
            var next = 0
            fun enqueue() {
                val index = next++
                pending[index] = pool.submit<ByteArray> { fetch(index) }
            }
            // Keep workers busy behind a slow early segment without allowing unbounded buffering.
            val window = minOf(count, parallelism * 2)
            repeat(window) { enqueue() }
            for (index in 0 until count) {
                val bytes = try {
                    pending.remove(index)!!.get()
                } catch (e: ExecutionException) {
                    throw e.cause ?: e
                }
                consume(index, bytes)
                if (next < count) enqueue()
            }
        } finally {
            pending.values.forEach { it.cancel(true) }
            pool.shutdownNow()
        }
    }
}
