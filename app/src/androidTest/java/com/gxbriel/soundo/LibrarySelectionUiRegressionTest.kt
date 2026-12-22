package com.gxbriel.soundo

import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.test.platform.app.InstrumentationRegistry
import com.gxbriel.soundo.backend.StorageManager
import com.gxbriel.soundo.library.LibraryRepository
import com.gxbriel.soundo.library.SoundoDatabase
import com.gxbriel.soundo.library.TrackEntity
import com.gxbriel.soundo.playback.PlayerRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class LibrarySelectionUiRegressionTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun selectionAndQueueActionsStayReachableDuringPlayback() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val token = System.nanoTime().toString()
        val title = "Selection layout $token"
        val artist = "UI Selection QA"
        val audio = File(context.cacheDir, "selection-$token.wav")
        val dataSize = 8000 * 2 * 120
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(dataSize + 36).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1.toShort()).putShort(1.toShort()).putInt(8000)
            .putInt(16000).putShort(2.toShort()).putShort(16.toShort())
            .put("data".toByteArray()).putInt(dataSize).array()
        audio.outputStream().use { output ->
            output.write(header)
            repeat(120) { output.write(ByteArray(16000)) }
        }
        var savedUri: Uri? = null
        try {
            savedUri = runBlocking {
                StorageManager.saveAudioFileAtomic(
                    context, audio, "$artist - $title.wav", "audio/wav", artist, title,
                    sourceTrackId = "ui-selection-$token",
                ).audio.uri
            }
            val trackId = savedUri.toString()
            runBlocking {
                SoundoDatabase.get(context).libraryDao().insertTrackIfMissing(
                    TrackEntity(
                        id = trackId, soundcloudId = null, title = title, artist = artist,
                        artworkUrl = null, localArtworkUri = null, fileUri = trackId,
                        displayName = "$artist - $title.wav", relativePath = null,
                        bytes = audio.length(), durationMs = 120_000L, sourceUrl = null,
                        downloadState = "DOWNLOADED", createdAt = 1L, updatedAt = 1L,
                    ),
                )
            }
            compose.onNodeWithTag("nav_tab_1").performClick()
            compose.waitUntil(15000) { LibraryRepository.observeTrackUiModels(context).value.any { it.id == trackId } }
            val model = LibraryRepository.observeTrackUiModels(context).value.first { it.id == trackId }

            scrollToLibraryText(model.title)
            libraryText(model.title).performTouchInput { longClick() }
            tapSelectionAction(R.string.play)
            compose.waitUntil(15000) { PlayerRepository.state.value.currentTrack?.id == trackId }
            compose.onNodeWithTag("player_collapse").performClick()
            assertSelectionIsReachableAndCancelDeletion()
            context.contentResolver.openInputStream(savedUri)!!.use { assertTrue(it.read() >= 0) }
            tapSelectionAction(R.string.cancel)
            compose.onNodeWithTag("library_list").performScrollToIndex(0)
            compose.onNodeWithTag("segment_2").performClick()
            scrollToLibraryText(model.artist)
            libraryText(model.artist).performClick()
            libraryText(model.title).performTouchInput { longClick() }
            assertSelectionIsReachableAndCancelDeletion()
            context.contentResolver.openInputStream(savedUri)!!.use { assertTrue(it.read() >= 0) }
            tapSelectionAction(R.string.cancel)

            val queuedTrack = PlayerRepository.state.value.currentTrack!!
            compose.runOnIdle {
                PlayerRepository.playQueue(context, List(30) { queuedTrack.copy(id = "queue-$token-$it") })
            }
            compose.waitUntil(10000) { PlayerRepository.state.value.queueSize == 30 }
            compose.onNodeWithTag("mini_player").performClick()
            compose.onNodeWithTag("player_tool_queue").performScrollTo().performClick()
            compose.onNodeWithText(compose.activity.getString(R.string.clear_action)).assertIsDisplayed()
            compose.onNodeWithText(compose.activity.getString(R.string.close)).assertIsDisplayed()
        } finally {
            compose.runOnIdle { PlayerRepository.clearQueue() }
            savedUri?.let { uri ->
                runBlocking {
                    StorageManager.deleteSavedAudio(context, uri)
                    SoundoDatabase.get(context).libraryDao().deleteTrack(uri.toString())
                }
            }
            audio.delete()
        }
    }

    private fun assertSelectionIsReachableAndCancelDeletion() {
        compose.onNodeWithTag("selection_actions").assertIsDisplayed()
        val actions = compose.onNodeWithTag("selection_actions").fetchSemanticsNode().boundsInRoot
        val mini = compose.onNodeWithTag("mini_player").fetchSemanticsNode().boundsInRoot
        assertTrue("Selection actions must stay above the mini player", actions.bottom <= mini.top)
        tapSelectionAction(R.string.delete)
        compose.onNodeWithText(compose.activity.getString(R.string.delete_selected_tracks_title)).assertIsDisplayed()
        compose.onNodeWithText(compose.activity.getString(R.string.cancel)).performClick()
    }

    private fun tapSelectionAction(label: Int) {
        compose.onNode(
            hasContentDescription(compose.activity.getString(label)) and hasAnyAncestor(hasTestTag("selection_actions")),
        ).performClick()
    }

    private fun libraryText(text: String) = compose.onNode(
        hasText(text) and !hasTestTag("mini_player") and !hasAnyAncestor(hasTestTag("mini_player")),
    )

    private fun scrollToLibraryText(text: String) {
        compose.onNodeWithTag("library_list").performScrollToNode(hasText(text))
    }
}
