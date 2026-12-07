package com.gxbriel.soundo.ads

import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.gxbriel.soundo.analytics.AnalyticsManager
import com.gxbriel.soundo.backend.AppLogger
import com.yandex.mobile.ads.banner.BannerAdEventListener
import com.yandex.mobile.ads.banner.BannerAdSize
import com.yandex.mobile.ads.banner.BannerAdView
import com.yandex.mobile.ads.common.AdRequestError
import com.yandex.mobile.ads.common.ImpressionData

@Composable
fun AdBannerHost(
    placement: AdPlacement,
    modifier: Modifier = Modifier,
    active: Boolean = true,
) {
    if (!AdManager.enabled) return
    var visible by remember(placement) { mutableStateOf(true) }
    if (!visible) return

    key(placement.logicalId) {
        var adViewRef by remember { mutableStateOf<BannerAdView?>(null) }
        DisposableEffect(placement.logicalId) {
            onDispose {
                runCatching { adViewRef?.destroy() }
                adViewRef = null
            }
        }
        AndroidView(
            modifier = modifier
                .fillMaxWidth()
                .then(if (active) Modifier.heightIn(min = 50.dp) else Modifier.height(0.dp)),
            factory = { context ->
                BannerAdView(context).apply {
                    adViewRef = this
                    visibility = if (active) View.VISIBLE else View.GONE
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    )
                    setAdSize(BannerAdSize.fixed(context, 320, 50))
                    setBannerAdEventListener(
                        object : BannerAdEventListener {
                            override fun onAdLoaded() {
                                AppLogger.i("AdManager", placement.loadedEvent)
                                AnalyticsManager.ad(placement.loadedEvent, placement = placement.logicalId)
                            }

                            override fun onAdFailedToLoad(error: AdRequestError) {
                                visible = false
                                AppLogger.w("AdManager", "${placement.failedEvent} reason=${error.description}")
                                AnalyticsManager.ad(placement.failedEvent, placement = placement.logicalId, reason = error.description)
                            }

                            override fun onAdClicked() = Unit
                            override fun onImpression(data: ImpressionData?) {
                                val shownEvent = placement.loadedEvent.removeSuffix("_LOADED") + "_SHOWN"
                                AppLogger.i("AdManager", shownEvent)
                                AnalyticsManager.ad(shownEvent, placement = placement.logicalId)
                            }
                        },
                    )
                    loadAd(AdManager.bannerRequest(placement))
                }
            },
            update = { view ->
                val targetVisibility = if (active) View.VISIBLE else View.GONE
                if (view.visibility != targetVisibility) {
                    view.visibility = targetVisibility
                }
            },
        )
    }
}

