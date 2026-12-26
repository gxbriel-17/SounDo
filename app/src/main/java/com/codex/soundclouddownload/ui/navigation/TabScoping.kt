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

internal enum class AppTab { Download, Library }
internal enum class PlayerPresentationState { COLLAPSED, EXPANDED }

internal val LocalIsTabActiveState = compositionLocalOf<State<Boolean>?> { null }
internal const val POST_TAB_TRANSITION_WORK_DELAY_MS = 650L

/** Retain the last value while hidden without invalidating the whole screen on tab changes. */
@Composable
internal fun <T> Flow<T>.collectAsTabActiveState(initial: T): State<T> {
    val source = this
    val activeState = LocalIsTabActiveState.current
    val valueState = remember(source) { mutableStateOf(initial) }
    LaunchedEffect(source, activeState) {
        if (activeState == null) {
            source.collect { valueState.value = it }
        } else {
            snapshotFlow { activeState.value }.collectLatest { isActive ->
                if (isActive) {
                    source.collect { valueState.value = it }
                }
            }
        }
    }
    return valueState
}

@Composable
internal fun TabScopedBackHandler(
    enabled: Boolean,
    onBack: () -> Unit,
) {
    val activeState = LocalIsTabActiveState.current
    val isActive = activeState?.value ?: true
    BackHandler(enabled = isActive && enabled, onBack = onBack)
}

@Composable
internal fun TabSlot(
    activeState: State<Boolean>,
    compositingStrategy: CompositingStrategy = CompositingStrategy.Auto,
    content: @Composable () -> Unit,
) {
    val transition = updateTransition(activeState.value, label = "tabSlotTransition")
    val progress = transition.animateFloat(
        transitionSpec = { tween(if (targetState) 220 else 180) },
        label = "tabSlotProgress",
    ) { active -> if (active) 1f else 0f }
    val targetActive = transition.targetState
    val shouldRemainLaidOut = transition.currentState || targetActive || transition.isRunning
    val slotModifier = if (shouldRemainLaidOut) {
        Modifier
            .graphicsLayer {
                // Read animated state in the layer block to avoid recomposing each tab tree
                // on every animation frame.
                this.compositingStrategy = compositingStrategy
                val currentProgress = progress.value
                alpha = currentProgress
                val offsetFraction = if (targetActive) 1f - currentProgress else -currentProgress
                translationX = size.width * offsetFraction / 14f
            }
            .zIndex(if (targetActive) 1f else 0f)
    } else {
        HiddenTabModifier
    }
    CompositionLocalProvider(LocalIsTabActiveState provides activeState) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(slotModifier)
                .then(if (targetActive) Modifier else Modifier.clearAndSetSemantics {}),
        ) {
            content()
        }
    }
}

private val HiddenTabModifier: Modifier = Modifier
    .layout { _, _ -> layout(0, 0) {} }
    .clearAndSetSemantics {}
