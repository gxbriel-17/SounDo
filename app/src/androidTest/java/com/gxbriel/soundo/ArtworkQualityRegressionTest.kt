package com.gxbriel.soundo

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import coil3.request.SuccessResult
import com.gxbriel.soundo.library.LibraryRepository
import com.gxbriel.soundo.ui.components.SoundoArtworkImageLoaders
import com.gxbriel.soundo.ui.components.stableSoundoArtworkRequest
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ArtworkQualityRegressionTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun embeddedCoverReplacesThumbnailButNeverDowngradesSharperArtwork() = withCovers { small, large ->
        assertEquals(large, LibraryRepository.bestLocalArtwork(context, small, large))
        assertEquals(large, LibraryRepository.bestLocalArtwork(context, large, small))
        assertEquals(large, LibraryRepository.bestLocalArtwork(context, null, large))
    }

    @Test fun unreadableEmbeddedCoverKeepsExistingArtwork() = withCovers { small, _ ->
        val invalid = File(context.cacheDir, "artwork-qa-invalid.jpg").apply { writeText("not an image") }
        try {
            val smallFile = File(Uri.parse(small).path!!)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(smallFile.path, bounds)
            val selected = LibraryRepository.bestLocalArtwork(context, small, Uri.fromFile(invalid).toString())
            assertEquals("bytes=${smallFile.length()}, decoded=${bounds.outWidth}x${bounds.outHeight}", small, selected)
            assertEquals(small, LibraryRepository.bestLocalArtwork(context, "file:///missing-cover.jpg", small))
        } finally {
            invalid.delete()
        }
    }

    @Test fun smallerCandidateCannotDowngradeLowResolutionCurrentCover() = withCovers(listOf(250, 200)) { current, smaller ->
        assertEquals(current, LibraryRepository.bestLocalArtwork(context, current, smaller))
    }

    @Test fun expandingAfterThumbnailLoadDecodesFullCoverResolution() = withCovers { _, large ->
        runBlocking {
            val loader = SoundoArtworkImageLoaders.get(context)
            val thumbnail = loader.execute(stableSoundoArtworkRequest(context, large, targetSizePx = 126)!!)
            assertTrue(thumbnail is SuccessResult)
            val expanded = loader.execute(stableSoundoArtworkRequest(context, large, targetSizePx = 800)!!)
            assertTrue(expanded is SuccessResult)
            assertEquals(800, (expanded as SuccessResult).image.width)
            assertEquals(800, expanded.image.height)
        }
    }

    private fun withCovers(sizes: List<Int> = listOf(250, 800), block: (String, String) -> Unit) {
        val files = sizes.map { size ->
            File(context.cacheDir, "artwork-qa-$size-${System.nanoTime()}.jpg").also { file ->
                val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                try {
                    bitmap.eraseColor(android.graphics.Color.GREEN)
                    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
                } finally {
                    bitmap.recycle()
                }
            }
        }
        try {
            block(Uri.fromFile(files[0]).toString(), Uri.fromFile(files[1]).toString())
        } finally {
            files.forEach { it.delete() }
        }
    }
}
