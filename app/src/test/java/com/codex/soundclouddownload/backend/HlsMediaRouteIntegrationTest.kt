package com.gxbriel.soundo.backend

import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class HlsMediaRouteIntegrationTest {
    private lateinit var directory: File
    private val host = "speed.sndcdn.com"
    private val size = 60 * 1024

    @Before fun setup() {
        SoundCloudNativeDownloader.clearDirectRouteCooldowns()
        directory = kotlin.io.path.createTempDirectory("hls-speed").toFile()
    }
    @After fun cleanup() {
        SoundCloudNativeDownloader.clearDirectRouteCooldowns()
        directory.deleteRecursively()
    }

    private fun client(
        count: Int,
        calls: AtomicInteger,
        seen: ConcurrentHashMap<Int, AtomicInteger>,
        clock: AtomicLong,
        durationNs: Long,
        status: Int = 200,
        timeout: Boolean = false,
    ): OkHttpClient = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        var code = 200
        val bytes = if (request.url.encodedPath.endsWith("playlist.m3u8")) {
            buildString {
                appendLine("#EXTM3U")
                repeat(count) { i -> appendLine("#EXTINF:10.0,"); appendLine("seg-$i.m4s") }
                appendLine("#EXT-X-ENDLIST")
            }.toByteArray()
        } else {
            val index = request.url.encodedPath.substringAfter("seg-").substringBefore(".m4s").toInt()
            calls.incrementAndGet()
            seen.computeIfAbsent(index) { AtomicInteger() }.incrementAndGet()
            clock.addAndGet(durationNs)
            if (timeout) throw SocketTimeoutException("test network timeout")
            code = status
            ByteArray(size) { index.toByte() }
        }
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
            .code(code).message("test").body(bytes.toResponseBody()).build()
    }.build()

    private suspend fun download(
        out: File, direct: OkHttpClient, proxy: OkHttpClient, clock: AtomicLong, preferConfigured: Boolean = false,
    ): Long = SoundCloudNativeDownloader.downloadHlsStream(
        proxyUrl = "socks5h://127.0.0.1:1080",
        playlistUrl = "https://$host/playlist.m3u8",
        outputFile = out, trackId = "speed", onProgress = {},
        directClientOverride = direct, proxyClientOverride = proxy,
        parallelismOverride = 1, preferConfigured = preferConfigured, sampleNanoTime = clock::get,
    )

    @Test fun comparesRoutesWithoutRefetchingOrReorderingCompletedSegments() = runBlocking {
        val clock = AtomicLong()
        val directCalls = AtomicInteger()
        val proxyCalls = AtomicInteger()
        val seen = ConcurrentHashMap<Int, AtomicInteger>()
        val count = 8
        val direct = client(count, directCalls, seen, clock, 1_000_000_000L)
        val proxy = client(count, proxyCalls, seen, clock, 300_000_000L)
        val out = File(directory, "winner.m4a")
        assertEquals(count * 10_000L, download(out, direct, proxy, clock))
        assertEquals(2, directCalls.get())
        assertEquals(6, proxyCalls.get())
        assertEquals(count, seen.size)
        assertTrue(seen.values.all { it.get() == 1 })
        assertArrayEquals(ByteArray(count * size) { (it / size).toByte() }, out.readBytes())
        assertFalse(SoundCloudNativeDownloader.isDirectHostBlocked(host))
    }

    @Test fun slowerProxyReturnsToDirectAndForcedProxyIsNotOverridden() = runBlocking {
        val clock = AtomicLong()
        val directCalls = AtomicInteger()
        val proxyCalls = AtomicInteger()
        val seen = ConcurrentHashMap<Int, AtomicInteger>()
        val count = 8
        val direct = client(count, directCalls, seen, clock, 1_000_000_000L)
        val proxy = client(count, proxyCalls, seen, clock, 2_000_000_000L)
        download(File(directory, "direct.m4a"), direct, proxy, clock)
        assertEquals(6, directCalls.get())
        assertEquals(2, proxyCalls.get())
        download(File(directory, "forced.m4a"), direct, proxy, clock, preferConfigured = true)
        assertEquals(6, directCalls.get())
        assertEquals(10, proxyCalls.get())
    }

    @Test fun adaptiveProxyTransientFailureRetriesDirect() = runBlocking {
        val clock = AtomicLong()
        val directCalls = AtomicInteger()
        val proxyCalls = AtomicInteger()
        val seen = ConcurrentHashMap<Int, AtomicInteger>()
        val count = 5
        val direct = client(count, directCalls, seen, clock, 1_000_000_000L)
        val proxy = client(count, proxyCalls, seen, clock, 300_000_000L, timeout = true)
        val out = File(directory, "retry.m4a")
        download(out, direct, proxy, clock)
        assertEquals(count, directCalls.get())
        assertEquals(1, proxyCalls.get())
        assertArrayEquals(ByteArray(count * size) { (it / size).toByte() }, out.readBytes())
    }

    @Test fun adaptiveProxyHttpDenialDoesNotRetryOrSwitchRoute() = runBlocking {
        for (status in listOf(401, 403, 429)) {
            SoundCloudNativeDownloader.clearDirectRouteCooldowns()
            val clock = AtomicLong()
            val directCalls = AtomicInteger()
            val proxyCalls = AtomicInteger()
            val seen = ConcurrentHashMap<Int, AtomicInteger>()
            val direct = client(3, directCalls, seen, clock, 1_000_000_000L)
            val proxy = client(3, proxyCalls, seen, clock, 300_000_000L, status = status)
            val failed = runCatching { download(File(directory, "status-$status.m4a"), direct, proxy, clock) }.exceptionOrNull()
            assertTrue(failed is IOException)
            assertEquals(2, directCalls.get())
            assertEquals(1, proxyCalls.get())
            assertFalse(SoundCloudNativeDownloader.isDirectHostBlocked(host))
        }
    }
}
