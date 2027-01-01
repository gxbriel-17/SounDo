package com.gxbriel.soundo.ui.components

import androidx.tracing.trace

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import android.graphics.RuntimeShader
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.ImageLoader
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.crossfade
import coil3.compose.AsyncImage
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import okio.Path.Companion.toPath
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.semantics.role
import com.gxbriel.soundo.backend.AudioFormatOption
import com.gxbriel.soundo.backend.DownloadPhase
import com.gxbriel.soundo.backend.DownloadProgress
import com.gxbriel.soundo.backend.DownloadResult
import com.gxbriel.soundo.backend.DownloadTask
import com.gxbriel.soundo.backend.DownloadStatus
import com.gxbriel.soundo.backend.SoundCloudMetadata
import com.gxbriel.soundo.backend.ByeDpiEngine
import com.gxbriel.soundo.backend.AppLogger
import com.gxbriel.soundo.BuildConfig
import com.gxbriel.soundo.R
import com.gxbriel.soundo.network.CalibrationState
import com.gxbriel.soundo.ui.theme.*
import okhttp3.OkHttpClient
import java.net.InetSocketAddress
import java.net.Proxy
import kotlin.math.roundToInt
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay

// в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
// Header
// в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
@Composable
fun SoundoMarqueeText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    textAlign: TextAlign = TextAlign.Start,
    maxLines: Int = 1,
) {
    Text(
        text = text,
        style = style,
        color = color,
        textAlign = textAlign,
        maxLines = maxLines,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        // Keep the text still long enough to read, then scroll it smoothly. The
        // explicit spacing prevents the end of a title from touching its start.
        modifier = modifier.basicMarquee(
            iterations = Int.MAX_VALUE,
            animationMode = androidx.compose.foundation.MarqueeAnimationMode.Immediately,
            initialDelayMillis = 1_200,
            repeatDelayMillis = 1_800,
            spacing = androidx.compose.foundation.MarqueeSpacing(48.dp),
            velocity = 28.dp,
        ),
    )
}

@Composable
fun SoundoHeader(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    onSettingsClick: (() -> Unit)? = null,
    onQueueClick: (() -> Unit)? = null,
    queueCount: Int = 0,
    isDownloading: Boolean = false,
) {
    val view = LocalView.current
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = SoundoTypography.screenTitle,
                color = SoundoColors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = SoundoTypography.bodySmall,
                color = SoundoColors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AnimatedVisibility(
                visible = onQueueClick != null,
                enter = fadeIn() + scaleIn(initialScale = 0.75f),
                exit = fadeOut() + scaleOut(targetScale = 0.75f),
            ) {
                if (onQueueClick != null) {
                    val queueInteraction = remember { MutableInteractionSource() }
                    val queuePressed by queueInteraction.collectIsPressedAsState()
                    val queueScale by animateFloatAsState(
                        targetValue = if (queuePressed) SoundoMotion.PressScale else 1.0f,
                        animationSpec = SoundoMotion.NormalFloatSpec,
                        label = "headerQueueScale",
                    )
                    Surface(
                        modifier = Modifier
                            .size(SoundoHeight.settingsButton)
                            .scale(queueScale)
                            .testTag("queue_button"),
                        shape = RoundedCornerShape(SoundoRadius.small),
                        color = if (queuePressed) SoundoColors.primary.copy(alpha = 0.22f) else SoundoColors.primaryContainer,
                        onClick = {
                            SoundoHaptics.tap(view)
                            onQueueClick()
                        },
                        interactionSource = queueInteraction,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isDownloading) {
                                    Icons.Rounded.Downloading
                                } else {
                                    Icons.Rounded.ArrowDownward
                                },
                                contentDescription = stringResource(R.string.download_queue),
                                tint = SoundoColors.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            if (queueCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(top = 2.dp, end = 2.dp)
                                        .size(15.dp)
                                        .clip(CircleShape)
                                        .background(SoundoColors.primary),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = if (queueCount > 9) "9+" else "$queueCount",
                                        style = TextStyle(
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = SoundoColors.onPrimary,
                                            textAlign = TextAlign.Center,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (onSettingsClick != null) {
                val interactionSource = remember { MutableInteractionSource() }
                val pressed by interactionSource.collectIsPressedAsState()
                val buttonScale by animateFloatAsState(
                    targetValue = if (pressed) SoundoMotion.PressScale else 1.0f,
                    animationSpec = SoundoMotion.NormalFloatSpec,
                    label = "headerSettingsScale",
                )
                Surface(
                    modifier = Modifier
                        .size(SoundoHeight.settingsButton)
                        .scale(buttonScale)
                        .testTag("settings_button"),
                    shape = RoundedCornerShape(SoundoRadius.small),
                    color = if (pressed) SoundoColors.settingsButtonPressed else SoundoColors.settingsButtonContainer,
                    onClick = {
                        SoundoHaptics.tap(view)
                        onSettingsClick()
                    },
                    interactionSource = interactionSource,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = stringResource(R.string.settings_content_desc),
                            tint = SoundoColors.settingsButtonIcon,
                        )
                    }
                }
            }
        }
    }
}

// в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
// Segmented Control
// в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
@Composable
fun SoundoSegmentedControl(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(SoundoHeight.segmentedControl),
        shape = RoundedCornerShape(SoundoRadius.large),
        color = SoundoColors.segmentedContainer,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
        ) {
            val totalWidth = maxWidth
            val segmentWidth = totalWidth / items.size
            val animatedOffset by animateDpAsState(
                targetValue = segmentWidth * selectedIndex,
                animationSpec = SoundoMotion.DpNormalSpec,
                label = "segmentOffset",
            )
            Box(
                modifier = Modifier
                    .offset(x = animatedOffset)
                    .width(segmentWidth)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(SoundoRadius.medium))
                    .background(SoundoColors.segmentedSelectedPill),
            )
            Row(modifier = Modifier.fillMaxWidth()) {
                items.forEachIndexed { index, title ->
                    val selected = index == selectedIndex
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(SoundoRadius.medium))
                            .testTag("segment_$index")
                            .semantics { contentDescription = title }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {
                                    if (!selected) SoundoHaptics.segmentChange(view)
                                    onSelect(index)
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = title,
                            style = SoundoTypography.body.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            ),
                            color = if (selected) SoundoColors.segmentedSelectedText else SoundoColors.segmentedUnselectedText,
                        )
                    }
                }
            }
        }
    }
}

