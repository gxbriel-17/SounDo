package com.gxbriel.soundo

/** Local anti-spam limits for the native RuStore review flow. */
internal object ReviewPromptPolicy {
    const val MIN_SUCCESSFUL_DOWNLOADS = 3
    const val MIN_ATTEMPT_INTERVAL_MS = 24L * 60L * 60L * 1_000L
    const val ATTEMPT_WINDOW_MS = 7L * 24L * 60L * 60L * 1_000L
    const val MAX_ATTEMPTS_PER_WINDOW = 2
    const val COMPLETED_FLOW_COOLDOWN_MS = 14L * 24L * 60L * 60L * 1_000L

    fun isEligible(
        nowMs: Long,
        successfulDownloads: Int,
        attemptTimestampsMs: List<Long>,
        lastCompletedFlowMs: Long,
    ): Boolean {
        if (nowMs <= 0L || successfulDownloads < MIN_SUCCESSFUL_DOWNLOADS) return false
        if (attemptTimestampsMs.any { it > nowMs } || lastCompletedFlowMs > nowMs) return false
        if (lastCompletedFlowMs > 0L && nowMs - lastCompletedFlowMs < COMPLETED_FLOW_COOLDOWN_MS) return false

        val recentAttempts = attemptTimestampsMs.filter { timestampMs ->
            timestampMs > 0L && nowMs - timestampMs < ATTEMPT_WINDOW_MS
        }
        if (recentAttempts.size >= MAX_ATTEMPTS_PER_WINDOW) return false
        if (recentAttempts.any { timestampMs -> nowMs - timestampMs < MIN_ATTEMPT_INTERVAL_MS }) return false
        return true
    }

    /** Stores only the newest two attempts, enough to enforce the rolling weekly cap. */
    fun recordAttempt(nowMs: Long, previousAttemptsMs: List<Long>): List<Long> {
        if (nowMs <= 0L) return previousAttemptsMs.takeLast(MAX_ATTEMPTS_PER_WINDOW)
        val recent = previousAttemptsMs
            .filter { timestampMs -> timestampMs > 0L && timestampMs <= nowMs && nowMs - timestampMs < ATTEMPT_WINDOW_MS }
            .sorted()
        return (recent + nowMs).takeLast(MAX_ATTEMPTS_PER_WINDOW)
    }

    /** Maps real attempts to the two persisted slots without duplicating a single attempt. */
    fun toStoredAttemptPair(attemptsMs: List<Long>): Pair<Long, Long> {
        val attempts = attemptsMs.takeLast(MAX_ATTEMPTS_PER_WINDOW)
        return when (attempts.size) {
            0 -> 0L to 0L
            1 -> 0L to attempts.single()
            else -> attempts[0] to attempts[1]
        }
    }
}
