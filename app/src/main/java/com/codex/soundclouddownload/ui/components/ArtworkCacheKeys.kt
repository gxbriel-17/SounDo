package com.gxbriel.soundo.ui.components

/** Disk stores source bytes. Decoded images additionally depend on their request size and config. */
internal object ArtworkCacheKeys {
    fun disk(source: String) = "artwork_$source"
    fun sized(source: String, sizePx: Int) = "artwork_${sizePx}_$source"
    fun softwarePalette(source: String, sizePx: Int) = "artwork_palette_software_${sizePx}_$source"
}