// в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
// Bottom Navigation Bar
// в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
private data class NavItemData(val title: String, val icon: ImageVector)

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SoundoBottomNavigationBar(
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    downloadLabel: String = stringResource(R.string.home_tab),
    libraryLabel: String = stringResource(R.string.library),
) {
    val view = LocalView.current
    val items = remember(downloadLabel, libraryLabel) {
        listOf(
            NavItemData(downloadLabel, Icons.Rounded.Home),
            NavItemData(libraryLabel, Icons.Rounded.LibraryMusic),
        )
    }
    val outerPillShape = remember { RoundedCornerShape(SoundoRadius.pill) }
    val innerPillShape = remember { RoundedCornerShape(26.dp) }
    val pillColor = SoundoColors.bottomNavSelectedPill
    val animProgress = animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 480f, visibilityThreshold = 0.002f),
        label = "bottomNavProgress",
    )
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(SoundoHeight.bottomBar)
            .semantics { testTagsAsResourceId = true },
        shape = outerPillShape,
        color = SoundoColors.bottomNavContainer.copy(alpha = 0.88f),
        border = BorderStroke(1.dp, SoundoColors.outlineSubtle.copy(alpha = 0.45f)),
        shadowElevation = 12.dp,
        tonalElevation = 10.dp,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(5.dp)
                .drawWithCache {
                    val segmentWidth = size.width / items.size
                    val radiusPx = size.height * 0.5f
                    val corner = CornerRadius(radiusPx, radiusPx)
                    val pillSize = Size(segmentWidth, size.height)
                    onDrawBehind {
                        drawRoundRect(
                            color = pillColor,
                            topLeft = Offset(animProgress.value * segmentWidth, 0f),
                            size = pillSize,
                            cornerRadius = corner,
                        )
                    }
                },
        ) {
            Row(modifier = Modifier.fillMaxSize()) {
                items.forEachIndexed { index, item ->
                    val isSelected = index == selectedIndex
                    val iconScale = animateFloatAsState(
                        targetValue = if (isSelected) 1.06f else 1.0f,
                        animationSpec = SoundoMotion.NormalFloatSpec,
                        label = "bottomNavIconScale$index",
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(innerPillShape)
                            .testTag("nav_tab_$index")
                            .semantics { contentDescription = item.title }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {
                                    if (!isSelected) SoundoHaptics.segmentChange(view)
                                    onSelect(index)
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = null,
                                tint = if (isSelected) SoundoColors.primary else SoundoColors.textSecondary,
                                modifier = Modifier
                                    .size(22.dp)
                                    .graphicsLayer {
                                        val s = iconScale.value
                                        scaleX = s
                                        scaleY = s
                                    },
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = item.title,
                                style = SoundoTypography.meta.copy(
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                ),
                                color = if (isSelected) SoundoColors.primary else SoundoColors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

// в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
// Custom TextField
// в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
@Composable
fun SoundoTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholderText: String,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    onClear: (() -> Unit)? = null,
    onPaste: (() -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = true,
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focusRequester = remember { FocusRequester() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    val borderColor by animateColorAsState(
        targetValue = if (isFocused) SoundoColors.inputFocusedBorder else SoundoColors.outline,
        animationSpec = SoundoMotion.ColorNormalSpec,
        label = "fieldBorderColor",
    )
    val iconColor by animateColorAsState(
        targetValue = if (isFocused) SoundoColors.inputFocusedBorder else SoundoColors.inputIconInactive,
        animationSpec = SoundoMotion.ColorNormalSpec,
        label = "fieldIconColor",
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = SoundoHeight.textField)
            .border(
                width = 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(SoundoRadius.pill),
            )
            .semantics { contentDescription = placeholderText }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                onClick = { focusRequester.requestFocus() }
            ),
        shape = RoundedCornerShape(SoundoRadius.pill),
        color = SoundoColors.inputBackground,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SoundoSpacing.l),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = iconColor,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(SoundoSpacing.m))
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = SoundoSpacing.m),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholderText,
                        style = SoundoTypography.body,
                        color = SoundoColors.inputPlaceholder,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = { if (enabled) onValueChange(it) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .testTag("soundo_input_field")
                        .semantics(mergeDescendants = true) {
                            contentDescription = placeholderText
                        },
                    textStyle = SoundoTypography.body.copy(color = SoundoColors.inputText),
                    cursorBrush = SolidColor(SoundoColors.primary),
                    keyboardOptions = keyboardOptions,
                    keyboardActions = keyboardActions,
                    singleLine = true,
                    enabled = enabled,
                    interactionSource = interactionSource,
                )
            }
            if (enabled && value.isEmpty() && onPaste != null) {
                Surface(
                    onClick = onPaste,
                    shape = RoundedCornerShape(SoundoRadius.small),
                    color = SoundoColors.surfaceElevated,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = SoundoSpacing.s, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.paste),
                            style = SoundoTypography.caption.copy(fontWeight = FontWeight.Bold),
                            color = SoundoColors.primary,
                        )
                    }
                }
            } else if (enabled && value.isNotEmpty() && onClear != null) {
                IconButton(
                    onClick = onClear,
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.clear_content_desc),
                        tint = SoundoColors.inputIconInactive,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

// в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
// Primary CTA Button
// в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
@Composable
fun SoundoPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    icon: ImageVector? = null,
) {
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val buttonScale by animateFloatAsState(
        targetValue = if (pressed && enabled && !loading) SoundoMotion.PressScale else 1.0f,
        animationSpec = SoundoMotion.FastFloatSpec,
        label = "primaryButtonScale",
    )
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = SoundoHeight.primaryButton)
            .scale(buttonScale)
            .testTag("btn_${text.lowercase().replace(" ", "_")}")
            .semantics { contentDescription = text },
        shape = RoundedCornerShape(SoundoRadius.medium),
        color = if (enabled) SoundoColors.primary else SoundoColors.surfaceElevated,
        onClick = {
            if (enabled && !loading) {
                SoundoHaptics.tap(view)
                onClick()
            }
        },
        enabled = enabled && !loading,
        interactionSource = interactionSource,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SoundoSpacing.xl, vertical = SoundoSpacing.m),
            contentAlignment = Alignment.Center,
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(24.dp),
                    color = SoundoColors.onPrimary,
                    strokeWidth = 2.5.dp,
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (icon != null) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (enabled) SoundoColors.onPrimary else SoundoColors.textDisabled,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(SoundoSpacing.s))
                    }
                    Text(
                        text = text,
                        style = SoundoTypography.body.copy(fontWeight = FontWeight.Bold),
                        color = if (enabled) SoundoColors.onPrimary else SoundoColors.textDisabled,
                    )
                }
            }
        }
    }
}

// в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
// Secondary Button
// в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
@Composable
fun SoundoSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    iconTint: Color? = null,
    textColor: Color? = null,
) {
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val buttonScale by animateFloatAsState(
        targetValue = if (pressed && enabled) SoundoMotion.PressScale else 1.0f,
        animationSpec = SoundoMotion.FastFloatSpec,
        label = "secondaryButtonScale",
    )
    Surface(
        modifier = modifier
            .heightIn(min = 44.dp)
            .scale(buttonScale),
        shape = RoundedCornerShape(SoundoRadius.medium),
        color = if (enabled) SoundoColors.surfaceElevated else SoundoColors.surfaceElevated.copy(alpha = 0.5f),
        onClick = {
            if (enabled) {
                SoundoHaptics.tap(view)
                onClick()
            }
        },
        enabled = enabled,
        interactionSource = interactionSource,
    ) {
        Box(
            modifier = Modifier.padding(horizontal = SoundoSpacing.l, vertical = SoundoSpacing.m),
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint ?: SoundoColors.textPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(SoundoSpacing.s))
                }
                Text(
                    text = text,
                    style = SoundoTypography.body.copy(fontWeight = FontWeight.SemiBold),
                    color = textColor ?: SoundoColors.textPrimary,
                )
            }
        }
    }
}

