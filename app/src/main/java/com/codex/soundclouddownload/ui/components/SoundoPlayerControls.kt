package com.gxbriel.soundo.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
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
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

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
    onSeek: (positionMs: Long, mediaId: String, mediaUri: String, mediaItemIndex: Int) -> Boolean,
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
        (SoundoTypography.playerTitle.lineHeight.toDp() * 2 +
            SoundoTypography.playerArtist.lineHeight.toDp()) * 1.25f + 8.dp
    }

    Column(modifier.fillMaxSize().statusBarsPadding().testTag("expanded_player"), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.fillMaxWidth().height(SoundoPlayerHeaderHeight).padding(horizontal = 8.dp),
        ) {
            IconButton(
                onClick = {
                    SoundoHaptics.gestureEnd(view)
                    onCollapse()
                },
                modifier = Modifier.align(Alignment.Center).testTag("player_collapse"),
            ) {
                Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.player_collapse), tint = SoundoColors.textPrimary)
            }
            if (state.queueSize > 0 && state.currentIndex >= 0) {
                Text(
                    stringResource(R.string.player_queue_position, state.currentIndex + 1, state.queueSize),
                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 12.dp),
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
                        Column(
                            Modifier.weight(1f).heightIn(min = metadataHeight),
                            verticalArrangement = Arrangement.Center,
                        ) {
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
                    key(track.id, track.uri, state.currentIndex) {
                        val context = LocalContext.current
                        var waveformPeaks by remember(track.id, track.uri) {
                            mutableStateOf<WaveformPeaks?>(null)
                        }
                        LaunchedEffect(track.id, track.uri) {
                            if (waveformPeaks == null) {
                                val peaks = WaveformRepository.loadOrGenerateLocalWaveform(
                                    context = context,
                                    trackId = track.id,
                                    audioUri = track.uri,
                                    durationMs = track.durationMs,
                                    peakCount = 256,
                                )
                                waveformPeaks = peaks?.let(WaveformPeaks::copyOf)
                            }
                        }
                        SoundoPlayerTimeline(
                            fallbackDurationMs = track.durationMs,
                            expectedMediaId = track.id,
                            expectedMediaUri = track.uri.toString(),
                            expectedMediaItemIndex = state.currentIndex,
                            waveformPeaks = waveformPeaks,
                            onSeek = onSeek,
                        )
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
                    SleepTimerPlayerTool(onClick = onSleepTimer, modifier = Modifier.weight(1f).testTag("player_tool_timer"))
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
private fun SleepTimerPlayerTool(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sleepTimerState by PlayerRepository.sleepTimerProgress.collectAsStateWithLifecycle()
    val remaining = sleepTimerState.first
    val endOfTrack = sleepTimerState.second
    val timerActive = endOfTrack || (remaining != null && remaining > 0)
    val timerLabel = when {
        remaining != null && remaining > 0 -> playerTime(remaining.toLong() * 1000L)
        endOfTrack -> stringResource(R.string.player_timer_end)
        else -> stringResource(R.string.player_sleep_timer)
    }
    PlayerTool(Icons.Rounded.Timer, timerLabel, timerActive, onClick, modifier)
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

@Composable
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
private fun SoundoPlayerTimeline(
    fallbackDurationMs: Long,
    expectedMediaId: String,
    expectedMediaUri: String,
    expectedMediaItemIndex: Int,
    waveformPeaks: WaveformPeaks?,
    onSeek: (positionMs: Long, mediaId: String, mediaUri: String, mediaItemIndex: Int) -> Boolean,
) {
    val view = LocalView.current
    var dragMode by remember(expectedMediaId, expectedMediaUri, expectedMediaItemIndex) { mutableStateOf<SeekInputMode?>(null) }
    var dragRatio by remember { mutableFloatStateOf(0f) }
    var dragDurationMs by remember { mutableLongStateOf(0L) }
    var dragWidthPx by remember { mutableIntStateOf(0) }

    val livePositionMs = remember(expectedMediaId, expectedMediaUri, expectedMediaItemIndex) { mutableLongStateOf(0L) }
    val liveDurationMs = remember(expectedMediaId, expectedMediaUri, expectedMediaItemIndex) {
        mutableLongStateOf(fallbackDurationMs.coerceAtLeast(0L))
    }
    val liveCanSeek = remember(expectedMediaId, expectedMediaUri, expectedMediaItemIndex) { mutableStateOf(false) }

    LaunchedEffect(expectedMediaId, expectedMediaUri, expectedMediaItemIndex, fallbackDurationMs) {
        PlayerRepository.playerProgressState.collect { state ->
            val matches = state.mediaItemIndex == expectedMediaItemIndex &&
                state.mediaId == expectedMediaId && state.mediaUri == expectedMediaUri
            val dur = (if (matches && state.durationMs > 0L) state.durationMs else fallbackDurationMs).coerceAtLeast(0L)
            val canSeekNow = matches && state.isSeekable && state.durationMs > 0L && expectedMediaItemIndex >= 0
            liveDurationMs.longValue = dur
            livePositionMs.longValue = if (matches) state.positionMs.coerceIn(0L, dur) else 0L
            liveCanSeek.value = canSeekNow
            if (!canSeekNow) {
                dragMode = null
            }
        }
    }

    val displayedRatioState = remember(expectedMediaId, expectedMediaUri, expectedMediaItemIndex) {
        derivedStateOf {
            if (dragMode != null) {
                dragRatio
            } else {
                val dur = liveDurationMs.longValue
                if (dur > 0L) livePositionMs.longValue.toFloat() / dur else 0f
            }
        }
    }
    val displayedPositionState = remember(expectedMediaId, expectedMediaUri, expectedMediaItemIndex) {
        derivedStateOf {
            if (dragMode != null) computeSeekPositionMs(dragRatio, dragDurationMs) else livePositionMs.longValue
        }
    }
    val seekLabel = stringResource(R.string.player_seek)
    val currentOnSeek by rememberUpdatedState(onSeek)
    val currentItemIndex by rememberUpdatedState(expectedMediaItemIndex)

    val showWaveform = waveformPeaks != null && !waveformPeaks.isEmpty && dragMode != SeekInputMode.SLIDER

    androidx.compose.runtime.DisposableEffect(expectedMediaId, expectedMediaUri, expectedMediaItemIndex) {
        onDispose { dragMode = null }
    }

    if (showWaveform) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp)
                .semantics {
                    contentDescription = seekLabel
                    val dur = liveDurationMs.longValue
                    val ratio = displayedRatioState.value
                    if (dur > 0L) {
                        stateDescription = "${playerTime(displayedPositionState.value)} / ${playerTime(dur)}"
                        progressBarRangeInfo = ProgressBarRangeInfo(ratio, 0f..1f)
                    }
                    if (liveCanSeek.value) {
                        setProgress { target ->
                            val dur = liveDurationMs.longValue
                            if (!liveCanSeek.value || dur <= 0L) return@setProgress false
                            currentOnSeek(
                                computeSeekPositionMs(target, dur),
                                expectedMediaId,
                                expectedMediaUri,
                                currentItemIndex,
                            )
                        }
                    } else {
                        disabled()
                    }
                }
                .testTag("player_seek")
                .pointerInput(expectedMediaId, expectedMediaUri, expectedMediaItemIndex) {
                    detectTapGestures { offset ->
                        val dur = liveDurationMs.longValue
                        if (!liveCanSeek.value || dur <= 0L || size.width <= 0) return@detectTapGestures
                        val tapRatio = computeSeekRatio(offset.x, size.width)
                        SoundoHaptics.gestureEnd(view)
                        currentOnSeek(computeSeekPositionMs(tapRatio, dur), expectedMediaId, expectedMediaUri, currentItemIndex)
                    }
                }
                .pointerInput(expectedMediaId, expectedMediaUri, expectedMediaItemIndex) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            val dur = liveDurationMs.longValue
                            if (!liveCanSeek.value || dur <= 0L || size.width <= 0) return@detectHorizontalDragGestures
                            dragMode = SeekInputMode.WAVEFORM
                            dragDurationMs = dur
                            dragWidthPx = size.width
                            dragRatio = computeSeekRatio(offset.x, size.width)
                            SoundoHaptics.tick(view)
                        },
                        onHorizontalDrag = { change, _ ->
                            if (dragMode != SeekInputMode.WAVEFORM) return@detectHorizontalDragGestures
                            if (size.width != dragWidthPx || size.width <= 0) {
                                dragMode = null
                                return@detectHorizontalDragGestures
                            }
                            change.consume()
                            dragRatio = computeSeekRatio(change.position.x, size.width)
                        },
                        onDragEnd = {
                            val dur = dragDurationMs
                            if (dragMode == SeekInputMode.WAVEFORM && liveCanSeek.value && size.width == dragWidthPx && dur > 0L) {
                                SoundoHaptics.gestureEnd(view)
                                currentOnSeek(computeSeekPositionMs(dragRatio, dur), expectedMediaId, expectedMediaUri, currentItemIndex)
                            }
                            dragMode = null
                        },
                        onDragCancel = {
                            dragMode = null
                        },
                    )
                },
        ) {
            SoundoWaveform(waveformPeaks, displayedRatioState, Modifier.fillMaxSize())
        }
    } else {
        SoundoPlayerSlider(
            displayedRatioState = displayedRatioState,
            liveDurationMs = liveDurationMs,
            liveCanSeek = liveCanSeek,
            seekLabel = seekLabel,
            onDragValue = { ratio ->
                if (!liveCanSeek.value || liveDurationMs.longValue <= 0L) return@SoundoPlayerSlider
                if (dragMode != SeekInputMode.SLIDER) {
                    dragMode = SeekInputMode.SLIDER
                    dragDurationMs = liveDurationMs.longValue
                    SoundoHaptics.tick(view)
                }
                dragRatio = ratio.coerceIn(0f, 1f)
            },
            onDragFinished = {
                if (dragMode == SeekInputMode.SLIDER && liveCanSeek.value && dragDurationMs > 0L) {
                    SoundoHaptics.gestureEnd(view)
                    currentOnSeek(
                        computeSeekPositionMs(dragRatio, dragDurationMs),
                        expectedMediaId,
                        expectedMediaUri,
                        currentItemIndex,
                    )
                }
                dragMode = null
            },
        )
    }
    SoundoPlayerTimeLabels(
        displayedPositionState = displayedPositionState,
        liveDurationMs = liveDurationMs,
    )
}

