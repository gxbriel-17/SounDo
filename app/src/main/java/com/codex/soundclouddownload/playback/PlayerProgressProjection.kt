package com.gxbriel.soundo.playback

internal data class PlayerPositionProjection(
    val positionMs: Long,
    val pendingTargetMs: Long,
)

/** Keeps the seek thumb stable while the asynchronous Media3 seek catches up. */
internal fun projectPlayerPosition(
    rawPositionMs: Long,
    pendingTargetMs: Long,
    pendingUntilMs: Long,
    nowMs: Long,
): PlayerPositionProjection {
    val raw = rawPositionMs.coerceAtLeast(0L)
    if (pendingTargetMs < 0L || nowMs >= pendingUntilMs) {
        return PlayerPositionProjection(raw, -1L)
    }
    return if (kotlin.math.abs(raw - pendingTargetMs) <= 1_000L) {
        PlayerPositionProjection(raw, -1L)
    } else {
        PlayerPositionProjection(pendingTargetMs, pendingTargetMs)
    }
}
