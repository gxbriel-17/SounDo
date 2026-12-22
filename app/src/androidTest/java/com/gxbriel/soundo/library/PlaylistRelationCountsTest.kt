package com.gxbriel.soundo.library

import android.os.Debug
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlaylistRelationCountsTest {
    @Test fun groupedCountsMatchIndividualQueries() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(), SoundoDatabase::class.java,
        ).build()
        try {
            val dao = db.libraryDao()
            val ids = (0 until 12).map { "playlist-$it" } + "empty"
            dao.upsertPlaylistTracks((0 until 12).flatMap { playlist ->
                (0 until playlist + 1).map { position ->
                    // Repeated track IDs are separate playlist occurrences.
                    PlaylistTrackEntity(ids[playlist], "track-${position % 3}", position)
                }
            })
            suspend fun individual() = ids.associateWith { dao.playlistTrackCount(it) }
            suspend fun grouped(): Map<String, Int> {
                val counts = dao.playlistRelationCounts().associate { it.playlistId to it.trackCount }
                return ids.associateWith { counts[it] ?: 0 }
            }
            assertEquals(individual(), grouped())
            suspend fun measure(action: suspend () -> Map<String, Int>): Pair<Map<String, Int>, String> {
                val wall = SystemClock.elapsedRealtimeNanos()
                val cpu = Process.getElapsedCpuTime()
                val allocated = Debug.getRuntimeStat("art.gc.bytes-allocated")?.toLongOrNull()
                val result = action()
                val elapsed = (SystemClock.elapsedRealtimeNanos() - wall) / 1_000_000.0
                val bytes = allocated?.let { Debug.getRuntimeStat("art.gc.bytes-allocated")?.toLongOrNull()?.minus(it) }
                return result to "wallMs=$elapsed cpuMs=${Process.getElapsedCpuTime() - cpu} allocatedBytes=$bytes"
            }
            repeat(5) { round ->
                val first = if (round % 2 == 0) measure { individual() } else measure { grouped() }
                val second = if (round % 2 == 0) measure { grouped() } else measure { individual() }
                assertEquals(first.first, second.first)
                Log.i("PlaylistRelationCounts", "round=$round individual=${if (round % 2 == 0) first.second else second.second}; grouped=${if (round % 2 == 0) second.second else first.second}")
            }
        } finally {
            db.close()
        }
    }
}
