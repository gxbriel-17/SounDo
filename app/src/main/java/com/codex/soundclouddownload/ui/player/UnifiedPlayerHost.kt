package com.gxbriel.soundo

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.ViewTreeObserver
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.ReportDrawnWhen
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import com.gxbriel.soundo.permissions.PermissionActionViewModel
import com.gxbriel.soundo.permissions.PendingPermissionDownloadAction
import com.gxbriel.soundo.permissions.PermissionDownloadActionType
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.tracing.trace
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.Icons
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import ru.yoomoney.sdk.kassa.payments.Checkout
import ru.yoomoney.sdk.kassa.payments.checkoutParameters.Amount
import ru.yoomoney.sdk.kassa.payments.checkoutParameters.PaymentMethodType
import ru.yoomoney.sdk.kassa.payments.checkoutParameters.PaymentParameters
import ru.yoomoney.sdk.kassa.payments.checkoutParameters.SavePaymentMethod
import java.math.BigDecimal
import java.util.Currency
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.TextButton
import androidx.compose.ui.draw.drawBehind
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.lerp
import androidx.compose.runtime.withFrameNanos
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.gxbriel.soundo.R
import com.gxbriel.soundo.SettingsRepository
import com.gxbriel.soundo.ads.AdBannerHost
import com.gxbriel.soundo.ads.AdManager
import com.gxbriel.soundo.ads.AdPlacement
import com.gxbriel.soundo.backend.AppLogger
import com.gxbriel.soundo.backend.DownloadProgress
import com.gxbriel.soundo.backend.DownloadPhase
import com.gxbriel.soundo.backend.DownloadRequestOptions
import com.gxbriel.soundo.backend.DownloadResult
import com.gxbriel.soundo.backend.DownloadService
import com.gxbriel.soundo.backend.DownloadIntegrity
import com.gxbriel.soundo.backend.CompletedSingleDownloadCache
import com.gxbriel.soundo.backend.ProviderSearchOutcome
import com.gxbriel.soundo.backend.ProviderSearchSupport
import com.gxbriel.soundo.backend.ProviderStatus
import com.gxbriel.soundo.backend.SingleDownloadIdentity
import com.gxbriel.soundo.backend.PlaylistDownloadOrchestrator
import com.gxbriel.soundo.backend.PlaylistQueue
import com.gxbriel.soundo.backend.PlaylistQueueStateUpdates
import com.gxbriel.soundo.backend.SharedUrlParser
import com.gxbriel.soundo.backend.HitmoSearchProvider
import com.gxbriel.soundo.backend.hitmo.HitmoProvider
import com.gxbriel.soundo.backend.lmusic.LmusicProvider
import com.gxbriel.soundo.backend.lmusic.LmusicSearchProvider
import com.gxbriel.soundo.backend.muzofond.MuzofondProvider
import com.gxbriel.soundo.backend.muzofond.MuzofondSearchProvider
import com.gxbriel.soundo.backend.zvyki.ZvykiProvider
import com.gxbriel.soundo.backend.zvyki.ZvykiSearchProvider
import com.gxbriel.soundo.backend.RutubeProvider
import com.gxbriel.soundo.backend.RutubeSearchProvider
import com.gxbriel.soundo.backend.SearchSource
import com.gxbriel.soundo.backend.SoundCloudDownloadEngine
import com.gxbriel.soundo.backend.SoundCloudMetadata
import com.gxbriel.soundo.backend.SoundCloudProvider
import com.gxbriel.soundo.backend.SoundCloudTrackRegistry
import com.gxbriel.soundo.backend.SoundCloudSearchProvider
import com.gxbriel.soundo.backend.TrackSearchResult
import com.gxbriel.soundo.backend.TrackQueueItem
import com.gxbriel.soundo.backend.TrackQueueState
import com.gxbriel.soundo.library.DownloadHistoryEntity
import com.gxbriel.soundo.library.DeviceAudioEntity
import com.gxbriel.soundo.library.FAVORITES_PLAYLIST_ID
import com.gxbriel.soundo.library.LocalAudioIndexRepository
import com.gxbriel.soundo.library.LibraryRepository
import com.gxbriel.soundo.library.PlaylistEntity
import com.gxbriel.soundo.library.TrackEntity
import com.gxbriel.soundo.library.TrackOrigin
import com.gxbriel.soundo.library.TrackUiModel
import com.gxbriel.soundo.library.toTrackUiModel
import com.gxbriel.soundo.library.LibraryTrackProjection
import com.gxbriel.soundo.library.projectLibraryTracks
import com.gxbriel.soundo.library.toPlayableTrack
import com.gxbriel.soundo.network.NetworkRouteManager
import com.gxbriel.soundo.network.NetworkFingerprint
import com.gxbriel.soundo.network.SoundCloudCalibrationManager
import com.gxbriel.soundo.network.CalibrationState
import com.gxbriel.soundo.permissions.PermissionCapability
import com.gxbriel.soundo.permissions.PermissionCoordinator
import com.gxbriel.soundo.permissions.PermissionDecision
import com.gxbriel.soundo.network.SoundCloudProfileRepository
import com.gxbriel.soundo.playback.PlayableTrack
import com.gxbriel.soundo.playback.CurrentTrackState
import com.gxbriel.soundo.playback.PlayerRepository
import com.gxbriel.soundo.playback.PlayerUiState
import com.gxbriel.soundo.playback.RepeatMode
import com.gxbriel.soundo.ui.NetworkLabScreen
import com.gxbriel.soundo.ui.components.SoundoActionCard
import com.gxbriel.soundo.ui.components.SoundoAnimatedAuroraBackground
import com.gxbriel.soundo.ui.components.SoundoPillChip
import com.gxbriel.soundo.ui.components.SoundoArtworkImageLoaders
import com.gxbriel.soundo.ui.components.SoundoAtmosphericBackdrop
import com.gxbriel.soundo.ui.components.SoundoHeroHeader
import com.gxbriel.soundo.ui.components.SoundoHeroIntro
import com.gxbriel.soundo.ui.components.SoundoHeroSearchCapsule
import com.gxbriel.soundo.ui.components.SoundoPasteLinkChip
import com.gxbriel.soundo.ui.components.SoundoBottomNavigationBar
import com.gxbriel.soundo.ui.components.SoundoEmptyRecentHint
import com.gxbriel.soundo.ui.userMessage
import com.gxbriel.soundo.ui.theme.SoundoSystemBars
import com.gxbriel.soundo.ui.components.SoundoErrorCard
import com.gxbriel.soundo.ui.components.LibraryJankCounters
import com.gxbriel.soundo.ui.components.SoundoNetworkTipBanner
import com.gxbriel.soundo.ui.components.SoundoPlaybackActions
import com.gxbriel.soundo.ui.components.SoundoPrimaryButton
import com.gxbriel.soundo.ui.components.SoundoPlayerControls
import com.gxbriel.soundo.ui.components.SoundoPlayerArtworkSpacing
import com.gxbriel.soundo.ui.components.SoundoPlayerHeaderHeight
import com.gxbriel.soundo.ui.components.SoundoPlayerText
import com.gxbriel.soundo.ui.components.SoundoResolvingCard
import com.gxbriel.soundo.ui.components.SoundoSecondaryButton
import com.gxbriel.soundo.ui.components.SoundoSectionHeader
import com.gxbriel.soundo.ui.components.SoundoSegmentedControl
import com.gxbriel.soundo.ui.components.SoundoTextField
import com.gxbriel.soundo.ui.components.SoundoTrackResultCard
import com.gxbriel.soundo.ui.components.SoundoTrackRow
import com.gxbriel.soundo.ui.components.formatBytes
import com.gxbriel.soundo.ui.components.formatDuration
import com.gxbriel.soundo.ui.components.formatEta
import com.gxbriel.soundo.ui.components.rememberSoundoArtworkImageLoader
import com.gxbriel.soundo.ui.components.SoundoPlayerArtwork
import com.gxbriel.soundo.ui.components.stableSoundoArtworkRequest
import com.gxbriel.soundo.ui.theme.SoundoColors
import com.gxbriel.soundo.ui.theme.SoundoDarkColorScheme
import com.gxbriel.soundo.ui.theme.SoundoLightColorScheme
import com.gxbriel.soundo.ui.theme.SoundoMintColorScheme
import com.gxbriel.soundo.ui.theme.SoundoRadius
import com.gxbriel.soundo.ui.theme.SoundoSpacing
import com.gxbriel.soundo.ui.theme.SoundoTypography
import com.gxbriel.soundo.ui.theme.SoundoHaptics
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancelAndJoin
import com.gxbriel.soundo.ui.components.PlayerDragEvent
import com.gxbriel.soundo.ui.components.PlayerDragEvents
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private data class PlayerMorphOutline(
    val inset: Float,
    val visibleHeight: Float,
    val topRadius: Float,
    val bottomRadius: Float,
) : androidx.compose.ui.graphics.Shape {
    override fun createOutline(
        size: androidx.compose.ui.geometry.Size,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
        density: androidx.compose.ui.unit.Density,
    ): androidx.compose.ui.graphics.Outline = androidx.compose.ui.graphics.Outline.Rounded(
        RoundRect(
            rect = Rect(inset, 0f, (size.width - inset).coerceAtLeast(inset + 1f), visibleHeight),
            topLeft = CornerRadius(topRadius),
            topRight = CornerRadius(topRadius),
            bottomLeft = CornerRadius(bottomRadius),
            bottomRight = CornerRadius(bottomRadius),
        ),
    )
}

