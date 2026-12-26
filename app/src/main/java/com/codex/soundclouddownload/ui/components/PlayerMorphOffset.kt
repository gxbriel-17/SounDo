package com.gxbriel.soundo.ui.components

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job

/** Invalidates completion callbacks belonging to an interrupted settle animation. */
internal class PlayerSettleGeneration {
    private var generation = 0L
    fun next(): Long = ++generation
    fun isCurrent(token: Long): Boolean = token == generation
}

/** Synchronous drag offset with suspending animation reserved for settle. */
internal class PlayerMorphOffset(initialValue: Float) {
    var value by mutableFloatStateOf(initialValue)
        private set
    var targetValue by mutableFloatStateOf(initialValue)
        private set
    var isRunning by mutableStateOf(false)
        private set
    private var generation = 0L
    private var settleOwner: Job? = null

    fun drag(delta: Float, expanded: Float, collapsed: Float) {
        if (!delta.isFinite() || delta == 0f) return
        cancelAnimation()
        val proposed = value + delta
        value = if (proposed < expanded) expanded + (proposed - expanded) * 0.25f
        else proposed.coerceAtMost(collapsed)
        targetValue = value
    }

    fun cancelAnimation() {
        generation++
        settleOwner?.cancel()
        settleOwner = null
        isRunning = false
        targetValue = value
    }

    fun snap(target: Float) {
        cancelAnimation()
        value = target
        targetValue = target
    }

    suspend fun settle(target: Float, velocity: Float = 0f) {
        val owner = currentCoroutineContext().job
        val token = ++generation
        settleOwner?.takeIf { it !== owner }?.cancel()
        settleOwner = owner
        targetValue = target
        if (value == target) {
            if (settleOwner === owner) settleOwner = null
            isRunning = false
            return
        }
        isRunning = true
        try {
            animate(
                initialValue = value,
                targetValue = target,
                initialVelocity = velocity.takeIf(Float::isFinite) ?: 0f,
                animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f),
            ) { frame, _ -> if (generation == token) value = frame }
        } finally {
            if (settleOwner === owner) {
                settleOwner = null
                if (generation == token) isRunning = false
            }
        }
    }
}
