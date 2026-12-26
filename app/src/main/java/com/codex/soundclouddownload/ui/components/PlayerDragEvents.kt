package com.gxbriel.soundo.ui.components

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Drag updates are synchronous on the UI thread. Only the released motion is animated. */
internal class PlayerMorphMotion(initialOffset: Float) {
    var value by mutableFloatStateOf(initialOffset)
        private set
    var isRunning by mutableStateOf(false)
        private set
    var targetValue = initialOffset
        private set
    private var animation: Job? = null
    private var generation = 0L

    fun drag(delta: Float, expanded: Float, collapsed: Float) {
        if (!delta.isFinite() || delta == 0f) return
        generation++
        animation?.cancel()
        animation = null
        isRunning = false
        value = playerDragOffset(value, delta, expanded, collapsed)
        targetValue = value
    }

    fun snap(target: Float) {
        generation++
        animation?.cancel()
        animation = null
        isRunning = false
        value = target
        targetValue = target
    }

    fun settle(scope: CoroutineScope, target: Float, velocity: Float = 0f) {
        val currentGeneration = ++generation
        animation?.cancel()
        targetValue = target
        if (value == target) {
            isRunning = false
            return
        }
        animation = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            isRunning = true
            try {
                animate(
                    initialValue = value,
                    targetValue = target,
                    initialVelocity = velocity.takeIf { it.isFinite() } ?: 0f,
                    animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f),
                ) { frame, _ -> if (generation == currentGeneration) value = frame }
            } finally {
                if (generation == currentGeneration) isRunning = false
            }
        }
    }
}

internal fun playerDragOffset(offset: Float, delta: Float, expanded: Float, collapsed: Float): Float {
    val next = offset + delta
    return if (next < expanded) expanded + (next - expanded) * 0.25f
    else next.coerceAtMost(collapsed)
}

internal fun playerDragExpands(offset: Float, velocity: Float, expanded: Float, collapsed: Float): Boolean {
    val fraction = if (collapsed <= expanded) 1f else ((offset - expanded) / (collapsed - expanded)).coerceIn(0f, 1f)
    return when {
        velocity < -500f -> true
        velocity > 500f -> false
        else -> fraction < 0.65f
    }
}
