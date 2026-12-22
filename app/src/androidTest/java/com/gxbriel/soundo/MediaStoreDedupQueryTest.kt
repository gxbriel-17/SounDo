package com.gxbriel.soundo

import android.content.ContentValues
import android.os.Build
import android.os.Debug
import android.os.Process
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gxbriel.soundo.backend.StorageManager
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

/** Uses only test-owned MediaStore rows. Prefer an isolated emulator for timing. */
@RunWith(AndroidJUnit4::class)
class MediaStoreDedupQueryTest {
    @Test
    fun combinedQueryMatchesSeparatePaths() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val resolver = context.contentResolver
        val prefix = "soundo-query-${UUID.randomUUID()}-"
        val paths = listOf("Music/SounDo/", "Music/SaunDo/")
        val inserted = mutableListOf<android.net.Uri>()
        try {
            val sampleBytes = 16_000
            val wav = ByteBuffer.allocate(44 + sampleBytes).order(ByteOrder.LITTLE_ENDIAN)
                .put("RIFF".toByteArray()).putInt(36 + sampleBytes)
                .put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
                .putInt(8000).putInt(16000).putShort(2).putShort(16)
                .put("data".toByteArray()).putInt(sampleBytes).array()
            repeat(12) { index ->
                val uri = checkNotNull(resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, "$prefix$index.wav")
                    put(MediaStore.Audio.Media.MIME_TYPE, "audio/wav")
                    put(MediaStore.Audio.Media.RELATIVE_PATH, paths[index % paths.size])
                    put(MediaStore.Audio.Media.IS_PENDING, 1)
                }))
                inserted.add(uri)
                checkNotNull(resolver.openOutputStream(uri)).use { it.write(wav) }
                resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
            }
            fun query(combined: Boolean): Set<String> {
                val groups = if (combined) listOf(paths) else paths.map { listOf(it) }
                return groups.flatMap { group ->
                    checkNotNull(StorageManager.querySavedAudioPaths(context, group) { it.startsWith(prefix) })
                }.map { it.uri.toString() }.toSet()
            }
            fun measure(combined: Boolean): Pair<Set<String>, String> {
                val wall = SystemClock.elapsedRealtime()
                val cpu = Process.getElapsedCpuTime()
                val allocation = Debug.getRuntimeStat("art.gc.bytes-allocated")?.toLongOrNull()
                val rows = query(combined)
                val allocated = allocation?.let { start ->
                    Debug.getRuntimeStat("art.gc.bytes-allocated")?.toLongOrNull()?.minus(start)
                }
                return rows to "wallMs=${SystemClock.elapsedRealtime() - wall} cpuMs=${Process.getElapsedCpuTime() - cpu} allocatedBytes=$allocated"
            }
            assertEquals(12, query(false).size)
            assertEquals(query(false), query(true))
            repeat(5) { round ->
                val first = measure(round % 2 == 0)
                val second = measure(round % 2 != 0)
                assertEquals(first.first, second.first)
                Log.i("MediaStoreDedupQuery", "round=$round firstCombined=${round % 2 == 0} first=${first.second} second=${second.second}")
            }
        } finally {
            inserted.forEach { resolver.delete(it, null, null) }
        }
    }
}
