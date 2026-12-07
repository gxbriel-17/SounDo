package com.gxbriel.soundo.backend

import android.content.Context
import com.gxbriel.soundo.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetSocketAddress
import java.net.Proxy
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class CachedClientId(
    val value: String,
    val timestampMs: Long,
)

sealed class ClientIdError(message: String) : Exception(message) {
    data object NoClientIdFound : ClientIdError("Не удалось подготовить подключение")
    data object DiscoveryFailed : ClientIdError("Не удалось обновить параметры подключения")
    data object NetworkUnavailable : ClientIdError("Музыкальный сервис временно недоступен")
    data object InvalidClientId : ClientIdError("Параметры подключения устарели")
}

interface SoundCloudClientIdCache {
    fun read(): CachedClientId?
    fun save(value: String, timestampMs: Long)
    fun clear()
}

interface SoundCloudClientIdTextFetcher {
    suspend fun fetch(url: String, headers: Map<String, String> = emptyMap()): String
}

interface SoundCloudClientIdValidator {
    suspend fun validate(clientId: String): Boolean
}

interface SoundCloudClientIdDiscovery {
    suspend fun discover(): String
}

class SoundCloudClientIdProvider(
    private val cache: SoundCloudClientIdCache,
    private val discovery: SoundCloudClientIdDiscovery,
    private val buildConfigClientId: () -> String = { BuildConfig.SOUNDCLOUD_CLIENT_ID },
    private val nowMs: () -> Long = { System.currentTimeMillis() },
) {
    @Volatile private var inMemoryClientId: String? = null

    suspend fun getClientId(): String = withContext(Dispatchers.IO) {
        AppLogger.i(TAG, "SC_CLIENT_ID_REQUEST")

        inMemoryClientId?.let {
            AppLogger.i(TAG, "SC_CLIENT_ID_CACHE_HIT")
            AppLogger.i(TAG, "SC_CLIENT_ID_SOURCE=CACHE")
            return@withContext it
        }

        val buildConfigValue = buildConfigClientId().trim()
        if (buildConfigValue.isNotBlank()) {
            AppLogger.i(TAG, "SC_CLIENT_ID_SOURCE=BUILD_CONFIG")
            cache.save(buildConfigValue, nowMs())
            inMemoryClientId = buildConfigValue
            return@withContext buildConfigValue
        }

        val cached = cache.read()
        if (cached != null) {
            if (!cached.isExpired(nowMs())) {
                AppLogger.i(TAG, "SC_CLIENT_ID_CACHE_HIT")
                AppLogger.i(TAG, "SC_CLIENT_ID_SOURCE=CACHE")
                inMemoryClientId = cached.value
                return@withContext cached.value
            }
            AppLogger.i(TAG, "SC_CLIENT_ID_CACHE_EXPIRED")
        }

        return@withContext runCatching {
            AppLogger.i(TAG, "SC_CLIENT_ID_SOURCE=DISCOVERY")
            discovery.discover().also {
                cache.save(it, nowMs())
                inMemoryClientId = it
                AppLogger.i(TAG, "SC_CLIENT_ID_DISCOVERY_SUCCESS")
            }
        }.getOrElse { error ->
            AppLogger.w(TAG, "SC_CLIENT_ID_DISCOVERY_FAILED")
            when {
                cached != null -> {
                    AppLogger.i(TAG, "SC_CLIENT_ID_SOURCE=CACHE")
                    cached.value
                }
                error is IOException -> throw ClientIdError.NetworkUnavailable
                else -> throw ClientIdError.NoClientIdFound
            }
        }
    }

    private val refreshMutex = Mutex()
    @Volatile private var lastRefreshAtMs: Long = 0L

    suspend fun refreshClientId(): String = withContext(Dispatchers.IO) {
        refreshMutex.withLock {
            val now = nowMs()
            if (inMemoryClientId != null && (now - lastRefreshAtMs) < 2000L) {
                return@withLock inMemoryClientId!!
            }

            AppLogger.i(TAG, "SC_CLIENT_ID_REFRESH_REQUEST")
            inMemoryClientId = null
            cache.clear()
            runCatching {
                AppLogger.i(TAG, "SC_CLIENT_ID_SOURCE=DISCOVERY")
                discovery.discover().also {
                    cache.save(it, now)
                    inMemoryClientId = it
                    lastRefreshAtMs = now
                    AppLogger.i(TAG, "SC_CLIENT_ID_DISCOVERY_SUCCESS")
                }
            }.getOrElse {
                getClientId()
            }
        }
    }

    fun invalidateCache() {
        inMemoryClientId = null
        cache.clear()
    }

    companion object {
        private const val TAG = "SCClientId"
        private const val PREFS = "soundcloud_client_id_cache"
        private const val KEY_VALUE = "soundcloud_client_id_cache"
        private const val KEY_TIMESTAMP = "soundcloud_client_id_timestamp"
        private val CACHE_TTL_MS = TimeUnit.DAYS.toMillis(7)
        fun create(context: Context): SoundCloudClientIdProvider {
            return create(context, proxyUrl = null)
        }

        fun create(context: Context, proxyUrl: String?): SoundCloudClientIdProvider {
            val appContext = context.applicationContext
            val proxy = proxyUrl?.toHttpProxy()
            return SoundCloudClientIdProvider(
                cache = SharedPreferencesSoundCloudClientIdCache(appContext),
                discovery = SoundCloudWebAssetClientIdDiscovery(
                    proxy = proxy,
                    fetcher = OkHttpSoundCloudClientIdTextFetcher(proxy = proxy),
                    validator = ApiV2SoundCloudClientIdValidator(proxy = proxy),
                ),
            )
        }
    }

    private fun CachedClientId.isExpired(nowMs: Long): Boolean {
        return nowMs - timestampMs > CACHE_TTL_MS
    }

    private class SharedPreferencesSoundCloudClientIdCache(
        private val context: Context,
    ) : SoundCloudClientIdCache {
        override fun read(): CachedClientId? {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val value = prefs.getString(KEY_VALUE, null).orEmpty()
            val timestamp = prefs.getLong(KEY_TIMESTAMP, 0L)
            return value.takeIf { it.isNotBlank() }?.let { CachedClientId(it, timestamp) }
        }

        override fun save(value: String, timestampMs: Long) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_VALUE, value)
                .putLong(KEY_TIMESTAMP, timestampMs)
                .apply()
        }

        override fun clear() {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_VALUE)
                .remove(KEY_TIMESTAMP)
                .apply()
        }
    }
}