// в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
// Action Card (Search / Link mode)
// в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
@Composable
fun SoundoActionCard(
    title: String,
    subtitle: String,
    inputValue: String,
    onInputChange: (String) -> Unit,
    inputPlaceholder: String,
    inputLeadingIcon: ImageVector,
    onClear: () -> Unit,
    onPaste: (() -> Unit)? = null,
    onPrimaryAction: (() -> Unit)? = null,
    primaryActionText: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(SoundoRadius.large),
        color = SoundoColors.surface.copy(alpha = if (isDarkTheme()) 0.78f else 0.84f),
        border = BorderStroke(1.dp, SoundoColors.outlineSubtle.copy(alpha = 0.45f)),
        tonalElevation = 2.dp,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = SoundoSpacing.xl, vertical = SoundoSpacing.xxl),
            verticalArrangement = Arrangement.spacedBy(SoundoSpacing.m),
        ) {
            Text(
                text = title,
                style = SoundoTypography.sectionTitle,
                color = SoundoColors.textPrimary,
            )
            Text(
                text = subtitle,
                style = SoundoTypography.bodySmall,
                color = SoundoColors.textSecondary,
            )
            Spacer(Modifier.height(SoundoSpacing.xs))
            SoundoTextField(
                value = inputValue,
                onValueChange = onInputChange,
                placeholderText = inputPlaceholder,
                leadingIcon = inputLeadingIcon,
                onClear = onClear,
                onPaste = onPaste,
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                enabled = enabled,
            )
            if (onPrimaryAction != null && !primaryActionText.isNullOrBlank()) {
                Spacer(Modifier.height(SoundoSpacing.s))
                SoundoPrimaryButton(
                    text = primaryActionText,
                    onClick = onPrimaryAction,
                    icon = Icons.Rounded.Search,
                    enabled = enabled && inputValue.isNotBlank(),
                    loading = loading,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

// в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
// Network Tip Banner
// в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
@Composable
fun SoundoNetworkTipBanner(
    calibrationState: CalibrationState,
    onConfigureClick: () -> Unit,
    onDetailsClick: () -> Unit,
    onDismissClick: () -> Unit,
    onCancelClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    var expanded by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    if (!calibrationState.isRunning && !calibrationState.isComplete &&
        calibrationState.error == null && !calibrationState.isCancelled) {
        Surface(
            modifier = modifier.fillMaxWidth().testTag("network_tip_banner"),
            shape = RoundedCornerShape(SoundoRadius.medium),
            color = SoundoColors.surface,
            border = BorderStroke(1.dp, SoundoColors.outlineSubtle),
        ) {
            Column(Modifier.padding(horizontal = SoundoSpacing.m, vertical = SoundoSpacing.xs)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Bolt, null, tint = SoundoColors.primary, modifier = Modifier.size(20.dp))
                    Text(stringResource(R.string.network_tip_title),
                        modifier = Modifier.weight(1f).clickable { expanded = !expanded }.padding(horizontal = SoundoSpacing.s),
                        color = SoundoColors.textPrimary, style = SoundoTypography.bodySmall, maxLines = 2)
                    TextButton(onClick = onConfigureClick) {
                        Text(stringResource(R.string.network_tip_action), color = SoundoColors.primary)
                    }
                    IconButton(onClick = onDismissClick) {
                        Icon(Icons.Rounded.Close, stringResource(R.string.close), tint = SoundoColors.textSecondary)
                    }
                }
                if (expanded) Text(stringResource(R.string.network_tip_subtitle),
                    style = SoundoTypography.bodySmall, color = SoundoColors.textSecondary)
            }
        }
        return
    }
    Surface(
        modifier = modifier.fillMaxWidth().testTag("network_tip_banner"),
        shape = RoundedCornerShape(SoundoRadius.medium),
        color = SoundoColors.surface,
        border = BorderStroke(1.dp, SoundoColors.primary.copy(alpha = 0.35f)),
        tonalElevation = 1.dp,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = SoundoSpacing.l, vertical = SoundoSpacing.m),
            verticalArrangement = Arrangement.spacedBy(SoundoSpacing.s),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.s),
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(SoundoColors.primary.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (calibrationState.isComplete) Icons.Rounded.Check else Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = SoundoColors.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Text(
                        text = stringResource(
                            when {
                                calibrationState.isRunning -> R.string.network_tip_running_title
                                calibrationState.isComplete -> R.string.network_tip_complete_title
                                calibrationState.error != null -> R.string.network_tip_error_title
                                else -> R.string.network_tip_title
                            },
                        ),
                        style = SoundoTypography.body.copy(fontWeight = FontWeight.Bold),
                        color = SoundoColors.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!calibrationState.isRunning) {
                    IconButton(
                        onClick = {
                            SoundoHaptics.tap(view)
                            onDismissClick()
                        },
                        modifier = Modifier.size(28.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.close),
                            tint = SoundoColors.textSecondary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
            Text(
                text = when {
                    calibrationState.isRunning -> {
                        if (calibrationState.currentStrategyName.isNotBlank()) {
                            stringResource(R.string.network_check_mode, calibrationState.currentStrategyName)
                        } else {
                            stringResource(R.string.network_tip_running_subtitle)
                        }
                    }
                    calibrationState.isComplete -> {
                        if (calibrationState.topStrategyName.isNotBlank()) {
                            stringResource(R.string.network_applied_mode, calibrationState.topStrategyName)
                        } else {
                            stringResource(R.string.network_tip_applied)
                        }
                    }
                    calibrationState.isCancelled -> stringResource(R.string.network_cancelled)
                    calibrationState.error != null -> calibrationState.error
                    else -> stringResource(R.string.network_tip_subtitle)
                },
                style = SoundoTypography.bodySmall,
                color = SoundoColors.textSecondary,
            )
            if (calibrationState.isRunning || calibrationState.isComplete) {
                val animatedProgress by animateFloatAsState(
                    targetValue = if (calibrationState.isComplete) 1f else (calibrationState.percent / 100f).coerceIn(0f, 1f),
                    animationSpec = tween(durationMillis = 300, easing = LinearEasing),
                    label = "calibration_progress",
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = when {
                            calibrationState.isComplete -> stringResource(R.string.network_tip_applied_short)
                            calibrationState.checked > 0 && calibrationState.total > 0 ->
                                "${calibrationState.stageText.ifBlank { stringResource(R.string.network_check_routes) }} (${calibrationState.checked}/${calibrationState.total})"
                            calibrationState.stageText.isNotBlank() -> calibrationState.stageText
                            else -> stringResource(R.string.network_calibrating)
                        },
                        modifier = Modifier.weight(1f, fill = false),
                        style = SoundoTypography.caption,
                        color = if (calibrationState.isComplete) SoundoColors.primary else SoundoColors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (calibrationState.isComplete) "100%" else "${calibrationState.percent}%",
                        style = SoundoTypography.bodySmall.copy(fontWeight = FontWeight.Bold),
                        color = SoundoColors.primary,
                    )
                }
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .testTag("network_tip_progress"),
                    color = SoundoColors.primary,
                    trackColor = SoundoColors.surfaceElevated,
                )
                if (calibrationState.isRunning && calibrationState.topStrategyName.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = SoundoColors.primary,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = stringResource(R.string.network_stable_mode, calibrationState.topStrategyName),
                            style = SoundoTypography.caption.copy(fontWeight = FontWeight.Medium),
                            color = SoundoColors.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Spacer(Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (calibrationState.isRunning) {
                    if (onCancelClick != null) {
                        TextButton(
                            onClick = {
                                SoundoHaptics.tap(view)
                                onCancelClick()
                            },
                            contentPadding = PaddingValues(horizontal = SoundoSpacing.s),
                        ) {
                            Text(
                                text = stringResource(R.string.cancel),
                                style = SoundoTypography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = SoundoColors.textSecondary,
                            )
                        }
                        Spacer(Modifier.width(SoundoSpacing.xs))
                    }
                    SoundoSecondaryButton(
                        text = stringResource(R.string.network_tip_details),
                        onClick = onDetailsClick,
                        icon = Icons.Rounded.NetworkCheck,
                        iconTint = SoundoColors.primary,
                        textColor = SoundoColors.primary,
                    )
                } else if (calibrationState.isComplete) {
                    SoundoSecondaryButton(
                        text = stringResource(R.string.close),
                        onClick = onDismissClick,
                        icon = Icons.Rounded.Check,
                        iconTint = SoundoColors.primary,
                        textColor = SoundoColors.primary,
                    )
                } else if (calibrationState.error != null || calibrationState.isCancelled) {
                    SoundoSecondaryButton(
                        text = stringResource(R.string.retry),
                        onClick = onConfigureClick,
                        icon = Icons.Rounded.Refresh,
                        iconTint = SoundoColors.primary,
                        textColor = SoundoColors.primary,
                    )
                } else {
                    SoundoSecondaryButton(
                        text = stringResource(R.string.network_tip_action),
                        onClick = onConfigureClick,
                        icon = Icons.Rounded.Speed,
                        iconTint = SoundoColors.primary,
                        textColor = SoundoColors.primary,
                    )
                }
            }
        }
    }
}


// в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
// Shimmer / Skeleton resolving card
// в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
@Composable
fun SoundoResolvingCard(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(SoundoRadius.medium),
        color = SoundoColors.surface,
    ) {
        Column(
            modifier = Modifier.padding(SoundoSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(SoundoSpacing.m),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(40.dp),
                color = SoundoColors.primary,
                strokeWidth = 3.dp,
            )
            Text(
                text = stringResource(R.string.metadata_loading),
                style = SoundoTypography.bodySmall,
                color = SoundoColors.textSecondary,
            )
        }
    }
}

