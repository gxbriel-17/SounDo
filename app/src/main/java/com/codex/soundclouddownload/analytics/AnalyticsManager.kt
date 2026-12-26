package com.gxbriel.soundo.analytics

import android.app.Application
import androidx.annotation.VisibleForTesting
import com.gxbriel.soundo.BuildConfig
import com.gxbriel.soundo.backend.AppLogger
import io.appmetrica.analytics.AppMetrica
import io.appmetrica.analytics.AppMetricaConfig
import java.util.concurrent.atomic.AtomicBoolean

internal fun interface AnalyticsSink {
    fun report(name: String, attributes: Map<String, Any>)
}

object AnalyticsManager {
    private const val TAG = "AnalyticsManager"
    private val activated = AtomicBoolean(false)
    @Volatile
    private var sink: AnalyticsSink = AnalyticsSink { name, attributes ->
        if (attributes.isEmpty()) {
            AppMetrica.reportEvent(name)
        } else {
            AppMetrica.reportEvent(name, attributes)
        }
    }

    fun initialize(application: Application) {
        if (BuildConfig.APPMETRICA_API_KEY.isBlank() || activated.getAndSet(true)) return
        val config = AppMetricaConfig.newConfigBuilder(BuildConfig.APPMETRICA_API_KEY)
            .withLocationTracking(false)
            .withCrashReporting(true)
            .withAnrMonitoring(true)
            .build()
        AppMetrica.activate(application.applicationContext, config)
        AppMetrica.enableActivityAutoTracking(application)
        AppLogger.i(TAG, "ANALYTICS_APPMETRICA_INITIALIZED")
    }

    fun event(name: String, attributes: Map<String, Any> = emptyMap()) {
        if (!activated.get()) return
        runCatching {
            sink.report(name, attributes)
            AppLogger.i(TAG, "ANALYTICS_EVENT name=$name")
        }.onFailure {
            AppLogger.w(TAG, "ANALYTICS_EVENT_FAILED name=$name reason=${it.message}")
        }
    }

    fun screen(name: String) {
        event("screen_open", mapOf("screen" to name))
    }

    fun ad(name: String, placement: String? = null, reason: String? = null) {
        event(
            name,
            buildMap {
                placement?.let { put("placement", it) }
                reason?.let { put("reason", it.take(80)) }
            },
        )
    }

    fun download(name: String, attributes: Map<String, Any> = emptyMap()) {
        event(name, attributes)
    }

    fun playlistResult(total: Int, succeeded: Int, failed: Int, downloaded: Int, skippedWithoutNetwork: Int) {
        event(
            "playlist_download_result",
            mapOf(
                "total" to total,
                "succeeded" to succeeded,
                "failed" to failed,
                "downloaded" to downloaded,
                "skipped_without_network" to skippedWithoutNetwork,
            ),
        )
    }

    fun review(stage: String, reason: String? = null) {
        event(
            "rustore_review",
            buildMap {
                put("stage", stage)
                reason?.takeIf { it.isNotBlank() }?.let { put("reason", it.take(80)) }
            },
        )
    }

    fun error(name: String, reason: String?, extra: Map<String, Any> = emptyMap()) {
        event(
            name,
            buildMap {
                putAll(extra)
                reason?.takeIf { it.isNotBlank() }?.let { put("reason", it.take(80)) }
            },
        )
    }

    @VisibleForTesting
    internal fun setSinkForTesting(testSink: AnalyticsSink, active: Boolean = true) {
        sink = testSink
        activated.set(active)
    }

    @VisibleForTesting
    internal fun resetForTesting() {
        activated.set(false)
    }
}

