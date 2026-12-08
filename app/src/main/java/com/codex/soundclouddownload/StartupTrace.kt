package com.gxbriel.soundo

import androidx.tracing.Trace
import java.util.concurrent.atomic.AtomicInteger

/** Async trace slices can safely span coroutine suspension and dispatcher changes. */
internal object StartupTrace {
    private val nextCookie = AtomicInteger(1)

    fun beginAsync(name: String): Int {
        val cookie = nextCookie.getAndIncrement()
        Trace.beginAsyncSection(name, cookie)
        return cookie
    }

    fun endAsync(name: String, cookie: Int) {
        Trace.endAsyncSection(name, cookie)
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
