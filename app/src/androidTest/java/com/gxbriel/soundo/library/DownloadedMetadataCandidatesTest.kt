package com.gxbriel.soundo.library

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DownloadedMetadataCandidatesTest {
    @Test fun candidatesMatchLegacyIdentityForUnicodeAndCopySuffixes() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(), SoundoDatabase::class.java,
        ).build()
        try {
            val dao = db.libraryDao()
            fun track(id: String, title: String, artist: String, state: String = "DOWNLOADED") = TrackEntity(
                id = id, soundcloudId = null, title = title, artist = artist, artworkUrl = null,
                localArtworkUri = null, fileUri = "file:///$id", displayName = id, relativePath = null,
                bytes = 1, durationMs = 1, sourceUrl = null, downloadState = state,
                createdAt = id.length.toLong(), updatedAt = 0,
            )
            val tracks = listOf(
                track("ascii", "  K (12)", " Artist "),
                track("kelvin", "K", "ARTIST"),
                track("cyrillic", " ПЕСНЯ (2)", "Исполнитель"),
                track("cyrillic2", "песня", "исполнитель"),
                track("tab", "K\t(2)", "Artist"),
                track("separator", "a|b", "c"),
                track("separator2", "a", "b|c"),
                track("not-downloaded", "k", "artist", "PENDING"),
            ) + (0 until 300).map { track("unicode-$it", "Прочее $it", "Автор") }
            dao.upsertTracks(tracks)
            fun legacyKey(title: String, artist: String) =
                "${title.replace(Regex("\\s+\\(\\d+\\)$"), "").trim().lowercase()}|${artist.trim().lowercase()}"
            for ((title, artist) in listOf("k" to "artist", "песня" to "исполнитель", "a|b" to "c", "a" to "b|c", "missing" to "none")) {
                val expected = tracks.filter { it.downloadState == "DOWNLOADED" && legacyKey(it.title, it.artist) == legacyKey(title, artist) }
                    .map { it.id }.toSet()
                assertEquals(expected, dao.downloadedByMetadataIdentity(title, artist).map { it.id }.toSet())
            }
        } finally {
            db.close()
        }
    }
}
