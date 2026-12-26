package com.gxbriel.soundo

import android.app.Activity
import android.content.Context
import com.gxbriel.soundo.analytics.AnalyticsManager
import com.gxbriel.soundo.backend.AppLogger
import ru.rustore.sdk.review.RuStoreReviewManagerFactory

/**
 * Manages in-app review prompts via RuStore Review SDK.
 * Triggers at most once every 7 days after at least 3 successful downloads,
 * and stops prompting once the review flow has been completed.
 */
object RuStoreReviewHelper {
    private const val TAG = "RuStoreReviewHelper"
    private const val PREFS_NAME = "rustore_review_prefs"
    private const val KEY_SUCCESS_COUNT = "success_download_count"
    private const val KEY_LAST_PROMPT_MS = "last_review_prompt_ms"
    private const val KEY_HAS_RATED = "has_rated"
    private const val MIN_DOWNLOADS_BEFORE_PROMPT = 3
    private const val COOLDOWN_MS = 7L * 24L * 60L * 60L * 1000L

    fun onDownloadCompleted(activity: Activity) {
        val prefs = activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_HAS_RATED, false)) return

        val count = prefs.getInt(KEY_SUCCESS_COUNT, 0) + 1
        prefs.edit().putInt(KEY_SUCCESS_COUNT, count).apply()

        if (count < MIN_DOWNLOADS_BEFORE_PROMPT) return

        val now = System.currentTimeMillis()
        val lastPrompt = prefs.getLong(KEY_LAST_PROMPT_MS, 0L)
        if (now - lastPrompt < COOLDOWN_MS) return

        prefs.edit().putLong(KEY_LAST_PROMPT_MS, now).apply()
        requestReview(activity)
    }

    fun requestReview(activity: Activity) {
        runCatching {
            AnalyticsManager.review("prompt_requested")
            val prefs = activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val manager = RuStoreReviewManagerFactory.create(activity.applicationContext)
            manager.requestReviewFlow()
                .addOnSuccessListener { reviewInfo ->
                    if (!activity.isFinishing && !activity.isDestroyed) {
                        manager.launchReviewFlow(reviewInfo)
                            .addOnSuccessListener {
                                prefs.edit().putBoolean(KEY_HAS_RATED, true).apply()
                                AnalyticsManager.review("flow_launched")
                            }
                            .addOnFailureListener { e ->
                                AppLogger.w(TAG, "launchReviewFlow failed: ${e.message}")
                                AnalyticsManager.review("flow_failed", e.message)
                            }
                    }
                }
                .addOnFailureListener { e ->
                    AppLogger.w(TAG, "requestReviewFlow failed: ${e.message}")
                    AnalyticsManager.review("request_failed", e.message)
                }
        }.onFailure { e ->
            AppLogger.w(TAG, "RuStore review unavailable: ${e.message}")
            AnalyticsManager.review("unavailable", e.message)
        }
    }
}
