package com.gxbriel.soundo.ads

import android.app.Activity
import android.content.Context
import com.gxbriel.soundo.BuildConfig
import com.gxbriel.soundo.analytics.AnalyticsManager
import com.gxbriel.soundo.backend.AppLogger
import com.yandex.mobile.ads.common.AdRequest
import com.yandex.mobile.ads.common.AdRequestError
import com.yandex.mobile.ads.common.YandexAds
import com.yandex.mobile.ads.interstitial.InterstitialAd
import com.yandex.mobile.ads.interstitial.InterstitialAdEventListener
import com.yandex.mobile.ads.interstitial.InterstitialAdLoadListener
import com.yandex.mobile.ads.interstitial.InterstitialAdLoader
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

enum class AdPlacement(
    val logicalId: String,
    val adUnitId: String,
    val loadedEvent: String,
    val failedEvent: String,
) {
    MainBanner(
        logicalId = "sc_banner_main",
        adUnitId = BuildConfig.YANDEX_AD_BANNER_MAIN,
        loadedEvent = "AD_BANNER_MAIN_LOADED",
        failedEvent = "AD_BANNER_MAIN_FAILED",
    ),
    LibraryBanner(
        logicalId = "sc_banner_library",
        adUnitId = BuildConfig.YANDEX_AD_BANNER_LIBRARY,
        loadedEvent = "AD_BANNER_LIBRARY_LOADED",
        failedEvent = "AD_BANNER_LIBRARY_FAILED",
    ),
    PlayerBanner(
        logicalId = "sc_player",
        adUnitId = BuildConfig.YANDEX_AD_BANNER_PLAYER,
        loadedEvent = "AD_BANNER_PLAYER_LOADED",
        failedEvent = "AD_BANNER_PLAYER_FAILED",
    ),
}

object AdManager {
    private const val TAG = "AdManager"

    @Volatile
    var enabled: Boolean = false
        set(value) {
            field = value
            if (!value) interstitial.disable()
        }

    private val initialized = AtomicBoolean(false)
    val interstitial = InterstitialManager()

    fun initialize(context: Context) {
        if (!enabled) return
        val appContext = context.applicationContext
        if (initialized.compareAndSet(false, true)) {
            YandexAds.initialize(appContext) {
                AppLogger.i(TAG, "AD_SDK_INITIALIZED")
                AnalyticsManager.ad("ad_sdk_initialized")
                interstitial.load(appContext)
            }
        } else {
            interstitial.load(appContext)
        }
    }

    fun bannerRequest(placement: AdPlacement): AdRequest =
        AdRequest.Builder(placement.adUnitId).build()
}

class InterstitialManager {
    private companion object {
        const val TAG = "AdManager"
        const val AD_UNIT_ID = BuildConfig.YANDEX_AD_INTERSTITIAL_DOWNLOAD
        const val PREFS = "ad_manager"
        const val KEY_SUCCESSFUL_DOWNLOAD_COUNT = "successfulDownloadCount"
        const val KEY_LAST_INTERSTITIAL_SHOWN_AT = "lastInterstitialShownAt"
        const val SINGLE_DOWNLOAD_THRESHOLD = 5
        const val INTERSTITIAL_COOLDOWN_MS = 15 * 60 * 1000L
    }

    private var loader: InterstitialAdLoader? = null
    private var loadedAd: InterstitialAd? = null
    private var loading = false
    private var showing = false

    fun disable() {
        synchronized(this) {
            loadedAd?.setAdEventListener(null)
            loadedAd = null
            loading = false
        }
    }

    fun load(context: Context) {
        if (!AdManager.enabled || loading || loadedAd != null) return
        AppLogger.i(TAG, "AD_INTERSTITIAL_REQUEST")
        AnalyticsManager.ad("AD_INTERSTITIAL_REQUEST", placement = "sc_interstitial_download")
        loading = true
        val appContext = context.applicationContext
        val activeLoader = loader ?: InterstitialAdLoader(appContext).also { loader = it }
        activeLoader.loadAd(
            AdRequest.Builder(AD_UNIT_ID).build(),
            object : InterstitialAdLoadListener {
                override fun onAdLoaded(ad: InterstitialAd) {
                    loading = false
                    if (!AdManager.enabled) {
                        ad.setAdEventListener(null)
                        return
                    }
                    loadedAd = ad
                    AppLogger.i(TAG, "AD_INTERSTITIAL_LOADED")
                    AnalyticsManager.ad("AD_INTERSTITIAL_LOADED", placement = "sc_interstitial_download")
                }

                override fun onAdFailedToLoad(error: AdRequestError) {
                    loading = false
                    loadedAd = null
                    AppLogger.w(TAG, "AD_INTERSTITIAL_FAILED reason=${error.description}")
                    AnalyticsManager.ad("AD_INTERSTITIAL_FAILED", placement = "sc_interstitial_download", reason = error.description)
                }
            },
        )
    }

    fun noteSuccessfulSingleDownload(context: Context) {
        if (!AdManager.enabled) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val lastShownAt = prefs.getLong(KEY_LAST_INTERSTITIAL_SHOWN_AT, 0L)
        if (lastShownAt > 0L && System.currentTimeMillis() - lastShownAt < INTERSTITIAL_COOLDOWN_MS) {
            AppLogger.i(TAG, "AD_SOLO_COUNT_SKIPPED_COOLDOWN")
            return
        }
        val next = prefs.getInt(KEY_SUCCESSFUL_DOWNLOAD_COUNT, 0) + 1
        prefs.edit().putInt(KEY_SUCCESSFUL_DOWNLOAD_COUNT, next).apply()
        AppLogger.i(TAG, "AD_SOLO_COUNT count=$next")
    }