// в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
// Format Option Row
// в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
@Composable
fun SoundoFormatRow(
    format: AudioFormatOption,
    selected: Boolean,
    onClick: () -> Unit,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val borderColor by animateColorAsState(
        targetValue = if (selected) SoundoColors.selectedFormatBorder else SoundoColors.outlineSubtle,
        animationSpec = SoundoMotion.ColorNormalSpec,
        label = "formatBorder",
    )
    val bgColor by animateColorAsState(
        targetValue = if (selected) SoundoColors.selectedFormatBackground else Color.Transparent,
        animationSpec = SoundoMotion.ColorNormalSpec,
        label = "formatBg",
    )
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(SoundoRadius.small),
            ),
        shape = RoundedCornerShape(SoundoRadius.small),
        color = SoundoColors.surface,
        onClick = {
            SoundoHaptics.tap(view)
            onClick()
        },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(bgColor)
                .padding(horizontal = SoundoSpacing.l, vertical = if (compact) SoundoSpacing.s else SoundoSpacing.m),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = formatLabel(format),
                    style = SoundoTypography.cardTitle,
                    color = SoundoColors.textPrimary,
                )
                if (!compact) {
                    Text(
                        text = formatSubLabel(format),
                        style = SoundoTypography.bodySmall,
                        color = SoundoColors.textSecondary,
                    )
                }
            }
            if (selected) {
                Spacer(Modifier.width(SoundoSpacing.m))
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(SoundoColors.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = SoundoColors.onPrimary,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun formatLabel(fmt: AudioFormatOption): String {
    val ext = fmt.ext.uppercase()
    val kbps = fmt.bitrate?.div(1000)?.toInt()
    return if (kbps != null && kbps > 0) stringResource(R.string.bitrate_kbps, ext, kbps) else ext
}

@Composable
private fun formatSubLabel(fmt: AudioFormatOption): String {
    return when {
        fmt.label.contains("best", ignoreCase = true) || fmt.label.contains("Лучш", ignoreCase = true) -> stringResource(R.string.best_quality_passthrough)
        fmt.label.contains("opus", ignoreCase = true) -> stringResource(R.string.efficient_encoding)
        else -> fmt.label.ifBlank { stringResource(R.string.standard_quality) }
    }
}

// в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
// Track Result Card  (artwork + metadata + format selector + CTA)
// в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
@Composable
fun SoundoTrackResultCard(
    metadata: SoundCloudMetadata,
    formats: List<AudioFormatOption>,
    selectedFormatIndex: Int,
    onFormatSelect: (Int) -> Unit,
    isDownloading: Boolean,
    downloadProgress: DownloadProgress,
    downloadedResult: DownloadResult?,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onOpen: (Uri) -> Unit = {},
    onShare: (Uri) -> Unit = {},
    onPlay: (() -> Unit)? = null,
    onToggleFavorite: (() -> Unit)? = null,
    isFavorite: Boolean = false,
    onDismiss: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val artworkImageLoader = rememberSoundoArtworkImageLoader(metadata.thumbnailUrl)
    val context = LocalContext.current
    val artworkSizePx = with(LocalDensity.current) { 200.dp.roundToPx() }
    val artworkRequest = remember(metadata.thumbnailUrl, artworkSizePx) {
        stableSoundoArtworkRequest(
            context = context,
            url = metadata.thumbnailUrl,
            contextName = "search_result",
            targetSizePx = artworkSizePx,
        )
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(SoundoRadius.medium),
        color = SoundoColors.surface,
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            if (onDismiss != null) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(SoundoSpacing.xs)
                        .size(36.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.close),
                        tint = SoundoColors.textSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Column(
                modifier = Modifier.padding(SoundoSpacing.xl),
                verticalArrangement = Arrangement.spacedBy(SoundoSpacing.l),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // в”Ђв”Ђ Artwork в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
                val artworkSize = 200.dp
                Box(
                    modifier = Modifier
                        .size(artworkSize)
                        .clip(RoundedCornerShape(SoundoRadius.artwork))
                        .background(SoundoColors.surfaceElevated),
                    contentAlignment = Alignment.Center,
                ) {
                    if (artworkRequest != null) {
                        AsyncImage(
                            model = artworkRequest,
                            imageLoader = artworkImageLoader,
                            contentDescription = stringResource(R.string.cover),
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = SoundoColors.primary,
                            modifier = Modifier.size(64.dp),
                        )
                    }
                }

                // в”Ђв”Ђ Title / Artist / Duration в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = metadata.title,
                        style = SoundoTypography.sectionTitle,
                        color = SoundoColors.textPrimary,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = metadata.artist ?: stringResource(R.string.unknown_artist),
                        style = SoundoTypography.body,
                        color = SoundoColors.textSecondary,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (metadata.durationSeconds > 0) {
                        Text(
                            text = formatDuration(metadata.durationSeconds.toLong()),
                            style = SoundoTypography.caption,
                            color = SoundoColors.textMuted,
                        )
                    }
                }

                // в”Ђв”Ђ CTA Area (download / progress / success) в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
                AnimatedContent(
                    targetState = when {
                        downloadedResult != null -> "success"
                        isDownloading -> "downloading"
                        else -> "idle"
                    },
                    transitionSpec = {
                        (fadeIn(tween(200)) + slideInVertically { it / 4 }) togetherWith fadeOut(tween(150))
                    },
                    label = "ctaState",
                    modifier = Modifier.fillMaxWidth(),
                ) { state ->
                    when (state) {
                        "success" -> {
                            val result = downloadedResult ?: return@AnimatedContent
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(SoundoSpacing.s),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(SoundoColors.successContainer),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = SoundoColors.success,
                                        modifier = Modifier.size(28.dp),
                                    )
                                }
                                Text(
                                    text = stringResource(R.string.downloaded),
                                    style = SoundoTypography.cardTitle,
                                    color = SoundoColors.success,
                                )
                                Text(
                                    text = result.displayName,
                                    style = SoundoTypography.bodySmall,
                                    color = SoundoColors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.m),
                                ) {
                                    SoundoSecondaryButton(
                                        text = stringResource(R.string.play),
                                        onClick = { onPlay?.invoke() ?: onOpen(result.uri) },
                                        modifier = Modifier.weight(1f),
                                        icon = Icons.Rounded.PlayArrow,
                                    )
                                    SoundoSecondaryButton(
                                        text = if (isFavorite) stringResource(R.string.in_favorites) else stringResource(R.string.add_to_favorites),
                                        onClick = { onToggleFavorite?.invoke() },
                                        modifier = Modifier.weight(1f),
                                        icon = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                        iconTint = if (isFavorite) Color(0xFFFF4081) else null,
                                        textColor = if (isFavorite) Color(0xFFFF4081) else null,
                                    )
                                }
                            }
                        }
                        "downloading" -> {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(SoundoSpacing.s),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    val pct = downloadProgress.percent
                                    Text(
                                        text = if (pct != null) "${pct.toInt()}%" else "\u2026",
                                        style = SoundoTypography.sectionTitle,
                                        color = SoundoColors.textPrimary,
                                    )
                                    TextButton(onClick = onCancel) {
                                        Text(
                                            text = stringResource(R.string.cancel),
                                            style = SoundoTypography.body,
                                            color = SoundoColors.textSecondary,
                                        )
                                    }
                                }
                                LinearProgressIndicator(
                                    progress = { (downloadProgress.percent?.div(100f)) ?: 0f },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(4.dp)),
                                    color = SoundoColors.primary,
                                    trackColor = SoundoColors.surfaceElevated,
                                )
                                Text(
                                    text = localizedDownloadProgressText(downloadProgress),
                                    style = SoundoTypography.bodySmall,
                                    color = SoundoColors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val transferDetails = buildList {
                                    downloadProgress.speedBytesPerSec
                                        ?.takeIf { it > 0L }
                                        ?.let { add(stringResource(R.string.transfer_speed, formatBytes(it))) }
                                    downloadProgress.etaSeconds
                                        ?.takeIf { it >= 0L }
                                        ?.let { add(stringResource(R.string.transfer_remaining, formatEta(it))) }
                                }.joinToString("  \u2022  ")
                                if (transferDetails.isNotBlank()) {
                                    Text(
                                        text = transferDetails,
                                        style = SoundoTypography.bodySmall,
                                        color = SoundoColors.textMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        else -> {
                            SoundoPrimaryButton(
                                text = stringResource(R.string.download),
                                onClick = onDownload,
                                icon = Icons.Rounded.Download,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                // в”Ђв”Ђ Format Selector (only if not downloaded) в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
                if (downloadedResult == null && !isDownloading && formats.isNotEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(SoundoSpacing.s),
                    ) {
                        Text(
                            text = stringResource(R.string.formats_title),
                            style = SoundoTypography.caption.copy(fontWeight = FontWeight.SemiBold),
                            color = SoundoColors.textSecondary,
                        )
                        formats.take(4).forEachIndexed { idx, fmt ->
                            SoundoFormatRow(
                                format = fmt,
                                selected = idx == selectedFormatIndex,
                                onClick = { onFormatSelect(idx) },
                                compact = formats.size == 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

// в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
// Compact Background Download Banner (shown above search results when minimized)
// в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
@Composable
fun SoundoBackgroundDownloadBanner(
    tasks: List<DownloadTask>,
    progress: DownloadProgress,
    onExpand: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val completed = tasks.count { it.status == DownloadStatus.COMPLETED }
    val skipped = tasks.count { it.status == DownloadStatus.SKIPPED || it.status == DownloadStatus.SKIPPED_EXISTS }
    val done = completed + skipped
    val total = tasks.size.coerceAtLeast(1)
    val percent = ((done.toFloat() / total.toFloat()) * 100).toInt().coerceIn(0, 100)

    val currentTask = tasks.firstOrNull { progress.trackId != null && it.id == progress.trackId }
        ?: tasks.firstOrNull { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.RESOLVING || it.status == DownloadStatus.PREPARING }

    val currentTitle = currentTask?.title?.takeIf { it.isNotBlank() } ?: stringResource(R.string.playlist_downloading)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onExpand),
        shape = RoundedCornerShape(SoundoRadius.medium),
        color = SoundoColors.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, SoundoColors.primary.copy(alpha = 0.35f)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = SoundoSpacing.m, vertical = SoundoSpacing.s),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.s),
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(SoundoRadius.small))
                        .background(SoundoColors.primary.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null,
                        tint = SoundoColors.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = currentTitle,
                        style = SoundoTypography.body.copy(fontWeight = FontWeight.SemiBold),
                        color = SoundoColors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.download_queue_progress, done, total, percent),
                        style = SoundoTypography.caption,
                        color = SoundoColors.textSecondary,
                    )
                }
                TextButton(
                    onClick = onExpand,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(stringResource(R.string.expand), style = SoundoTypography.caption.copy(fontWeight = FontWeight.Bold), color = SoundoColors.primary)
                }
                IconButton(
                    onClick = onCancel,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.cancel_download),
                        tint = SoundoColors.textMuted,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            LinearProgressIndicator(
                progress = { (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp)),
                color = SoundoColors.primary,
                trackColor = SoundoColors.surfaceElevated,
            )
        }
    }
}

@Composable
fun rememberSoundoArtworkImageLoader(thumbnailUrl: String? = null): ImageLoader {
    val context = LocalContext.current
    return remember {
        SoundoArtworkImageLoaders.get(context)
    }
}

object SoundoArtworkImageLoaders {
    private var instance: ImageLoader? = null
    private val lock = Any()

    private val artworkClient: okhttp3.OkHttpClient by lazy {
        com.gxbriel.soundo.network.SoundoNetworkDispatcher.sharedOkHttpClient.newBuilder()
            .addInterceptor { chain ->
                val request = chain.request()
                val response = chain.proceed(request)
                val path = request.url.encodedPath
                if (response.code == 404 &&
                    request.url.host.endsWith("muzofond.fm", ignoreCase = true) &&
                    path.contains("_large.", ignoreCase = true)
                ) {
                    val fallbackUrl = request.url.newBuilder()
                        .encodedPath(path.replace(Regex("""_large(?=\.)""", RegexOption.IGNORE_CASE), "_small"))
                        .build()
                    response.close()
                    chain.proceed(request.newBuilder().url(fallbackUrl).build())
                } else {
                    response
                }
            }
            .build()
    }

    fun get(context: android.content.Context, endpointHost: String? = null, endpointPort: Int? = null): ImageLoader {
        return synchronized(lock) {
            instance ?: ImageLoader.Builder(context.applicationContext)
                .memoryCache {
                    coil3.memory.MemoryCache.Builder()
                        .maxSizePercent(context.applicationContext, 0.25)
                        .strongReferencesEnabled(true)
                        .build()
                }
                .diskCache {
                    coil3.disk.DiskCache.Builder()
                        .directory(context.applicationContext.cacheDir.resolve("soundo_artwork_cache").absolutePath.toPath())
                        .maxSizeBytes(64L * 1024L * 1024L)
                        .build()
                }
                .components {
                    add(
                        OkHttpNetworkFetcherFactory(
                            callFactory = { artworkClient },
                        ),
                    )
                }
                .build().also { instance = it }
        }
    }
}

fun soundoArtworkRequest(
    context: android.content.Context,
    url: String?,
    contextName: String,
): ImageRequest? {
    if (url.isNullOrBlank()) return null
    return ImageRequest.Builder(context)
        .data(url)
        .crossfade(false)
        .memoryCacheKey("artwork_$url")
        .diskCacheKey(ArtworkCacheKeys.disk(url))
        .build()
}


fun stableSoundoArtworkRequest(
    context: android.content.Context,
    url: String?,
    contextName: String = "artwork",
    targetSizePx: Int = 48,
    crossfadeDurationMs: Int = 0,
    onBuild: () -> Unit = {},
): ImageRequest? {
    if (url.isNullOrBlank()) return null
    onBuild()
    val builder = ImageRequest.Builder(context)
        .data(url)
        .size(targetSizePx, targetSizePx)
        .memoryCacheKey(ArtworkCacheKeys.sized(url, targetSizePx))
        .diskCacheKey(ArtworkCacheKeys.disk(url))
    if (crossfadeDurationMs > 0) {
        builder.crossfade(crossfadeDurationMs)
    } else {
        builder.crossfade(false)
    }
    return builder.build()
}
@Composable
fun SoundoEmptyRecentHint(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(SoundoRadius.medium),
        color = SoundoColors.surface,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SoundoSpacing.l, vertical = SoundoSpacing.l),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.m),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(SoundoColors.surfaceElevated),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.LibraryMusic,
                    contentDescription = null,
                    tint = SoundoColors.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.library_empty_tracks_title),
                    style = SoundoTypography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = SoundoColors.textPrimary,
                )
                Text(
                    text = stringResource(R.string.library_empty_tracks_subtitle),
                    style = SoundoTypography.meta,
                    color = SoundoColors.textSecondary,
                )
            }
        }
    }
}

