package com.gxbriel.soundo.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import com.gxbriel.soundo.ui.theme.SoundoColors

/** Immutable, normalized peak snapshot. The input array is copied once per track. */
@Immutable
internal class WaveformPeaks private constructor(private val values: FloatArray) {
    val size: Int get() = values.size
    val isEmpty: Boolean get() = values.isEmpty()
    operator fun get(index: Int): Float = values[index]

    companion object {
        fun copyOf(values: FloatArray): WaveformPeaks? =
            values.takeIf { it.isNotEmpty() }?.let { WaveformPeaks(it.copyOf()) }
    }
}

/** Draw-only waveform renderer. It performs no media, file, network, or playback work. */
@Composable
internal fun SoundoWaveform(
    peaks: WaveformPeaks,
    progressFraction: State<Float>,
    modifier: Modifier = Modifier,
) {
    val playedColor = SoundoColors.primary
    val unplayedColor = SoundoColors.outlineSubtle
    val cursorColor = SoundoColors.textPrimary

    Canvas(
        modifier = modifier
            .clipToBounds()
            .drawWithCache {
            val count = peaks.size
            if (count == 0) {
                onDrawBehind { }
            } else {
                val slotWidth = size.width / count.toFloat()
                val barWidth = (slotWidth * 0.48f).coerceAtLeast(1.5f)
                val corner = CornerRadius(barWidth / 2f, barWidth / 2f)
                val maxHeight = size.height * 0.66f
                val centerY = size.height * 0.39f
                val minHeight = (maxHeight * 0.12f).coerceAtLeast(3f)
                val xs = FloatArray(count) { i -> i * slotWidth + (slotWidth - barWidth) / 2f }
                val ys = FloatArray(count)
                val heights = FloatArray(count)
                val reflectionYs = FloatArray(count)
                val reflectionHeights = FloatArray(count)
                for (i in 0 until count) {
                    val height = (peaks[i].coerceIn(0f, 1f) * maxHeight).coerceAtLeast(minHeight)
                    heights[i] = height
                    ys[i] = centerY - height / 2f
                    reflectionYs[i] = centerY + height / 2f + size.height * 0.035f
                    reflectionHeights[i] = (height * 0.25f).coerceAtMost(size.height - reflectionYs[i]).coerceAtLeast(0f)
                }
                val playedReflection = playedColor.copy(alpha = 0.16f)
                val unplayedReflection = unplayedColor.copy(alpha = 0.16f)
                val cursorStroke = 1.dp.toPx()
                val cursorRadius = 2.5.dp.toPx()

                onDrawBehind {
                    val progress = progressFraction.value.coerceIn(0f, 1f)
                    val activeCount = progress * count
                    for (i in 0 until count) {
                        val played = i < activeCount
                        drawRoundRect(
                            color = if (played) playedColor else unplayedColor,
                            topLeft = Offset(xs[i], ys[i]),
                            size = Size(barWidth, heights[i]),
                            cornerRadius = corner,
                        )
                        if (reflectionHeights[i] > 0f) {
                            drawRoundRect(
                                color = if (played) playedReflection else unplayedReflection,
                                topLeft = Offset(xs[i], reflectionYs[i]),
                                size = Size(barWidth, reflectionHeights[i]),
                                cornerRadius = corner,
                            )
                        }
                    }
                    val cursorX = size.width * progress
                    drawLine(
                        color = cursorColor,
                        start = Offset(cursorX, size.height * 0.05f),
                        end = Offset(cursorX, size.height * 0.77f),
                        strokeWidth = cursorStroke,
                    )
                    drawCircle(cursorColor, cursorRadius, Offset(cursorX, size.height * 0.05f))
                }
            }
        },
    ) { }
}
