package com.gxbriel.soundo.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.tracing.trace

/** CPU-side draw recording markers. GPU execution remains asynchronous. */
internal fun Modifier.renderTrace(section: String): Modifier = drawWithContent {
    trace(section) { drawContent() }
}
