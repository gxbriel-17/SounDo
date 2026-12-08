package com.gxbriel.soundo.playback

import java.util.concurrent.atomic.AtomicLong

/** Invalidates an in-flight preference restore when newer player intent arrives. */
internal class QueueRestoreGuard {
    private val revision = AtomicLong(0L)

    fun snapshot(): Long = revision.get()

    fun invalidate() {
        revision.incrementAndGet()
    }

    fun isCurrent(snapshot: Long): Boolean = revision.get() == snapshot
}