@Composable
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
private fun SoundoPlayerSlider(
    displayedRatioState: State<Float>,
    liveDurationMs: State<Long>,
    liveCanSeek: State<Boolean>,
    seekLabel: String,
    onDragValue: (Float) -> Unit,
    onDragFinished: () -> Unit,
) {
    val ratio = displayedRatioState.value
    val duration = liveDurationMs.value
    val canSeek = liveCanSeek.value
    Slider(
        value = ratio,
        enabled = canSeek,
        onValueChange = onDragValue,
        onValueChangeFinished = onDragFinished,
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
                Box(Modifier.fillMaxWidth(ratio).height(4.dp).background(SoundoColors.primary))
            }
        },
    )
}

@Composable
private fun SoundoPlayerTimeLabels(
    displayedPositionState: State<Long>,
    liveDurationMs: State<Long>,
) {
    val displayedSeconds by remember(displayedPositionState) {
        derivedStateOf { displayedPositionState.value / 1000L }
    }
    val durationSeconds by remember(liveDurationMs) {
        derivedStateOf { liveDurationMs.value / 1000L }
    }
    val formattedPosition = remember(displayedSeconds) { playerTime(displayedSeconds * 1000L) }
    val formattedDuration = remember(durationSeconds) { playerTime(durationSeconds * 1000L) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(formattedPosition, style = SoundoTypography.caption, color = SoundoColors.textSecondary)
        Text(formattedDuration, style = SoundoTypography.caption, color = SoundoColors.textSecondary)
    }
}

private enum class SeekInputMode {
    WAVEFORM,
    SLIDER,
}

internal fun computeSeekRatio(offsetX: Float, widthPx: Int): Float {
    if (widthPx <= 0 || !offsetX.isFinite()) return 0f
    return (offsetX / widthPx.toFloat()).coerceIn(0f, 1f)
}

internal fun computeSeekPositionMs(ratio: Float, durationMs: Long): Long {
    if (durationMs <= 0L || !ratio.isFinite()) return 0L
    val clamped = ratio.coerceIn(0f, 1f)
    return (clamped.toDouble() * durationMs.toDouble()).toLong().coerceIn(0L, durationMs)
}

private fun playerTime(milliseconds: Long): String {
    val seconds = milliseconds.coerceAtLeast(0L) / 1000L
    return if (seconds >= 3600L) String.format(Locale.US, "%d:%02d:%02d", seconds / 3600L, seconds / 60L % 60L, seconds % 60L)
    else String.format(Locale.US, "%d:%02d", seconds / 60L, seconds % 60L)
}
