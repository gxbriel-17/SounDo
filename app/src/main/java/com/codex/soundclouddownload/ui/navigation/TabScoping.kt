package com.gxbriel.soundo

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.rounded.Download
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.zIndex
import com.gxbriel.soundo.ui.measureTrace

internal enum class AppTab { Download, Library }
internal enum class PlayerPresentationState { COLLAPSED, EXPANDED }

internal val LocalIsTabActiveState = compositionLocalOf<State<Boolean>?> { null }
internal const val POST_TAB_TRANSITION_WORK_DELAY_MS = 650L

/** Retain the last value while hidden without invalidating the whole screen on tab changes. */
@Composable
internal fun <T> Flow<T>.collectAsTabActiveState(initial: T): State<T> {
    val source = this
    val activeState = LocalIsTabActiveState.current
    val valueState = remember(source) { mutableStateOf(initial) }
    LaunchedEffect(source, activeState) {
        if (activeState == null) {
            source.collect { valueState.value = it }
        } else {
            snapshotFlow { activeState.value }.collectLatest { isActive ->
                if (isActive) {
                    source.collect { valueState.value = it }
                }
            }
        }
    }
    return valueState
}

@Composable
internal fun TabScopedBackHandler(
    enabled: Boolean,
    onBack: () -> Unit,
) {
    val activeState = LocalIsTabActiveState.current
    val isActive = activeState?.value ?: true
    BackHandler(enabled = isActive && enabled, onBack = onBack)
}

@Composable
internal fun TabSlot(
    activeState: State<Boolean>,
    compositingStrategy: CompositingStrategy = CompositingStrategy.Auto,
    traceMeasureSection: String? = null,
    content: @Composable () -> Unit,
) {
    val transition = updateTransition(activeState.value, label = "tabSlotTransition")
    val progress = transition.animateFloat(
        transitionSpec = { tween(if (targetState) 220 else 180) },
        label = "tabSlotProgress",
    ) { active -> if (active) 1f else 0f }
    val targetActive = transition.targetState
    val shouldRemainLaidOut = transition.currentState || targetActive || transition.isRunning
    val slotModifier = if (shouldRemainLaidOut) {
        Modifier
            .graphicsLayer {
                // Read animated state in the layer block to avoid recomposing each tab tree
                // on every animation frame.
                this.compositingStrategy = compositingStrategy
                val currentProgress = progress.value
                alpha = currentProgress
                val offsetFraction = if (targetActive) 1f - currentProgress else -currentProgress
                translationX = size.width * offsetFraction / 14f
            }
            .zIndex(if (targetActive) 1f else 0f)
    } else {
        HiddenTabModifier
    }
    CompositionLocalProvider(LocalIsTabActiveState provides activeState) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(traceMeasureSection?.let { Modifier.measureTrace(it) } ?: Modifier)
                .then(slotModifier)
                .then(if (targetActive) Modifier else Modifier.clearAndSetSemantics {}),
        ) {
            content()
        }
    }
}

private val HiddenTabModifier: Modifier = Modifier
    .layout { _, _ -> layout(0, 0) {} }
    .clearAndSetSemantics {}