private class SoundCloudWebAssetClientIdDiscovery(
    private val proxy: Proxy? = null,
    private val fetcher: SoundCloudClientIdTextFetcher = OkHttpSoundCloudClientIdTextFetcher(),
    private val validator: SoundCloudClientIdValidator = ApiV2SoundCloudClientIdValidator(),
) : SoundCloudClientIdDiscovery {
    override suspend fun discover(): String = withContext(Dispatchers.IO) {
        AppLogger.i(TAG, "SC_CLIENT_ID_DISCOVERY_START")

        val homepage = runCatching { fetcher.fetch(HOME_URL, BASE_HEADERS) }
            .getOrElse { error ->
                throw when (error) {
                    is IOException -> ClientIdError.NetworkUnavailable
                    is ClientIdError -> error
                    else -> ClientIdError.DiscoveryFailed
                }
            }

        val scriptUrls = extractScriptUrls(homepage)
        val candidates = linkedSetOf<String>()
        candidates += extractCandidates(homepage)

        for (scriptUrl in scriptUrls) {
            val script = runCatching { fetcher.fetch(scriptUrl, BASE_HEADERS) }.getOrNull() ?: continue
            candidates += extractCandidates(script)
        }

        for (candidate in candidates) {
            if (!candidate.matches(CLIENT_ID_REGEX)) continue
            val valid = runCatching { validator.validate(candidate) }.getOrDefault(false)
            if (valid) {
                return@withContext candidate
            }
            AppLogger.w(TAG, "SC_CLIENT_ID_DISCOVERY_FAILED")
        }

        throw ClientIdError.NoClientIdFound
    }

    private fun extractScriptUrls(webpage: String): List<String> {
        return SCRIPT_SRC_REGEX.findAll(webpage)
            .mapNotNull { match ->
                val raw = match.groupValues[1].trim()
                raw.takeIf { it.isNotBlank() }?.let { resolveUrl(HOME_URL, it) }
            }
            .distinct()
            .toList()
    }

    private fun extractCandidates(content: String): Set<String> {
        val matches = linkedSetOf<String>()
        CLIENT_ID_PATTERNS.forEach { pattern ->
            pattern.findAll(content).forEach { match ->
                match.groups[1]?.value?.let(matches::add)
            }
        }
        return matches
    }
}

