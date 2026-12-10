package com.gxbriel.soundo.playback

/** Chooses a power-of-two decode sample that keeps notification artwork close to its display size. */
internal fun notificationArtworkSampleSize(width: Int, height: Int, maxDimension: Int = 512): Int {
    if (width <= 0 || height <= 0 || maxDimension <= 0) return 1
    val largestSide = maxOf(width, height)
    var sampleSize = 1
    while (largestSide / sampleSize > maxDimension) {
        sampleSize *= 2
    }
    return sampleSize
}
