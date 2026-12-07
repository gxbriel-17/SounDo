package com.gxbriel.soundo.ui.components

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import com.gxbriel.soundo.ui.theme.SoundoHaptics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import com.gxbriel.soundo.R
import com.gxbriel.soundo.playback.PlayerRepository
import com.gxbriel.soundo.playback.PlayerUiState
import com.gxbriel.soundo.playback.RepeatMode
import com.gxbriel.soundo.ui.theme.SoundoColors
import com.gxbriel.soundo.ui.theme.SoundoRadius
import com.gxbriel.soundo.ui.theme.SoundoTypography
import com.gxbriel.soundo.waveform.WaveformRepository
import java.util.Locale

internal val SoundoPlayerHeaderHeight = 56.dp
internal val SoundoPlayerArtworkSpacing = 16.dp

@Composable
internal fun SoundoPlayerText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
) {
    // Metadata owns a fixed typographic slot, including empty strings and fallback fonts.
    val density = LocalDensity.current
    val effectiveLineHeight = if (style.lineHeight.isSpecified && style.lineHeight.value > 0f) {
        style.lineHeight
    } else {
        with(density) { (style.fontSize.toPx() * 1.3f).toSp() }
    }
    val slotHeight = with(density) { effectiveLineHeight.toDp() * maxLines }
    Text(
        text = text,
        modifier = modifier.fillMaxWidth().height(slotHeight).clipToBounds(),
        style = style.copy(lineHeight = effectiveLineHeight),
        color = color,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Presentation only. Playback and saved queues remain owned by PlayerRepository. */
@Composable
fun SoundoPlayerControls(
    state: PlayerUiState,
    artworkSize: Dp,
    isFavorite: Boolean,
    onCollapse: () -> Unit,
    onQueue: () -> Unit,
    onSleepTimer: () -> Unit,
    onSpeed: () -> Unit,
    onFavorite: () -> Unit,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onShuffle: () -> Unit,
    onRepeat: () -> Unit,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val track = state.currentTrack ?: return
    val view = LocalView.current
    val repeatDescription = stringResource(when (state.repeatMode) {
        RepeatMode.OFF -> R.string.player_repeat_off
        RepeatMode.ALL -> R.string.player_repeat_all
        RepeatMode.ONE -> R.string.player_repeat_one
    })
    val density = LocalDensity.current
    val metadataHeight = with(density) {
        SoundoTypography.playerTitle.lineHeight.toDp() * 2 +
            SoundoTypography.playerArtist.lineHeight.toDp() + 4.dp
    }
    val remaining = state.sleepTimerRemainingSeconds
    val timerActive = state.sleepTimerEndOfTrack || (remaining != null && remaining > 0)
    val timerLabel = when {
        remaining != null && remaining > 0 -> playerTime(remaining.toLong() * 1000L)
        state.sleepTimerEndOfTrack -> stringResource(R.string.player_timer_end)
        else -> stringResource(R.string.player_sleep_timer)
    }

    Column(modifier.fillMaxSize().statusBarsPadding().testTag("expanded_player"), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            Modifier.fillMaxWidth().height(SoundoPlayerHeaderHeight).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = {
                SoundoHaptics.gestureEnd(view)
                onCollapse()
            }, modifier = Modifier.testTag("player_collapse")) {
                Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.player_collapse), tint = SoundoColors.textPrimary)
            }
            Text(
                stringResource(R.string.player_now_playing),
                modifier = Modifier.weight(1f),
                style = SoundoTypography.caption.copy(fontWeight = FontWeight.SemiBold),
                color = SoundoColors.textSecondary,
            )
            if (state.queueSize > 0 && state.currentIndex >= 0) {
                Text(
                    stringResource(R.string.player_queue_position, state.currentIndex + 1, state.queueSize),
                    style = SoundoTypography.caption,
                    color = SoundoColors.textMuted,
                )
            }

        }

        // The one persistent artwork is drawn above this slot by UnifiedPlayerHost.
        Spacer(Modifier.height(artworkSize + SoundoPlayerArtworkSpacing * 2))

        BoxWithConstraints(
            Modifier.weight(1f).fillMaxWidth().navigationBarsPadding(),
        ) {
            // Fill the viewport when controls fit; retain natural height and scrolling for large text.
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight)
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).height(metadataHeight)) {
                            Text(
                                text = track.title,
                                modifier = Modifier.testTag("player_title"),
                                style = SoundoTypography.playerTitle,
                                color = SoundoColors.textPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(4.dp))
                            SoundoPlayerText(
                                text = track.artist,
                                modifier = Modifier.testTag("player_artist"),
                                style = SoundoTypography.playerArtist,
                                color = SoundoColors.textSecondary,
                            )
                        }
                        IconButton(
                            onClick = {
                                SoundoHaptics.toggle(view, !isFavorite)
                                onFavorite()
                            },
                            modifier = Modifier.semantics { selected = isFavorite }.testTag("player_favorite"),
                        ) {
                            Icon(
                                if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                stringResource(if (isFavorite) R.string.player_remove_favorite else R.string.player_add_favorite),
                                tint = if (isFavorite) SoundoColors.primary else SoundoColors.textSecondary,
                            )
                        }
                    }


                }
                // Recreating the gesture when the track changes prevents a drag seeking the next track.
                Column(Modifier.padding(top = 8.dp)) {
                    key(track.id) {
                        val context = LocalContext.current
                        var waveformPeaks by remember(track.id) {
                            mutableStateOf(WaveformRepository.getCachedSync(track.id)?.let(::WaveformPeaks))
                        }
                        LaunchedEffect(track.id) {
                            if (waveformPeaks == null) {
                                val fallbackUrl = WaveformRepository.getRememberedWaveformUrl(context, track.uri.toString())
                                waveformPeaks = WaveformRepository.loadWaveform(
                                    context = context,
                                    trackId = track.id,
                                    explicitWaveformUrl = fallbackUrl,
                                )?.let(::WaveformPeaks)
                            }
                        }
                        SoundoPlayerTimeline(state.durationMs, waveformPeaks, onSeek)
                    }
                }

                Row(
                    Modifier.fillMaxWidth().padding(top = 12.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PlayerModeButton(Icons.Rounded.Shuffle, stringResource(R.string.shuffle), state.shuffleEnabled, onShuffle, "player_shuffle")
                    IconButton(onClick = {
                        SoundoHaptics.tap(view)
                        onPrevious()
                    }, modifier = Modifier.testTag("player_previous")) {
                        Icon(Icons.Rounded.SkipPrevious, stringResource(R.string.previous), Modifier.size(32.dp), tint = SoundoColors.textPrimary)
                    }
                    Surface(
                        onClick = {
                            SoundoHaptics.tap(view)
                            onPlayPause()
                        },
                        modifier = Modifier.size(80.dp).testTag("player_play_pause"),
                        shape = CircleShape,
                        color = SoundoColors.primary,
                        shadowElevation = 6.dp,
                    ) {
                        AnimatedContent(
                            state.isPlaying,
                            transitionSpec = { fadeIn(tween(120)).togetherWith(fadeOut(tween(120))) },
                            contentAlignment = Alignment.Center,
                            label = "player_play_pause",
                        ) { playing ->
                            Icon(
                                if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                stringResource(if (playing) R.string.pause else R.string.play),
                                Modifier.size(42.dp),
                                tint = SoundoColors.onPrimary,
                            )
                        }
                    }
                    IconButton(onClick = {
                        SoundoHaptics.tap(view)
                        onNext()
                    }, modifier = Modifier.testTag("player_next")) {
                        Icon(Icons.Rounded.SkipNext, stringResource(R.string.next), Modifier.size(32.dp), tint = SoundoColors.textPrimary)
                    }
                    PlayerModeButton(
                        if (state.repeatMode == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                        repeatDescription, state.repeatMode != RepeatMode.OFF, onRepeat, "player_repeat",
                    )
                }
                Row(Modifier.fillMaxWidth().padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PlayerTool(Icons.AutoMirrored.Rounded.QueueMusic, stringResource(R.string.queue), false, onQueue, Modifier.weight(1f).testTag("player_tool_queue"))
                    PlayerTool(Icons.Rounded.Timer, timerLabel, timerActive, onSleepTimer, Modifier.weight(1f).testTag("player_tool_timer"))
                    PlayerTool(Icons.Rounded.Speed, "${state.playbackSpeed}×", state.playbackSpeed != 1f, onSpeed, Modifier.weight(1f).testTag("player_tool_speed"), stringResource(R.string.playback_speed))
                }
            }
        }
    }
}