// в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
// Track row for Files / Recent
// в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun SoundoTrackRow(
    title: String,
    artist: String,
    metaLine: String,
    thumbnailUrl: String?,
    modifier: Modifier = Modifier,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    onArtworkStart: ((String?) -> Unit)? = null,
    onArtworkComplete: ((String?, Int?, Int?, Boolean) -> Unit)? = null,
    onClick: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
    trailingContent: @Composable (() -> Unit)? = null,
) {
    val view = LocalView.current
    val clickModifier = remember(onClick, onLongClick) {
        if (onLongClick != null) {
            Modifier.combinedClickable(
                onClick = {
                    SoundoHaptics.tap(view)
                    onClick()
                },
                onLongClick = {
                    SoundoHaptics.longPress(view)
                    onLongClick()
                },
            )
        } else {
            Modifier.clickable(
                onClick = {
                    SoundoHaptics.tap(view)
                    onClick()
                },
            )
        }
    }
    val shape = remember { RoundedCornerShape(SoundoRadius.small) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (isSelected) SoundoColors.selectedFormatBackground else SoundoColors.surface)
            .then(if (isSelected) Modifier.border(1.5.dp, SoundoColors.selectedFormatBorder, shape) else Modifier)
            .then(clickModifier)
            .padding(horizontal = SoundoSpacing.l, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.m),
    ) {
        if (isSelectionMode) {
            Icon(
                imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = if (isSelected) stringResource(R.string.selection_selected) else stringResource(R.string.selection_not_selected),
                tint = if (isSelected) SoundoColors.primary else SoundoColors.textMuted,
                modifier = Modifier.size(24.dp),
            )
        }
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(shape)
                .background(SoundoColors.surfaceElevated),
            contentAlignment = Alignment.Center,
        ) {
            if (!thumbnailUrl.isNullOrBlank()) {
                val context = LocalContext.current
                val artworkSizePx = with(LocalDensity.current) { 48.dp.roundToPx() }
                val artworkRequest = remember(thumbnailUrl, artworkSizePx) {
                    stableSoundoArtworkRequest(
                        context = context,
                        url = thumbnailUrl,
                        contextName = "soundo_track_row",
                        targetSizePx = artworkSizePx,
                    )
                }
                if (artworkRequest != null) {
                    AsyncImage(
                        model = artworkRequest,
                        imageLoader = remember { SoundoArtworkImageLoaders.get(context) },
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = SoundoColors.primary,
                        modifier = Modifier.size(24.dp),
                    )
                }
            } else {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = SoundoColors.primary,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = SoundoTypography.cardTitle,
                color = SoundoColors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val subtitleText = remember(artist, metaLine) {
                when {
                    artist.isNotBlank() && metaLine.isNotBlank() -> "$artist \u2022 $metaLine"
                    artist.isNotBlank() -> artist
                    else -> metaLine
                }
            }
            Text(
                text = subtitleText,
                style = SoundoTypography.bodySmall,
                color = SoundoColors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (trailingContent != null) {
            trailingContent()
        }
    }
}

object LibraryJankCounters {
    // Release builds never allocate diagnostic counters or retain row/image identifiers.
    private val store = if (BuildConfig.LIBRARY_DIAGNOSTICS_ALLOWED) LibraryJankCounterStore() else null

    fun setEnabled(value: Boolean) { store?.setEnabled(value) }
    fun reset(reason: String) { store?.reset(reason) }
    fun onSoundoAppComposed() { store?.onSoundoAppComposed() }
    fun onLibraryComposed() { store?.onLibraryComposed() }
    fun onTrackRowComposed(rowKey: String) { store?.onTrackRowComposed(rowKey) }
    fun onArtworkRequestCreated(url: String?) { store?.onArtworkRequestCreated(url) }
    fun onAsyncImageLoading(url: String?) { store?.onAsyncImageLoading(url) }
    fun onAsyncImageSuccess(url: String?) { store?.onAsyncImageSuccess(url) }
    fun onAsyncImageError(url: String?) { store?.onAsyncImageError(url) }
    fun snapshot(label: String) { store?.snapshot(label) }
}

private class LibraryJankCounterStore {
    @Volatile private var enabled = false

    fun setEnabled(value: Boolean) {
        enabled = BuildConfig.LIBRARY_DIAGNOSTICS_ALLOWED && value
        if (!enabled) {
            rowCounts.clear()
            requestCounts.clear()
        }
    }

    private fun countKey(counts: ConcurrentHashMap<String, AtomicInteger>, key: String): Int {
        if (counts.size >= 256 && !counts.containsKey(key)) return 0
        return counts.getOrPut(key) { AtomicInteger(0) }.incrementAndGet()
    }

    private val appCompositions = AtomicInteger(0)
    private val libraryCompositions = AtomicInteger(0)
    private val trackRowCompositions = AtomicInteger(0)
    private val asyncImageRequestBuilds = AtomicInteger(0)
    private val asyncImageLoadingStarts = AtomicInteger(0)
    private val asyncImageSuccesses = AtomicInteger(0)
    private val asyncImageErrors = AtomicInteger(0)
    private val rowCounts = ConcurrentHashMap<String, AtomicInteger>()
    private val requestCounts = ConcurrentHashMap<String, AtomicInteger>()

    fun reset(reason: String) {
        appCompositions.set(0)
        libraryCompositions.set(0)
        trackRowCompositions.set(0)
        asyncImageRequestBuilds.set(0)
        asyncImageLoadingStarts.set(0)
        asyncImageSuccesses.set(0)
        asyncImageErrors.set(0)
        rowCounts.clear()
        requestCounts.clear()
        if (BuildConfig.LIBRARY_DIAGNOSTICS_ALLOWED) {
            AppLogger.i("UI", "LIBRARY_JANK_COUNTERS_RESET reason=$reason")
        }
    }

    fun onSoundoAppComposed() {
        if (!enabled) return
        val total = appCompositions.incrementAndGet()
        if (BuildConfig.DEBUG && (total <= 3 || total % 25 == 0)) {
            AppLogger.i("UI", "RECOMPOSITION_COUNT scope=SoundoApp total=$total")
        }
    }

    fun onLibraryComposed() {
        if (!enabled) return
        val total = libraryCompositions.incrementAndGet()
        if (BuildConfig.DEBUG && (total <= 3 || total % 25 == 0)) {
            AppLogger.i("UI", "RECOMPOSITION_COUNT scope=LibraryScreen total=$total")
        }
    }

    fun onTrackRowComposed(rowKey: String) {
        if (!enabled) return
        val total = trackRowCompositions.incrementAndGet()
        val rowTotal = countKey(rowCounts, rowKey.hashCode().toString())
        if (BuildConfig.DEBUG && (total <= 3 || total % 25 == 0)) {
            AppLogger.i(
                "UI",
                "RECOMPOSITION_COUNT scope=TrackRow total=$total rowCount=$rowTotal uniqueRows=${rowCounts.size} rowHash=${rowKey.hashCode()}",
            )
        }
    }

    fun onArtworkRequestCreated(url: String?) {
        if (!enabled) return
        val total = asyncImageRequestBuilds.incrementAndGet()
        val urlKey = url.orEmpty().hashCode().toString()
        val urlTotal = countKey(requestCounts, urlKey)
        if (BuildConfig.DEBUG && (total <= 3 || total % 25 == 0)) {
            AppLogger.i(
                "UI",
                "ASYNC_IMAGE_REQUEST_COUNT total=$total urlCount=$urlTotal uniqueUrls=${requestCounts.size} urlHash=${urlKey}",
            )
        }
    }

    fun onAsyncImageLoading(url: String?) {
        if (!enabled) return
        val total = asyncImageLoadingStarts.incrementAndGet()
        if (BuildConfig.DEBUG && (total <= 3 || total % 25 == 0)) {
            AppLogger.i(
                "UI",
                "ASYNC_IMAGE_LOADING_COUNT total=$total urlHash=${url.orEmpty().hashCode()}",
            )
        }
    }

    fun onAsyncImageSuccess(url: String?) {
        if (!enabled) return
        val total = asyncImageSuccesses.incrementAndGet()
        if (BuildConfig.DEBUG && (total <= 3 || total % 25 == 0)) {
            AppLogger.i(
                "UI",
                "ASYNC_IMAGE_SUCCESS_COUNT total=$total urlHash=${url.orEmpty().hashCode()}",
            )
        }
    }

    fun onAsyncImageError(url: String?) {
        if (!enabled) return
        val total = asyncImageErrors.incrementAndGet()
        if (BuildConfig.DEBUG && (total <= 3 || total % 10 == 0)) {
            AppLogger.i(
                "UI",
                "ASYNC_IMAGE_ERROR_COUNT total=$total urlHash=${url.orEmpty().hashCode()}",
            )
        }
    }

    fun snapshot(label: String) {
        if (!enabled) return
        AppLogger.i(
            "UI",
            "LIBRARY_JANK_COUNTERS label=$label appCompositions=${appCompositions.get()} libraryCompositions=${libraryCompositions.get()} trackRowCompositions=${trackRowCompositions.get()} uniqueRows=${rowCounts.size} asyncImageRequestBuilds=${asyncImageRequestBuilds.get()} uniqueImageUrls=${requestCounts.size} asyncImageLoadingStarts=${asyncImageLoadingStarts.get()} asyncImageSuccesses=${asyncImageSuccesses.get()} asyncImageErrors=${asyncImageErrors.get()}",
        )
    }
}

// в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
// Section header
// в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
@Composable
fun SoundoSectionHeader(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = title,
            style = SoundoTypography.sectionTitle,
            color = SoundoColors.textPrimary,
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = SoundoTypography.bodySmall,
                color = SoundoColors.textSecondary,
            )
        }
    }
}

