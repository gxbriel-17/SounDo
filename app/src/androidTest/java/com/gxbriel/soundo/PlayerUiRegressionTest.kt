package com.gxbriel.soundo

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.gxbriel.soundo.playback.PlayableTrack
import com.gxbriel.soundo.playback.PlayerRepository
import com.gxbriel.soundo.playback.PlayerUiState
import com.gxbriel.soundo.ui.components.SoundoPlayerControls
import com.gxbriel.soundo.ui.theme.SoundoDarkColorScheme
import com.gxbriel.soundo.ui.theme.SoundoLightColorScheme
import com.gxbriel.soundo.ui.theme.SoundoMintColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class PlayerControlsLayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test fun trackMetadataChangesKeepControlsInPlace() {
        val shortTrack = PlayableTrack("short", "Трек", "Артист", Uri.EMPTY)
        val tracks = listOf(
            shortTrack.copy(id = "long-title", title = "Очень длинное название трека, которое занимает две строки и обрезается"),
            shortTrack.copy(id = "long-artist", artist = "Очень длинное имя исполнителя и приглашённых музыкантов"),
            shortTrack.copy(id = "no-artist", artist = ""),
            shortTrack.copy(id = "long-no-artist", title = "Очень длинное название трека, которое занимает две строки и обрезается", artist = ""),
            shortTrack.copy(id = "multiline", title = "Первая строка\nВторая строка\nТретья строка", artist = "Артист\nи гости"),
            shortTrack.copy(id = "emoji", title = "🎵 Музыка 🧑🏽‍🎤", artist = "🎶"),
            shortTrack.copy(id = "fallback-fonts", title = "เพลงเพราะ ๆ ที่อยากฟังอีกครั้ง", artist = "東京の夜 · مُوسِيقَى"),
            shortTrack.copy(id = "empty-metadata", title = "", artist = ""),
            shortTrack,
        )
        val track = mutableStateOf(shortTrack)
        val viewport = mutableStateOf(Triple(360.dp, 640.dp, 1f))
        compose.setContent {
            val (width, height, fontScale) = viewport.value
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
                MaterialTheme(colorScheme = SoundoDarkColorScheme) {
                    Box(Modifier.width(width).height(height)) {
                        SoundoPlayerControls(
                            state = PlayerUiState(currentTrack = track.value), artworkSize = 96.dp,
                            isFavorite = false,
                            onCollapse = {}, onQueue = {}, onSleepTimer = {}, onSpeed = {},
                            onFavorite = {}, onPlayPause = {}, onPrevious = {}, onNext = {},
                            onShuffle = {}, onRepeat = {}, onSeek = { _, _, _, _ -> true },
                        )
                    }
                }
            }
        }
        val controlTags = listOf(
            "collapse", "favorite", "seek", "shuffle", "previous", "play_pause", "next", "repeat",
            "tool_queue", "tool_timer", "tool_speed",
        ).map { "player_$it" }
        listOf(Triple(360.dp, 640.dp, 1f), Triple(320.dp, 480.dp, 1.5f), Triple(320.dp, 480.dp, 2f)).forEach { configuration ->
            compose.runOnIdle {
                viewport.value = configuration
                track.value = shortTrack
            }
            // Keep the same scroll position while switching, including in the compact viewport.
            compose.onNodeWithTag("player_tool_speed").performScrollTo()
            val originalBounds = controlTags.associateWith { compose.onNodeWithTag(it).getUnclippedBoundsInRoot() }
            tracks.forEach { nextTrack ->
                compose.runOnIdle { track.value = nextTrack }
                val titleBounds = compose.onNodeWithTag("player_title").getUnclippedBoundsInRoot()
                val artistBounds = compose.onNodeWithTag("player_artist").getUnclippedBoundsInRoot()
                assertTrue("Artist must follow the title without an empty title line", kotlin.math.abs((artistBounds.top - titleBounds.bottom).value - 4f) < 0.5f)
                controlTags.forEach { tag ->
                    assertEquals(
                        "$tag moved for ${nextTrack.id} at $configuration",
                        originalBounds.getValue(tag),
                        compose.onNodeWithTag(tag).getUnclippedBoundsInRoot(),
                    )
                }
            }
        }
    }

    @Test fun smallScreenAndLargeTextKeepEveryControlReachableInAllThemes() {
        val track = PlayableTrack("layout", "Очень длинное название трека, которое занимает две строки", "Исполнитель", Uri.EMPTY)
        val theme = mutableStateOf(SoundoDarkColorScheme)
        val clicks = mutableListOf<String>()
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 1.5f)) {
                MaterialTheme(colorScheme = theme.value) {
                    Box(Modifier.width(320.dp).height(480.dp).background(theme.value.background)) {
                        SoundoPlayerControls(
                            state = PlayerUiState(currentTrack = track), artworkSize = 96.dp,
                            isFavorite = false,
                            onCollapse = { clicks.add("collapse") }, onQueue = { clicks.add("queue") },
                            onSleepTimer = { clicks.add("timer") }, onSpeed = { clicks.add("speed") },
                            onFavorite = { clicks.add("favorite") }, onPlayPause = { clicks.add("play") },
                            onPrevious = { clicks.add("previous") }, onNext = { clicks.add("next") },
                            onShuffle = { clicks.add("shuffle") }, onRepeat = { clicks.add("repeat") }, onSeek = { _, _, _, _ -> true },
                        )
                    }
                }
            }
        }
        listOf(SoundoDarkColorScheme, SoundoLightColorScheme, SoundoMintColorScheme).forEach { scheme ->
            compose.runOnIdle { theme.value = scheme }
            compose.onNodeWithTag("player_collapse").assertIsDisplayed()
            listOf("favorite", "play_pause", "previous", "next", "shuffle", "repeat", "tool_queue", "tool_timer", "tool_speed").forEach { name ->
                compose.onNodeWithTag("player_$name").performScrollTo().assertIsDisplayed().performClick()
            }
            compose.onNodeWithTag("player_seek").performScrollTo().assertIsNotEnabled()
        }
        compose.runOnIdle {
            assertEquals(27, clicks.size)
            assertTrue(clicks.containsAll(listOf("play", "previous", "next", "shuffle", "repeat", "favorite", "queue", "timer", "speed")))
        }
    }
}

class PlayerPlaybackFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun miniPlayerExpansionSeekingAndSpeedControlUseExistingPlaybackSession() {
        // Aurora deliberately requests frames forever with withFrameNanos. Auto-advancing
        // until idle therefore cannot finish, even before playback starts. Control only
        // this test's animation clock; Android draw/layout and Espresso idlers stay enabled.
        compose.mainClock.autoAdvance = false
        advanceUiAnimations()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        // A local silent WAV exercises the real Media3 session without a network dependency.
        val audio = File(context.cacheDir, "player-ui-fixture.wav")
        val dataSize = 8000 * 2 * 120
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(dataSize + 36).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1.toShort()).putShort(1.toShort()).putInt(8000)
            .putInt(16000).putShort(2.toShort()).putShort(16.toShort())
            .put("data".toByteArray()).putInt(dataSize).array()
        audio.outputStream().use { output ->
            output.write(header)
            val silence = ByteArray(16000)
            repeat(120) { output.write(silence) }
        }
        audio.copyTo(File(context.getExternalFilesDir(null), "upgrade-fixture.wav"), overwrite = true)
        val first = PlayableTrack("ui-fixture-first", "Музыка остаётся с тобой — проверка длинного названия", "SounDo · Local session", Uri.fromFile(audio), durationMs = 120000L, bytes = audio.length())
        val second = first.copy(id = "ui-fixture-second", title = "Трек", artist = "")
        try {
            compose.runOnIdle { PlayerRepository.playQueue(context, listOf(first, second)) }
            compose.waitUntil(15000) { PlayerRepository.state.value.currentTrack?.id == first.id && PlayerRepository.state.value.isPlaying }
            advanceUiAnimations()
            compose.onNodeWithTag("mini_player").assertIsDisplayed()
            fun assertMiniArtworkGeometry() {
                val player = compose.onNodeWithTag("mini_player").fetchSemanticsNode().boundsInRoot
                val artwork = compose.onNodeWithTag("player_artwork", useUnmergedTree = true)
                    .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                val expectedPx = 42f * context.resources.displayMetrics.density
                // Visible, transformed bounds catch undersized or clipped artwork, not just layout size.
                assertTrue("Mini artwork width: ${artwork.width}, expected $expectedPx px",
                    kotlin.math.abs(artwork.width - expectedPx) <= 2f)
                assertTrue("Mini artwork height: ${artwork.height}, expected $expectedPx px",
                    kotlin.math.abs(artwork.height - expectedPx) <= 2f)
                assertTrue("Mini artwork must remain inside player",
                    artwork.left >= player.left - 2f && artwork.top >= player.top - 2f &&
                        artwork.right <= player.right + 2f && artwork.bottom <= player.bottom + 2f)
            }
            assertMiniArtworkGeometry()
            val miniBounds = compose.onNodeWithTag("mini_player").fetchSemanticsNode().boundsInRoot
            val footerBounds = compose.onNodeWithTag("bottom_chrome").fetchSemanticsNode().boundsInRoot
            assertTrue("Mini player must stay above navigation and ads", miniBounds.bottom <= footerBounds.top)
            // The artist node is intentionally absent for the short fixture with blank artist metadata.
            val miniTags = listOf("mini_player_title", "mini_player_play_pause", "mini_player_next")
            fun miniGeometry(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).getUnclippedBoundsInRoot().let { bounds ->
                val host = compose.onNodeWithTag("mini_player").getUnclippedBoundsInRoot()
                listOf(bounds.left - host.left, bounds.top - host.top, bounds.right - bounds.left, bounds.bottom - bounds.top)
            }
            val miniMetadataBounds = miniTags.associateWith(::miniGeometry)
            compose.onNodeWithTag("mini_player_next").performClick()
            compose.waitUntil(5000) { PlayerRepository.state.value.currentTrack?.id == second.id }
            advanceUiAnimations()
            miniTags.forEach { tag ->
                assertEquals("$tag moved when switching to short metadata", miniMetadataBounds.getValue(tag), miniGeometry(tag))
            }
            compose.onNodeWithTag("mini_player").performClick()
            advanceUiAnimations()
            compose.onNodeWithTag("player_play_pause").performScrollTo().assertIsDisplayed().performClick()
            compose.waitUntil(5000) { !PlayerRepository.state.value.isPlaying }
            advanceUiAnimations()
            compose.onNodeWithTag("player_seek").performScrollTo().performTouchInput {
                swipe(androidx.compose.ui.geometry.Offset(width * 0.3f, centerY), androidx.compose.ui.geometry.Offset(width * 0.65f, centerY), 500)
            }
            advanceUiAnimations()
            compose.waitUntil(5000) { PlayerRepository.state.value.positionMs > 30000L }
            advanceUiAnimations()
            // This cursor must survive process death even when the queue itself did not change.
            val savedPlayer = context.getSharedPreferences("player_state", android.content.Context.MODE_PRIVATE)
            compose.waitUntil(5000) { savedPlayer.getLong("position", 0L) > 30000L }
            assertEquals(1, savedPlayer.getInt("index", -1))
            compose.onNodeWithTag("player_previous").performScrollTo().performClick()
            compose.waitUntil(5000) { PlayerRepository.state.value.positionMs < 5000L }
            advanceUiAnimations()
            val screenshot = File(context.getExternalFilesDir(null), "player-qa-expanded.png")
            screenshot.outputStream().use { compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
            compose.onNodeWithTag("player_tool_speed").performScrollTo().performClick()
            advanceUiAnimations()
            compose.onNodeWithText("1.25x").performClick()
            compose.waitUntil(5000) { PlayerRepository.state.value.playbackSpeed == 1.25f }
            advanceUiAnimations()
            compose.onNodeWithTag("player_collapse").performClick()
            advanceUiAnimations()
            compose.onNodeWithTag("mini_player").assertIsDisplayed()
            assertMiniArtworkGeometry()
            assertEquals(2, PlayerRepository.state.value.queueSize)
            compose.onNodeWithTag("mini_player").performTouchInput { swipeUp(durationMillis = 100) }
            advanceUiAnimations()
            compose.onNodeWithTag("player_collapse").assertIsDisplayed().performClick()
            advanceUiAnimations()
            assertMiniArtworkGeometry()
        } finally {
            compose.runOnIdle { PlayerRepository.setPlaybackSpeed(1f); PlayerRepository.clearQueue() }
        }
    }

    private fun advanceUiAnimations() {
        // A bounded virtual interval drives the existing morph/sheet transitions and
        // recomposition. It does not advance Media3, disk I/O or the wall-clock waits above.
        compose.mainClock.advanceTimeBy(1_000L)
        compose.waitForIdle()
    }
}
