package com.gxbriel.soundo.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat

/** Modal sheets own a window, so their system bars must follow the app theme too. */
@Composable
fun SoundoSystemBars() {
    val view = LocalView.current
    val context = LocalContext.current
    val darkIcons = MaterialTheme.colorScheme.background.luminance() > 0.5f
    DisposableEffect(view, darkIcons) {
        val update = Runnable {
            val window = (view.parent as? DialogWindowProvider)?.window ?: context.activity()?.window
            if (window != null) {
                window.statusBarColor = android.graphics.Color.TRANSPARENT
                window.navigationBarColor = android.graphics.Color.TRANSPARENT
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    window.isStatusBarContrastEnforced = false
                    window.isNavigationBarContrastEnforced = false
                }
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = darkIcons
                    isAppearanceLightNavigationBars = darkIcons
                }
            }
        }
        // Apply after the dialog has attached and finished its own window configuration.
        view.post(update)
        onDispose { view.removeCallbacks(update) }
    }
}

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}
