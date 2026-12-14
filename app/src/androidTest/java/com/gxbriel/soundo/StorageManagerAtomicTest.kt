package com.gxbriel.soundo

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gxbriel.soundo.backend.SaveResult
import com.gxbriel.soundo.backend.StorageManager
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class StorageManagerAtomicTest {
    @Test
    fun sameTrackConcurrentSavesCreateOneAndReuseOne() {
        runBlocking {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val temp = File(context.cacheDir, "atomic-race-${System.nanoTime()}.mp3")
            InstrumentationRegistry.getInstrumentation().context.assets.open("qa-silent-30s.mp3").use { input ->
                temp.outputStream().use(input::copyTo)
            }

            val fileName = "Codex Atomic Race - Unique Track.mp3"
            val results = try {
                (0 until 2).map {
                    async {
                        StorageManager.saveAudioFileAtomic(
                            context = context,
                            sourceFile = temp,
                            desiredFileName = fileName,
                            mimeType = "audio/mpeg",
                            artist = "Codex Atomic Race",
                            title = "Unique Track",
                            durationMs = 30_000L,
                            sourceTrackId = "atomic-race-track",
                        )
                    }
                }.awaitAll()
            } finally {
                temp.delete()
            }

            assertEquals(1, results.count { it is SaveResult.Created })
            assertEquals(1, results.count { it is SaveResult.Existing })
            assertEquals(1, results.map { it.audio.uri }.distinct().size)
            assertTrue(results.all { it.audio.bytes > 0L })

            results.firstOrNull { it is SaveResult.Created }?.audio?.uri?.let {
                StorageManager.deleteSavedAudio(context, it)
            }
        }
    }
}