// в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
// Error card
// в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
@Composable
fun SoundoErrorCard(
    message: String,
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(SoundoRadius.medium),
        color = SoundoColors.errorContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(SoundoSpacing.l),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.m),
        ) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = SoundoColors.error,
                modifier = Modifier.size(24.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = message,
                    style = SoundoTypography.bodySmall,
                    color = SoundoColors.error,
                )
                if (onRetry != null) {
                    TextButton(
                        onClick = onRetry,
                        contentPadding = PaddingValues(0.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.retry),
                            style = SoundoTypography.caption.copy(fontWeight = FontWeight.Bold),
                            color = SoundoColors.primary,
                        )
                    }
                }
            }
        }
    }
}

// в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
// Helpers
// в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
@Composable
private fun localizedDownloadProgressText(progress: DownloadProgress): String {
    val pct = progress.percent
    return when (progress.phase) {
        DownloadPhase.PREPARING -> stringResource(R.string.progress_preparing)
        DownloadPhase.DOWNLOADING -> if (pct != null) {
            stringResource(R.string.download_progress_percent, pct)
        } else {
            stringResource(R.string.download_streaming)
        }
        DownloadPhase.PROCESSING -> stringResource(R.string.download_processing)
        DownloadPhase.SAVING -> stringResource(R.string.download_saving)
        DownloadPhase.PAUSED -> stringResource(R.string.download_paused)
        DownloadPhase.COMPLETED -> stringResource(R.string.download_ready)
    }
}

fun formatDuration(totalSeconds: Long?): String {
    if (totalSeconds == null || totalSeconds <= 0) return ""
    val m = totalSeconds / 60
    val s = totalSeconds % 60
    return "%d:%02d".format(m, s)
}

