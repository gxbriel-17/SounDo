package com.gxbriel.soundo

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.gxbriel.soundo.library.PlaylistDownloadSessionEntity
import com.gxbriel.soundo.library.PlaylistDownloadTaskEntity
import com.gxbriel.soundo.library.SoundoDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class PlaylistBannerUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun hidingBannerPreservesSessionAcrossRecreation() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("runBannerUi") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = SoundoDatabase.get(context)
        val dao = db.libraryDao()
        val id = "https://soundcloud.com/qa/sets/banner-${System.nanoTime()}"
        val session = PlaylistDownloadSessionEntity(id, id, "QA banner", null, null, 3, 1, 0, 0, "PAUSED", 1, 2)
        val task = PlaylistDownloadTaskEntity(id, 1, "qa-track", null, "QA track", null, null, 10, "COMPLETED", null, "content://qa/1", 10, 2)
        try {
            runBlocking { dao.replacePlaylistSession(session, listOf(task)) }
            compose.waitUntil(10_000) { compose.onAllNodes(androidx.compose.ui.test.hasTestTag("restored_playlist_banner")).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("restored_playlist_banner_dismiss").assertIsDisplayed().performClick()
            compose.waitUntil(10_000) { runBlocking { dao.getPlaylistSession(id)?.dismissedAt != null } }
            compose.activityRule.scenario.recreate()
            compose.waitForIdle()
            compose.onNodeWithTag("restored_playlist_banner").assertDoesNotExist()
            assertEquals("PAUSED", runBlocking { dao.getPlaylistSession(id)?.status })
            assertEquals(listOf(task), runBlocking { dao.getTasksForSession(id) })
            compose.onNodeWithTag("nav_tab_1").performClick()
            compose.onNodeWithTag("library_unfinished_downloads_button").assertIsDisplayed().performClick()
            val cancel = hasText(context.getString(R.string.cancel_download)) and hasClickAction()
            compose.onNode(cancel).performClick()
            compose.onNode(cancel).performClick()
            compose.waitUntil(10_000) { runBlocking { dao.getPlaylistSession(id)?.status == "CANCELLED" } }
            assertEquals(listOf(task), runBlocking { dao.getTasksForSession(id) })
        } finally {
            db.openHelper.writableDatabase.execSQL("DELETE FROM playlist_download_tasks WHERE sessionId = ?", arrayOf(id))
            db.openHelper.writableDatabase.execSQL("DELETE FROM playlist_download_sessions WHERE id = ?", arrayOf(id))
        }
    }
}
