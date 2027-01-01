package com.gxbriel.soundo.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import com.gxbriel.soundo.ui.components.ArtworkCacheKeys
import kotlin.math.max
import kotlin.math.min

/**
 * Bounded, off-main-thread artwork color pipeline for the Atmospheric Player (#11).
 *
 * Isolates palette extraction from playback progress ticks and provides a deterministic,
 * contrast-clamped fallback when artwork is missing, broken, or still loading.
 */
data class ArtworkAtmosphereColors(
    val primaryGlow: Color,
    val secondaryGlow: Color,
)

object ArtworkAtmospherePipeline {

    private const val SAMPLE_SIZE_PX = 36
    private const val MAX_CACHE_ENTRIES = 48

    private val paletteCache = object : LruCache<String, IntArray>(MAX_CACHE_ENTRIES) {}

    fun clearCache() {
        paletteCache.evictAll()
    }

    fun cacheSize(): Int = paletteCache.size()

    suspend fun resolveAtmosphereColors(
        context: Context,
        imageLoader: ImageLoader,
        artworkKey: String,
        artworkUri: String?,
        artworkUrl: String?,
        fallbackPrimary: Color,
        isDarkTheme: Boolean,
    ): ArtworkAtmosphereColors {
        if (artworkKey.isBlank()) {
            return fallbackColors(fallbackPrimary, isDarkTheme)
        }

        paletteCache.get(artworkKey)?.let { cachedRgb ->
            return colorsFromCachedPair(cachedRgb, fallbackPrimary, isDarkTheme)
        }

        val target = artworkUri?.takeIf { it.isNotBlank() } ?: artworkUrl?.takeIf { it.isNotBlank() }
            ?: return fallbackColors(fallbackPrimary, isDarkTheme)

        val extracted = withContext(Dispatchers.IO) {
            val bitmap = decodeSmallBitmap(context, imageLoader, target) ?: return@withContext null
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            extractDominantPair(pixels)
        } ?: return fallbackColors(fallbackPrimary, isDarkTheme)

        paletteCache.put(artworkKey, extracted)
        return colorsFromCachedPair(extracted, fallbackPrimary, isDarkTheme)
    }

