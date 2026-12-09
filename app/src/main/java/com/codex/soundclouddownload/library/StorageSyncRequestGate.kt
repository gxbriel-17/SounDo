package com.gxbriel.soundo.library

/** Serializes worker ownership while coalescing requests without losing force intent. */
internal class StorageSyncRequestGate {
    @JvmInline
    value class WorkerToken internal constructor(val value: Long)

    data class Pass(val force: Boolean, val bypassCooldown: Boolean)

    private val lock = Any()
    private var nextToken = 0L
    private var owner: WorkerToken? = null
    private var dirty = false
    private var forcePending = false
    private var bypassCooldownPending = false

    /** Returns a token only when the caller must start a worker. */
    fun request(force: Boolean): WorkerToken? = synchronized(lock) {
        dirty = true
        forcePending = forcePending || force
        if (owner != null) {
            bypassCooldownPending = true
            return@synchronized null
        }
        WorkerToken(++nextToken).also { owner = it }
    }

    /** Consumes one pass, or atomically releases ownership when no work remains. */
    fun nextPass(token: WorkerToken, retryUnstableScan: Boolean = false): Pass? = synchronized(lock) {
        if (owner != token) return@synchronized null
        if (retryUnstableScan) {
            dirty = true
            forcePending = true
            bypassCooldownPending = true
        }
        if (!dirty) {
            owner = null
            return@synchronized null
        }
        dirty = false
        Pass(forcePending, bypassCooldownPending).also {
            forcePending = false
            bypassCooldownPending = false
        }
    }

    /** Transfers pending work to a fresh worker if this worker is cancelled. */
    fun recoverCancelledWorker(token: WorkerToken): WorkerToken? = synchronized(lock) {
        if (owner != token) return@synchronized null
        if (!dirty) {
            owner = null
            return@synchronized null
        }
        WorkerToken(++nextToken).also { owner = it }
    }
}
