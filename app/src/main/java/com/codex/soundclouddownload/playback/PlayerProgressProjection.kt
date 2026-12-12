package com.gxbriel.soundo.playback

internal data class PlayerPositionProjection(
    val positionMs: Long,
    val pendingSeek: PendingPlayerSeek?,
)

internal data class PlayerItemIdentity(
    val mediaItemIndex: Int,
    val mediaId: String,
    val mediaUri: String?,
)

internal data class PendingPlayerSeek(
    val itemIdentity: PlayerItemIdentity,
    val targetPositionMs: Long,
    val expiresAtElapsedMs: Long,
)

/** Keeps the seek thumb stable while the asynchronous Media3 seek catches up. */
internal fun projectPlayerPosition(
    rawPositionMs: Long,
    itemIdentity: PlayerItemIdentity?,
    pendingSeek: PendingPlayerSeek?,
    nowMs: Long,
): PlayerPositionProjection {
    val raw = rawPositionMs.coerceAtLeast(0L)
    if (pendingSeek == null || itemIdentity == null ||
        itemIdentity != pendingSeek.itemIdentity || nowMs >= pendingSeek.expiresAtElapsedMs
    ) {
        return PlayerPositionProjection(raw, null)
    }
    return if (kotlin.math.abs(raw - pendingSeek.targetPositionMs) <= 1_000L) {
        PlayerPositionProjection(raw, null)
    } else {
        PlayerPositionProjection(pendingSeek.targetPositionMs, pendingSeek)
    }
}

internal fun resolvePlayerSeekTarget(
    requestedPositionMs: Long,
    expectedItemIdentity: PlayerItemIdentity?,
    currentItemIdentity: PlayerItemIdentity?,
    isSeekable: Boolean,
    durationMs: Long,
): Long? {
    if (!isSeekable || durationMs <= 0L || currentItemIdentity == null ||
        (expectedItemIdentity != null && expectedItemIdentity != currentItemIdentity)
    ) {
        return null
    }
    return requestedPositionMs.coerceIn(0L, durationMs)
}