    private suspend fun decodeSmallBitmap(
        context: Context,
        imageLoader: ImageLoader,
        data: String,
    ): Bitmap? {
        return try {
            val request = ImageRequest.Builder(context)
                .data(data)
                .size(SAMPLE_SIZE_PX, SAMPLE_SIZE_PX)
                .allowHardware(false)
                .memoryCacheKey(ArtworkCacheKeys.softwarePalette(data, SAMPLE_SIZE_PX))
                .diskCacheKey(ArtworkCacheKeys.disk(data))
                .build()
            val result = imageLoader.execute(request)
            if (result is SuccessResult) {
                result.image.toBitmap()
            } else {
                null
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Pure-Kotlin quantized color bucket extractor (unit-testable without Android Bitmap).
     * Returns a 2-element IntArray: [primaryRgb, secondaryRgb], or null if no usable pixels.
     */
    internal fun extractDominantPair(pixels: IntArray): IntArray? {
        if (pixels.isEmpty()) return null

        // Quantize RGB to 4 bits per channel (4096 buckets) using a sparse map to keep allocation tiny.
        val bucketCounts = HashMap<Int, Int>(64)
        val bucketRedSum = HashMap<Int, Long>(64)
        val bucketGreenSum = HashMap<Int, Long>(64)
        val bucketBlueSum = HashMap<Int, Long>(64)

        var bestFallbackRgb = 0
        var hasOpaquePixel = false

        for (pixel in pixels) {
            val alpha = (pixel ushr 24) and 0xFF
            if (alpha < 128) continue
            hasOpaquePixel = true

            val r = (pixel ushr 16) and 0xFF
            val g = (pixel ushr 8) and 0xFF
            val b = pixel and 0xFF
            bestFallbackRgb = pixel

            val maxC = max(r, max(g, b))
            val minC = min(r, min(g, b))
            val saturation = if (maxC == 0) 0f else (maxC - minC).toFloat() / maxC.toFloat()
            val luminance = (0.299f * r + 0.587f * g + 0.114f * b) / 255f

            // Skip near-black / near-white / flat gray noise when possible so glow keeps artwork character.
            if (luminance < 0.08f || luminance > 0.94f || saturation < 0.12f) continue

            val key = ((r shr 4) shl 8) or ((g shr 4) shl 4) or (b shr 4)
            val weight = (1 + (saturation * 4f).toInt())
            bucketCounts[key] = (bucketCounts[key] ?: 0) + weight
            bucketRedSum[key] = (bucketRedSum[key] ?: 0L) + r.toLong() * weight
            bucketGreenSum[key] = (bucketGreenSum[key] ?: 0L) + g.toLong() * weight
            bucketBlueSum[key] = (bucketBlueSum[key] ?: 0L) + b.toLong() * weight
        }

        if (!hasOpaquePixel) return null
        if (bucketCounts.isEmpty()) {
            return intArrayOf(bestFallbackRgb, bestFallbackRgb)
        }

        val sorted = bucketCounts.entries.sortedByDescending { it.value }
        val topKey = sorted[0].key
        val topRgb = averageRgb(topKey, bucketCounts, bucketRedSum, bucketGreenSum, bucketBlueSum)
        val secondRgb = if (sorted.size > 1) {
            averageRgb(sorted[1].key, bucketCounts, bucketRedSum, bucketGreenSum, bucketBlueSum)
        } else {
            topRgb
        }
        return intArrayOf(topRgb, secondRgb)
    }

    private fun averageRgb(
        key: Int,
        counts: Map<Int, Int>,
        rSum: Map<Int, Long>,
        gSum: Map<Int, Long>,
        bSum: Map<Int, Long>,
    ): Int {
        val c = counts[key]?.coerceAtLeast(1) ?: 1
        val r = ((rSum[key] ?: 0L) / c).toInt().coerceIn(0, 255)
        val g = ((gSum[key] ?: 0L) / c).toInt().coerceIn(0, 255)
        val b = ((bSum[key] ?: 0L) / c).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    internal fun colorsFromCachedPair(
        pair: IntArray,
        fallbackPrimary: Color,
        isDarkTheme: Boolean,
    ): ArtworkAtmosphereColors {
        if (pair.isEmpty()) return fallbackColors(fallbackPrimary, isDarkTheme)
        val primary = clampAtmosphereTone(Color(pair[0]), isDarkTheme)
        val secondary = clampAtmosphereTone(Color(pair.getOrElse(1) { pair[0] }), isDarkTheme)
        return ArtworkAtmosphereColors(primaryGlow = primary, secondaryGlow = secondary)
    }

    internal fun fallbackColors(fallbackPrimary: Color, isDarkTheme: Boolean): ArtworkAtmosphereColors {
        val base = clampAtmosphereTone(fallbackPrimary, isDarkTheme)
        return ArtworkAtmosphereColors(
            primaryGlow = base,
            secondaryGlow = base.copy(alpha = (base.alpha * 0.65f).coerceIn(0.08f, 0.45f)),
        )
    }

    /**
     * Clamps extracted color alpha and luminance so foreground text and controls remain legible.
     */
    internal fun clampAtmosphereTone(raw: Color, isDarkTheme: Boolean): Color {
        val argb = raw.toArgb()
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f

        val adjusted = if (isDarkTheme) {
            // Prevent overly bright pastel wash in dark mode
            val scale = 0.78f
            Color(
                red = (r * scale).coerceIn(0.06f, 0.88f),
                green = (g * scale).coerceIn(0.06f, 0.88f),
                blue = (b * scale).coerceIn(0.06f, 0.88f),
                alpha = 0.42f,
            )
        } else {
            // Soften dark muddy colors in Light / Mint mode
            Color(
                red = (r * 0.65f + 0.30f).coerceIn(0.25f, 0.96f),
                green = (g * 0.65f + 0.30f).coerceIn(0.25f, 0.96f),
                blue = (b * 0.65f + 0.30f).coerceIn(0.25f, 0.96f),
                alpha = 0.24f,
            )
        }
        return adjusted
    }
}

@Composable
fun rememberArtworkAtmosphere(
    context: Context,
    imageLoader: ImageLoader,
    artworkUri: String?,
    artworkUrl: String?,
    fallbackPrimary: Color = SoundoColors.primary,
    isDarkTheme: Boolean = isDarkTheme(),
): State<ArtworkAtmosphereColors> {
    if (!LocalVisualEffectsPolicy.current.artworkAtmosphereEnabled) {
        return remember(fallbackPrimary, isDarkTheme) {
            androidx.compose.runtime.mutableStateOf(ArtworkAtmospherePipeline.fallbackColors(fallbackPrimary, isDarkTheme))
        }
    }
    val artworkKey = remember(artworkUri, artworkUrl) {
        listOfNotNull(artworkUri?.takeIf { it.isNotBlank() }, artworkUrl?.takeIf { it.isNotBlank() })
            .joinToString("|")
    }
    var targetColors by remember(fallbackPrimary, isDarkTheme) {
        mutableStateOf(ArtworkAtmospherePipeline.fallbackColors(fallbackPrimary, isDarkTheme))
    }

    // Automatically cancels stale extraction jobs when the track artwork changes quickly.
    LaunchedEffect(artworkKey, fallbackPrimary, isDarkTheme) {
        targetColors = ArtworkAtmospherePipeline.resolveAtmosphereColors(
            context = context,
            imageLoader = imageLoader,
            artworkKey = artworkKey,
            artworkUri = artworkUri,
            artworkUrl = artworkUrl,
            fallbackPrimary = fallbackPrimary,
            isDarkTheme = isDarkTheme,
        )
    }

    val animatedPrimary = animateColorAsState(
        targetValue = targetColors.primaryGlow,
        animationSpec = tween(durationMillis = 350),
        label = "atmospherePrimaryGlow",
    )
    val animatedSecondary = animateColorAsState(
        targetValue = targetColors.secondaryGlow,
        animationSpec = tween(durationMillis = 350),
        label = "atmosphereSecondaryGlow",
    )

    // Consumers can read this state in the draw phase without recomposing the host.
    return remember(animatedPrimary, animatedSecondary) {
        derivedStateOf {
            ArtworkAtmosphereColors(animatedPrimary.value, animatedSecondary.value)
        }
    }
}
