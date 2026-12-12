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
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.testTag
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
            .testTag("player_waveform")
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
                val minHeight = (maxHeight * 0.01f).coerceAtLeast(1.dp.toPx())
                val mainPath = Path()
                val reflectionPath = Path()
                for (i in 0 until count) {
                    val x = i * slotWidth + (slotWidth - barWidth) / 2f
                    val raw = peaks[i].coerceIn(0f, 1f)
                    val normalized = if (raw > 0f) raw.coerceAtLeast(0.01f) else 0.01f
                    val height = (normalized * maxHeight).coerceAtLeast(minHeight)
                    val y = centerY - height / 2f
                    mainPath.addRoundRect(
                        RoundRect(
                            left = x,
                            top = y,
                            right = x + barWidth,
                            bottom = y + height,
                            cornerRadius = corner,
                        ),
                    )
                    val reflY = centerY + height / 2f + size.height * 0.035f
                    val reflH = (height * 0.25f).coerceAtMost(size.height - reflY).coerceAtLeast(0f)
                    if (reflH > 0f) {
                        reflectionPath.addRoundRect(
                            RoundRect(
                                left = x,
                                top = reflY,
                                right = x + barWidth,
                                bottom = reflY + reflH,
                                cornerRadius = corner,
                            ),
                        )
                    }
                }
                val playedReflection = playedColor.copy(alpha = 0.16f)
                val unplayedReflection = unplayedColor.copy(alpha = 0.16f)
                val cursorStroke = 1.dp.toPx()
                val cursorRadius = 2.5.dp.toPx()

                onDrawBehind {
                    val progress = progressFraction.value.coerceIn(0f, 1f)
                    val cursorX = size.width * progress
                    drawPath(mainPath, unplayedColor)
                    drawPath(reflectionPath, unplayedReflection)
                    if (cursorX > 0f) {
                        clipRect(right = cursorX) {
                            drawPath(mainPath, playedColor)
                            drawPath(reflectionPath, playedReflection)
                        }
                    }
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
