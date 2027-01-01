package com.gxbriel.soundo.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.layout
import androidx.tracing.trace

/** CPU-side draw recording markers. GPU execution remains asynchronous. */
internal fun Modifier.renderTrace(section: String): Modifier = drawWithContent {
    trace(section) { drawContent() }
}

/** Measures and places a subtree so a system trace can attribute screen layout cost. */
internal fun Modifier.measureTrace(section: String): Modifier = layout { measurable, constraints ->
    trace(section) {
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) {
            placeable.place(0, 0)
        }
    }
}