@Composable
internal fun UnifiedPlayerHost(
    presentationState: PlayerPresentationState,
    bottomChromeHeightPx: Float,
    onPresentationChange: (PlayerPresentationState) -> Unit,
) {
    val playerChromeFlow = remember {
        PlayerRepository.hostState.distinctUntilChanged { previous, next ->
            previous.currentTrack == next.currentTrack &&
                previous.isPlaying == next.isPlaying &&
                previous.durationMs == next.durationMs &&
                previous.queueSize == next.queueSize &&
                previous.currentIndex == next.currentIndex &&
                previous.queue === next.queue &&
                previous.shuffleEnabled == next.shuffleEnabled &&
                previous.repeatMode == next.repeatMode &&
                previous.playbackSpeed == next.playbackSpeed &&
                previous.sleepTimerMinutes == next.sleepTimerMinutes
        }
    }
    val playerState by playerChromeFlow.collectAsStateWithLifecycle(
        initialValue = PlayerUiState(),
    )
    val track = playerState.currentTrack ?: return
    val context = LocalContext.current
    val density = LocalDensity.current
    val view = LocalView.current
    LaunchedEffect(track.id, track.uri) {
        com.gxbriel.soundo.waveform.WaveformRepository.prewarmLocalWaveform(
            context = context,
            trackId = track.id,
            audioUri = track.uri,
            durationMs = track.durationMs,
        )
    }
    val artworkImageLoader = rememberSoundoArtworkImageLoader(track.artworkUrl ?: track.artworkUri?.toString())
    val atmosphere = com.gxbriel.soundo.ui.theme.rememberArtworkAtmosphere(
        context = context,
        imageLoader = artworkImageLoader,
        artworkUri = track.artworkUri?.toString(),
        artworkUrl = track.artworkUrl,
    )

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val fullWidthPx = with(density) { maxWidth.toPx() }
        val fullHeightPx = with(density) { maxHeight.toPx() }
        val statusBarHeightPx = WindowInsets.statusBars.getTop(density)
        val navigationBarHeightPx = WindowInsets.navigationBars.getBottom(density)
        val availableHeight = maxHeight - with(density) { (statusBarHeightPx + navigationBarHeightPx).toDp() }
        val expandedArtworkSize = minOf(
            maxWidth * 0.84f,
            (availableHeight - SoundoPlayerHeaderHeight - SoundoPlayerArtworkSpacing * 2 -
                360.dp * density.fontScale.coerceAtLeast(1f)).coerceAtLeast(96.dp),
        )
        // Decode for the expanded cover even while the shared image is in the mini-player.
        // Its animated layout starts at 42.dp and must not determine decode resolution.
        val artworkTargetSizePx = with(density) { expandedArtworkSize.roundToPx() }
        val localArtworkRequest = remember(track.artworkUri, artworkTargetSizePx, context) {
            track.artworkUri?.let { uri ->
                stableSoundoArtworkRequest(
                    context = context,
                    url = uri.toString(),
                    contextName = "player_local",
                    targetSizePx = artworkTargetSizePx,
                    crossfadeDurationMs = 0,
                )
            }
        }
        val hqArtworkRequest = remember(track.artworkUrl, artworkTargetSizePx, context) {
            track.artworkUrl?.takeIf { it.isNotBlank() }?.let { url ->
                stableSoundoArtworkRequest(
                    context = context,
                    url = url,
                    contextName = "player_hq",
                    targetSizePx = artworkTargetSizePx,
                    crossfadeDurationMs = 350,
                )
            }
        }
        val collapsedHeight = maxOf(
            72.dp,
            with(density) { SoundoTypography.body.lineHeight.toDp() + 14.sp.toDp() } + SoundoSpacing.s * 2,
        )
        val collapsedHeightPx = with(density) { collapsedHeight.toPx() }
        // Bottom chrome already provides the spacing above the navigation bar.
        val collapsedTopPx = (fullHeightPx - bottomChromeHeightPx - collapsedHeightPx)
            .coerceAtLeast(0f)
        val expandedTopPx = 0f
        val offsetY = remember { Animatable(collapsedTopPx) }
        val horizontalPaddingMaxPx = with(density) { SoundoSpacing.l.toPx() }
        val dragEvents = remember { PlayerDragEvents() }
        val latestPresentation by rememberUpdatedState(presentationState)
        val changePresentation by rememberUpdatedState(onPresentationChange)

        var isDragging by remember { mutableStateOf(false) }

        LaunchedEffect(expandedTopPx, collapsedTopPx) {
            var settle: kotlinx.coroutines.Job? = null
            try {
                while (true) {
                    for (event in dragEvents.receive()) {
                        settle?.cancelAndJoin()
                        when (event) {
                            is PlayerDragEvent.Delta -> {
                                isDragging = true
                                val next = offsetY.value + event.pixels
                                offsetY.snapTo(if (next < expandedTopPx) {
                                    expandedTopPx + (next - expandedTopPx) * 0.25f
                                } else next.coerceAtMost(collapsedTopPx))
                            }
                            is PlayerDragEvent.Stop -> {
                                val fraction = if (collapsedTopPx <= expandedTopPx) 1f else
                                    ((offsetY.value - expandedTopPx) / (collapsedTopPx - expandedTopPx)).coerceIn(0f, 1f)
                                val expand = when {
                                    event.velocity < -500f -> true
                                    event.velocity > 500f -> false
                                    else -> fraction < 0.65f
                                }
                                val targetState = if (expand) PlayerPresentationState.EXPANDED else PlayerPresentationState.COLLAPSED
                                if (targetState != latestPresentation) SoundoHaptics.gestureEnd(view)
                                isDragging = true
                                changePresentation(targetState)
                                settle = launch {
                                    try {
                                        offsetY.animateTo(
                                            targetValue = if (expand) expandedTopPx else collapsedTopPx,
                                            initialVelocity = event.velocity,
                                            animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f),
                                        )
                                    } finally {
                                        isDragging = false
                                    }
                                }
                            }
                        }
                    }
                }
            } finally {
                isDragging = false
            }
        }

        val draggableState = rememberDraggableState { delta ->
            dragEvents.delta(delta)
        }

        LaunchedEffect(presentationState) {
            if (isDragging) return@LaunchedEffect
            val target = if (presentationState == PlayerPresentationState.EXPANDED) expandedTopPx else collapsedTopPx
            if (offsetY.targetValue != target) {
                offsetY.animateTo(
                    targetValue = target,
                    animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f)
                )
            }
        }

        LaunchedEffect(collapsedTopPx) {
            if (presentationState == PlayerPresentationState.COLLAPSED && !isDragging && !offsetY.isRunning) {
                offsetY.snapTo(collapsedTopPx)
            }
        }

        val isExpandedOrMoving by remember(presentationState, collapsedTopPx) {
            derivedStateOf {
                presentationState == PlayerPresentationState.EXPANDED || offsetY.value < collapsedTopPx - 2f
            }
        }

        // Dark scrim background - only active when expanding or expanded
        if (isExpandedOrMoving) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val collapsedFrac = if (collapsedTopPx <= expandedTopPx) 1f else {
                            ((offsetY.value - expandedTopPx) / (collapsedTopPx - expandedTopPx)).coerceIn(0f, 1f)
                        }
                        val expandedFrac = (1f - collapsedFrac).coerceIn(0f, 1f)
                        alpha = expandedFrac * 0.55f
                    }
                    .background(Color.Black)
                    .clickable(enabled = presentationState == PlayerPresentationState.EXPANDED) {
                        SoundoHaptics.gestureEnd(view)
                        onPresentationChange(PlayerPresentationState.COLLAPSED)
                    }
            )
        }

        val expandedRootShape = remember {
            RoundedCornerShape(
                topStart = SoundoRadius.large,
                topEnd = SoundoRadius.large,
            )
        }
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isExpandedOrMoving) {
                        Modifier
                            .fillMaxHeight()
                            .graphicsLayer {
                                translationY = offsetY.value
                                val collapsedFrac = if (collapsedTopPx <= expandedTopPx) 1f else {
                                    ((offsetY.value - expandedTopPx) / (collapsedTopPx - expandedTopPx)).coerceIn(0f, 1f)
                                }
                                if (collapsedFrac <= 0.001f && !offsetY.isRunning) {
                                    shape = expandedRootShape
                                    clip = true
                                    shadowElevation = 0f
                                } else {
                                    val expandedFrac = (1f - collapsedFrac).coerceIn(0f, 1f)
                                    val visibleH = collapsedHeightPx + (fullHeightPx - collapsedHeightPx) * expandedFrac
                                    val horizInset = horizontalPaddingMaxPx * collapsedFrac
                                    val radiusPx = SoundoRadius.large.toPx()
                                    val bottomRadiusPx = radiusPx * collapsedFrac

                                    shape = PlayerMorphOutline(horizInset, visibleH, radiusPx, bottomRadiusPx)
                                    clip = true
                                    shadowElevation = 8.dp.toPx()
                                }
                            }
                    } else {
                        Modifier
                            .padding(horizontal = SoundoSpacing.l)
                            .height(collapsedHeight)
                            .offset { IntOffset(0, collapsedTopPx.roundToInt()) }
                            .shadow(8.dp, RoundedCornerShape(SoundoRadius.large))
                            .clip(RoundedCornerShape(SoundoRadius.large))
                    }
                )
                .draggable(
                    state = draggableState,
                    orientation = androidx.compose.foundation.gestures.Orientation.Vertical,
                    onDragStopped = { velocity -> dragEvents.stop(velocity) },
                ),
            color = SoundoColors.appBackground,
        ) {
            val appBackgroundColor = SoundoColors.appBackground
            Box(modifier = Modifier.fillMaxSize()) {
                Box(
                    Modifier.fillMaxSize()
                        .graphicsLayer {
                            alpha = if (collapsedTopPx <= 0f) 0f else
                                (1f - offsetY.value / collapsedTopPx).coerceIn(0f, 1f)
                        }
                        .drawWithCache {
                            val colors = atmosphere.value
                            val brush = Brush.verticalGradient(
                                listOf(colors.primaryGlow, colors.secondaryGlow, appBackgroundColor, appBackgroundColor)
                            )
                            onDrawBehind { drawRect(brush) }
                        },
                )
                // Drag handle pill
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 6.dp)
                        .width(36.dp)
                        .height(3.5.dp)
                        .clip(CircleShape)
                        .graphicsLayer {
                            val collapsedFrac = if (collapsedTopPx <= expandedTopPx) 1f else {
                                ((offsetY.value - expandedTopPx) / (collapsedTopPx - expandedTopPx)).coerceIn(0f, 1f)
                            }
                            alpha = 0.18f + 0.35f * (1f - collapsedFrac)
                            translationY = statusBarHeightPx * (1f - collapsedFrac)
                        }
                        .background(SoundoColors.textSecondary)
                )

                // Expanded Player Content
                if (isExpandedOrMoving) {
                    ExpandedPlayerContent(
                        playerState = playerState,
                        artworkSize = expandedArtworkSize,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val collapsedFrac = if (collapsedTopPx <= expandedTopPx) 1f else {
                                    ((offsetY.value - expandedTopPx) / (collapsedTopPx - expandedTopPx)).coerceIn(0f, 1f)
                                }
                                val expandedFrac = (1f - collapsedFrac).coerceIn(0f, 1f)
                                alpha = ((expandedFrac - 0.20f) / 0.80f).coerceIn(0f, 1f)
                                translationY = 24.dp.toPx() * (1f - expandedFrac)
                            },
                        onCollapse = {
                            onPresentationChange(PlayerPresentationState.COLLAPSED)
                        },
                    )
                }

                // Collapsed Player Bar
                if (!isExpandedOrMoving || presentationState == PlayerPresentationState.COLLAPSED || offsetY.isRunning) {
                    CollapsedPlayerBar(
                        playerState = playerState,
                        height = collapsedHeight,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .padding(horizontal = if (isExpandedOrMoving) SoundoSpacing.l else 0.dp)
                            .graphicsLayer {
                                val collapsedFrac = if (collapsedTopPx <= expandedTopPx) 1f else {
                                    ((offsetY.value - expandedTopPx) / (collapsedTopPx - expandedTopPx)).coerceIn(0f, 1f)
                                }
                                val expandedFrac = (1f - collapsedFrac).coerceIn(0f, 1f)
                                alpha = if (isExpandedOrMoving) ((collapsedFrac - 0.35f) / 0.65f).coerceIn(0f, 1f) else 1f
                                translationY = if (isExpandedOrMoving) -12.dp.toPx() * expandedFrac else 0f
                            },
                        onOpen = {
                            onPresentationChange(PlayerPresentationState.EXPANDED)
                        },
                    )
                }

                // Continuous Morphing Artwork
                val smallXPx = with(density) { SoundoSpacing.m.toPx() }
                val smallYPx = with(density) { ((collapsedHeight - 42.dp) / 2).toPx() }
                val smallSizePx = with(density) { 42.dp.toPx() }

                val expandedSizePx = with(density) { expandedArtworkSize.toPx() }
                val expandedXPx = (fullWidthPx - expandedSizePx) / 2f
                val expandedYPx = statusBarHeightPx + with(density) {
                    (SoundoPlayerHeaderHeight + SoundoPlayerArtworkSpacing).toPx()
                }

                val artworkPlaceholderStart = SoundoColors.primaryContainer
                val artworkPlaceholderEnd = SoundoColors.surfaceStrong
                val artworkPlaceholderBrush = remember(artworkPlaceholderStart, artworkPlaceholderEnd) {
                    Brush.linearGradient(listOf(artworkPlaceholderStart, artworkPlaceholderEnd))
                }
                // Reuse corner shapes throughout the morph instead of allocating per frame.
                val artworkShapes = remember(density, expandedSizePx, smallSizePx) {
                    List(121) { step ->
                        val fraction = step / 120f
                        val scale = (smallSizePx + (expandedSizePx - smallSizePx) * fraction) / expandedSizePx
                        RoundedCornerShape(lerp(SoundoRadius.small, SoundoRadius.artwork, fraction) / scale)
                    }
                }
                Box(
                    modifier = Modifier
                        .offset {
                            val collapsedFrac = if (collapsedTopPx <= expandedTopPx) 1f else {
                                ((offsetY.value - expandedTopPx) / (collapsedTopPx - expandedTopPx)).coerceIn(0f, 1f)
                            }
                            val expandedFrac = (1f - collapsedFrac).coerceIn(0f, 1f)
                            val horizInset = if (isExpandedOrMoving) horizontalPaddingMaxPx * collapsedFrac else 0f
                            val startX = horizInset + smallXPx
                            val curX = startX + (expandedXPx - startX) * expandedFrac
                            val curY = smallYPx + (expandedYPx - smallYPx) * expandedFrac

                            IntOffset(curX.roundToInt(), curY.roundToInt())
                        }
                        .layout { measurable, _ ->
                            val fixedSize = expandedSizePx.roundToInt().coerceAtLeast(1)
                            val placeable = measurable.measure(Constraints.fixed(fixedSize, fixedSize))
                            val anchorSize = smallSizePx.roundToInt().coerceAtLeast(1)
                            // The layer can grow beyond its unclipped anchor without remeasuring content.
                            layout(anchorSize, anchorSize) {
                                placeable.placeWithLayer(0, 0) {
                                    val collapsedFrac = if (collapsedTopPx <= expandedTopPx) 1f else {
                                        ((offsetY.value - expandedTopPx) / (collapsedTopPx - expandedTopPx)).coerceIn(0f, 1f)
                                    }
                                    val expandedFrac = 1f - collapsedFrac
                                    val scale = (smallSizePx + (expandedSizePx - smallSizePx) * expandedFrac) / fixedSize
                                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
                                    scaleX = scale
                                    scaleY = scale
                                    shape = artworkShapes[(expandedFrac * 120).roundToInt().coerceIn(0, 120)]
                                    clip = true
                                    shadowElevation = 8.dp.toPx()
                                }
                            }
                        }
                        .background(artworkPlaceholderBrush),
                    contentAlignment = Alignment.Center,
                ) {
                    // Keep a themed placeholder visible for missing or offline artwork.
                    Box(
                        Modifier.fillMaxSize(0.46f)
                            .background(SoundoColors.primary.copy(alpha = 0.08f), CircleShape)
                            .border(1.dp, SoundoColors.primary.copy(alpha = 0.12f), CircleShape),
                    )
                    Icon(
                        Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = SoundoColors.primary.copy(alpha = 0.65f),
                        modifier = Modifier.fillMaxSize(0.24f),
                    )
                    SoundoPlayerArtwork(
                        localRequest = localArtworkRequest,
                        candidateRequest = hqArtworkRequest,
                        imageLoader = artworkImageLoader,
                        coverDescription = stringResource(R.string.cover),
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                // Mini Player Progress Bar (isolated leaf composable — never triggers UnifiedPlayerHost recomposition)
                if (!isExpandedOrMoving || presentationState == PlayerPresentationState.COLLAPSED || offsetY.isRunning) {
                    MiniPlayerProgressBar(
                        fallbackDurationMs = playerState.durationMs,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .offset(y = 70.dp)
                            .fillMaxWidth()
                            .padding(horizontal = if (isExpandedOrMoving) SoundoSpacing.l else 0.dp)
                            .height(2.dp)
                            .graphicsLayer {
                                val collapsedFrac = if (collapsedTopPx <= expandedTopPx) 1f else {
                                    ((offsetY.value - expandedTopPx) / (collapsedTopPx - expandedTopPx)).coerceIn(0f, 1f)
                                }
                                alpha = ((collapsedFrac - 0.5f) / 0.5f).coerceIn(0f, 1f)
                            },
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniPlayerProgressBar(
    fallbackDurationMs: Long,
    modifier: Modifier = Modifier,
) {
    val progressState = PlayerRepository.playerProgressState.collectAsState()
    val trackColor = SoundoColors.surfaceElevated
    val activeColor = SoundoColors.primary

    Box(
        modifier = modifier.drawBehind {
            val state = progressState.value
            val duration = if (state.durationMs > 0L) state.durationMs else fallbackDurationMs
            val miniProgress = if (duration > 0L) {
                (state.positionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
            } else 0f
            drawRect(color = trackColor)
            if (miniProgress > 0f) {
                drawRect(
                    color = activeColor,
                    size = androidx.compose.ui.geometry.Size(size.width * miniProgress, size.height),
                )
            }
        },
    )
}

@Composable
private fun CollapsedPlayerBar(
    playerState: PlayerUiState,
    height: Dp,
    modifier: Modifier = Modifier,
    onOpen: () -> Unit,
) {
    val track = playerState.currentTrack ?: return
    val view = LocalView.current
    val artistLineHeight = with(LocalDensity.current) { 14.sp.toDp() }
    var playPulseTrigger by remember { mutableIntStateOf(0) }
    val playPulseScale = remember { Animatable(1f) }

    LaunchedEffect(playerState.isPlaying) {
        if (playPulseTrigger > 0) {
            playPulseScale.animateTo(0.92f, tween(60))
            playPulseScale.animateTo(1.03f, tween(50))
            playPulseScale.animateTo(1.0f, tween(40))
        }
        playPulseTrigger++
    }

    Row(
        modifier = modifier
            .height(height)
            .testTag("mini_player")
            .clickable {
                SoundoHaptics.tap(view)
                onOpen()
            }
            .padding(horizontal = SoundoSpacing.m, vertical = SoundoSpacing.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // Reserved slot for continuous morphing artwork
        Spacer(modifier = Modifier.size(42.dp))
        Spacer(modifier = Modifier.width(4.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center,
        ) {
            SoundoPlayerText(
                text = track.title,
                style = SoundoTypography.body.copy(fontWeight = FontWeight.SemiBold),
                color = SoundoColors.textPrimary,
                modifier = Modifier.testTag("mini_player_title"),
            )
            if (track.artist.isNotBlank()) {
                SoundoPlayerText(
                    text = track.artist,
                    style = SoundoTypography.meta.copy(lineHeight = 14.sp),
                    color = SoundoColors.textSecondary,
                    modifier = Modifier.testTag("mini_player_artist"),
                )
            } else {
                Spacer(Modifier.height(artistLineHeight))
            }
        }
        IconButton(
            onClick = {
                SoundoHaptics.tap(view)
                PlayerRepository.playPause()
            },
            modifier = Modifier.testTag("mini_player_play_pause").graphicsLayer {
                scaleX = playPulseScale.value
                scaleY = playPulseScale.value
            },
        ) {
            AnimatedContent(
                targetState = playerState.isPlaying,
                transitionSpec = {
                    (fadeIn(animationSpec = tween(90)) + scaleIn(initialScale = 0.85f, animationSpec = tween(90)))
                        .togetherWith(fadeOut(animationSpec = tween(90)) + scaleOut(targetScale = 0.85f, animationSpec = tween(90)))
                },
                label = "collapsed_play_pause_icon",
            ) { isPlaying ->
                Icon(
                    if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = stringResource(if (isPlaying) R.string.pause else R.string.play),
                    tint = SoundoColors.primary,
                )
            }
        }
        IconButton(
            onClick = {
                SoundoHaptics.tap(view)
                PlayerRepository.next()
            },
            modifier = Modifier.testTag("mini_player_next"),
        ) {
            Icon(Icons.Rounded.SkipNext, stringResource(R.string.next), tint = SoundoColors.textPrimary)
        }
        IconButton(
            onClick = {
                SoundoHaptics.tap(view)
                PlayerRepository.stop()
            },
            modifier = Modifier.testTag("mini_player_close"),
        ) {
            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.player_close), tint = SoundoColors.textSecondary)
        }
    }
}

@Composable
private fun SleepTimerStatusBadge(sleepTimerState: Pair<Int?, Boolean>) {
    val remainingSeconds = sleepTimerState.first
    if (remainingSeconds != null && remainingSeconds > 0) {
        Surface(
            shape = CircleShape,
            color = SoundoColors.primary.copy(alpha = 0.15f),
        ) {
            val mins = remainingSeconds / 60
            val secs = remainingSeconds % 60
            Text(
                text = String.format(Locale.US, "%02d:%02d", mins, secs),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                style = SoundoTypography.caption.copy(fontWeight = FontWeight.Bold),
                color = SoundoColors.primary,
            )
        }
    } else if (sleepTimerState.second) {
        Surface(
            shape = CircleShape,
            color = SoundoColors.primary.copy(alpha = 0.15f),
        ) {
            Text(
                text = stringResource(R.string.player_timer_end),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                style = SoundoTypography.caption.copy(fontWeight = FontWeight.Bold),
                color = SoundoColors.primary,
            )
        }
    }
}

@Composable
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
private fun ExpandedPlayerContent(
    playerState: PlayerUiState,
    artworkSize: Dp,
    modifier: Modifier = Modifier,
    onCollapse: () -> Unit,
) {
    val view = LocalView.current
    val context = LocalContext.current
    val track = playerState.currentTrack
    val favoriteIds by LibraryRepository.observeFavoriteTrackIds(context).collectAsState()
    val isCurrentFavorite = track?.id != null && favoriteIds.contains(track.id)
    val scope = rememberCoroutineScope()
    var showQueueSheet by remember { mutableStateOf(false) }
    var showSleepTimerSheet by remember { mutableStateOf(false) }
    var showSpeedSheet by remember { mutableStateOf(false) }
    SoundoPlayerControls(
        state = playerState,
        artworkSize = artworkSize,
        isFavorite = isCurrentFavorite,
        modifier = modifier,
        onCollapse = onCollapse,
        onQueue = { showQueueSheet = true },
        onSleepTimer = { showSleepTimerSheet = true },
        onSpeed = { showSpeedSheet = true },
        onFavorite = {
            track?.id?.let { id -> scope.launch { LibraryRepository.toggleFavorite(context, id) } }
        },
        onPlayPause = {
            PlayerRepository.playPause()
        },
        onPrevious = {
            PlayerRepository.previous()
        },
        onNext = {
            PlayerRepository.next()
        },
        onShuffle = {
            PlayerRepository.toggleShuffle()
        },
        onRepeat = {
            PlayerRepository.cycleRepeatMode()
        },
        onSeek = { position, mediaId, mediaUri, mediaItemIndex ->
            PlayerRepository.seekTo(position, mediaId, mediaUri, mediaItemIndex)
        },
    )

    if (showQueueSheet) {
        ModalBottomSheet(
            onDismissRequest = { showQueueSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            SoundoSystemBars()
            val sleepTimerState by remember {
                PlayerRepository.hostState
                    .map { it.sleepTimerRemainingSeconds to it.sleepTimerEndOfTrack }
                    .distinctUntilChanged()
            }.collectAsStateWithLifecycle(initialValue = null to false)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(SoundoSpacing.xl),
                verticalArrangement = Arrangement.spacedBy(SoundoSpacing.m),
            ) {
                Text(stringResource(R.string.queue_sheet_title), style = SoundoTypography.screenTitle, color = SoundoColors.textPrimary)
                Text(stringResource(R.string.queue_sheet_subtitle), style = SoundoTypography.bodySmall, color = SoundoColors.textSecondary)
                if (playerState.queue.isEmpty()) {
                    Text(stringResource(R.string.queue_sheet_empty), style = SoundoTypography.body, color = SoundoColors.textSecondary)
                } else {
                    val queueArtSizePx = with(LocalDensity.current) { 44.dp.roundToPx() }
                    val queueImageLoader = rememberSoundoArtworkImageLoader(playerState.currentTrack?.artworkUri?.toString())
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(SoundoSpacing.s), modifier = Modifier.weight(1f, fill = false).heightIn(max = 420.dp)) {
                        itemsIndexed(
                            items = playerState.queue,
                            key = { index, item -> "$index:${item.id}" },
                            contentType = { _, _ -> "queue_track" },
                        ) { index, item ->
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(SoundoRadius.small),
                                color = if (playerState.currentIndex == index) SoundoColors.surfaceElevated else SoundoColors.surface,
                                onClick = {
                                    SoundoHaptics.tap(view)
                                    PlayerRepository.playQueueItemAt(context, playerState.queue, index)
                                },
                            ) {
                                Column(Modifier.padding(SoundoSpacing.m)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.s),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(SoundoRadius.small))
                                            .background(SoundoColors.surfaceElevated),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (item.artworkUri != null) {
                                            val artRequest = remember(item.artworkUri, queueArtSizePx, context) {
                                                stableSoundoArtworkRequest(
                                                    context = context,
                                                    url = item.artworkUri.toString(),
                                                    contextName = "queue_row",
                                                    targetSizePx = queueArtSizePx,
                                                    crossfadeDurationMs = 0,
                                                )
                                            }
                                            AsyncImage(
                                                model = artRequest,
                                                imageLoader = queueImageLoader,
                                                contentDescription = null,
                                                modifier = Modifier.fillMaxSize(),
                                                contentScale = ContentScale.Crop,
                                            )
                                        } else {
                                            Icon(Icons.Rounded.MusicNote, null, tint = SoundoColors.primary)
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.title, style = SoundoTypography.body.copy(fontWeight = FontWeight.SemiBold), color = SoundoColors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (item.artist.isNotBlank()) {
                                            Text(item.artist, style = SoundoTypography.meta, color = SoundoColors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        IconButton(
                                            onClick = {
                                                SoundoHaptics.segmentChange(view)
                                                PlayerRepository.moveInQueue(index, index - 1)
                                            },
                                            enabled = index > 0,
                                            modifier = Modifier.size(48.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.KeyboardArrowUp,
                                                contentDescription = stringResource(R.string.queue_move_up),
                                                tint = if (index > 0) SoundoColors.textPrimary else SoundoColors.textSecondary.copy(alpha = 0.3f),
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                SoundoHaptics.segmentChange(view)
                                                PlayerRepository.moveInQueue(index, index + 1)
                                            },
                                            enabled = index < playerState.queue.size - 1,
                                            modifier = Modifier.size(48.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                                contentDescription = stringResource(R.string.queue_move_down),
                                                tint = if (index < playerState.queue.size - 1) SoundoColors.textPrimary else SoundoColors.textSecondary.copy(alpha = 0.3f),
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                        if (playerState.currentIndex == index) {
                                            Text(stringResource(R.string.now_playing), style = SoundoTypography.caption, color = SoundoColors.primary, modifier = Modifier.padding(horizontal = 4.dp))
                                        } else {
                                            IconButton(
                                                onClick = {
                                                    SoundoHaptics.tap(view)
                                                    PlayerRepository.removeQueueItemAt(index)
                                                },
                                                modifier = Modifier.size(48.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Close,
                                                    contentDescription = stringResource(R.string.queue_remove),
                                                    tint = SoundoColors.error,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.s)) {
                    TextButton(onClick = {
                        SoundoHaptics.heavy(view)
                        scope.launch {
                            if (!PlayerRepository.clearQueue(context).await()) {
                                android.widget.Toast.makeText(context, R.string.queue_clear_failed, android.widget.Toast.LENGTH_LONG).show()
                            }
                        }
                    }) { Text(stringResource(R.string.clear_action)) }
                    TextButton(onClick = { showQueueSheet = false }) { Text(stringResource(R.string.close)) }
                }
                Spacer(Modifier.height(SoundoSpacing.m))
            }
        }
    }

    if (showSleepTimerSheet) {
        ModalBottomSheet(onDismissRequest = { showSleepTimerSheet = false }) {
            SoundoSystemBars()
            val sleepTimerState by remember {
                PlayerRepository.hostState
                    .map { it.sleepTimerRemainingSeconds to it.sleepTimerEndOfTrack }
                    .distinctUntilChanged()
            }.collectAsStateWithLifecycle(initialValue = null to false)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(SoundoSpacing.xl),
                verticalArrangement = Arrangement.spacedBy(SoundoSpacing.l),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(stringResource(R.string.player_sleep_timer), style = SoundoTypography.screenTitle, color = SoundoColors.textPrimary)
                        Text(stringResource(R.string.player_sleep_description), style = SoundoTypography.bodySmall, color = SoundoColors.textSecondary)
                    }
                    SleepTimerStatusBadge(sleepTimerState)
                }

                val presets = listOf(15, 30, 45, 60, 90)

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.s),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    item {
                        Surface(
                            onClick = {
                                SoundoHaptics.success(view)
                                PlayerRepository.setSleepTimerEndOfTrack()
                                showSleepTimerSheet = false
                            },
                            shape = RoundedCornerShape(SoundoRadius.medium),
                            color = if (sleepTimerState.second) SoundoColors.primary.copy(alpha = 0.2f) else SoundoColors.surfaceElevated,
                            border = if (sleepTimerState.second) BorderStroke(1.dp, SoundoColors.primary) else null,
                        ) {
                            Text(
                                text = stringResource(R.string.player_timer_end),
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                style = SoundoTypography.body.copy(fontWeight = FontWeight.SemiBold),
                                color = if (sleepTimerState.second) SoundoColors.primary else SoundoColors.textPrimary,
                            )
                        }
                    }
                    items(presets, key = { it }) { minutes ->
                        val isActive = playerState.sleepTimerMinutes == minutes
                        Surface(
                            onClick = {
                                SoundoHaptics.success(view)
                                PlayerRepository.setSleepTimer(minutes)
                                showSleepTimerSheet = false
                            },
                            shape = RoundedCornerShape(SoundoRadius.medium),
                            color = if (isActive) SoundoColors.primary.copy(alpha = 0.2f) else SoundoColors.surfaceElevated,
                            border = if (isActive) BorderStroke(1.dp, SoundoColors.primary) else null,
                        ) {
                            Text(
                                text = stringResource(R.string.player_timer_minutes, minutes),
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                style = SoundoTypography.body.copy(fontWeight = FontWeight.Medium),
                                color = if (isActive) SoundoColors.primary else SoundoColors.textPrimary,
                            )
                        }
                    }
                }

                val remainingSeconds = sleepTimerState.first
                if ((remainingSeconds != null && remainingSeconds > 0) || sleepTimerState.second) {
                    Button(
                        onClick = {
                            SoundoHaptics.toggle(view, false)
                            PlayerRepository.cancelSleepTimer()
                            showSleepTimerSheet = false
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SoundoColors.error.copy(alpha = 0.15f),
                            contentColor = SoundoColors.error,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.player_timer_cancel))
                    }
                }

                Spacer(Modifier.height(SoundoSpacing.m))
            }
        }
    }

    if (showSpeedSheet) {
        ModalBottomSheet(onDismissRequest = { showSpeedSheet = false }) {
            SoundoSystemBars()
            val sleepTimerState by remember {
                PlayerRepository.hostState
                    .map { it.sleepTimerRemainingSeconds to it.sleepTimerEndOfTrack }
                    .distinctUntilChanged()
            }.collectAsStateWithLifecycle(initialValue = null to false)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(SoundoSpacing.xl),
                verticalArrangement = Arrangement.spacedBy(SoundoSpacing.m),
            ) {
                Text(
                    text = stringResource(R.string.playback_speed),
                    style = SoundoTypography.screenTitle,
                    color = SoundoColors.textPrimary,
                )
                val speeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.s),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    items(speeds, key = { it }) { speed ->
                        val isSelected = playerState.playbackSpeed == speed
                        Surface(
                            onClick = {
                                if (!isSelected) SoundoHaptics.segmentChange(view)
                                PlayerRepository.setPlaybackSpeed(speed)
                                showSpeedSheet = false
                            },
                            shape = RoundedCornerShape(SoundoRadius.medium),
                            color = if (isSelected) SoundoColors.primary else SoundoColors.surface,
                            border = if (!isSelected) androidx.compose.foundation.BorderStroke(1.dp, SoundoColors.outline) else null,
                        ) {
                            Text(
                                text = "${speed}x",
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                                style = SoundoTypography.body.copy(fontWeight = FontWeight.Bold),
                                color = if (isSelected) Color.White else SoundoColors.textPrimary,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(SoundoSpacing.m))
            }
        }
    }
}