@Composable
private fun PlayerModeButton(icon: ImageVector, label: String, active: Boolean, onClick: () -> Unit, tag: String) {
    val view = LocalView.current
    IconButton(
        onClick = {
            SoundoHaptics.segmentChange(view)
            onClick()
        },
        Modifier.semantics { selected = active }.testTag(tag)
    ) {
        Box(
            Modifier.size(40.dp).background(if (active) SoundoColors.primaryContainer else Color.Transparent, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, label, Modifier.size(24.dp), tint = if (active) SoundoColors.primary else SoundoColors.textSecondary)
        }
    }
}

@Composable
private fun PlayerTool(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
    description: String = label,
) {
    val view = LocalView.current
    Surface(
        onClick = {
            SoundoHaptics.tap(view)
            onClick()
        },
        modifier = modifier.defaultMinSize(minHeight = 48.dp),
        color = if (active) SoundoColors.primaryContainer else Color.Transparent,
        shape = RoundedCornerShape(SoundoRadius.medium),
    ) {
        Column(Modifier.padding(horizontal = 4.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, description, Modifier.size(20.dp), tint = if (active) SoundoColors.primary else SoundoColors.textSecondary)
            Spacer(Modifier.height(4.dp))
            Text(label, style = SoundoTypography.caption, color = SoundoColors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Immutable
private class WaveformPeaks(val bars: FloatArray)

@Composable
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
private fun SoundoPlayerTimeline(
    fallbackDurationMs: Long,
    waveformPeaks: WaveformPeaks?,
    onSeek: (Long) -> Unit,
) {
    val progressState by PlayerRepository.playerProgressState.collectAsState()
    val view = LocalView.current
    var dragging by remember { mutableStateOf(false) }
    var dragRatio by remember { mutableFloatStateOf(0f) }
    var lastTickRatio by remember { mutableFloatStateOf(0f) }
    var lastTickAtMs by remember { mutableLongStateOf(0L) }
    val duration = (if (progressState.durationMs > 0L) progressState.durationMs else fallbackDurationMs).coerceAtLeast(0L)
    val position = progressState.positionMs.coerceIn(0L, duration)
    val ratio = if (duration > 0L) position.toFloat() / duration else 0f
    val displayedRatio = if (dragging) dragRatio else ratio
    val displayedPosition = if (dragging) (dragRatio * duration).toLong() else position
    val seekLabel = stringResource(R.string.player_seek)

    val bars = waveformPeaks?.bars
    if (bars != null && bars.isNotEmpty()) {
        val activeColor = SoundoColors.primary
        val inactiveColor = SoundoColors.outlineSubtle
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .semantics { contentDescription = seekLabel }
                .testTag("player_seek")
                .pointerInput(duration) {
                    if (duration <= 0L) return@pointerInput
                    detectTapGestures { offset ->
                        val tapRatio = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        SoundoHaptics.gestureEnd(view)
                        onSeek((tapRatio * duration).toLong().coerceIn(0L, duration))
                    }
                }
                .pointerInput(duration) {
                    if (duration <= 0L) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            dragging = true
                            val r = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            dragRatio = r
                            lastTickRatio = r
                            lastTickAtMs = SystemClock.uptimeMillis()
                            SoundoHaptics.tick(view)
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val now = SystemClock.uptimeMillis()
                            val r = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            dragRatio = r
                            if (kotlin.math.abs(r - lastTickRatio) >= 0.04f && now - lastTickAtMs >= 70L) {
                                lastTickRatio = r
                                lastTickAtMs = now
                                SoundoHaptics.tick(view)
                            }
                        },
                        onDragEnd = {
                            if (dragging) {
                                SoundoHaptics.gestureEnd(view)
                                onSeek((dragRatio * duration).toLong().coerceIn(0L, duration))
                            }
                            dragging = false
                        },
                        onDragCancel = {
                            dragging = false
                        },
                    )
                }
                .drawWithCache {
                    val count = bars.size
                    val slotWidth = size.width / count.toFloat()
                    val barWidth = (slotWidth * 0.62f).coerceAtLeast(1.5f)
                    val corner = CornerRadius(barWidth / 2f, barWidth / 2f)
                    val maxHeight = size.height
                    val minHeight = (maxHeight * 0.12f).coerceAtLeast(3f)
                    val xs = FloatArray(count) { i -> i * slotWidth + (slotWidth - barWidth) / 2f }
                    val ys = FloatArray(count)
                    val heights = FloatArray(count)
                    for (i in 0 until count) {
                        val h = (bars[i].coerceIn(0f, 1f) * maxHeight).coerceAtLeast(minHeight)
                        heights[i] = h
                        ys[i] = (maxHeight - h) / 2f
                    }
                    onDrawBehind {
                        val activeCount = displayedRatio * count
                        for (i in 0 until count) {
                            drawRoundRect(
                                color = if (i < activeCount) activeColor else inactiveColor,
                                topLeft = Offset(xs[i], ys[i]),
                                size = Size(barWidth, heights[i]),
                                cornerRadius = corner,
                            )
                        }
                    }
                },
        )
    } else {
        Slider(
            value = displayedRatio,
            enabled = duration > 0L,
            onValueChange = {
                val now = SystemClock.uptimeMillis()
                if (!dragging) {
                    dragging = true
                    lastTickRatio = it
                    lastTickAtMs = now
                    SoundoHaptics.tick(view)
                }
                dragRatio = it
                if (kotlin.math.abs(it - lastTickRatio) >= 0.04f && now - lastTickAtMs >= 70L) {
                    lastTickRatio = it
                    lastTickAtMs = now
                    SoundoHaptics.tick(view)
                }
            },
            onValueChangeFinished = {
                if (dragging && duration > 0L) {
                    SoundoHaptics.gestureEnd(view)
                    onSeek((dragRatio * duration).toLong().coerceIn(0L, duration))
                }
                dragging = false
            },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = seekLabel }.testTag("player_seek"),
            colors = SliderDefaults.colors(
                thumbColor = SoundoColors.primary,
                activeTrackColor = SoundoColors.primary,
                inactiveTrackColor = SoundoColors.outlineSubtle,
            ),
            thumb = {
                Box(Modifier.size(14.dp).background(if (duration > 0L) SoundoColors.primary else SoundoColors.textDisabled, CircleShape))
            },
            track = {
                Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(SoundoColors.outlineSubtle)) {
                    Box(Modifier.fillMaxWidth(displayedRatio).height(4.dp).background(SoundoColors.primary))
                }
            },
        )
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(playerTime(displayedPosition), style = SoundoTypography.caption, color = SoundoColors.textSecondary)
        Text(playerTime(duration), style = SoundoTypography.caption, color = SoundoColors.textSecondary)
    }
}

private fun playerTime(milliseconds: Long): String {
    val seconds = milliseconds.coerceAtLeast(0L) / 1000L
    return if (seconds >= 3600L) String.format(Locale.US, "%d:%02d:%02d", seconds / 3600L, seconds / 60L % 60L, seconds % 60L)
    else String.format(Locale.US, "%d:%02d", seconds / 60L, seconds % 60L)
}