private class OkHttpSoundCloudClientIdTextFetcher(
    proxy: Proxy? = null,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .apply { if (proxy != null) this.proxy(proxy) }
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .build(),
) : SoundCloudClientIdTextFetcher {
    override suspend fun fetch(url: String, headers: Map<String, String>): String = withContext(Dispatchers.IO) {
        val requestBuilder = Request.Builder().url(url)
        headers.forEach { (name, value) ->
            requestBuilder.header(name, value)
        }
        client.newCall(requestBuilder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code} for $url")
            }
            response.body?.string().orEmpty()
        }
    }
}

private class ApiV2SoundCloudClientIdValidator(
    proxy: Proxy? = null,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .apply { if (proxy != null) this.proxy(proxy) }
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .build(),
) : SoundCloudClientIdValidator {
    override suspend fun validate(clientId: String): Boolean = withContext(Dispatchers.IO) {
        val resolveUrl = "https://api-v2.soundcloud.com/resolve".toHttpUrlOrNull()
            ?.newBuilder()
            ?.addQueryParameter("url", TEST_URL)
            ?.addQueryParameter("client_id", clientId)
            ?.build()
            ?: return@withContext false

        client.newCall(
            Request.Builder()
                .url(resolveUrl)
                .header("Accept", "application/json")
                .header("User-Agent", USER_AGENT)
                .header("Referer", HOME_URL)
                .build(),
        ).execute().use { response ->
            response.isSuccessful
        }
    }
}

private fun resolveUrl(baseUrl: String, src: String): String {
    return when {
        src.startsWith("http://") || src.startsWith("https://") -> src
        src.startsWith("//") -> "https:$src"
        src.startsWith("/") -> "https://soundcloud.com$src"
        else -> baseUrl.trimEnd('/') + "/" + src.trimStart('/')
    }
}

private val SCRIPT_SRC_REGEX = Regex("""<script[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
private val CLIENT_ID_PATTERNS = listOf(
    Regex("""client_id\s*[:=]\s*["']([0-9A-Za-z]{32})["']"""),
    Regex("""clientId\s*[:=]\s*["']([0-9A-Za-z]{32})["']"""),
)
private val CLIENT_ID_REGEX = Regex("""[0-9A-Za-z]{32}""")

private const val TAG = "SCClientId"
private const val HOME_URL = "https://soundcloud.com/"
private const val TEST_URL = "https://soundcloud.com/hymbeats/why-u-mad"
private const val USER_AGENT = "Mozilla/5.0"
private val BASE_HEADERS = mapOf(
    "User-Agent" to USER_AGENT,
    "Referer" to HOME_URL,
)

private fun String.toHttpProxy(): Proxy? {
    val clean = replace("socks5h://", "").replace("socks5://", "").replace("http://", "")
    val parts = clean.split(":")
    val host = parts.getOrNull(0).orEmpty()
    val port = parts.getOrNull(1)?.toIntOrNull() ?: return null
    if (host.isBlank() || port <= 0) return null
    return Proxy(Proxy.Type.SOCKS, InetSocketAddress(host, port))
}

