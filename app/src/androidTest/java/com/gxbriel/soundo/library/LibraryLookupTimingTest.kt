package com.gxbriel.soundo.library

import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Measures a small playlist lookup against a full-table scan using an isolated database. */
@RunWith(AndroidJUnit4::class)
class LibraryLookupTimingTest {
    @Test fun comparePlaylistIdentityLookups() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            SoundoDatabase::class.java,
        ).build()
        try {
            val dao = db.libraryDao()
            repeat(64) { i ->
                dao.insertTrackIfMissing(
                    TrackEntity(
                        id = "track-$i", soundcloudId = "cloud-$i",
                        title = "Track $i", artist = "Artist",
                        artworkUrl = null, localArtworkUri = null,
                        fileUri = "content://fixture/$i", displayName = "$i",
                        relativePath = null, bytes = 100, durationMs = 1000,
                        sourceUrl = "source-$i", downloadState = "DOWNLOADED",
                        createdAt = i.toLong(), updatedAt = i.toLong(),
                    ),
                )
            }
            val sources = (0 until 64 step 8).map { "source-$it" }
            suspend fun scan() = sources.map { source ->
                dao.getTracks().filter { it.downloadState == "DOWNLOADED" && it.sourceUrl == source }.map { it.id }
            }
            suspend fun indexed() = sources.map { source ->
                dao.downloadedByIdentity(listOf(source), null).map { it.id }
            }
            suspend fun measure(action: suspend () -> List<List<String>>): Pair<List<List<String>>, String> {
                val wall = SystemClock.elapsedRealtimeNanos()
                val cpu = Process.getElapsedCpuTime()
                val result = action()
                val wallMs = (SystemClock.elapsedRealtimeNanos() - wall) / 1_000_000.0
                return result to "wallMs=$wallMs processCpuMs=${Process.getElapsedCpuTime() - cpu}"
            }
            assertEquals(scan(), indexed())
            repeat(5) { round ->
                val first = if (round % 2 == 0) measure { scan() } else measure { indexed() }
                val second = if (round % 2 == 0) measure { indexed() } else measure { scan() }
                assertEquals(first.first, second.first)
                val scanTime = if (round % 2 == 0) first.second else second.second
                val indexedTime = if (round % 2 == 0) second.second else first.second
                Log.i("LibraryLookupTiming", "round=$round scan $scanTime; indexed $indexedTime")
            }
        } finally {
            db.close()
        }
    }
}