fun formatBytes(bytes: Long): String {
    return when {
        bytes >= 1_000_000 -> "%.1f MB".format(bytes / 1_000_000.0)
        bytes >= 1_000 -> "%.0f KB".format(bytes / 1_000.0)
        else -> "$bytes B"
    }
}

@Composable
fun formatEta(totalSeconds: Long): String {
    val seconds = totalSeconds.coerceAtLeast(0L)
    val hours = seconds / 3600L
    val minutes = (seconds % 3600L) / 60L
    return when {
        hours > 0L && minutes > 0L -> stringResource(R.string.eta_hours_minutes, hours, minutes)
        hours > 0L -> stringResource(R.string.eta_hours, hours)
        minutes > 0L -> stringResource(R.string.eta_minutes, minutes)
        else -> stringResource(R.string.eta_seconds, seconds.coerceAtLeast(1L))
    }
}

fun decodeDisplayName(raw: String): String =
    try {
        java.net.URLDecoder.decode(raw, "UTF-8")
    } catch (_: Exception) {
        raw
    }

@Composable
fun SoundoPillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    Surface(
        modifier = modifier.heightIn(min = 40.dp),
        shape = RoundedCornerShape(SoundoRadius.pill),
        color = if (selected) SoundoColors.primary else SoundoColors.surfaceElevated,
        border = if (selected) null else BorderStroke(1.dp, SoundoColors.outlineSubtle),
        onClick = {
            SoundoHaptics.tap(view)
            onClick()
        },
    ) {
        Box(
            modifier = Modifier.padding(horizontal = SoundoSpacing.xl, vertical = SoundoSpacing.s),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = SoundoTypography.caption.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = if (selected) SoundoColors.onPrimary else SoundoColors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Lightweight, GPU-friendly animated aurora background with smoothly drifting blurred
 * gradient blobs. Colors derive from [SoundoColors.primary] so re-theming accents
 * updates the background automatically. Safe for Android 7+ (no RenderEffect blur).
 */
@Composable
fun SoundoAnimatedAuroraBackground(
    modifier: Modifier = Modifier,
    glowIntensity: Float = 1f,
    paused: Boolean = false,
) {
    val context = LocalContext.current
    val bg = SoundoColors.appBackground
    val accent = SoundoColors.primary
    val isDark = isDarkTheme()
    val isMint = !isDark && MaterialTheme.colorScheme.background == SoundoMintColorScheme.background
    val intensity = glowIntensity.coerceIn(0f, 1f)

    val baseBg = when {
        isDark -> bg
        isMint -> Color(0xFFD9F2EA)
        else -> Color(0xFFFFF6F2)
    }

    // Benchmark-only control for attributing GPU cost; never changes production variants.
    val disableAuroraForBenchmark = remember(context) {
        BuildConfig.BUILD_TYPE == "benchmark" &&
            (context.findActivity()?.intent?.getBooleanExtra(BENCHMARK_DISABLE_AURORA_EXTRA, false) == true ||
                context.applicationContext.getSharedPreferences(BENCHMARK_PREFERENCES, Context.MODE_PRIVATE)
                    .getBoolean(BENCHMARK_DISABLE_AURORA_KEY, false))
    }
    if (disableAuroraForBenchmark || !com.gxbriel.soundo.ui.theme.LocalVisualEffectsPolicy.current.animatedAuroraEnabled) {
        Box(modifier = modifier.background(baseBg))
        return
    }
    val blobPrimary = when {
        isDark -> accent.copy(alpha = 0.62f * intensity)
        isMint -> lerp(accent, Color(0xFF00C896), 0.55f).copy(alpha = 0.62f * intensity)
        else -> lerp(accent, Color(0xFFFF6B2C), 0.55f).copy(alpha = 0.60f * intensity)
    }
    val blobWarm = when {
        isDark -> lerp(accent, Color(0xFFFFD08A), 0.55f).copy(alpha = 0.46f * intensity)
        isMint -> Color(0xFF9DF5E1).copy(alpha = 0.70f * intensity)
        else -> Color(0xFFFFC18A).copy(alpha = 0.58f * intensity)
    }
    val blobDeep = when {
        isDark -> lerp(accent, Color(0xFF7D1400), 0.65f).copy(alpha = 0.54f * intensity)
        isMint -> lerp(accent, Color(0xFF063D32), 0.62f).copy(alpha = 0.58f * intensity)
        else -> lerp(accent, Color(0xFFFF4D38), 0.50f).copy(alpha = 0.45f * intensity)
    }

    // Slow ambient drift does not need display-rate updates. Capping the full-screen shader
    // at 60 samples/second leaves GPU headroom on high-refresh displays without limiting UI input.
    val displayRefreshRate = LocalView.current.display?.refreshRate ?: 60f
    val auroraFrameIntervalNanos = (1_000_000_000f / displayRefreshRate.coerceIn(1f, 60f)).toLong()
    // Experimental controls are available only in the isolated benchmark build.
    val benchmarkOptions = remember(context) {
        val intent = context.findActivity()?.intent?.takeIf { BuildConfig.BUILD_TYPE == "benchmark" }
        Triple(
            intent?.getIntExtra("com.gxbriel.soundo.benchmark.extra.AURORA_SCALE_PERCENT", 0) ?: 0,
            intent?.getIntExtra("com.gxbriel.soundo.benchmark.extra.AURORA_FPS", 0) ?: 0,
            intent?.getBooleanExtra("com.gxbriel.soundo.benchmark.extra.AURORA_HOLD", false) == true,
        )
    }
    val sampleInterval = if (benchmarkOptions.second == 30) {
        maxOf(auroraFrameIntervalNanos, 1_000_000_000L / 30)
    } else auroraFrameIntervalNanos
    val drifts = rememberThrottledAuroraDrifts(sampleInterval, paused = paused || benchmarkOptions.third)

    BoxWithConstraints(modifier = modifier.clipToBounds()) {
        val offscreenScale = benchmarkOptions.first.takeIf { it in setOf(50, 25, 12) }
        val layerScale = (offscreenScale ?: 50) / 100f
        val lowResolutionLayer = Modifier
            .size(maxWidth * layerScale, maxHeight * layerScale)
            .graphicsLayer {
                // Experimental offscreen buffers have real, reduced pixel dimensions.
                if (offscreenScale != null) {
                    compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                }
                scaleX = 1f / layerScale
                scaleY = 1f / layerScale
                transformOrigin = TransformOrigin(0f, 0f)
            }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            SoundoAnimatedAuroraAgsl(
                modifier = lowResolutionLayer,
                baseBg = baseBg,
                blobPrimary = blobPrimary,
                blobWarm = blobWarm,
                blobDeep = blobDeep,
                drifts = drifts,
            )
        } else {
            SoundoAnimatedAuroraLegacy(
                modifier = lowResolutionLayer,
                baseBg = baseBg,
                blobPrimary = blobPrimary,
                blobWarm = blobWarm,
                blobDeep = blobDeep,
                drifts = drifts,
            )
        }
    }
}

@Stable
private data class AuroraDriftStates(
    val first: MutableFloatState,
    val second: MutableFloatState,
    val third: MutableFloatState,
)

// The three ping-pong periods (10s, 15s, and 30s) share an exact 30-second loop.
private const val AURORA_DRIFT_FAST_LEG_MS = 5_000
private const val AURORA_DRIFT_MEDIUM_LEG_MS = 7_500
private const val AURORA_DRIFT_SLOW_LEG_MS = 15_000

// The clock is only used by the animation coroutine. It does not need snapshot observation.
private class AuroraClock(var elapsedNanos: Long = 0L)

@Composable
private fun rememberThrottledAuroraDrifts(
    frameIntervalNanos: Long,
    paused: Boolean = false,
): AuroraDriftStates {
    val currentFrameIntervalNanos = rememberUpdatedState(frameIntervalNanos)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val drifts = remember {
        AuroraDriftStates(
            first = mutableFloatStateOf(0f),
            second = mutableFloatStateOf(0f),
            third = mutableFloatStateOf(0f),
        )
    }
    val clock = remember { AuroraClock() }
    LaunchedEffect(lifecycle, paused) {
        if (paused) return@LaunchedEffect

        suspend fun runVisibleFrameClock() {
            var lastFrameNanos = 0L
            var lastUpdateNanos = 0L
            // Infinite-animation frames honor InfiniteAnimationPolicy, so Compose tests can idle.
            withInfiniteAnimationFrameNanos { frameNanos ->
                lastFrameNanos = frameNanos
                lastUpdateNanos = frameNanos
            }
            while (true) {
                withInfiniteAnimationFrameNanos { frameNanos ->
                    clock.elapsedNanos += frameNanos - lastFrameNanos
                    lastFrameNanos = frameNanos
                    val interval = currentFrameIntervalNanos.value.coerceAtLeast(1L)
                    val sinceUpdate = frameNanos - lastUpdateNanos
                    // Vsync intervals fluctuate slightly around the advertised refresh rate.
                    // Keep the sampling phase instead of dropping every other frame on 60 Hz.
                    if (sinceUpdate + interval / 100 >= interval) {
                        lastUpdateNanos = if (sinceUpdate >= interval * 2) frameNanos else lastUpdateNanos + interval
                        val first = auroraDriftAt(
                            clock.elapsedNanos,
                            AURORA_DRIFT_FAST_LEG_MS,
                        )
                        val second = auroraDriftAt(
                            clock.elapsedNanos,
                            AURORA_DRIFT_MEDIUM_LEG_MS,
                        )
                        val third = auroraDriftAt(
                            clock.elapsedNanos,
                            AURORA_DRIFT_SLOW_LEG_MS,
                        )
                        Snapshot.withMutableSnapshot {
                            drifts.first.floatValue = first
                            drifts.second.floatValue = second
                            drifts.third.floatValue = third
                        }
                    }
                }
            }
        }

        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            runVisibleFrameClock()
        }
    }
    return drifts
}

