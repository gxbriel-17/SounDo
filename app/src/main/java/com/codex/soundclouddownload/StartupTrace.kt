package com.gxbriel.soundo

import androidx.tracing.Trace
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicBoolean

/** Async trace slices can safely span coroutine suspension and dispatcher changes. */
internal object StartupTrace {
    private val nextCookie = AtomicInteger(1)
    private val firstArtworkCookie = AtomicInteger(0)
    private val firstArtworkFinished = AtomicBoolean(false)

    fun beginAsync(name: String): Int {
        val cookie = nextCookie.getAndIncrement()
        Trace.beginAsyncSection(name, cookie)
        return cookie
    }

    fun endAsync(name: String, cookie: Int) {
        Trace.endAsyncSection(name, cookie)
    }

    fun beginFirstArtwork() {
        if (firstArtworkFinished.get() || firstArtworkCookie.get() != 0) return
        val cookie = beginAsync("SounDo:FirstArtwork")
        if (!firstArtworkCookie.compareAndSet(0, cookie)) {
            endAsync("SounDo:FirstArtwork", cookie)
        }
    }

    fun endFirstArtwork() {
        val cookie = firstArtworkCookie.getAndSet(0)
        if (cookie != 0 && firstArtworkFinished.compareAndSet(false, true)) {
            endAsync("SounDo:FirstArtwork", cookie)
        }
    }

    suspend fun <T> traceSuspend(name: String, block: suspend () -> T): T {
        val cookie = beginAsync(name)
        return try {
            block()
        } finally {
            endAsync(name, cookie)
        }
    }
}
