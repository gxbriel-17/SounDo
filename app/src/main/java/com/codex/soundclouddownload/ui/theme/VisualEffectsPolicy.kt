package com.gxbriel.soundo.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Centralized policy controlling decorative visual effects across SounDo.
 * In [performanceMode], resource-heavy decorative effects (animated Aurora/AGSL background,
 * shimmer/ambient animations) are disabled while preserving core navigation, waveform, and
 * Mini <-> Full player morphing.
 */
@Immutable
data class VisualEffectsPolicy(
    val performanceMode: Boolean = false,
) {
    val animatedAuroraEnabled: Boolean get() = !performanceMode
    val shimmerEnabled: Boolean get() = !performanceMode
    val artworkAtmosphereEnabled: Boolean get() = !performanceMode
}

val LocalVisualEffectsPolicy = staticCompositionLocalOf { VisualEffectsPolicy(performanceMode = false) }
