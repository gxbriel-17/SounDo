package com.gxbriel.soundo

import androidx.core.net.toUri
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.platform.app.InstrumentationRegistry
import com.gxbriel.soundo.library.LibraryRepository
import com.gxbriel.soundo.library.SoundoDatabase
import com.gxbriel.soundo.library.TrackEntity
import com.gxbriel.soundo.library.TrackOrigin
import com.gxbriel.soundo.playback.PlayerRepository
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

class LibraryRapidProjectionTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun rapidFilterAndSortPlayTheVisibleQueue() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val token = "projection-${System.nanoTime()}"
        val dir = File(context.cacheDir, token).apply { mkdirs() }
        val dao = SoundoDatabase.get(context).libraryDao()
        val tracks = (0 until 36).map { index ->
            val file = File(dir, "$index.wav")
            val size = 8000 * 2 * 30
            RandomAccessFile(file, "rw").use { out ->
                out.write(ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
                    .put("RIFF".toByteArray()).putInt(size + 36).put("WAVEfmt ".toByteArray())
                    .putInt(16).putShort(1).putShort(1).putInt(8000).putInt(16000)
                    .putShort(2).putShort(16).put("data".toByteArray()).putInt(size).array())
                out.setLength(44L + size)
            }
            TrackEntity(
                id = "$token-$index", soundcloudId = null, title = "$token %02d".format(index),
                artist = token, artworkUrl = null, localArtworkUri = null, fileUri = file.toUri().toString(),
                displayName = file.name, relativePath = null, bytes = file.length(), durationMs = 30_000,
                sourceUrl = null, downloadState = "DOWNLOADED", origin = TrackOrigin.SOUNDO_DOWNLOAD,
                createdAt = index.toLong(), updatedAt = index.toLong(),
            )
        }
        try {
            runBlocking { dao.upsertTracks(tracks) }
            compose.onNodeWithTag("nav_tab_1").performClick()
            compose.waitUntil(15_000) {
                LibraryRepository.observeTrackUiModels(context).value.count { it.id.startsWith(token) } == 36
            }
            compose.onNodeWithTag("library_list").performScrollToNode(hasTestTag("library_search"))
            val search = compose.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("library_search")))
            search.performTextReplacement(token)
            search.performTextReplacement("$token 0")
            search.performTextReplacement("$token 2")
            search.performTextReplacement(token)
            compose.onNodeWithTag("library_source_Downloads").performClick()
            compose.onNodeWithTag("library_source_All").performClick()
            val newest = compose.activity.getString(R.string.sort_newest)
            compose.onNodeWithTag("library_list").performScrollToNode(hasText(newest))
            compose.onNodeWithText(newest).performClick()
            compose.onNodeWithText(compose.activity.getString(R.string.sort_title)).performClick()
            val selected = tracks[12]
            compose.onNodeWithTag("library_list").performScrollToNode(hasText(selected.title))
            compose.onNodeWithText(selected.title).performClick()
            compose.waitUntil(15_000) { PlayerRepository.state.value.currentTrack?.id == selected.id }
            compose.runOnIdle { PlayerRepository.next() }
            compose.waitUntil(15_000) { PlayerRepository.state.value.currentTrack?.id == tracks[13].id }
        } finally {
            compose.runOnIdle { PlayerRepository.clearQueue() }
            runBlocking { tracks.forEach { dao.deleteTrack(it.id) } }
            dir.deleteRecursively()
        }
    }
}
