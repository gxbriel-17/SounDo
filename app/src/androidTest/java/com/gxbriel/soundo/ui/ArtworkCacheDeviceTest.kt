package com.gxbriel.soundo.ui

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.disk.DiskCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.SuccessResult
import com.gxbriel.soundo.ui.components.stableSoundoArtworkRequest
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.MediaType.Companion.toMediaType
import okio.Path.Companion.toPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class ArtworkCacheDeviceTest {
    @Test fun sizesShareSourceBytesWhileKeepingSeparateDecodedImages() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File.createTempFile("artwork-cache-test-", "", context.cacheDir)
        check(directory.delete() && directory.mkdir())
        val bitmap = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(0xffee6633.toInt())
        val png = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        bitmap.recycle()
        val calls = AtomicInteger()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            calls.incrementAndGet()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").header("Cache-Control", "public, max-age=3600")
                .body(png.toResponseBody("image/png".toMediaType())).build()
        }.build()
        val loader = ImageLoader.Builder(context)
            .diskCache { DiskCache.Builder().directory(directory.absolutePath.toPath()).maxSizeBytes(2_000_000).build() }
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { client })) }
            .build()
        try {
            suspend fun load(url: String, size: Int): SuccessResult {
                val request = requireNotNull(stableSoundoArtworkRequest(context, url, targetSizePx = size))
                return loader.execute(request) as SuccessResult
            }
            val small = load("https://artwork.example/cover.png", 48)
            val large = load("https://artwork.example/cover.png", 256)
            assertTrue(large.image.width > small.image.width)
            assertEquals(1, calls.get())
            loader.memoryCache?.clear()
            assertEquals(DataSource.DISK, load("https://artwork.example/cover.png", 48).dataSource)
            assertEquals(1, calls.get())
            load("https://artwork.example/other.png", 48)
            assertEquals(2, calls.get())
        } finally {
            loader.diskCache?.clear()
            directory.deleteRecursively()
        }
    }
}
