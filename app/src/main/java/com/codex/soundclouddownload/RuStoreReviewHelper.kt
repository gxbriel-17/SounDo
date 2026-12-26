package com.gxbriel.soundo

import android.app.Activity
import android.content.Context
import com.gxbriel.soundo.analytics.AnalyticsManager
import com.gxbriel.soundo.backend.AppLogger
import ru.rustore.sdk.review.RuStoreReviewManagerFactory
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Manages in-app review prompts via RuStore Review SDK.
 * Requests the native flow only at a natural download-completion point. The SDK
 * does not reveal whether a rating was submitted, so completion starts a cooldown
 * instead of being persisted as proof that the user rated the app.
 */
object RuStoreReviewHelper {
    private const val TAG = "RuStoreReviewHelper"
    private const val PREFS_NAME = "rustore_review_prefs"
    private const val KEY_SUCCESS_COUNT = "success_download_count"
    private const val KEY_LAST_PROMPT_MS = "last_review_prompt_ms"
    private const val KEY_PREVIOUS_PROMPT_MS = "previous_review_prompt_ms"
    private const val KEY_LAST_FLOW_COMPLETED_MS = "last_review_flow_completed_ms"
    private const val KEY_LEGACY_HAS_RATED = "has_rated"
    private val requestInFlight = AtomicBoolean(false)

    @Synchronized
    fun onDownloadCompleted(activity: Activity) {
        if (!activity.isUsableForReview()) return
        val prefs = activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val count = prefs.getInt(KEY_SUCCESS_COUNT, 0) + 1
        prefs.edit().putInt(KEY_SUCCESS_COUNT, count).apply()

        val now = System.currentTimeMillis()
        val lastFlowCompleted = migratedFlowCompletionTimestamp(prefs, now)
        val attempts = listOf(
            prefs.getLong(KEY_PREVIOUS_PROMPT_MS, 0L),
            prefs.getLong(KEY_LAST_PROMPT_MS, 0L),
        )
        if (!ReviewPromptPolicy.isEligible(now, count, attempts, lastFlowCompleted)) return
        if (!requestInFlight.compareAndSet(false, true)) return

        val nextAttempts = ReviewPromptPolicy.recordAttempt(now, attempts)
        val (previousAttempt, lastAttempt) = ReviewPromptPolicy.toStoredAttemptPair(nextAttempts)
        prefs.edit()
            .putLong(KEY_PREVIOUS_PROMPT_MS, previousAttempt)
            .putLong(KEY_LAST_PROMPT_MS, lastAttempt)
            .apply()
        requestReview(activity, prefs)
    }

    private fun requestReview(activity: Activity, prefs: android.content.SharedPreferences) {
        runCatching {
            AnalyticsManager.review("request_started")
            val manager = RuStoreReviewManagerFactory.create(activity.applicationContext)
            manager.requestReviewFlow()
                .addOnSuccessListener { reviewInfo ->
                    if (!activity.isUsableForReview()) {
                        requestInFlight.set(false)
                        return@addOnSuccessListener
                    }
                    AnalyticsManager.review("request_available")
                    AnalyticsManager.review("launch_requested")
                    val launchTask = runCatching { manager.launchReviewFlow(reviewInfo) }
                        .getOrElse {
                            requestInFlight.set(false)
                            AppLogger.w(TAG, "launchReviewFlow failed")
                            AnalyticsManager.review("flow_failed")
                            return@addOnSuccessListener
                        }
                    launchTask
                        .addOnSuccessListener {
                            recordFlowCompleted(prefs)
                            requestInFlight.set(false)
                            AnalyticsManager.review("flow_completed_unknown")
                        }
                        .addOnFailureListener {
                            requestInFlight.set(false)
                            AppLogger.w(TAG, "launchReviewFlow failed")
                            AnalyticsManager.review("flow_failed")
                        }
                }
                .addOnFailureListener {
                    requestInFlight.set(false)
                    AppLogger.w(TAG, "requestReviewFlow failed")
                    AnalyticsManager.review("request_unavailable")
                }
        }.onFailure {
            requestInFlight.set(false)
            AppLogger.w(TAG, "RuStore review unavailable")
            AnalyticsManager.review("unavailable")
        }
    }

    private fun migratedFlowCompletionTimestamp(prefs: android.content.SharedPreferences, nowMs: Long): Long {
        val existing = prefs.getLong(KEY_LAST_FLOW_COMPLETED_MS, 0L)
        if (existing > 0L) return existing
        if (!prefs.getBoolean(KEY_LEGACY_HAS_RATED, false)) return 0L

        // Previous releases treated launchReviewFlow success as a submitted rating.
        // Preserve a pause from that prior flow, then resume with unknown outcome.
        val legacyTimestamp = prefs.getLong(KEY_LAST_PROMPT_MS, 0L).takeIf { it > 0L } ?: nowMs
        prefs.edit()
            .putLong(KEY_LAST_FLOW_COMPLETED_MS, legacyTimestamp)
            .remove(KEY_LEGACY_HAS_RATED)
            .apply()
        return legacyTimestamp
    }

    private fun recordFlowCompleted(prefs: android.content.SharedPreferences) {
        prefs.edit().putLong(KEY_LAST_FLOW_COMPLETED_MS, System.currentTimeMillis()).apply()
    }

    private fun Activity.isUsableForReview(): Boolean = !isFinishing && !isDestroyed
}
