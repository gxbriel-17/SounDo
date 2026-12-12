package com.gxbriel.soundo

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.gxbriel.soundo.ui.components.SoundoArtworkImageLoaders
import com.gxbriel.soundo.ui.components.SoundoPlayerArtwork
import com.gxbriel.soundo.ui.components.stableSoundoArtworkRequest
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PlayerArtworkQualityUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun smallRemoteThumbnailCannotCoverSharperLocalImage() = checkRenderedCover(localSize = 800, candidateSize = 250)
    @Test fun sharperRemoteImageCanUpgradeLocalThumbnail() = checkRenderedCover(localSize = 250, candidateSize = 800)

    private fun checkRenderedCover(localSize: Int, candidateSize: Int) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val localIsSharper = localSize > candidateSize
        val files = listOf(localSize, candidateSize).mapIndexed { index, size ->
            File(context.cacheDir, "player-artwork-pixels-$index-${System.nanoTime()}.png").also { file ->
                val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                try {
                    val isSharper = (index == 0) == localIsSharper
                    bitmap.eraseColor(if (isSharper) android.graphics.Color.GREEN else android.graphics.Color.RED)
                    file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                } finally { bitmap.recycle() }
            }
        }
        try {
            val requests = files.map { stableSoundoArtworkRequest(context, Uri.fromFile(it).toString(), targetSizePx = 800) }
            compose.setContent {
                SoundoPlayerArtwork(requests[0], requests[1], SoundoArtworkImageLoaders.get(context), "Cover", Modifier.size(160.dp))
            }
            compose.waitUntil(10000) {
                // The component exposes the loaded tag before AsyncImage's onSuccess;
                // wait for Coil to report the decoded sizes instead of merely composition.
                compose.onAllNodesWithTag("player_artwork_local_loaded", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() &&
                    compose.onAllNodesWithTag("player_artwork_candidate_loaded", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() &&
                    compose.onAllNodesWithTag("player_artwork_candidate_loading", useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
            }
            compose.mainClock.advanceTimeBy(1000)
            compose.waitForIdle()
            val pixels = compose.onNodeWithTag("player_artwork").captureToImage().toPixelMap()
            val center = pixels[pixels.width / 2, pixels.height / 2]
            assertTrue("Lower-resolution red cover obscured the sharper green cover: $center", center.green > 0.9f && center.red < 0.1f)
        } finally { files.forEach { it.delete() } }
    }
}