private fun auroraDriftAt(elapsedNanos: Long, durationMillis: Int): Float {
    val durationNanos = durationMillis * 1_000_000L
    val cyclePosition = elapsedNanos % (durationNanos * 2)
    val linearFraction = if (cyclePosition <= durationNanos) {
        cyclePosition.toFloat() / durationNanos
    } else {
        1f - (cyclePosition - durationNanos).toFloat() / durationNanos
    }
    return FastOutSlowInEasing.transform(linearFraction)
}

private const val AURORA_AGSL_SHADER = """
    uniform float4 uCenters12;
    uniform float4 uCenter3InvR2_12;
    uniform float uInvR2_3;
    uniform float4 uBaseBg;
    uniform float4 uBlob1Color;
    uniform float4 uBlob2Color;
    uniform float4 uBlob3Color;

    half3 blendBlob(half3 dst, float2 frag, float2 center, float invR2, half4 blobColor) {
        float2 d = frag - center;
        half f = half(max(1.0 - dot(d, d) * invR2, 0.0));
        half f3 = f * f * f;
        half a = blobColor.a * f3;
        return blobColor.rgb * (a * (half(0.35) + half(0.65) * f)) + dst * (half(1.0) - a);
    }

    half4 main(float2 fragCoord) {
        half3 col = half3(uBaseBg.rgb);
        col = blendBlob(col, fragCoord, uCenters12.xy, uCenter3InvR2_12.z, half4(uBlob1Color));
        col = blendBlob(col, fragCoord, uCenters12.zw, uCenter3InvR2_12.w, half4(uBlob2Color));
        col = blendBlob(col, fragCoord, uCenter3InvR2_12.xy, uInvR2_3, half4(uBlob3Color));
        return half4(col, half(1.0));
    }
"""

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun SoundoAnimatedAuroraAgsl(
    baseBg: Color,
    blobPrimary: Color,
    blobWarm: Color,
    blobDeep: Color,
    drifts: AuroraDriftStates,
    modifier: Modifier = Modifier,
) {
    val shader = remember { RuntimeShader(AURORA_AGSL_SHADER) }
    val shaderBrush = remember(shader) { ShaderBrush(shader) }
    val currentBaseBg by rememberUpdatedState(baseBg)
    val currentBlobPrimary by rememberUpdatedState(blobPrimary)
    val currentBlobWarm by rememberUpdatedState(blobWarm)
    val currentBlobDeep by rememberUpdatedState(blobDeep)

    Box(
        modifier = modifier
            .graphicsLayer()
            .drawWithCache {
                val w = size.width
                val h = size.height
                if (w <= 0f || h <= 0f) return@drawWithCache onDrawBehind { }
                val r1 = maxOf(w * 0.95f, 1f)
                val r2 = maxOf(w, 1f)
                val r3 = maxOf(w * 1.05f, 1f)
                val invR2_1 = 1f / (r1 * r1)
                val invR2_2 = 1f / (r2 * r2)
                val invR2_3 = 1f / (r3 * r3)
                // Rebuild these uniforms only when the theme or layer size changes.
                val bg = currentBaseBg
                val b1 = currentBlobPrimary
                val b2 = currentBlobWarm
                val b3 = currentBlobDeep
                shader.setFloatUniform("uInvR2_3", invR2_3)
                shader.setFloatUniform("uBaseBg", bg.red, bg.green, bg.blue, 1f)
                shader.setFloatUniform("uBlob1Color", b1.red, b1.green, b1.blue, b1.alpha)
                shader.setFloatUniform("uBlob2Color", b2.red, b2.green, b2.blue, b2.alpha)
                shader.setFloatUniform("uBlob3Color", b3.red, b3.green, b3.blue, b3.alpha)
                onDrawBehind {
                    val d1 = drifts.first.floatValue
                    val d2 = drifts.second.floatValue
                    val d3 = drifts.third.floatValue
                    shader.setFloatUniform(
                        "uCenters12",
                        w * (0.86f - 0.52f * d1),
                        h * (0.10f + 0.28f * d2),
                        w * (0.10f + 0.56f * d2),
                        h * (0.40f + 0.24f * d3),
                    )
                    shader.setFloatUniform(
                        "uCenter3InvR2_12",
                        w * (0.78f - 0.48f * d3),
                        h * (0.86f - 0.24f * d1),
                        invR2_1,
                        invR2_2,
                    )
                    trace("SounDo:AuroraRecord") { drawRect(brush = shaderBrush) }
                }
            },
    )
}

@Composable
private fun SoundoAnimatedAuroraLegacy(
    baseBg: Color,
    blobPrimary: Color,
    blobWarm: Color,
    blobDeep: Color,
    drifts: AuroraDriftStates,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .background(baseBg)
            .drawWithCache {
                val w = size.width
                val h = size.height
                if (w <= 0f || h <= 0f) return@drawWithCache onDrawBehind { }

                val r1 = w * 0.95f
                val r2 = w
                val r3 = w * 1.05f
                val brush1 = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to blobPrimary,
                        0.42f to blobPrimary.copy(alpha = blobPrimary.alpha * 0.55f),
                        1.0f to Color.Transparent,
                    ),
                    center = Offset.Zero,
                    radius = r1,
                )
                val brush2 = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to blobWarm,
                        0.45f to blobWarm.copy(alpha = blobWarm.alpha * 0.50f),
                        1.0f to Color.Transparent,
                    ),
                    center = Offset.Zero,
                    radius = r2,
                )
                val brush3 = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to blobDeep,
                        0.48f to blobDeep.copy(alpha = blobDeep.alpha * 0.50f),
                        1.0f to Color.Transparent,
                    ),
                    center = Offset.Zero,
                    radius = r3,
                )
                onDrawBehind {
                    val d1 = drifts.first.floatValue
                    val d2 = drifts.second.floatValue
                    val d3 = drifts.third.floatValue
                    withTransform({ translate(left = w * (0.86f - 0.52f * d1), top = h * (0.10f + 0.28f * d2)) }) {
                        drawCircle(brush = brush1, radius = r1, center = Offset.Zero)
                    }
                    withTransform({ translate(left = w * (0.10f + 0.56f * d2), top = h * (0.40f + 0.24f * d3)) }) {
                        drawCircle(brush = brush2, radius = r2, center = Offset.Zero)
                    }
                    withTransform({ translate(left = w * (0.78f - 0.48f * d3), top = h * (0.86f - 0.24f * d1)) }) {
                        drawCircle(brush = brush3, radius = r3, center = Offset.Zero)
                    }
                }
            },
    )
}

private const val BENCHMARK_DISABLE_AURORA_EXTRA =
    "com.gxbriel.soundo.benchmark.extra.DISABLE_AURORA"
private const val BENCHMARK_PREFERENCES = "soundo_benchmark_preferences"
private const val BENCHMARK_DISABLE_AURORA_KEY = "disable_aurora"

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
