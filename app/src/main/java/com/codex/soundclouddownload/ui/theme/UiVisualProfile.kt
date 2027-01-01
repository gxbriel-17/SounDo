package com.gxbriel.soundo.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf

/** Controls decorative rendering only. Interaction and player motion remain enabled. */
enum class UiVisualProfile(val dynamicBackground: Boolean, val artworkAtmosphere: Boolean) {
    Standard(true, true),
    Performance(false, false);

    companion object {
        fun fromPerformanceMode(enabled: Boolean) = if (enabled) Performance else Standard
    }
}

val LocalUiVisualProfile = staticCompositionLocalOf { UiVisualProfile.Standard }
