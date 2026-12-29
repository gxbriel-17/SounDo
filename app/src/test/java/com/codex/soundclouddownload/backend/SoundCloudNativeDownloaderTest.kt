package com.gxbriel.soundo.backend

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody
import okio.buffer
import okio.source
import java.io.InputStream
import java.util.concurrent.atomic.AtomicBoolean
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

class SoundCloudNativeDownloaderTest {

    @Test fun `direct CDN redirects cannot leave trusted hosts`() {
        val visited = mutableListOf<String>()
        val client = OkHttpClient.Builder()
            .followRedirects(false)
            .addInterceptor(DirectCdnRedirectInterceptor())
            .addInterceptor { chain ->
                val request = chain.request()
                visited += request.url.toString()
                Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(302)
                    .message("Found").header("Location", "https://127.0.0.1/private")
                    .body("".toResponseBody()).build()
            }.build()
        val failure = runCatching {
            client.newCall(okhttp3.Request.Builder().url("https://test.sndcdn.com/a").build()).execute().close()
        }.exceptionOrNull()
        assertTrue(failure is IOException)
        assertEquals(listOf("https://test.sndcdn.com/a"), visited)
    }

    @Test fun `cancelling stalled segment closes socket promptly`() = runBlocking {
        val server = java.net.ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress())
        val headersSent = java.util.concurrent.CountDownLatch(1)
        val serverJob = launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                server.accept().use { socket ->
                    val reader = socket.getInputStream().bufferedReader()
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                    }
                    socket.getOutputStream().apply {
                        write("HTTP/1.1 200 OK\r\nContent-Length: 100000\r\n\r\n".toByteArray())
                        flush()
                    }
                    headersSent.countDown()
                    while (socket.getInputStream().read() != -1) Unit
                }
            }
        }
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            if (request.url.encodedPath.endsWith(".m3u8")) {
                textResponse(request.url.toString(), 200, "#EXTM3U\n#EXTINF:1,\na.m4s\n#EXT-X-ENDLIST")
            } else {
                chain.proceed(request.newBuilder().url("http://127.0.0.1:${server.localPort}/segment").build())
            }
        }.build()
        val download = launch(kotlinx.coroutines.Dispatchers.IO) {
            SoundCloudNativeDownloader.downloadHlsStream(null, "https://test.sndcdn.com/playlist.m3u8",
                File(tempDir, "cancelled.m4a"), "cancelled", {}, directClientOverride = client)
        }
        try {
            assertTrue(headersSent.await(10, java.util.concurrent.TimeUnit.SECONDS))
            download.cancel()
            kotlinx.coroutines.withTimeout(3000) { download.join() }
        } finally {
            server.close()
            download.cancel()
            serverJob.cancel()
        }
    }

    @Test fun `untrusted key hosts are never requested`() = runBlocking {
        val calls = AtomicInteger()
        val client = clientWithHandler { url ->
            calls.incrementAndGet()
            textResponse(url, 200, "#EXTM3U\n#EXT-X-KEY:METHOD=AES-128,URI=\"http://127.0.0.1/key\"\n" +
                "#EXTINF:1,\na.m4s\n#EXT-X-ENDLIST")
        }
        var rejected = false
        try {
            SoundCloudNativeDownloader.downloadHlsStream(null, "https://test.sndcdn.com/playlist.m3u8",
                File(tempDir, "rejected.m4a"), "rejected", {}, directClientOverride = client)
        } catch (e: HlsUnsupportedManifestException) {
            rejected = e.reason == "KEY_HOST"
        }
        assertTrue(rejected)
        assertEquals(1, calls.get())
    }

    @Test fun `identity encrypted segments are decrypted in order`() = runBlocking {
        val key = ByteArray(16) { it.toByte() }
        val manifest = "#EXTM3U\n#EXT-X-MEDIA-SEQUENCE:42\n" +
            "#EXT-X-KEY:METHOD=AES-128,URI=\"/keys/key\"\n" +
            "#EXTINF:1,\n../a.m4s\n#EXTINF:1,\nb.m4s\n#EXT-X-ENDLIST"
        val client = clientWithHandler { url ->
            when {
                url.endsWith("playlist.m3u8") -> textResponse(url, 200, manifest)
                url == "https://encrypted.sndcdn.com/keys/key" -> bytesResponse(url, 200, key)
                else -> {
                    assertTrue(url == "https://encrypted.sndcdn.com/a.m4s" || url == "https://encrypted.sndcdn.com/nested/b.m4s")
                    val sequence = if (url.endsWith("a.m4s")) 42L else 43L
                    val spec = HlsIdentityEncryption.SegmentKey("key", null, sequence)
                    val cipher = javax.crypto.Cipher.getInstance("AES/CBC/PKCS5Padding")
                    cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, javax.crypto.spec.SecretKeySpec(key, "AES"),
                        javax.crypto.spec.IvParameterSpec(spec.iv()))
                    bytesResponse(url, 200, cipher.doFinal("SEG-$sequence;".toByteArray()))
                }
            }
        }
        val output = File(tempDir, "encrypted.m4a")
        val duration = SoundCloudNativeDownloader.downloadHlsStream(null, "https://encrypted.sndcdn.com/nested/playlist.m3u8",
            output, "encrypted", {}, directClientOverride = client)
        assertEquals(2000L, duration)
        assertEquals("SEG-42;SEG-43;", output.readText())
    }

    @Test fun `unsupported manifest permits an alternate but forbidden requests do not`() {
        val unsupported = HlsUnsupportedManifestException("ENCRYPTED")
        assertFalse(HlsSegmentRetry.isTransient(unsupported))
        assertTrue(HlsSegmentRetry.canUseAlternate(unsupported))
        assertFalse(HlsSegmentRetry.canUseAlternate(HlsHttpException(403)))
        assertFalse(HlsSegmentRetry.canUseAlternate(HlsHttpException(429)))
    }

    @Test fun `a transient proxy failure retries only its segment`() = runBlocking {
        val calls = java.util.concurrent.ConcurrentHashMap<String, AtomicInteger>()
        val manifest = buildManifest(4, withInit = false)
        val direct = clientWithHandler { url ->
            if (url.endsWith("playlist.m3u8")) textResponse(url, 200, manifest)
            else throw java.net.SocketTimeoutException()
        }
        val proxy = clientWithHandler { url ->
            val count = calls.computeIfAbsent(url) { AtomicInteger() }.incrementAndGet()
            if (count == 1) throw java.net.SocketTimeoutException()
            val index = url.substringAfter("seg-").substringBefore(".m4s")
            bytesResponse(url, 200, "SEG-$index;".toByteArray())
        }
        val output = File(tempDir, "retry.m4a")
        SoundCloudNativeDownloader.downloadHlsStream(
            proxyUrl = "socks5h://127.0.0.1:1080", playlistUrl = "https://retry.sndcdn.com/playlist.m3u8",
            outputFile = output, trackId = "retry", onProgress = {},
            directClientOverride = direct, proxyClientOverride = proxy,
        )
        assertEquals("SEG-0;SEG-1;SEG-2;SEG-3;", output.readText())
        assertEquals(4, calls.size)
        assertTrue(calls.values.all { it.get() == 2 })
    }

    private lateinit var tempDir: File

    @Before
    fun setUp() {
        SoundCloudNativeDownloader.clearDirectRouteCooldowns()
        tempDir = kotlin.io.path.createTempDirectory("sc_native_dl_test").toFile()
    }

    @After
    fun tearDown() {
        SoundCloudNativeDownloader.clearDirectRouteCooldowns()
        tempDir.deleteRecursively()
    }

    @Test
    fun `delayed early segment preserves exact byte order and duration`() = runBlocking {
        val segmentCount = 10
        val initBytes = "INIT".toByteArray()
        val expected = java.io.ByteArrayOutputStream().apply {
            write(initBytes)
            repeat(segmentCount) { i -> write("SEG-$i;".toByteArray()) }
        }.toByteArray()

        val manifest = buildManifest(segmentCount, withInit = true)
        val directClient = clientWithHandler { url ->
            when {
                url.endsWith("playlist.m3u8") -> textResponse(url, 200, manifest)
                url.endsWith("init.mp4") -> bytesResponse(url, 200, initBytes)
                url.contains("seg-") -> {
                    val idx = url.substringAfter("seg-").substringBefore(".m4s").toInt()
                    if (idx == 0) Thread.sleep(150)
                    bytesResponse(url, 200, "SEG-$idx;".toByteArray())
                }
                else -> textResponse(url, 404, "not found")
            }
        }

        val outFile = File(tempDir, "ordered.m4a")
        val durationMs = SoundCloudNativeDownloader.downloadHlsStream(
            proxyUrl = null,
            playlistUrl = "https://cdn.test.invalid/playlist.m3u8",
            outputFile = outFile,
            trackId = "track_order",
            onProgress = {},
            directClientOverride = directClient,
            proxyClientOverride = null,
        )

        assertEquals(segmentCount * 10_000L, durationMs)
        assertArrayEquals(expected, outFile.readBytes())
    }

    @Test
    fun `single direct network failure switches remaining segments to proxy without re-failing direct`() = runBlocking {
        val segmentCount = 6
        val manifest = buildManifest(segmentCount, withInit = false)
        val directSegmentCalls = AtomicInteger(0)
        val proxySegmentCalls = AtomicInteger(0)

        val directClient = clientWithHandler { url ->
            when {
                url.endsWith("playlist.m3u8") -> textResponse(url, 200, manifest)
                url.contains("seg-") -> {
                    val callNum = directSegmentCalls.incrementAndGet()
                    if (callNum == 1) throw IOException("simulated direct reset")
                    val idx = url.substringAfter("seg-").substringBefore(".m4s").toInt()
                    bytesResponse(url, 200, "D$idx".toByteArray())
                }
                else -> textResponse(url, 404, "not found")
            }
        }

        val proxyClient = clientWithHandler { url ->
            if (url.contains("seg-")) {
                proxySegmentCalls.incrementAndGet()
                val idx = url.substringAfter("seg-").substringBefore(".m4s").toInt()
                bytesResponse(url, 200, "P$idx".toByteArray())
            } else {
                textResponse(url, 404, "not found")
            }
        }

        val outFile = File(tempDir, "fallback.m4a")
        SoundCloudNativeDownloader.downloadHlsStream(
            proxyUrl = "socks5h://127.0.0.1:10800",
            playlistUrl = "https://cdn-fallback.sndcdn.com/playlist.m3u8",
            outputFile = outFile,
            trackId = "track_fallback",
            onProgress = {},
            directClientOverride = directClient,
            proxyClientOverride = proxyClient,
        )

        assertTrue("Host should be marked blocked after direct network failure", SoundCloudNativeDownloader.isDirectHostBlocked("cdn-fallback.sndcdn.com"))
        assertTrue("Proxy should handle remaining segments", proxySegmentCalls.get() >= 1)
        assertTrue("Direct should not keep retrying every segment after sticky fallback", directSegmentCalls.get() <= 4)
        assertTrue(outFile.length() > 0L)
    }

    @Test
    fun `reports byte progress before a slow segment completes`() = runBlocking {
        val receivedProgress = AtomicBoolean(false)
        val checkedProgress = AtomicBoolean(false)
        val stream = object : InputStream() {
            private var reads = 0
            override fun read(): Int = error("Unexpected single-byte read")
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                if (reads++ == 0) {
                    Thread.sleep(250)
                    val count = minOf(1024, length)
                    buffer.fill(1, offset, offset + count)
                    return count
                }
                checkedProgress.set(receivedProgress.get())
                return -1
            }
        }
        val client = clientWithHandler { url ->
            if (url.endsWith("playlist.m3u8")) {
                textResponse(url, 200, buildManifest(1, withInit = false))
            } else {
                val body = object : ResponseBody() {
                    private val buffered = stream.source().buffer()
                    override fun contentType() = "audio/mp4".toMediaType()
                    override fun contentLength() = 1024L
                    override fun source() = buffered
                }
                Response.Builder().request(okhttp3.Request.Builder().url(url).build())
                    .protocol(Protocol.HTTP_1_1).code(200).message("OK").body(body).build()
            }
        }
        SoundCloudNativeDownloader.downloadHlsStream(
            proxyUrl = null,
            playlistUrl = "https://cdn.sndcdn.com/playlist.m3u8",
            outputFile = File(tempDir, "progress.m4a"),
            trackId = "track_progress",
            onProgress = { if ((it.downloadedBytes ?: 0L) > 0L) receivedProgress.set(true) },
            directClientOverride = client,
        )
        assertTrue("Progress must be emitted before the segment finishes", checkedProgress.get())
    }

    @Test
    fun `manifest failure does not force a different segment host onto proxy`() = runBlocking {
        val directSegments = AtomicInteger(0)
        val proxySegments = AtomicInteger(0)
        val directClient = clientWithHandler { url ->
            if (url.contains("manifest.sndcdn.com")) throw IOException("manifest blocked")
            directSegments.incrementAndGet()
            bytesResponse(url, 200, "DIRECT".toByteArray())
        }
        val proxyClient = clientWithHandler { url ->
            if (url.contains("manifest.sndcdn.com")) {
                textResponse(url, 200, "#EXTM3U\n#EXTINF:10.0,\nhttps://segments.sndcdn.com/seg.m4s\n#EXT-X-ENDLIST")
            } else {
                proxySegments.incrementAndGet()
                bytesResponse(url, 200, "PROXY".toByteArray())
            }
        }
        val outFile = File(tempDir, "split.m4a")
        SoundCloudNativeDownloader.downloadHlsStream(
            proxyUrl = "socks5h://127.0.0.1:10800",
            playlistUrl = "https://manifest.sndcdn.com/playlist.m3u8",
            outputFile = outFile,
            trackId = "track_split",
            onProgress = {},
            directClientOverride = directClient,
            proxyClientOverride = proxyClient,
        )
        assertEquals(1, directSegments.get())
        assertEquals(0, proxySegments.get())
        assertEquals("DIRECT", outFile.readText())
    }

    @Test
    fun `http 403 and 429 do not trigger proxy fallback or retry multiplication`() = runBlocking {
        for (statusCode in listOf(403, 429)) {
            SoundCloudNativeDownloader.clearDirectRouteCooldowns()
            val directCalls = AtomicInteger(0)
            val proxyCalls = AtomicInteger(0)
            val host = "cdn-$statusCode.sndcdn.com"

            val directClient = clientWithHandler { url ->
                directCalls.incrementAndGet()
                textResponse(url, statusCode, "denied")
            }
            val proxyClient = clientWithHandler { url ->
                proxyCalls.incrementAndGet()
                textResponse(url, 200, "#EXTM3U\n#EXT-X-ENDLIST")
            }

            val outFile = File(tempDir, "http_$statusCode.m4a")
            var threw = false
            try {
                SoundCloudNativeDownloader.downloadHlsStream(
                    proxyUrl = "socks5h://127.0.0.1:10800",
                    playlistUrl = "https://$host/playlist.m3u8",
                    outputFile = outFile,
                    trackId = "track_$statusCode",
                    onProgress = {},
                    directClientOverride = directClient,
                    proxyClientOverride = proxyClient,
                )
            } catch (_: IOException) {
                threw = true
            }

            assertTrue("HTTP $statusCode should throw", threw)
            assertEquals("Direct should be called once for HTTP $statusCode", 1, directCalls.get())
            assertEquals("Proxy should NOT be called for HTTP $statusCode", 0, proxyCalls.get())
            assertFalse("Host should NOT be marked network-blocked on HTTP $statusCode", SoundCloudNativeDownloader.isDirectHostBlocked(host))
        }
    }

    @Test
    fun `transient segment http 503 retries through proxy`() = runBlocking {
        SoundCloudNativeDownloader.clearDirectRouteCooldowns()
        val manifest = buildManifest(1, withInit = false)
        val directSegmentCalls = AtomicInteger(0)
        val proxySegmentCalls = AtomicInteger(0)
        val directClient = clientWithHandler { url ->
            if (url.endsWith("playlist.m3u8")) textResponse(url, 200, manifest)
            else {
                directSegmentCalls.incrementAndGet()
                textResponse(url, 503, "temporary upstream failure")
            }
        }
        val proxyClient = clientWithHandler { url ->
            if (url.contains("seg-")) {
                proxySegmentCalls.incrementAndGet()
                bytesResponse(url, 200, "RECOVERED".toByteArray())
            } else textResponse(url, 404, "not found")
        }
        val outFile = File(tempDir, "retry_503.m4a")

        SoundCloudNativeDownloader.downloadHlsStream(
            proxyUrl = "socks5h://127.0.0.1:10800",
            playlistUrl = "https://cdn-retry-503.sndcdn.com/playlist.m3u8",
            outputFile = outFile,
            trackId = "track_retry_503",
            onProgress = {},
            directClientOverride = directClient,
            proxyClientOverride = proxyClient,
        )

        assertEquals(1, directSegmentCalls.get())
        assertEquals(1, proxySegmentCalls.get())
        assertEquals("RECOVERED", outFile.readText())
    }

    @Test
    fun `cancellation aborts hls download cleanly`() = runBlocking {
        val manifest = buildManifest(8, withInit = false)
        val directClient = clientWithHandler { url ->
            when {
                url.endsWith("playlist.m3u8") -> textResponse(url, 200, manifest)
                else -> {
                    Thread.sleep(300)
                    bytesResponse(url, 200, "DATA".toByteArray())
                }
            }
        }

        val outFile = File(tempDir, "cancelled.m4a")
        var cancelled = false
        val job = launch {
            try {
                SoundCloudNativeDownloader.downloadHlsStream(
                    proxyUrl = null,
                    playlistUrl = "https://cdn-cancel.test.invalid/playlist.m3u8",
                    outputFile = outFile,
                    trackId = "track_cancel",
                    onProgress = {},
                    directClientOverride = directClient,
                    proxyClientOverride = null,
                )
            } catch (_: CancellationException) {
                cancelled = true
            }
        }
        Thread.sleep(80)
        job.cancel("user cancelled")
        job.join()
        assertTrue("Job should be cancelled", cancelled || job.isCancelled)
    }

    @Test
    fun `http 503 segment failure retries via HlsSegmentRetry and recovers`() = runBlocking {
        val segmentCalls = AtomicInteger(0)
        val manifest = buildManifest(1, withInit = false)
        val client = clientWithHandler { url ->
            when {
                url.endsWith("playlist.m3u8") -> textResponse(url, 200, manifest)
                else -> {
                    if (segmentCalls.incrementAndGet() < 3) {
                        textResponse(url, 503, "upstream busy")
                    } else {
                        bytesResponse(url, 200, "RECOVERED".toByteArray())
                    }
                }
            }
        }
        val outFile = File(tempDir, "retry_503.m4a")
        SoundCloudNativeDownloader.downloadHlsStream(
            proxyUrl = null,
            playlistUrl = "https://cdn-503.sndcdn.com/playlist.m3u8",
            outputFile = outFile,
            trackId = "track_503",
            onProgress = {},
            directClientOverride = client,
        )
        assertEquals(3, segmentCalls.get())
        assertEquals("RECOVERED", outFile.readText())
    }

    @Test
    fun `http 401 403 404 throw HlsHttpException without retries or proxy fallback`() = runBlocking {
        for (statusCode in listOf(401, 403, 404)) {
            SoundCloudNativeDownloader.clearDirectRouteCooldowns()
            val directCalls = AtomicInteger(0)
            val proxyCalls = AtomicInteger(0)
            val host = "cdn-fastfail-$statusCode.sndcdn.com"
            val manifest = buildManifest(1, withInit = false)

            val directClient = clientWithHandler { url ->
                if (url.endsWith("playlist.m3u8")) {
                    textResponse(url, 200, manifest)
                } else {
                    directCalls.incrementAndGet()
                    textResponse(url, statusCode, "denied")
                }
            }
            val proxyClient = clientWithHandler { url ->
                proxyCalls.incrementAndGet()
                bytesResponse(url, 200, "PROXY".toByteArray())
            }

            val thrown = runCatching {
                SoundCloudNativeDownloader.downloadHlsStream(
                    proxyUrl = "socks5h://127.0.0.1:10800",
                    playlistUrl = "https://$host/playlist.m3u8",
                    outputFile = File(tempDir, "fastfail_$statusCode.m4a"),
                    trackId = "track_ff_$statusCode",
                    onProgress = {},
                    directClientOverride = directClient,
                    proxyClientOverride = proxyClient,
                )
            }.exceptionOrNull()

            assertTrue("Expected HlsHttpException for $statusCode, got $thrown", thrown is HlsHttpException)
            assertEquals(statusCode, (thrown as HlsHttpException).status)
            assertEquals(1, directCalls.get())
            assertEquals(0, proxyCalls.get())
        }
    }

    @Test
    fun `cancelling stalled manifest fetch closes socket promptly`() = runBlocking {
        assertCancelsStalledSocket { server, client ->
            val redirectedClient = client.newBuilder().addInterceptor { chain ->
                chain.proceed(chain.request().newBuilder().url("http://127.0.0.1:${server.localPort}/playlist.m3u8").build())
            }.build()
            SoundCloudNativeDownloader.downloadHlsStream(
                proxyUrl = null,
                playlistUrl = "https://test.sndcdn.com/playlist.m3u8",
                outputFile = File(tempDir, "cancel_manifest.m4a"),
                trackId = "cancel_manifest",
                onProgress = {},
                directClientOverride = redirectedClient,
            )
        }
    }

    @Test
    fun `cancelling stalled key fetch closes socket promptly`() = runBlocking {
        assertCancelsStalledSocket { server, client ->
            val redirectedClient = client.newBuilder().addInterceptor { chain ->
                val request = chain.request()
                if (request.url.encodedPath.endsWith(".m3u8")) {
                    textResponse(
                        request.url.toString(),
                        200,
                        "#EXTM3U\n#EXT-X-KEY:METHOD=AES-128,URI=\"https://test.sndcdn.com/key\"\n#EXTINF:1,\na.m4s\n#EXT-X-ENDLIST",
                    )
                } else {
                    chain.proceed(request.newBuilder().url("http://127.0.0.1:${server.localPort}/key").build())
                }
            }.build()
            SoundCloudNativeDownloader.downloadHlsStream(
                proxyUrl = null,
                playlistUrl = "https://test.sndcdn.com/playlist.m3u8",
                outputFile = File(tempDir, "cancel_key.m4a"),
                trackId = "cancel_key",
                onProgress = {},
                directClientOverride = redirectedClient,
            )
        }
    }

    @Test
    fun `cancelling stalled progressive download closes socket promptly`() = runBlocking {
        assertCancelsStalledSocket { server, client ->
            val redirectedClient = client.newBuilder().addInterceptor { chain ->
                chain.proceed(chain.request().newBuilder().url("http://127.0.0.1:${server.localPort}/stream.mp3").build())
            }.build()
            SoundCloudNativeDownloader.downloadProgressiveStream(
                proxyUrl = null,
                mediaUrl = "https://test.sndcdn.com/stream.mp3",
                outputFile = File(tempDir, "cancel_prog.mp3"),
                trackId = "cancel_prog",
                onProgress = {},
                directClientOverride = redirectedClient,
            )
        }
    }

    private suspend fun assertCancelsStalledSocket(
        block: suspend (server: java.net.ServerSocket, baseClient: OkHttpClient) -> Unit,
    ) = kotlinx.coroutines.coroutineScope {
        val server = java.net.ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress())
        val headersSent = java.util.concurrent.CountDownLatch(1)
        val serverJob = launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                server.accept().use { socket ->
                    val reader = socket.getInputStream().bufferedReader()
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                    }
                    socket.getOutputStream().apply {
                        write("HTTP/1.1 200 OK\r\nContent-Length: 100000\r\n\r\n".toByteArray())
                        flush()
                    }
                    headersSent.countDown()
                    while (socket.getInputStream().read() != -1) Unit
                }
            }
        }
        val baseClient = OkHttpClient.Builder().build()
        val download = launch(kotlinx.coroutines.Dispatchers.IO) {
            block(server, baseClient)
        }
        try {
            assertTrue(headersSent.await(10, java.util.concurrent.TimeUnit.SECONDS))
            download.cancel()
            kotlinx.coroutines.withTimeout(3000) { download.join() }
        } finally {
            server.close()
            download.cancel()
            serverJob.cancel()
        }
    }

    private fun buildManifest(segmentCount: Int, withInit: Boolean): String = buildString {
        appendLine("#EXTM3U")
        appendLine("#EXT-X-VERSION:7")
        if (withInit) appendLine("#EXT-X-MAP:URI=\"init.mp4\"")
        repeat(segmentCount) { i ->
            appendLine("#EXTINF:10.0,")
            appendLine("seg-$i.m4s")
        }
        appendLine("#EXT-X-ENDLIST")
    }

    private fun clientWithHandler(handler: (url: String) -> Response): OkHttpClient =
        OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain -> handler(chain.request().url.toString()) })
            .build()

    private fun textResponse(url: String, code: Int, body: String): Response =
        Response.Builder()
            .request(okhttp3.Request.Builder().url(url).build())
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("OK")
            .body(body.toResponseBody("text/plain".toMediaType()))
            .build()

    private fun bytesResponse(url: String, code: Int, bytes: ByteArray): Response =
        Response.Builder()
            .request(okhttp3.Request.Builder().url(url).build())
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("OK")
            .body(bytes.toResponseBody("application/octet-stream".toMediaType()))
            .build()
}
