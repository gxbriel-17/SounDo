package com.gxbriel.soundo.network

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.common.util.UnstableApi
import coil3.ImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.gxbriel.soundo.backend.AppLogger
import com.gxbriel.soundo.backend.ByeDpiEngine
import okhttp3.OkHttpClient
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.util.concurrent.TimeUnit

/**
 * Central network dispatcher for source-aware routing.
 *
 * The local ByeByeDPI/SOCKS route is allowed only for SoundCloud hosts.
 * RuTube and all other hosts must stay DIRECT even while the local proxy is running.
 */
object SoundoNetworkDispatcher {
    private const val TAG = "SoundoNetworkDispatcher"
    const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
    const val RUTUBE_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    fun isSoundCloudHost(host: String): Boolean {
        val lower = host.lowercase()
        return lower == "soundcloud.com" ||
                lower.endsWith(".soundcloud.com") ||
                lower == "sndcdn.com" ||
                lower.endsWith(".sndcdn.com") ||
                lower == "snd.sc" ||
                lower.endsWith(".snd.sc")
    }

    fun isRutubeHost(host: String): Boolean {
        val lower = host.lowercase()
        return lower == "rutube.ru" ||
                lower.endsWith(".rutube.ru") ||
                lower == "rutubelist.ru" ||
                lower.endsWith(".rutubelist.ru") ||
                lower == "rutube.video" ||
                lower.endsWith(".rutube.video")
    }

    fun isSoundCloudUrl(url: String?): Boolean = hostOf(url)?.let(::isSoundCloudHost) == true

    fun isRutubeUrl(url: String?): Boolean = hostOf(url)?.let(::isRutubeHost) == true

    private fun hostOf(url: String?): String? = runCatching {
        if (url.isNullOrBlank()) return@runCatching null
        URI(url).host
    }.getOrNull()

    fun activeSoundCloudProxy(): Proxy? {
        val ep = ByeDpiEngine.getInstance().proxyEndpoint()
        return if (ep != null && ByeDpiEngine.getInstance().isRunning()) {
            Proxy(Proxy.Type.SOCKS, InetSocketAddress(ep.host, ep.port))
        } else {
            null
        }
    }

    fun proxyForUrl(url: String?): Proxy? = if (isSoundCloudUrl(url)) activeSoundCloudProxy() else null

    fun routeNameForUrl(url: String?): String = if (proxyForUrl(url) != null) "BYEDPI" else "DIRECT"


    /**
     * SOCKS ProxySelector strictly scoped to SoundCloud domains.
     * RuTube and all other domains ALWAYS resolve to Proxy.NO_PROXY (DIRECT).
     */
    val soundoProxySelector: ProxySelector = object : ProxySelector() {
        override fun select(uri: URI?): List<Proxy> {
            val host = uri?.host.orEmpty()
            if (isSoundCloudHost(host)) {
                val ep = ByeDpiEngine.getInstance().proxyEndpoint()
                if (ep != null && ByeDpiEngine.getInstance().isRunning()) {
                    AppLogger.i(TAG, "PROXY_ROUTE host=$host route=BYEDPI proxy=${ep.host}:${ep.port}")
                    return listOf(
                        Proxy(Proxy.Type.SOCKS, InetSocketAddress(ep.host, ep.port)),
                        Proxy.NO_PROXY
                    )
                }
            }
            // RuTube and everything else goes STRICTLY DIRECT
            return listOf(Proxy.NO_PROXY)
        }

        override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: IOException?) {
            AppLogger.w(TAG, "Proxy connect failed to $uri: ${ioe?.message}")
        }
    }

    /**
     * Dedicated direct OkHttpClient with NO PROXY and standard headers.
     * Guaranteed to never route through ByeByeDPI/SOCKS.
     */
    val directOkHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .proxy(Proxy.NO_PROXY)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .addInterceptor { chain ->
                val original = chain.request()
                val host = original.url.host
                val reqBuilder = original.newBuilder()
                    .header("User-Agent", USER_AGENT)
                    .header("Accept-Language", "ru-RU,ru;q=0.9,en-US;q=0.8,en;q=0.7")
                if (isRutubeHost(host)) {
                    reqBuilder.header("Referer", "https://rutube.ru/")
                }
                chain.proceed(reqBuilder.build())
            }
            .build()
    }

    /**
     * Shared OkHttpClient with host-aware proxy selection and headers:
     * - SoundCloud hosts: ByeDPI SOCKS proxy + Referer: https://soundcloud.com/
     * - RuTube hosts: DIRECT + Referer: https://rutube.ru/
     * - Others: DIRECT + standard headers
     */
    val sharedOkHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .proxySelector(soundoProxySelector)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .addInterceptor { chain ->
                val original = chain.request()
                val host = original.url.host
                val reqBuilder = original.newBuilder()
                    .header("User-Agent", USER_AGENT)
                    .header("Accept-Language", "en-US,en;q=0.9,ru;q=0.8")

                if (isSoundCloudHost(host)) {
                    reqBuilder.header("Referer", "https://soundcloud.com/")
                } else if (isRutubeHost(host)) {
                    reqBuilder.header("Referer", "https://rutube.ru/")
                }

                chain.proceed(reqBuilder.build())
            }
            .build()
    }

    @OptIn(UnstableApi::class)
    fun createMediaDataSourceFactory(context: Context): DataSource.Factory {
        val httpDataSourceFactory = OkHttpDataSource.Factory(sharedOkHttpClient)
            .setUserAgent(USER_AGENT)
        return DefaultDataSource.Factory(context.applicationContext, httpDataSourceFactory)
    }

    private var globalImageLoader: ImageLoader? = null
    private val imageLoaderLock = Any()

    fun getImageLoader(context: Context): ImageLoader {
        return synchronized(imageLoaderLock) {
            globalImageLoader ?: ImageLoader.Builder(context.applicationContext)
                .components {
                    add(
                        OkHttpNetworkFetcherFactory(
                            callFactory = { sharedOkHttpClient }
                        )
                    )
                }
                .build().also { globalImageLoader = it }
        }
    }

    fun getActiveSoundCloudProxyUrl(): String? {
        val ep = ByeDpiEngine.getInstance().proxyEndpoint()
        return if (ep != null && ByeDpiEngine.getInstance().isRunning()) {
            "socks5h://${ep.host}:${ep.port}"
        } else {
            null
        }
    }


    @Deprecated("Use getActiveMusicProxyUrl() and only for music service requests")
    fun getActiveProxyUrl(): String? = getActiveSoundCloudProxyUrl()
}
