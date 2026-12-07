package com.gxbriel.soundo.ui.theme

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View

/** Semantic feedback adapted by Android to the device and the user's touch settings. */
object SoundoHaptics {
    fun tap(view: View?) = perform(view, HapticFeedbackConstants.VIRTUAL_KEY)

    /** Soft texture for scrubbing; callers limit the frequency to meaningful steps. */
    fun tick(view: View?) = perform(
        view,
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        },
    )

    fun segmentChange(view: View?) = perform(
        view,
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_TICK
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        },
    )

    fun toggle(view: View?, enabled: Boolean) = perform(
        view,
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            if (enabled) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.TOGGLE_OFF
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        },
    )

    fun longPress(view: View?) = perform(view, HapticFeedbackConstants.LONG_PRESS)

    /** A deliberate accent for an explicitly confirmed destructive action. */
    fun heavy(view: View?) = longPress(view)

    fun gestureEnd(view: View?) = perform(
        view,
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.GESTURE_END
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        },
    )

    fun success(view: View?) = perform(
        view,
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.VIRTUAL_KEY
        },
    )

    fun error(view: View?) = perform(
        view,
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.REJECT
        } else {
            HapticFeedbackConstants.LONG_PRESS
        },
    )

    private fun perform(view: View?, feedback: Int) {
        // Async downloads can finish after the screen is detached or the app is backgrounded.
        if (view == null || !view.isShown || !view.hasWindowFocus()) return
        // A false return may mean that touch feedback is disabled. Never override it with Vibrator.
        view.performHapticFeedback(feedback)
    }
}