    fun shouldGateSingleDownload(context: Context): Boolean {
        if (!AdManager.enabled) return false
        val count = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt(KEY_SUCCESSFUL_DOWNLOAD_COUNT, 0)
        return count >= SINGLE_DOWNLOAD_THRESHOLD - 1
    }

    suspend fun showBeforePlaylistDownload(
        activity: Activity,
        playlistSize: Int,
    ) {
        if (!AdManager.enabled) return
        AppLogger.i(TAG, "AD_BEFORE_PLAYLIST_DOWNLOAD")
        AnalyticsManager.ad("AD_BEFORE_PLAYLIST_DOWNLOAD", placement = "sc_interstitial_download")
        if (playlistSize <= 0) return
        AppLogger.i(TAG, "AD_INTERSTITIAL_ELIGIBLE reason=PLAYLIST")
        showIfAvailable(activity, resetSingleCounter = true)
    }

    suspend fun showBeforeSingleDownloadIfNeeded(activity: Activity) {
        if (!AdManager.enabled) return
        if (!shouldGateSingleDownload(activity)) return
        AppLogger.i(TAG, "AD_INTERSTITIAL_ELIGIBLE reason=SOLO_THRESHOLD")
        showIfAvailable(activity, resetSingleCounter = true)
    }

    private suspend fun showIfAvailable(
        activity: Activity,
        resetSingleCounter: Boolean,
    ) {
        if (!AdManager.enabled) return
        val prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val lastShownAt = prefs.getLong(KEY_LAST_INTERSTITIAL_SHOWN_AT, 0L)
        val remaining = INTERSTITIAL_COOLDOWN_MS - (now - lastShownAt)
        if (remaining > 0L) {
            AppLogger.i(TAG, "AD_INTERSTITIAL_SKIPPED_COOLDOWN remainingMs=$remaining")
            AnalyticsManager.ad("AD_INTERSTITIAL_SKIPPED_COOLDOWN", placement = "sc_interstitial_download")
            load(activity.applicationContext)
            return
        }
        val ad = loadedAd
        if (ad == null) {
            AppLogger.w(TAG, "AD_INTERSTITIAL_FAILED reason=not_loaded")
            AnalyticsManager.ad("AD_INTERSTITIAL_FAILED", placement = "sc_interstitial_download", reason = "not_loaded")
            load(activity.applicationContext)
            return
        }
        synchronized(this) {
            if (showing || loadedAd !== ad) return
            showing = true
            loadedAd = null
        }
        suspendCancellableCoroutine { continuation ->
            var resumed = false
            var adShown = false
            fun resumeOnce() {
                if (!resumed) {
                    resumed = true
                    showing = false
                    if (adShown) {
                        prefs.edit()
                            .putLong(KEY_LAST_INTERSTITIAL_SHOWN_AT, System.currentTimeMillis())
                            .putInt(KEY_SUCCESSFUL_DOWNLOAD_COUNT, 0)
                            .apply()
                        AppLogger.i(TAG, "AD_INTERSTITIAL_COOLDOWN_STARTED durationMs=$INTERSTITIAL_COOLDOWN_MS")
                        AppLogger.i(TAG, "AD_INTERSTITIAL_COUNTER_RESET")
                    }
                    load(activity.applicationContext)
                    continuation.resume(Unit)
                }
            }
            ad.setAdEventListener(
                object : InterstitialAdEventListener {
                    override fun onAdShown() {
                        adShown = true
                        AppLogger.i(TAG, "AD_INTERSTITIAL_SHOWN")
                        AnalyticsManager.ad("AD_INTERSTITIAL_SHOWN", placement = "sc_interstitial_download")
                    }

                    override fun onAdFailedToShow(error: com.yandex.mobile.ads.common.AdError) {
                        AppLogger.w(TAG, "AD_INTERSTITIAL_FAILED reason=${error.description}")
                        AnalyticsManager.ad("AD_INTERSTITIAL_FAILED", placement = "sc_interstitial_download", reason = error.description)
                        resumeOnce()
                    }

                    override fun onAdDismissed() {
                        AppLogger.i(TAG, "AD_INTERSTITIAL_DISMISSED")
                        AnalyticsManager.ad("AD_INTERSTITIAL_DISMISSED", placement = "sc_interstitial_download")
                        resumeOnce()
                    }

                    override fun onAdClicked() = Unit
                    override fun onAdImpression(impressionData: com.yandex.mobile.ads.common.ImpressionData?) = Unit
                },
            )
            continuation.invokeOnCancellation {
                showing = false
                ad.setAdEventListener(null)
                load(activity.applicationContext)
            }
            runCatching { ad.show(activity) }.onFailure {
                AppLogger.w(TAG, "AD_INTERSTITIAL_FAILED reason=${it.message}")
                AnalyticsManager.ad("AD_INTERSTITIAL_FAILED", placement = "sc_interstitial_download", reason = it.message)
                resumeOnce()
            }
        }
    }
}

