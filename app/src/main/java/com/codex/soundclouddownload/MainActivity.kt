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

private enum class AppTab { Download, Library }
private enum class LibraryTab { Tracks, Playlists, Artists }
private enum class LibrarySource { All, Downloads, Device }
private enum class TrackSortOrder(val titleRes: Int) {
    DATE_DESC(R.string.sort_newest),
    DATE_ASC(R.string.sort_oldest),
    TITLE_ASC(R.string.sort_title),
    ARTIST_ASC(R.string.sort_artist),
    DURATION_DESC(R.string.sort_duration),
}
private enum class AppThemeMode { Dark, Light, Mint }
private enum class PlayerPresentationState { COLLAPSED, EXPANDED }

private fun libraryContentBottomPadding(hasPlayer: Boolean, hasSelection: Boolean): Dp = when {
    hasPlayer && hasSelection -> 184.dp
    hasPlayer || hasSelection -> 104.dp
    else -> SoundoSpacing.xxl
}

private fun hasAudioLibraryPermission(context: android.content.Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
    val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}

private fun audioLibraryPermissionName(): String =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

private data class ArtistUiModel(
    val name: String,
    val tracks: List<TrackUiModel>,
    val artworkUrl: String?,
)

private fun filterAndSortLibraryTracks(
    tracks: List<TrackUiModel>,
    query: String,
    sortOrder: TrackSortOrder,
): List<TrackUiModel> {
    val base = tracks.filter {
        query.isBlank() || it.title.contains(query, true) || it.artist.contains(query, true)
    }
    return when (sortOrder) {
        TrackSortOrder.DATE_DESC -> base.sortedByDescending { it.createdAt }
        TrackSortOrder.DATE_ASC -> base.sortedBy { it.createdAt }
        TrackSortOrder.TITLE_ASC -> base.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
        TrackSortOrder.ARTIST_ASC -> base.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.artist })
        TrackSortOrder.DURATION_DESC -> base.sortedByDescending { it.durationMs }
    }
}

private fun groupLibraryArtists(
    tracks: List<TrackUiModel>,
    unknownArtistLabel: String,
): List<ArtistUiModel> = tracks
    .groupBy { it.artist.ifBlank { unknownArtistLabel } }
    .map { (artistName, artistTracks) ->
        ArtistUiModel(
            name = artistName,
            tracks = artistTracks,
            artworkUrl = artistTracks.firstOrNull { !it.artworkSource.isNullOrBlank() }?.artworkSource,
        )
    }
    .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })

class MainActivity : AppCompatActivity() {
    private val permissionActionViewModel: PermissionActionViewModel by viewModels()
    override fun onStart() {
        super.onStart()
        trace("SounDo:MainOnStartConnect") {
            StartupCoordinator.connectForWarmStart(this)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        trace("SounDo:MainOnCreate") {
            installSplashScreen()
            super.onCreate(savedInstanceState)
            consumeSharedText(intent)
            lifecycleScope.launch { SettingsRepository.initializeLanguage(this@MainActivity) }
            trace("SounDo:MainSetContent") {
                setContent {
                    SoundoApp(permissionActionViewModel)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeSharedText(intent)
    }

    private fun consumeSharedText(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val sharedText = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty()
        val sharedUrl = SharedUrlParser.firstSupportedUrl(sharedText) ?: return
        DownloadScreenState.input = sharedUrl
        DownloadScreenState.pendingSharedUrl = sharedUrl
        intent.removeExtra(Intent.EXTRA_TEXT)
    }
}

@OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
)
private val LocalIsTabActiveState = compositionLocalOf<State<Boolean>?> { null }
private const val POST_TAB_TRANSITION_WORK_DELAY_MS = 650L

/** Retain the last value while hidden without invalidating the whole screen on tab changes. */
@Composable
private fun <T> Flow<T>.collectAsTabActiveState(initial: T): State<T> {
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
private fun TabScopedBackHandler(
    enabled: Boolean,
    onBack: () -> Unit,
) {
    val activeState = LocalIsTabActiveState.current
    val isActive = activeState?.value ?: true
    BackHandler(enabled = isActive && enabled, onBack = onBack)
}

@Composable
private fun TabSlot(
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

@Composable
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
private fun SoundoApp(permissionActionViewModel: PermissionActionViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val view = LocalView.current
    val languageState = SettingsRepository.language(context).collectAsState(initial = null)
    val persistedThemeState = SettingsRepository.theme(context).collectAsState(initial = null)
    val settingsLoaded = languageState.value != null && persistedThemeState.value != null
    val language = languageState.value ?: SettingsRepository.LANGUAGE_RU
    val persistedTheme = persistedThemeState.value ?: SettingsRepository.THEME_DARK
    ReportDrawnWhen { settingsLoaded }
    val themeMode = when (persistedTheme) {
        SettingsRepository.THEME_LIGHT -> AppThemeMode.Light
        SettingsRepository.THEME_MINT -> AppThemeMode.Mint
        else -> AppThemeMode.Dark
    }

    val activeColorScheme = when (themeMode) {
        AppThemeMode.Light -> SoundoLightColorScheme
        AppThemeMode.Mint -> SoundoMintColorScheme
        AppThemeMode.Dark -> SoundoDarkColorScheme
    }

    MaterialTheme(colorScheme = activeColorScheme) {
        SoundoSystemBars()
        var selectedTab by rememberSaveable { mutableStateOf(AppTab.Download) }
        var hasVisitedLibrary by rememberSaveable { mutableStateOf(false) }
        var mainBannerReady by rememberSaveable { mutableStateOf(false) }
        var hasVisitedLibraryBanner by rememberSaveable { mutableStateOf(false) }
        var showSettings by rememberSaveable { mutableStateOf(false) }
        var permissionRequestInFlight by rememberSaveable { mutableStateOf(false) }
        var permissionRefresh by remember { mutableIntStateOf(0) }
        var permissionPromptCapability by rememberSaveable { mutableStateOf<PermissionCapability?>(null) }
        var permissionSettingsCapability by rememberSaveable { mutableStateOf<PermissionCapability?>(null) }
        var showSettingsNetworkLab by rememberSaveable { mutableStateOf(false) }

        var showProDialog by rememberSaveable { mutableStateOf(false) }
        val proStatus by com.gxbriel.soundo.pro.ProEntitlementRepository.status.collectAsState()
        val proInitialized by com.gxbriel.soundo.pro.ProEntitlementRepository.initialized.collectAsState()
        val isProActive = proStatus is com.gxbriel.soundo.pro.ProLicenseStatus.Pro
        val proScope = rememberCoroutineScope()
        var proOrder by remember { mutableStateOf<com.gxbriel.soundo.pro.YooKassaOrder?>(null) }
        var recoveryCode by rememberSaveable { mutableStateOf<String?>(null) }
        var confirmationRequest by remember { mutableStateOf<com.gxbriel.soundo.pro.YooKassaResult?>(null) }
        var lastConfirmationUrl by rememberSaveable { mutableStateOf<String?>(null) }
        val permissionRefreshSnapshot = permissionRefresh
        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    if (lastConfirmationUrl != null) {
                        proScope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    com.gxbriel.soundo.pro.ProEntitlementRepository.refreshPending(context)
                                }
                            } catch (error: kotlinx.coroutines.CancellationException) {
                                throw error
                            } catch (error: Exception) {
                                com.gxbriel.soundo.pro.ProEntitlementRepository.reportCheckoutFailure()
                            }
                        }
                    }
                    permissionRequestInFlight = false
                    PermissionCoordinator.syncGrantedPermissions(context)
                    permissionRefresh++
                    val storageGranted = PermissionCoordinator.isGranted(context, PermissionCapability.DOWNLOAD_STORAGE)
                    val settingsCapability = permissionSettingsCapability
                    permissionSettingsCapability = null
                    if (!storageGranted && settingsCapability == PermissionCapability.DOWNLOAD_STORAGE) {
                        permissionActionViewModel.cancelPendingAction()
                    }
                    if (settingsCapability == PermissionCapability.AUDIO_LIBRARY &&
                        PermissionCoordinator.isGranted(context, PermissionCapability.AUDIO_LIBRARY)
                    ) {
                        LibraryRepository.syncFromStorageAsync(context, force = true)
                    }
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }
        val audioLibraryPermissionGranted = remember(context, permissionRefreshSnapshot) {
            PermissionCoordinator.isGranted(context, PermissionCapability.AUDIO_LIBRARY)
        }
        val downloadStoragePermissionGranted = remember(context, permissionRefreshSnapshot) {
            PermissionCoordinator.isGranted(context, PermissionCapability.DOWNLOAD_STORAGE)
        }
        val downloadNotificationsGranted = remember(context, permissionRefreshSnapshot) {
            PermissionCoordinator.isGranted(context, PermissionCapability.DOWNLOAD_NOTIFICATIONS)
        }

        val confirmationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            proScope.launch {
                var waitMs = 700L
                repeat(8) {
                    val result = runCatching {
                        withContext(Dispatchers.IO) { com.gxbriel.soundo.pro.ProEntitlementRepository.refreshPending(context) }
                    }.getOrNull()
                    if (result?.confirmationUrl != null && result.confirmationUrl != lastConfirmationUrl) {
                        confirmationRequest = result
                        return@launch
                    }
                    if (com.gxbriel.soundo.pro.ProEntitlementRepository.isProActive || result?.status == "canceled") return@launch
                    delay(waitMs)
                    waitMs = (waitMs * 2).coerceAtMost(8_000L)
                }
                com.gxbriel.soundo.pro.ProEntitlementRepository.reportCheckoutFailure()
            }
        }
        val tokenizationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val tokenization = if (result.resultCode == Activity.RESULT_OK && result.data != null) {
                runCatching { Checkout.createTokenizationResult(result.data!!) }.getOrNull()
            } else null
            if (tokenization == null) {
                if (result.resultCode == Activity.RESULT_CANCELED) {
                    com.gxbriel.soundo.pro.ProEntitlementRepository.cancelTokenization()
                } else {
                    com.gxbriel.soundo.pro.ProEntitlementRepository.reportCheckoutFailure()
                }
            } else {
                proScope.launch {
                    val order = proOrder ?: withContext(Dispatchers.IO) {
                        com.gxbriel.soundo.pro.ProEntitlementRepository.currentOrder(context)
                    }
                    if (order == null) {
                        com.gxbriel.soundo.pro.ProEntitlementRepository.reportCheckoutFailure()
                        return@launch
                    }
                    proOrder = order
                    val payment = runCatching {
                        withContext(Dispatchers.IO) {
                            com.gxbriel.soundo.pro.ProEntitlementRepository.submitPayment(context, order, tokenization.paymentToken)
                        }
                    }.getOrNull()
                    if (payment?.confirmationUrl != null) confirmationRequest = payment
                    else if (payment?.status == "pending") {
                        var waitMs = 900L
                        repeat(8) {
                            delay(waitMs)
                            val status = runCatching {
                                withContext(Dispatchers.IO) { com.gxbriel.soundo.pro.ProEntitlementRepository.refreshPending(context) }
                            }.getOrNull()
                            if (status?.confirmationUrl != null && status.confirmationUrl != lastConfirmationUrl) {
                                confirmationRequest = status
                                return@launch
                            }
                            if (com.gxbriel.soundo.pro.ProEntitlementRepository.isProActive || status?.status == "canceled") return@launch
                            waitMs = (waitMs * 2).coerceAtMost(8_000L)
                        }
                        com.gxbriel.soundo.pro.ProEntitlementRepository.reportCheckoutFailure()
                    }
                }
            }
        }

        LaunchedEffect(proInitialized) {
            if (proInitialized) {
                recoveryCode = withContext(Dispatchers.IO) {
                    com.gxbriel.soundo.pro.ProEntitlementRepository.recoveryCode(context)
                }
                val resumed = runCatching {
                    withContext(Dispatchers.IO) { com.gxbriel.soundo.pro.ProEntitlementRepository.refreshPending(context) }
                }.getOrNull()
                if (resumed?.confirmationUrl != null) confirmationRequest = resumed
            }
        }

        LaunchedEffect(confirmationRequest) {
            val request = confirmationRequest ?: return@LaunchedEffect
            val type = when (request.paymentMethodType?.lowercase()) {
                "sberbank" -> PaymentMethodType.SBERBANK
                "sbp" -> PaymentMethodType.SBP
                "yoo_money" -> PaymentMethodType.YOO_MONEY
                else -> PaymentMethodType.BANK_CARD
            }
            val activity = context as? Activity
            if (activity == null) {
                com.gxbriel.soundo.pro.ProEntitlementRepository.reportCheckoutFailure()
                return@LaunchedEffect
            }
            confirmationRequest = null
            lastConfirmationUrl = request.confirmationUrl
            val confirmationUrl = request.confirmationUrl
            if (confirmationUrl.isNullOrBlank()) {
                com.gxbriel.soundo.pro.ProEntitlementRepository.reportCheckoutFailure()
                return@LaunchedEffect
            }
            if (request.checkoutFlow == "smart") {
                val uri = Uri.parse(confirmationUrl)
                val host = uri.host?.lowercase().orEmpty()
                if (uri.scheme != "https" || !(host == "yoomoney.ru" || host.endsWith(".yoomoney.ru") ||
                    host == "yookassa.ru" || host.endsWith(".yookassa.ru")) || uri.userInfo != null) {
                    com.gxbriel.soundo.pro.ProEntitlementRepository.reportCheckoutFailure()
                    return@LaunchedEffect
                }
                runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                    .onFailure { com.gxbriel.soundo.pro.ProEntitlementRepository.reportCheckoutFailure() }
                return@LaunchedEffect
            }
            val confirmationIntent = runCatching {
                Checkout.createConfirmationIntent(
                    activity,
                    confirmationUrl,
                    type,
                    BuildConfig.YOOKASSA_CLIENT_KEY,
                    BuildConfig.YOOKASSA_SHOP_ID,
                )
            }.getOrNull()
            if (confirmationIntent == null) {
                com.gxbriel.soundo.pro.ProEntitlementRepository.reportCheckoutFailure()
                return@LaunchedEffect
            }
            runCatching { confirmationLauncher.launch(confirmationIntent) }
                .onFailure { com.gxbriel.soundo.pro.ProEntitlementRepository.reportCheckoutFailure() }
        }
        var playerPresentation by rememberSaveable { mutableStateOf(PlayerPresentationState.COLLAPSED) }
        var bottomChromeHeightPx by remember { mutableIntStateOf(0) }
        val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            permissionRequestInFlight = false
            permissionRefresh++
            if (result.isEmpty()) return@rememberLauncherForActivityResult
            PermissionCoordinator.syncGrantedPermissions(context)
            val audioPermission = PermissionCoordinator.permissionsFor(PermissionCapability.AUDIO_LIBRARY, Build.VERSION.SDK_INT).firstOrNull()
            if (audioPermission != null && result[audioPermission] == true) {
                LibraryRepository.syncFromStorageAsync(context, force = true)
            }
            val deniedKeys = result.filterValues { !it }.keys
            if (deniedKeys.isNotEmpty()) {
                PermissionCoordinator.recordConfirmedDenials(context, deniedKeys)
                val denied = deniedKeys.first()
                val deniedCapability = PermissionCoordinator.capabilityForPermission(denied, Build.VERSION.SDK_INT)
                if (deniedCapability != null) {
                    val activity = context as? Activity
                    val decision = PermissionCoordinator.requestDecision(
                        granted = false,
                        confirmedDenials = PermissionCoordinator.confirmedDenials(context, denied),
                        shouldShowRationale = activity?.shouldShowRequestPermissionRationale(denied) == true,
                    )
                    if (deniedCapability == PermissionCapability.DOWNLOAD_STORAGE ||
                        decision == PermissionDecision.OPEN_SETTINGS
                    ) {
                        permissionPromptCapability = deniedCapability
                    }
                }
            }
        }

        fun launchPermissionRequest(permissions: Collection<String>) {
            val missing = PermissionCoordinator.missing(context, permissions)
            if (missing.isEmpty()) {
                permissionRefresh++
                return
            }
            if (permissionRequestInFlight) return
            permissionRequestInFlight = true
            permissionLauncher.launch(missing.toTypedArray())
        }

        fun requestCapability(capability: PermissionCapability) {
            val permissions = PermissionCoordinator.permissionsFor(capability, Build.VERSION.SDK_INT)
            if (permissions.isEmpty()) {
                if (capability == PermissionCapability.DOWNLOAD_NOTIFICATIONS &&
                    !PermissionCoordinator.isGranted(context, capability)
                ) {
                    permissionPromptCapability = capability
                }
                return
            }
            val missing = PermissionCoordinator.missing(context, permissions)
            if (missing.isEmpty()) {
                permissionRefresh++
                if (capability == PermissionCapability.AUDIO_LIBRARY) {
                    LibraryRepository.syncFromStorageAsync(context, force = true)
                } else if (capability == PermissionCapability.DOWNLOAD_NOTIFICATIONS &&
                    !PermissionCoordinator.isGranted(context, capability)
                ) {
                    permissionPromptCapability = capability
                }
                return
            }
            val activity = context as? Activity
            val permission = missing.first()
            when (
                PermissionCoordinator.requestDecision(
                    granted = false,
                    confirmedDenials = PermissionCoordinator.confirmedDenials(context, permission),
                    shouldShowRationale = activity?.shouldShowRequestPermissionRationale(permission) == true,
                )
            ) {
                PermissionDecision.REQUEST -> launchPermissionRequest(missing)
                PermissionDecision.DENIED,
                PermissionDecision.SHOW_RATIONALE,
                PermissionDecision.OPEN_SETTINGS -> permissionPromptCapability = capability
                PermissionDecision.GRANTED,
                PermissionDecision.NOT_REQUIRED -> Unit
            }
        }

        DisposableEffect(view, context) {
            var reported = false
            lateinit var listener: ViewTreeObserver.OnPreDrawListener
            listener = ViewTreeObserver.OnPreDrawListener {
                if (!reported) {
                    reported = true
                    view.post { StartupCoordinator.onFirstInteractiveFrame(context) }
                    if (view.viewTreeObserver.isAlive) {
                        view.viewTreeObserver.removeOnPreDrawListener(listener)
                    }
                }
                true
            }
            view.viewTreeObserver.addOnPreDrawListener(listener)
            onDispose {
                if (view.viewTreeObserver.isAlive) {
                    view.viewTreeObserver.removeOnPreDrawListener(listener)
                }
            }
        }

        LaunchedEffect(selectedTab) {
            if (selectedTab == AppTab.Download && !mainBannerReady) {
                delay(POST_TAB_TRANSITION_WORK_DELAY_MS)
                mainBannerReady = true
            } else if (selectedTab == AppTab.Library) {
                // Keep ad decoding and MediaStore reconciliation out of the navigation frames.
                // Cancel the work if the user leaves before the tab has settled.
                delay(POST_TAB_TRANSITION_WORK_DELAY_MS)
                hasVisitedLibraryBanner = true
                LibraryRepository.syncFromStorageAsync(context)
            }
        }

        LaunchedEffect(DownloadScreenState.pendingSharedUrl) {
            if (DownloadScreenState.pendingSharedUrl != null) {
                selectedTab = AppTab.Download
                playerPresentation = PlayerPresentationState.COLLAPSED
            }
        }

        BackHandler(enabled = playerPresentation == PlayerPresentationState.EXPANDED) {
            playerPresentation = PlayerPresentationState.COLLAPSED
        }

        Box(modifier = Modifier.fillMaxSize()) {
            SoundoAnimatedAuroraBackground(
                glowIntensity = if (selectedTab == AppTab.Download) 1f else 0.55f,
                paused = playerPresentation == PlayerPresentationState.EXPANDED,
                modifier = Modifier.fillMaxSize(),
            )
            Scaffold(
                containerColor = Color.Transparent,
                bottomBar = {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color.Transparent)
                                .testTag("bottom_chrome")
                                .onSizeChanged { bottomChromeHeightPx = it.height }
                                .navigationBarsPadding()
                                .padding(horizontal = SoundoSpacing.l)
                                .padding(top = 4.dp, bottom = SoundoSpacing.s),
                            verticalArrangement = Arrangement.spacedBy(SoundoSpacing.s),
                        ) {
                            SoundoBottomNavigationBar(
                                selectedIndex = if (selectedTab == AppTab.Download) 0 else 1,
                                onSelect = {
                                    val targetTab = if (it == 0) AppTab.Download else AppTab.Library
                                    if (targetTab == AppTab.Library) hasVisitedLibrary = true
                                    selectedTab = targetTab
                                },
                                downloadLabel = stringResource(R.string.home_tab),
                            )
                            if (proInitialized && !isProActive) {
                                if (AdManager.enabled) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(50.dp),
                                    ) {
                                        AdBannerHost(
                                            placement = AdPlacement.MainBanner,
                                            modifier = Modifier.fillMaxWidth().height(50.dp),
                                            active = selectedTab == AppTab.Download,
                                            loadEnabled = mainBannerReady,
                                        )
                                        AdBannerHost(
                                            placement = AdPlacement.LibraryBanner,
                                            modifier = Modifier.fillMaxWidth().height(50.dp),
                                            active = selectedTab == AppTab.Library,
                                            loadEnabled = hasVisitedLibraryBanner,
                                        )
                                    }
                                }
                            }
                        }
                },
            ) { padding ->
                val isDownloadActive = remember { derivedStateOf { selectedTab == AppTab.Download } }
                val isLibraryActive = remember { derivedStateOf { selectedTab == AppTab.Library } }
                val tabCompositingStrategy = CompositingStrategy.ModulateAlpha
                val openSettings = remember { { showSettings = true } }
                val openPro = remember { { showProDialog = true } }
                val openPlayer = remember { { playerPresentation = PlayerPresentationState.EXPANDED } }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                ) {
                    TabSlot(
                        activeState = isDownloadActive,
                        compositingStrategy = tabCompositingStrategy,
                    ) {
                        DownloadScreen(
                            permissionActionViewModel = permissionActionViewModel,
                            onSettingsClick = openSettings,
                            onRequestPermission = { capability -> requestCapability(capability) },
                            audioLibraryPermissionGranted = audioLibraryPermissionGranted,
                            downloadStoragePermissionGranted = downloadStoragePermissionGranted,
                            permissionRefresh = permissionRefreshSnapshot,
                            isProActive = isProActive,
                            onProClick = openPro,
                        )
                    }
                    if (hasVisitedLibrary) {
                        TabSlot(
                            activeState = isLibraryActive,
                            compositingStrategy = tabCompositingStrategy,
                        ) {
                            LibraryScreen(
                                onOpenUnfinishedDownload = { id ->
                                    DownloadScreenState.requestedSessionId = id
                                    selectedTab = AppTab.Download
                                },
                                onSettingsClick = openSettings,
                                onRequestAudioAccess = { requestCapability(PermissionCapability.AUDIO_LIBRARY) },
                                audioAccessGranted = audioLibraryPermissionGranted,
                                permissionRefresh = permissionRefreshSnapshot,
                                isProActive = isProActive,
                                onProClick = openPro,
                                onOpenPlayer = openPlayer,
                            )
                        }
                    }
                    com.gxbriel.soundo.ui.components.SoundoStaticHeaderActions(
                        isProActive = isProActive,
                        onProClick = openPro,
                        onSettingsClick = openSettings,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(
                                top = SoundoSpacing.headerTopGap + SoundoSpacing.s,
                                end = SoundoSpacing.outerHorizontal,
                            )
                            .zIndex(4f),
                    )
                }
            }

            UnifiedPlayerHost(
                presentationState = playerPresentation,
                bottomChromeHeightPx = bottomChromeHeightPx.toFloat(),
                onPresentationChange = { playerPresentation = it },
            )
        }

        if (showSettings) {
            SettingsSheet(
                language = language,
                themeMode = themeMode,
                isProActive = isProActive,
                audioAccessGranted = audioLibraryPermissionGranted,
                downloadStorageGranted = downloadStoragePermissionGranted,
                notificationsGranted = downloadNotificationsGranted,
                onRequestPermission = { capability -> requestCapability(capability) },
                onOpenPro = {
                    showSettings = false
                    showProDialog = true
                },
                onOpenNetworkLab = {
                    showSettings = false
                    showSettingsNetworkLab = true
                },
                onDismiss = { showSettings = false },
            )
        }

        val promptCapability = permissionPromptCapability
        if (promptCapability != null) {
            val promptPermission = PermissionCoordinator.permissionsFor(promptCapability, Build.VERSION.SDK_INT).firstOrNull()
            val runtimeGranted = PermissionCoordinator.isRuntimePermissionGranted(context, promptCapability)
            val notificationState = if (promptCapability == PermissionCapability.DOWNLOAD_NOTIFICATIONS) {
                PermissionCoordinator.notificationState(context)
            } else null
            val promptDecision = if (promptPermission != null && !runtimeGranted) {
                PermissionCoordinator.requestDecision(
                    granted = false,
                    confirmedDenials = PermissionCoordinator.confirmedDenials(context, promptPermission),
                    shouldShowRationale = (context as? Activity)?.shouldShowRequestPermissionRationale(promptPermission) == true,
                )
            } else {
                PermissionDecision.OPEN_SETTINGS
            }
            val canRetryPermission = !runtimeGranted &&
                (promptDecision == PermissionDecision.SHOW_RATIONALE || promptDecision == PermissionDecision.DENIED)
            val title = when (promptCapability) {
                PermissionCapability.AUDIO_LIBRARY -> "Доступ к музыке"
                PermissionCapability.DOWNLOAD_STORAGE -> "Доступ для сохранения"
                PermissionCapability.DOWNLOAD_NOTIFICATIONS -> if (runtimeGranted && notificationState?.appNotificationsEnabled == true && !notificationState.downloadChannelEnabled) {
                    "Канал уведомлений отключён"
                } else {
                    "Уведомления о загрузке"
                }
            }
            val message = when (promptCapability) {
                PermissionCapability.AUDIO_LIBRARY -> if (canRetryPermission) {
                    "Разрешение нужно, чтобы показывать музыку, уже сохранённую на устройстве. Ваши загруженные в СаунДо треки останутся доступны и без него."
                } else {
                    "Системный запрос больше недоступен. Откройте Настройки → Разрешения → Музыка и аудио и разрешите доступ."
                }
                PermissionCapability.DOWNLOAD_STORAGE -> if (canRetryPermission) {
                    "На этой версии Android разрешение нужно для сохранения скачанных треков в общую музыку устройства."
                } else {
                    "Откройте Настройки → Разрешения и включите доступ к памяти для сохранения треков."
                }
                PermissionCapability.DOWNLOAD_NOTIFICATIONS -> when {
                    runtimeGranted && notificationState?.appNotificationsEnabled == true && !notificationState.downloadChannelEnabled ->
                        "Разрешение выдано, но канал «Загрузка треков» отключён в настройках уведомлений. Включите его, чтобы видеть прогресс."
                    runtimeGranted && notificationState?.appNotificationsEnabled == false ->
                        "Разрешение выдано, но уведомления приложения отключены в настройках системы. Скачивание продолжит работать и без них."
                    canRetryPermission ->
                        "Разрешите уведомления, чтобы видеть ход загрузок. Это не влияет на скачивание."
                    else ->
                        "Откройте Настройки → Уведомления и включите уведомления для СаунДо."
                }
            }
            AlertDialog(
                onDismissRequest = {
                    permissionPromptCapability = null
                    if (promptCapability == PermissionCapability.DOWNLOAD_STORAGE) permissionActionViewModel.cancelPendingAction()
                },
                title = { Text(title) },
                text = { Text(message) },
                confirmButton = {
                    TextButton(onClick = {
                        permissionPromptCapability = null
                        if (promptPermission != null && canRetryPermission) {
                            launchPermissionRequest(listOf(promptPermission))
                        } else {
                            permissionSettingsCapability = promptCapability
                            val intent = when {
                                promptCapability == PermissionCapability.DOWNLOAD_NOTIFICATIONS &&
                                    runtimeGranted && notificationState?.appNotificationsEnabled == true &&
                                    !notificationState.downloadChannelEnabled ->
                                    PermissionCoordinator.channelSettingsIntent(context)
                                promptCapability == PermissionCapability.DOWNLOAD_NOTIFICATIONS ->
                                    PermissionCoordinator.notificationSettingsIntent(context)
                                else -> PermissionCoordinator.appSettingsIntent(context)
                            }
                            runCatching { context.startActivity(intent) }
                                .onFailure {
                                    permissionSettingsCapability = null
                                    if (promptCapability == PermissionCapability.DOWNLOAD_STORAGE) {
                                        permissionActionViewModel.cancelPendingAction()
                                    }
                                }
                        }
                    }) { Text(if (canRetryPermission) "Повторить запрос" else "Открыть настройки") }
                },
                dismissButton = {
                    TextButton(onClick = {
                        permissionPromptCapability = null
                        if (promptCapability == PermissionCapability.DOWNLOAD_STORAGE) permissionActionViewModel.cancelPendingAction()
                    }) { Text("Позже") }
                },
            )
        }
        if (showSettingsNetworkLab) {
            ModalBottomSheet(
                onDismissRequest = { showSettingsNetworkLab = false },
                containerColor = MaterialTheme.colorScheme.background,
                dragHandle = null,
            ) {
                SoundoSystemBars()
                NetworkLabScreen(
                    context = context,
                    onDismiss = { showSettingsNetworkLab = false },
                )
            }

        }

        val startProCheckout: () -> Unit = {
            com.gxbriel.soundo.pro.ProEntitlementRepository.checkoutDiagnostic("checkout_requested")
            proScope.launch {
                val activity = context as? Activity
                if (activity == null) {
                    com.gxbriel.soundo.pro.ProEntitlementRepository.reportCheckoutFailure()
                    return@launch
                }
                val session = withContext(Dispatchers.IO) {
                    com.gxbriel.soundo.pro.ProEntitlementRepository.preparePurchase(context)
                } ?: return@launch
                proOrder = session.order
                recoveryCode = session.recoveryCode
                if (session.existingResult?.status == "pending") {
                    session.existingResult.confirmationUrl?.let { confirmationRequest = session.existingResult }
                    return@launch
                }
                if (!com.gxbriel.soundo.pro.ProEntitlementRepository.usesSmartPaymentFor(
                        serverCheckoutFlow = session.existingResult?.checkoutFlow,
                    )
                ) {
                    val params = com.gxbriel.soundo.pro.ProEntitlementRepository.buildPaymentParameters(
                        title = context.getString(R.string.pro_title),
                        subtitle = context.getString(R.string.pro_one_time_caption),
                    )
                    runCatching { tokenizationLauncher.launch(Checkout.createTokenizeIntent(activity, params)) }
                        .onFailure { com.gxbriel.soundo.pro.ProEntitlementRepository.reportCheckoutFailure() }
                    return@launch
                }
                val payment = try {
                    withContext(Dispatchers.IO) {
                        com.gxbriel.soundo.pro.ProEntitlementRepository.submitSmartPayment(context, session.order)
                    }
                } catch (error: kotlinx.coroutines.CancellationException) {
                    throw error
                } catch (error: Exception) {
                    com.gxbriel.soundo.pro.ProEntitlementRepository.checkoutFailureDiagnostic(error)
                    com.gxbriel.soundo.pro.ProEntitlementRepository.reportCheckoutFailure()
                    showProDialog = true
                    null
                }
                if (payment?.confirmationUrl != null) confirmationRequest = payment
                else if (payment?.status == "succeeded") {
                    withContext(Dispatchers.IO) {
                        com.gxbriel.soundo.pro.ProEntitlementRepository.refreshPending(context)
                    }
                }
            }
        }

        if (showProDialog) {
            com.gxbriel.soundo.ui.components.SoundoProDialog(
                status = proStatus,
                recoveryCode = recoveryCode,
                onCheckPaymentClick = {
                    proScope.launch {
                        lastConfirmationUrl = null
                        val result = runCatching {
                            withContext(Dispatchers.IO) { com.gxbriel.soundo.pro.ProEntitlementRepository.refreshPending(context) }
                        }.getOrNull()
                        if (result?.confirmationUrl != null && result.confirmationUrl != lastConfirmationUrl) confirmationRequest = result
                    }
                },
                onRetryPaymentClick = {
                    com.gxbriel.soundo.pro.ProEntitlementRepository.checkoutDiagnostic("retry_clicked")
                    proScope.launch {
                        lastConfirmationUrl = null
                        val result = try {
                            withContext(Dispatchers.IO) {
                                com.gxbriel.soundo.pro.ProEntitlementRepository.refreshPending(
                                    context,
                                    retryUncertainPayment = true,
                                )
                            }
                        } catch (error: kotlinx.coroutines.CancellationException) {
                            throw error
                        } catch (error: Exception) {
                            if (BuildConfig.DEBUG) {
                                android.util.Log.w("SounDoCheckout", "retry failed: ${error.javaClass.simpleName}")
                            }
                            com.gxbriel.soundo.pro.ProEntitlementRepository.reportCheckoutFailure()
                            null
                        }
                        if (com.gxbriel.soundo.pro.canStartNewTokenization(result?.status)) {
                            startProCheckout()
                        } else if (result?.confirmationUrl != null && result.confirmationUrl != lastConfirmationUrl) {
                            confirmationRequest = result
                        }
                    }
                },
                onBuyClick = startProCheckout,
                onRestoreClick = { code ->
                    proScope.launch {
                        val result = withContext(Dispatchers.IO) {
                            com.gxbriel.soundo.pro.ProEntitlementRepository.requestRestore(context, code)
                        }
                        recoveryCode = code.trim().uppercase()
                        if (result?.confirmationUrl != null && result.confirmationUrl != lastConfirmationUrl) {
                            confirmationRequest = result
                        }
                    }
                },
                onDismiss = {
                    com.gxbriel.soundo.pro.ProEntitlementRepository.clearNotice()
                    showProDialog = false
                },
            )
        }
    }
}

private fun isSoundCloudUrl(input: String): Boolean {
    return SoundCloudProvider.isSoundCloudUrl(input)
}

private object DownloadScreenState {
    val scope = MainScope()

    var input by mutableStateOf("")
    var metadata by mutableStateOf<SoundCloudMetadata?>(null)
    var playlistQueue by mutableStateOf<PlaylistQueue?>(null)
    var requestedSessionId by mutableStateOf<String?>(null)
    var playlistItems by mutableStateOf<List<TrackQueueItem>>(emptyList())
    var searchResults by mutableStateOf<List<TrackSearchResult>>(emptyList())
    var providerOutcomes by mutableStateOf<Map<SearchSource, ProviderSearchOutcome>>(emptyMap())
    var selectedFormat by mutableIntStateOf(0)
    val progress = MutableStateFlow(DownloadProgress())
    var isResolving by mutableStateOf(false)
    var isDownloading by mutableStateOf(false)
    var isPaused by mutableStateOf(false)
    var downloadedResult by mutableStateOf<DownloadResult?>(null)
    var error by mutableStateOf<String?>(null)
    var quickQueueIds by mutableStateOf(setOf<String>())
    var activeSingleDownloadKeys by mutableStateOf(setOf<String>())
    var completedSingleDownloads by mutableStateOf<Map<String, DownloadResult>>(emptyMap())
    var pendingSharedUrl by mutableStateOf<String?>(null)
    var resolveJob: kotlinx.coroutines.Job? = null
    var hasSubmittedSearch by mutableStateOf(false)

    fun singleDownloadKeys(trackId: String?, vararg urls: String?): Set<String> = buildSet {
        addAll(SingleDownloadIdentity.keys(trackId, *urls))
    }

    fun isSingleDownloadActive(keys: Set<String>): Boolean =
        SingleDownloadIdentity.intersects(activeSingleDownloadKeys, keys)

    fun completedSingleDownload(keys: Set<String>): DownloadResult? =
        keys.firstNotNullOfOrNull(completedSingleDownloads::get)

    fun beginSingleDownload(keys: Set<String>): Boolean {
        if (isDownloading || keys.isEmpty()) return false
        activeSingleDownloadKeys = keys
        isDownloading = true
        progress.value = DownloadProgress(
            trackId = keys.firstOrNull { it.startsWith("id:") }?.removePrefix("id:"),
            phase = DownloadPhase.PREPARING,
        )
        return true
    }

    fun addActiveSingleDownloadKeys(keys: Set<String>) {
        activeSingleDownloadKeys = activeSingleDownloadKeys + keys
    }

    fun rememberCompletedSingleDownload(keys: Set<String>, result: DownloadResult) {
        completedSingleDownloads = CompletedSingleDownloadCache.remember(completedSingleDownloads, keys, result)
    }

    fun forgetDeletedTrack(trackUri: String) {
        completedSingleDownloads = CompletedSingleDownloadCache.withoutIdentity(completedSingleDownloads, trackUri) { it.uri.toString() }
    }

    fun clearCompletedSingleDownloads() {
        completedSingleDownloads = emptyMap()
    }

    fun quickDownloadKeys(result: TrackSearchResult): Set<String> =
        SingleDownloadIdentity.keys(result.id, result.canonicalUrl)

    fun finishSingleDownload() {
        activeSingleDownloadKeys = emptySet()
        isDownloading = false
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun DownloadScreen(
    permissionActionViewModel: PermissionActionViewModel,
    onSettingsClick: () -> Unit,
    onRequestPermission: (PermissionCapability) -> Unit,
    audioLibraryPermissionGranted: Boolean,
    downloadStoragePermissionGranted: Boolean,
    permissionRefresh: Int,
    isProActive: Boolean = false,
    onProClick: (() -> Unit)? = null,
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val context = LocalContext.current
    val activity = context as? Activity
    val view = LocalView.current
    val scope = DownloadScreenState.scope
    var input by DownloadScreenState::input
    var metadata by DownloadScreenState::metadata
    var playlistQueue by DownloadScreenState::playlistQueue
    var playlistItems by DownloadScreenState::playlistItems
    var searchResults by DownloadScreenState::searchResults
    var providerOutcomes by DownloadScreenState::providerOutcomes
    var selectedFormat by DownloadScreenState::selectedFormat
    val progressFlow = remember { DownloadScreenState.progress }
    val progressState = progressFlow.collectAsTabActiveState(DownloadProgress())
    var isResolving by DownloadScreenState::isResolving
    var isDownloading by DownloadScreenState::isDownloading
    var isPaused by DownloadScreenState::isPaused
    var downloadedResult by DownloadScreenState::downloadedResult
    var error by DownloadScreenState::error
    var quickQueueIds by DownloadScreenState::quickQueueIds
    val favoritesFlow = remember(context) { LibraryRepository.observeFavoriteTrackIds(context) }
    val dismissedTipFlow = remember(context) { SettingsRepository.dismissedNetworkTip(context) }
    val dismissedTipProfileFlow = remember(context) { SettingsRepository.dismissedNetworkTipProfileId(context) }
    val networkTestAtFlow = remember(context) { SettingsRepository.networkTestAtMs(context) }
    val networkTestProfileFlow = remember(context) { SettingsRepository.networkTestProfileId(context) }
    val searchHistoryFlow = remember(context) { SettingsRepository.searchHistory(context) }
    val favoriteIds by favoritesFlow.collectAsTabActiveState(emptyList())
    val dismissedNetworkTip by dismissedTipFlow.collectAsTabActiveState(false)
    val dismissedNetworkTipProfileId by dismissedTipProfileFlow.collectAsTabActiveState(null)
    val networkTestAtMs by networkTestAtFlow.collectAsTabActiveState(null)
    val networkTestProfileId by networkTestProfileFlow.collectAsTabActiveState(null)
    val searchHistory by searchHistoryFlow.collectAsTabActiveState(emptyList())
    var showNetworkLab by rememberSaveable { mutableStateOf(false) }
    var currentNetworkProfileId by remember { mutableStateOf<String?>(null) }
    val calibrationFlow = remember { SoundCloudCalibrationManager.state }
    val calibrationState by calibrationFlow.collectAsTabActiveState(CalibrationState())
    fun requestDownloadNotificationPermission() {
        val perm = PermissionCoordinator.permissionsFor(PermissionCapability.DOWNLOAD_NOTIFICATIONS, Build.VERSION.SDK_INT).firstOrNull()
            ?: return
        val decision = PermissionCoordinator.requestDecision(
            granted = PermissionCoordinator.isRuntimePermissionGranted(context, PermissionCapability.DOWNLOAD_NOTIFICATIONS),
            confirmedDenials = PermissionCoordinator.confirmedDenials(context, perm),
            shouldShowRationale = (context as? Activity)?.shouldShowRequestPermissionRationale(perm) == true,
        )
        if (decision == PermissionDecision.REQUEST) {
            onRequestPermission(PermissionCapability.DOWNLOAD_NOTIFICATIONS)
        }
    }

    fun requireDownloadPermission(action: PendingPermissionDownloadAction): Boolean {
        if (PermissionCoordinator.isGranted(context, PermissionCapability.DOWNLOAD_STORAGE)) return true
        if (permissionActionViewModel.enqueue(action)) onRequestPermission(PermissionCapability.DOWNLOAD_STORAGE)
        return false
    }

    suspend fun replayPendingDownload(action: PendingPermissionDownloadAction) {
        requestDownloadNotificationPermission()
        when (action.type) {
            PermissionDownloadActionType.PLAYLIST,
            PermissionDownloadActionType.RETRY_PLAYLIST -> {
                val queue = DownloadScreenState.playlistQueue?.takeIf { it.sourceUrl == action.url }
                    ?: PlaylistDownloadOrchestrator.loadSession(context, action.url)?.queue
                    ?: PlaylistDownloadOrchestrator.resolveQueue(context, action.url)
                playlistQueue = queue
                playlistItems = queue.items
                isDownloading = true
                isPaused = false
                error = null
                try {
                    activity?.let { AdManager.interstitial.showBeforePlaylistDownload(it, queue.items.size) }
                    PlaylistDownloadOrchestrator.downloadPlaylist(
                        context = context,
                        queue = queue,
                        onQueueUpdate = { playlistItems = it },
                        onProgress = { DownloadScreenState.progress.value = it },
                        onPrefetchMetadata = { generation, url, metadata ->
                            if (playlistQueue?.prefetchGeneration == generation) {
                                playlistItems = PlaylistQueueStateUpdates.withPrefetchedMetadata(playlistItems, url, metadata)
                            }
                        },
                    )
                } catch (failure: Throwable) {
                    if (failure is kotlinx.coroutines.CancellationException) throw failure
                    error = failure.userMessage(context, R.string.download_track_error_fallback)
                    AppLogger.e("UI", "Restored pending playlist download failed: ${failure.message}", failure)
                } finally {
                    isDownloading = false
                    isPaused = false
                }
            }
            PermissionDownloadActionType.QUICK_TRACK,
            PermissionDownloadActionType.TRACK_CARD -> {
                val initialKeys = DownloadScreenState.singleDownloadKeys(action.sourceId ?: action.url, action.url)
                if (!DownloadScreenState.beginSingleDownload(initialKeys)) return
                val isQuick = action.type == PermissionDownloadActionType.QUICK_TRACK
                if (isQuick) quickQueueIds = quickQueueIds + initialKeys
                error = null
                try {
                    val meta = when {
                        action.searchResult != null -> ProviderSearchSupport.fetchMetadataForSearchResult(context, action.searchResult)
                        RutubeProvider.isRutubeUrl(action.url) -> RutubeProvider.fetchMetadata(context, action.url)
                        HitmoProvider.isHitmoUrl(action.url) -> HitmoProvider.fetchMetadata(context, action.url)
                        MuzofondProvider.isMuzofondUrl(action.url) -> MuzofondProvider.fetchMetadata(context, action.url)
                        LmusicProvider.isLmusicUrl(action.url) -> LmusicProvider.fetchMetadata(context, action.url)
                        ZvykiProvider.isZvykiUrl(action.url) -> ZvykiProvider.fetchMetadata(context, action.url)
                        else -> SoundCloudProvider.fetchMetadata(context, action.url)
                    }
                    val keys = DownloadScreenState.singleDownloadKeys(meta.id, meta.originalUrl, meta.normalizedUrl, meta.webpageUrl)
                    DownloadScreenState.addActiveSingleDownloadKeys(keys)
                    val duplicate = LibraryRepository.findDownloadedResult(context, meta)
                    if (duplicate == null) activity?.let { AdManager.interstitial.showBeforeSingleDownloadIfNeeded(it) }
                    val result = duplicate ?: SoundCloudDownloadEngine.executeDownload(
                        context = context,
                        metadata = meta,
                        options = DownloadRequestOptions(
                            audioFormatId = action.formatKey,
                        ),
                        onProgress = { update -> DownloadScreenState.progress.value = update.copy(trackId = update.trackId ?: meta.id) },
                    )
                    DownloadScreenState.rememberCompletedSingleDownload(initialKeys + keys, result)
                    if (metadata?.id == meta.id) downloadedResult = result
                    LibraryRepository.rememberSavedAudioAsync(context, result, meta.thumbnailUrl, meta.webpageUrl ?: meta.normalizedUrl)
                    if (duplicate == null) {
                        activity?.let { AdManager.interstitial.noteSuccessfulSingleDownload(context) }
                        activity?.let { RuStoreReviewHelper.onDownloadCompleted(it) }
                        SoundoHaptics.success(view)
                    }
                } catch (failure: Throwable) {
                    if (failure !is kotlinx.coroutines.CancellationException) {
                        error = failure.userMessage(context, R.string.download_track_error_fallback)
                        AppLogger.e("UI", "Restored pending download failed: ${failure.message}", failure)
                    } else throw failure
                } finally {
                    if (isQuick) quickQueueIds = quickQueueIds - initialKeys
                    DownloadScreenState.finishSingleDownload()
                }
            }
        }
    }

    val pendingDownloadAction by permissionActionViewModel.pendingAction.collectAsState()
    LaunchedEffect(pendingDownloadAction, downloadStoragePermissionGranted, permissionRefresh) {
        permissionActionViewModel.runWhenStorageGranted(downloadStoragePermissionGranted, ::replayPendingDownload)
    }

    var clipboardScUrl by remember { mutableStateOf<String?>(null) }
    var dismissedClipboardUrl by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        currentNetworkProfileId = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            NetworkFingerprint.cachedOrCompute(context).profileId
        }
        runCatching { PlaylistDownloadOrchestrator.recoverInterruptedSessions(context) }
            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it else AppLogger.e("UI", "Playlist recovery failed", it) }
        runCatching {
            val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
            val text = clipboard?.primaryClip?.getItemAt(0)?.text?.toString()?.trim()
            if (!text.isNullOrBlank() && isSoundCloudUrl(text)) {
                clipboardScUrl = text
            }
        }
    }

    val sessionFlow = remember(context) {
        com.gxbriel.soundo.library.SoundoDatabase.get(context).libraryDao().observeUnfinishedPlaylistSessions()
    }
    val unfinishedSessions by sessionFlow.collectAsTabActiveState(emptyList())
    var showUnfinishedDownloads by remember { mutableStateOf(false) }
    var isResumingSession by remember { mutableStateOf(false) }
    fun continueSession(id: String) {
        if (isDownloading || isResumingSession) return
        isResumingSession = true
        scope.launch {
            try {
                val restored = PlaylistDownloadOrchestrator.loadSession(context, id) ?: return@launch
                val action = PendingPermissionDownloadAction.create(
                    type = PermissionDownloadActionType.RETRY_PLAYLIST,
                    url = restored.queue.sourceUrl ?: return@launch,
                )
                if (!requireDownloadPermission(action)) return@launch
                playlistQueue = restored.queue
                playlistItems = restored.queue.items
                DownloadScreenState.hasSubmittedSearch = true
                showUnfinishedDownloads = false
                replayPendingDownload(action)
            } finally {
                isResumingSession = false
            }
        }
    }
    fun dismissSession(id: String) {
        scope.launch { PlaylistDownloadOrchestrator.dismissSessionBanner(context, id) }
    }
    var cancelSessionId by remember { mutableStateOf<String?>(null) }
    cancelSessionId?.let { id ->
        AlertDialog(
            onDismissRequest = { cancelSessionId = null },
            title = { Text(stringResource(R.string.cancel_download)) },
            confirmButton = { TextButton(onClick = {
                cancelSessionId = null
                if (!DownloadScreenState.isDownloading &&
                    (DownloadScreenState.playlistQueue?.sourceUrl ?: DownloadScreenState.playlistQueue?.title) == id
                ) {
                    DownloadScreenState.playlistQueue = null
                    DownloadScreenState.playlistItems = emptyList()
                    DownloadScreenState.hasSubmittedSearch = false
                }
                scope.launch { PlaylistDownloadOrchestrator.cancelSession(context, id) }
            }) { Text(stringResource(R.string.cancel_download)) } },
            dismissButton = { TextButton(onClick = { cancelSessionId = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    LaunchedEffect(DownloadScreenState.requestedSessionId) {
        val id = DownloadScreenState.requestedSessionId ?: return@LaunchedEffect
        DownloadScreenState.requestedSessionId = null
        continueSession(id)
    }

    LaunchedEffect(calibrationState.isComplete) {
        if (calibrationState.isComplete) {
            currentNetworkProfileId = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                NetworkFingerprint.invalidateCache()
                NetworkFingerprint.fromContext(context).profileId
            }
            SoundoHaptics.success(view)
            delay(3200L)
            SettingsRepository.setDismissedNetworkTipForProfile(context, currentNetworkProfileId)
            SoundCloudCalibrationManager.reset()
        }
    }

    fun resolveInput() {
        keyboardController?.hide()
        focusManager.clearFocus(force = true)
        if (input.isBlank() || isDownloading) return
        DownloadScreenState.hasSubmittedSearch = true
        DownloadScreenState.resolveJob?.cancel()
        val job = scope.launch {
            isResolving = true
            error = null
            metadata = null
            playlistQueue = null
            playlistItems = emptyList()
            searchResults = emptyList()
            providerOutcomes = emptyMap()
            downloadedResult = null
            try {
                val trimmed = input.trim()
                if (RutubeProvider.isRutubeUrl(trimmed) || trimmed.contains("rutube.ru", ignoreCase = true)) {
                    metadata = RutubeProvider.fetchMetadata(context, trimmed)
                } else if (HitmoProvider.isHitmoUrl(trimmed)) {
                    metadata = HitmoProvider.fetchMetadata(context, trimmed)
                } else if (MuzofondProvider.isMuzofondUrl(trimmed)) {
                    metadata = MuzofondProvider.fetchMetadata(context, trimmed)
                } else if (LmusicProvider.isLmusicUrl(trimmed)) {
                    metadata = LmusicProvider.fetchMetadata(context, trimmed)
                } else if (ZvykiProvider.isZvykiUrl(trimmed)) {
                    metadata = ZvykiProvider.fetchMetadata(context, trimmed)
                } else if (trimmed.contains("/sets/", ignoreCase = true)) {
                    val queue = PlaylistDownloadOrchestrator.resolveQueue(context, trimmed)
                    playlistQueue = queue
                    playlistItems = queue.items
                    PlaylistDownloadOrchestrator.prefetchInitial(context, queue) { generation, url, metadata ->
                        if (playlistQueue?.prefetchGeneration == generation) {
                            playlistItems = PlaylistQueueStateUpdates.withPrefetchedMetadata(playlistItems, url, metadata)
                        }
                    }
                } else if (isSoundCloudUrl(trimmed)) {
                    metadata = SoundCloudProvider.fetchMetadata(context, trimmed)
                } else {
                    SettingsRepository.addSearchQuery(context, trimmed)
                    val finalState = com.gxbriel.soundo.search.GlobalSearchMerger.executeProgressiveSearchOutcomes(
                        query = trimmed,
                        providers = ProviderSearchSupport.buildWaveProviders(context, trimmed),
                        perProviderLimit = 5,
                        wave2PerProviderLimit = 10,
                        totalLimit = 15,
                    ) { state ->
                        if (DownloadScreenState.resolveJob === coroutineContext[kotlinx.coroutines.Job]) {
                            providerOutcomes = state.providerOutcomes
                            if (state.results.isNotEmpty()) {
                                searchResults = state.results
                            }
                        }
                    }
                    if (finalState.results.isEmpty()) {
                        val failedSources = finalState.providerOutcomes.values
                            .filter {
                                it.status == ProviderStatus.TIMEOUT ||
                                    it.status == ProviderStatus.RATE_LIMITED ||
                                    it.status == ProviderStatus.FAILED
                            }
                        error = if (finalState.status == com.gxbriel.soundo.backend.SearchStatus.ERROR || failedSources.isNotEmpty()) {
                            val summary = failedSources.joinToString(", ") { out ->
                                val label = searchSourceLabel(out.source)
                                val reason = when (out.status) {
                                    ProviderStatus.TIMEOUT -> context.getString(R.string.search_source_timeout)
                                    ProviderStatus.RATE_LIMITED -> context.getString(R.string.search_source_rate_limited)
                                    else -> context.getString(R.string.search_source_error)
                                }
                                "$label ($reason)"
                            }
                            if (summary.isNotBlank()) {
                                context.getString(R.string.search_providers_failed, summary)
                            } else {
                                context.getString(R.string.metadata_error_fallback)
                            }
                        } else {
                            context.getString(R.string.search_empty_title)
                        }
                    }
                }
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                error = t.userMessage(context, R.string.metadata_error_fallback)
                SoundoHaptics.error(view)
                AppLogger.e("UI", "Resolve failed: ${t.message}", t)
            } finally {
                if (DownloadScreenState.resolveJob === coroutineContext[kotlinx.coroutines.Job]) {
                    isResolving = false
                }
            }
        }
        DownloadScreenState.resolveJob = job
    }

    LaunchedEffect(DownloadScreenState.pendingSharedUrl) {
        val sharedUrl = DownloadScreenState.pendingSharedUrl ?: return@LaunchedEffect
        input = sharedUrl
        DownloadScreenState.pendingSharedUrl = null
        resolveInput()
    }

    val currentTrackFlow = remember { PlayerRepository.currentTrackState }
    val currentTrackState by currentTrackFlow.collectAsTabActiveState(CurrentTrackState())
    val isSearchActive = DownloadScreenState.hasSubmittedSearch ||
        isResolving ||
        searchResults.isNotEmpty() ||
        metadata != null ||
        playlistQueue != null ||
        error != null
    var playlistExpanded by remember(playlistQueue?.sourceUrl) { mutableStateOf(false) }

    val resetSearchToIdle: () -> Unit = {
        DownloadScreenState.resolveJob?.cancel()
        DownloadScreenState.hasSubmittedSearch = false
        isResolving = false
        error = null
        metadata = null
        playlistQueue = null
        playlistItems = emptyList()
        searchResults = emptyList()
        providerOutcomes = emptyMap()
    }

    TabScopedBackHandler(enabled = isSearchActive) {
        input = ""
        resetSearchToIdle()
    }

    val morphEasing = remember { CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f) }
    val density = LocalDensity.current
    val introSlidePx = remember(density) { with(density) { 24.dp.roundToPx() } }
    val resultsSlidePx = remember(density) { with(density) { 18.dp.roundToPx() } }
    val bottomPadding = if (currentTrackState.currentTrack != null) 104.dp else SoundoSpacing.xxl

    val networkNeedsSetup = currentNetworkProfileId != null && (networkTestAtMs == null ||
        networkTestProfileId.isNullOrBlank() ||
        networkTestProfileId != currentNetworkProfileId)
    val tipDismissedForCurrentNetwork = dismissedNetworkTip &&
        dismissedNetworkTipProfileId == currentNetworkProfileId
    val hasCalibrationStatus = calibrationState.isRunning || calibrationState.isComplete || calibrationState.error != null

    val pasteFromClipboard: () -> Unit = {
        val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
        val text = clipboard?.primaryClip?.getItemAt(0)?.text?.toString()?.trim()
        if (!text.isNullOrBlank()) {
            input = text
            resolveInput()
        }
    }

    val configuration = LocalConfiguration.current
    var measuredWidth by remember { mutableStateOf(configuration.screenWidthDp.dp) }
    var measuredHeight by remember {
        mutableStateOf((configuration.screenHeightDp - 140).coerceAtLeast(360).dp)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { size ->
                val newW = with(density) { size.width.toDp() }
                val newH = with(density) { size.height.toDp() }
                if (newW != measuredWidth) measuredWidth = newW
                if (newH != measuredHeight) measuredHeight = newH
            },
    ) {
        val maxWidth = measuredWidth
        val maxHeight = measuredHeight
        val capsuleHeight = 54.dp
        val dockedTop = SoundoSpacing.headerTopGap + 60.dp
        // Keep the hero anchor locked while the IME is open, while still
        // adapting to non-IME height changes.
        val imeInsets = WindowInsets.ime
        val isImeClosed by remember(density) {
            derivedStateOf { imeInsets.getBottom(density) == 0 }
        }
        var stableViewportHeight by remember(maxWidth) { mutableStateOf(maxHeight) }
        SideEffect {
            if (isImeClosed && maxHeight != stableViewportHeight && maxHeight >= stableViewportHeight * 0.85f) {
                stableViewportHeight = maxHeight
            }
        }
        val viewportHeight = stableViewportHeight
        val maxTop = (viewportHeight - capsuleHeight - 132.dp).coerceAtLeast(dockedTop)
        val idleTop = (viewportHeight * 0.46f).coerceIn(dockedTop, maxTop)

        val transition = updateTransition(isSearchActive, label = "heroSearchMorph")
        val fieldTop by transition.animateDp(
            transitionSpec = { tween(durationMillis = 340, easing = morphEasing) },
            label = "heroSearchFieldTop",
        ) { active ->
            if (active) dockedTop else idleTop
        }

        // Top minimal brand header (actions are hosted statically in MainActivity)
        SoundoHeroHeader(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = SoundoSpacing.headerTopGap)
                .zIndex(3f),
        )

        // Hero Intro above centered search capsule
        AnimatedVisibility(
            visible = !isSearchActive,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(
                    top = (idleTop - 134.dp).coerceAtLeast(dockedTop + 4.dp),
                    start = SoundoSpacing.outerHorizontal,
                    end = SoundoSpacing.outerHorizontal,
                ),
            enter = fadeIn(tween(220)) + slideInVertically(tween(300, easing = morphEasing)) { -introSlidePx },
            exit = fadeOut(tween(180)) + slideOutVertically(tween(260, easing = morphEasing)) { -introSlidePx },
        ) {
            SoundoHeroIntro()
        }

        // Secondary idle actions below centered capsule ("Вставить ссылку", clipboard hint, recent chips)
        AnimatedVisibility(
            visible = !isSearchActive,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(
                    top = idleTop + capsuleHeight + 14.dp,
                    start = SoundoSpacing.outerHorizontal,
                    end = SoundoSpacing.outerHorizontal,
                ),
            enter = fadeIn(tween(240, delayMillis = 80)),
            exit = fadeOut(tween(160)),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(SoundoSpacing.m),
            ) {
                SoundoPasteLinkChip(onClick = pasteFromClipboard)

                val banner = unfinishedSessions.firstOrNull { it.dismissedAt == null && it.status != "DOWNLOADING" && it.status != "QUEUED" }
                if (banner != null) {
                    UnfinishedPlaylistBanner(banner, ::continueSession, ::dismissSession) { cancelSessionId = it }
                    if (unfinishedSessions.size > 1) {
                        TextButton(onClick = { showUnfinishedDownloads = true }) {
                            Text(stringResource(R.string.library_unfinished_downloads))
                        }
                    }
                }

                if (!clipboardScUrl.isNullOrBlank() && clipboardScUrl != input && clipboardScUrl != dismissedClipboardUrl) {
                    Surface(
                        shape = RoundedCornerShape(SoundoRadius.medium),
                        color = SoundoColors.surface.copy(alpha = 0.9f),
                        border = BorderStroke(1.dp, SoundoColors.primary.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = SoundoSpacing.m, vertical = SoundoSpacing.xs),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.s),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        input = clipboardScUrl ?: ""
                                        dismissedClipboardUrl = clipboardScUrl
                                        resolveInput()
                                    },
                            ) {
                                Icon(
                                    Icons.Rounded.ContentPaste,
                                    contentDescription = null,
                                    tint = SoundoColors.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = clipboardScUrl.orEmpty(),
                                    style = SoundoTypography.meta,
                                    color = SoundoColors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(
                                    onClick = {
                                        SoundoHaptics.tap(view)
                                        input = clipboardScUrl ?: ""
                                        dismissedClipboardUrl = clipboardScUrl
                                        resolveInput()
                                    },
                                ) {
                                    Text(
                                        text = stringResource(R.string.smart_clipboard_sc_action),
                                        color = SoundoColors.primary,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                IconButton(
                                    onClick = { dismissedClipboardUrl = clipboardScUrl },
                                    modifier = Modifier.size(28.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.close),
                                        tint = SoundoColors.textSecondary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                if (banner == null && input.isEmpty() && searchHistory.isNotEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.s),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        items(searchHistory, key = { it }, contentType = { "search_history" }) { queryItem ->
                            Surface(
                                onClick = {
                                    input = queryItem
                                    resolveInput()
                                },
                                shape = RoundedCornerShape(50),
                                color = SoundoColors.surfaceElevated.copy(alpha = 0.85f),
                                border = BorderStroke(1.dp, SoundoColors.outlineSubtle),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = SoundoSpacing.m, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.History,
                                        contentDescription = null,
                                        tint = SoundoColors.primary,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = queryItem,
                                        style = SoundoTypography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                        color = SoundoColors.textPrimary,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showUnfinishedDownloads) {
            UnfinishedPlaylistDialog(unfinishedSessions, { showUnfinishedDownloads = false }, ::continueSession, { id ->
                showUnfinishedDownloads = false
                cancelSessionId = id
            })
        }

        // Single persistent search capsule gliding smoothly between center and top
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset { IntOffset(0, fieldTop.roundToPx()) }
                .padding(horizontal = SoundoSpacing.outerHorizontal)
                .zIndex(2f),
        ) {
            SoundoHeroSearchCapsule(
                value = input,
                onValueChange = { input = it },
                onSubmit = { resolveInput() },
                onClear = {
                    input = ""
                    resetSearchToIdle()
                },
                loading = isResolving,
            )
        }

        // Active search results, track metadata, playlist queue, error & network tip
        AnimatedVisibility(
            visible = isSearchActive,
            modifier = Modifier
                .fillMaxSize()
                .padding(top = dockedTop + capsuleHeight + 12.dp),
            enter = fadeIn(tween(220, delayMillis = 120)) +
                slideInVertically(tween(300, delayMillis = 120, easing = morphEasing)) { resultsSlidePx },
            exit = fadeOut(tween(180)) + slideOutVertically(tween(220)) { resultsSlidePx },
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = SoundoSpacing.outerHorizontal,
                    top = SoundoSpacing.xs,
                    end = SoundoSpacing.outerHorizontal,
                    bottom = bottomPadding,
                ),
                verticalArrangement = Arrangement.spacedBy(SoundoSpacing.l),
            ) {
                if ((networkNeedsSetup || hasCalibrationStatus) &&
                    (!tipDismissedForCurrentNetwork || calibrationState.isRunning || calibrationState.isComplete) && metadata == null && playlistQueue == null
                ) {
                    item {
                        SoundoNetworkTipBanner(
                            calibrationState = calibrationState,
                            onConfigureClick = { SoundCloudCalibrationManager.start(context) },
                            onDetailsClick = { showNetworkLab = true },
                            onCancelClick = { SoundCloudCalibrationManager.cancel() },
                            onDismissClick = {
                                scope.launch {
                                    SettingsRepository.setDismissedNetworkTipForProfile(context, currentNetworkProfileId)
                                    SoundCloudCalibrationManager.reset()
                                }
                            },
                        )
                    }
                }
                if (isResolving) {
                    item { SoundoResolvingCard() }
                }
                if (error != null) {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(SoundoRadius.medium),
                            color = SoundoColors.error.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, SoundoColors.error.copy(alpha = 0.35f)),
                        ) {
                            Text(
                                text = error!!,
                                style = SoundoTypography.bodySmall,
                                color = SoundoColors.error,
                                modifier = Modifier.padding(SoundoSpacing.m),
                            )
                        }
                    }
                }
        if ((isResolving || searchResults.isNotEmpty()) && providerOutcomes.isNotEmpty() && metadata == null && playlistQueue == null) {
            item(key = "provider_status_strip", contentType = "provider_status_strip") {
                SearchProviderStatusStrip(outcomes = providerOutcomes)
            }
        }
        if (searchResults.isNotEmpty() && metadata == null && playlistQueue == null) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.search_results_title, searchResults.size),
                        style = SoundoTypography.sectionTitle,
                        color = SoundoColors.primary,
                    )
                    TextButton(onClick = {
                        searchResults = emptyList()
                        providerOutcomes = emptyMap()
                    }) {
                        Text(
                            text = stringResource(R.string.close),
                            style = SoundoTypography.caption.copy(fontWeight = FontWeight.SemiBold),
                            color = SoundoColors.primary,
                        )
                    }
                }
            }
            items(searchResults, key = { "${it.source.name}_${it.id}" }, contentType = { "search_result" }) { result ->
                val options = result.alternativeSources.ifEmpty { listOf(result.primarySourceOption()) }
                var selectedOptionIndex by remember(result.id, options.size) { mutableIntStateOf(0) }
                val activeOption = options.getOrElse(selectedOptionIndex) { result.primarySourceOption() }
                val activeResult = result.withSelectedSource(activeOption)
                val quickKeys = DownloadScreenState.quickDownloadKeys(activeResult)
                SearchResultItem(
                    result = activeResult,
                    sourceOptions = options,
                    selectedOptionIndex = selectedOptionIndex,
                    onSelectSourceOption = { idx -> selectedOptionIndex = idx },
                    isDownloading = quickKeys.any(quickQueueIds::contains),
                    isDownloaded = DownloadScreenState.completedSingleDownload(quickKeys) != null,
                    onClick = {
                        scope.launch {
                            isResolving = true
                            error = null
                            metadata = null
                            downloadedResult = null
                            try {
                                val meta = ProviderSearchSupport.fetchMetadataForSearchResult(context, activeResult)
                                metadata = meta
                                downloadedResult = DownloadScreenState.completedSingleDownload(
                                    DownloadScreenState.singleDownloadKeys(meta.id, meta.originalUrl, meta.normalizedUrl, meta.webpageUrl),
                                )
                            } catch (t: Throwable) {
                                if (t is kotlinx.coroutines.CancellationException) throw t
                                error = t.userMessage(context, R.string.metadata_error_fallback)
                                SoundoHaptics.error(view)
                                AppLogger.e("UI", "Resolve search item failed: ${t.message}", t)
                            } finally {
                                isResolving = false
                            }
                        }
                    },
                    onDownloadClick = {
                        if (quickKeys.any(quickQueueIds::contains) || DownloadScreenState.completedSingleDownload(quickKeys) != null || isDownloading) return@SearchResultItem
                        scope.launch {
                            if (!requireDownloadPermission(PendingPermissionDownloadAction.create(
                                    type = PermissionDownloadActionType.QUICK_TRACK,
                                    url = activeResult.canonicalUrl,
                                    sourceId = activeResult.id,
                                    searchResult = activeResult.copy(alternativeSources = emptyList()),
                                ))) return@launch
                            requestDownloadNotificationPermission()
                            val initialKeys = DownloadScreenState.singleDownloadKeys(activeResult.id, activeResult.canonicalUrl)
                            if (!DownloadScreenState.beginSingleDownload(initialKeys)) {
                                android.widget.Toast.makeText(context, context.getString(R.string.download_active), android.widget.Toast.LENGTH_SHORT).show()
                                return@launch
                            }
                            error = null
                            quickQueueIds = quickQueueIds + quickKeys
                            try {
                                val meta = ProviderSearchSupport.fetchMetadataForSearchResult(context, activeResult)
                                val downloadKeys = DownloadScreenState.singleDownloadKeys(meta.id, meta.originalUrl, meta.normalizedUrl, meta.webpageUrl)
                                DownloadScreenState.addActiveSingleDownloadKeys(downloadKeys)
                                if (metadata?.id == meta.id) {
                                    downloadedResult = null
                                }
                                val duplicate = LibraryRepository.findDownloadedResult(context, meta)
                                if (duplicate != null) {
                                    DownloadScreenState.rememberCompletedSingleDownload(initialKeys + downloadKeys, duplicate)
                                    if (metadata?.id == meta.id) downloadedResult = duplicate
                                    LibraryRepository.rememberSavedAudioAsync(context, duplicate, meta.thumbnailUrl, meta.webpageUrl ?: meta.normalizedUrl)
                                    android.widget.Toast.makeText(context, context.getString(R.string.download_already_saved, duplicate.displayName), android.widget.Toast.LENGTH_SHORT).show()
                                    return@launch
                                }
                                activity?.let { AdManager.interstitial.showBeforeSingleDownloadIfNeeded(it) }
                                val res = SoundCloudDownloadEngine.executeDownload(
                                    context = context,
                                    metadata = meta,
                                    options = DownloadRequestOptions(audioFormatId = null),
                                    onProgress = { update ->
                                        DownloadScreenState.progress.value = update.copy(trackId = update.trackId ?: meta.id)
                                    },
                                )
                                DownloadScreenState.rememberCompletedSingleDownload(initialKeys + downloadKeys, res)
                                if (metadata?.id == meta.id) downloadedResult = res
                                LibraryRepository.rememberSavedAudioAsync(context, res, meta.thumbnailUrl, meta.webpageUrl ?: meta.normalizedUrl)
                                AdManager.interstitial.noteSuccessfulSingleDownload(context)
                                activity?.let { RuStoreReviewHelper.onDownloadCompleted(it) }
                                SoundoHaptics.success(view)
                                android.widget.Toast.makeText(context, context.getString(R.string.download_saved_file, res.displayName), android.widget.Toast.LENGTH_SHORT).show()
                            } catch (t: Throwable) {
                                if (t is kotlinx.coroutines.CancellationException) throw t
                                SoundoHaptics.error(view)
                                AppLogger.e("UI", "Quick download search item failed: ${t.message}", t)
                                android.widget.Toast.makeText(context, context.getString(R.string.download_failed_detail, t.userMessage(context)), android.widget.Toast.LENGTH_SHORT).show()
                            } finally {
                                quickQueueIds = quickQueueIds - quickKeys
                                DownloadScreenState.finishSingleDownload()
                            }
                        }
                    },
                )
            }
        }
        playlistQueue?.let { queue ->
            val sessionKey = queue.sourceUrl ?: queue.title
            val hasUnfinishedPersisted = unfinishedSessions.any { it.id == sessionKey }
            item {
                PlaylistPreviewCard(
                    queue = queue,
                    items = playlistItems,
                    isExpanded = playlistExpanded,
                    onToggleExpanded = { playlistExpanded = !playlistExpanded },
                    isDownloading = isDownloading,
                    isPaused = isPaused,
                    canCancelSession = hasUnfinishedPersisted,
                    progressProvider = { progressState.value },
                    onDownload = {
                        scope.launch {
                            val playlistUrl = queue.sourceUrl ?: return@launch
                            if (!requireDownloadPermission(PendingPermissionDownloadAction.create(
                                    type = PermissionDownloadActionType.PLAYLIST,
                                    url = playlistUrl,
                                ))) return@launch
                            requestDownloadNotificationPermission()
                            isDownloading = true
                            isPaused = false
                            error = null
                            try {
                                activity?.let { AdManager.interstitial.showBeforePlaylistDownload(it, playlistItems.size) }
                                val result = PlaylistDownloadOrchestrator.downloadPlaylist(
                                    context = context,
                                    queue = queue,
                                    onQueueUpdate = { playlistItems = it },
                                    onProgress = { DownloadScreenState.progress.value = it },
                                    onPrefetchMetadata = { generation, url, metadata ->
                                        if (playlistQueue?.prefetchGeneration == generation) {
                                            playlistItems = PlaylistQueueStateUpdates.withPrefetchedMetadata(playlistItems, url, metadata)
                                        }
                                    },
                                )
                                AppLogger.i("UI", "PLAYLIST_UI_COMPLETE saved=${result.succeeded} failed=${result.failed}")
                            } catch (t: Throwable) {
                                if (t is kotlinx.coroutines.CancellationException) throw t
                                error = t.userMessage(context, R.string.download_track_error_fallback)
                                AppLogger.e("UI", "Playlist download failed: ${t.message}", t)
                            } finally {
                                isDownloading = false
                                isPaused = false
                            }
                        }
                    },
                    onPauseResume = {
                        if (isPaused) {
                            PlaylistDownloadOrchestrator.resumeDownload()
                            isPaused = false
                        } else {
                            PlaylistDownloadOrchestrator.pauseDownload()
                            isPaused = true
                        }
                        val paused = isPaused
                        scope.launch { PlaylistDownloadOrchestrator.persistPauseState(context, queue.sourceUrl ?: queue.title, paused) }
                    },
                    onSkip = { PlaylistDownloadOrchestrator.skipCurrentDownload() },
                    onCancel = {
                        val id = queue.sourceUrl ?: queue.title
                        if (isDownloading) {
                            scope.launch { PlaylistDownloadOrchestrator.cancelSession(context, id) }
                        } else {
                            cancelSessionId = id
                        }
                    },
                    onRetryFailed = {
                        scope.launch {
                            val playlistUrl = queue.sourceUrl ?: return@launch
                            if (!requireDownloadPermission(PendingPermissionDownloadAction.create(
                                    type = PermissionDownloadActionType.RETRY_PLAYLIST,
                                    url = playlistUrl,
                                ))) return@launch
                            requestDownloadNotificationPermission()
                            isDownloading = true
                            isPaused = false
                            try {
                                activity?.let { AdManager.interstitial.showBeforePlaylistDownload(it, playlistItems.size) }
                                PlaylistDownloadOrchestrator.downloadPlaylist(
                                    context = context,
                                    queue = queue,
                                    onQueueUpdate = { playlistItems = it },
                                    onProgress = { DownloadScreenState.progress.value = it },
                                    onPrefetchMetadata = { generation, url, metadata ->
                                        if (playlistQueue?.prefetchGeneration == generation) {
                                            playlistItems = PlaylistQueueStateUpdates.withPrefetchedMetadata(playlistItems, url, metadata)
                                        }
                                    },
                                )
                            } finally {
                                isDownloading = false
                            }
                        }
                    },
                )
            }
            if (playlistExpanded) {
                items(
                    count = playlistItems.size,
                    key = { index -> "playlist-track:${queue.sourceUrl}:${playlistItems[index].position}" },
                    contentType = { "playlist-track" },
                ) { index ->
                    val item = playlistItems[index]
                    val active = isDownloading && item.downloadState == TrackQueueState.DOWNLOADING
                    PlaylistTrackRow(
                        item = item,
                        isActive = active,
                        currentPercent = if (active) progressState.value.percent else null,
                        modifier = Modifier.padding(horizontal = SoundoSpacing.xl),
                    )
                }
                item(key = "playlist-collapse:${queue.sourceUrl}") {
                    TextButton(onClick = { playlistExpanded = false }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.collapse_list), color = SoundoColors.primary)
                    }
                }
            }
        }
        metadata?.let { meta ->
            item {
                val metadataDownloadKeys = DownloadScreenState.singleDownloadKeys(meta.id, meta.originalUrl, meta.normalizedUrl, meta.webpageUrl)
                val isThisMetadataDownloading = isDownloading && DownloadScreenState.isSingleDownloadActive(metadataDownloadKeys)
                val isCardFavorite = downloadedResult != null && (favoriteIds.contains(downloadedResult?.trackId ?: meta.id))
                SoundoTrackResultCard(
                    metadata = meta,
                    formats = meta.formats,
                    selectedFormatIndex = selectedFormat.coerceIn(0, meta.formats.lastIndex.coerceAtLeast(0)),
                    onFormatSelect = { selectedFormat = it },
                    isDownloading = isThisMetadataDownloading,
                    downloadProgress = progressState.value,
                    downloadedResult = downloadedResult,
                    onDismiss = { metadata = null },
                    onDownload = {
                        scope.launch {
                            val selectedOption = if (selectedFormat > 0) meta.formats.getOrNull(selectedFormat) else null
                            if (!requireDownloadPermission(PendingPermissionDownloadAction.create(
                                    type = PermissionDownloadActionType.TRACK_CARD,
                                    url = meta.originalUrl,
                                    sourceId = meta.id,
                                    formatKey = selectedOption?.formatExpression ?: selectedOption?.id,
                                ))) return@launch
                            requestDownloadNotificationPermission()
                            if (!DownloadScreenState.beginSingleDownload(metadataDownloadKeys)) {
                                android.widget.Toast.makeText(context, context.getString(R.string.download_active), android.widget.Toast.LENGTH_SHORT).show()
                                return@launch
                            }
                            error = null
                            try {
                                val duplicate = LibraryRepository.findDownloadedResult(context, meta)
                                if (duplicate != null) {
                                    downloadedResult = duplicate
                                    DownloadScreenState.rememberCompletedSingleDownload(metadataDownloadKeys, duplicate)
                                    SoundoHaptics.success(view)
                                    LibraryRepository.rememberSavedAudioAsync(context, duplicate, meta.thumbnailUrl, meta.webpageUrl ?: meta.normalizedUrl)
                                    return@launch
                                }
                                activity?.let { AdManager.interstitial.showBeforeSingleDownloadIfNeeded(it) }
                                val result = SoundCloudDownloadEngine.executeDownload(
                                    context = context,
                                    metadata = meta,
                                    options = DownloadRequestOptions(audioFormatId = selectedOption?.formatExpression ?: selectedOption?.id),
                                    onProgress = { update ->
                                        DownloadScreenState.progress.value = update.copy(trackId = update.trackId ?: meta.id)
                                    },
                                )
                                downloadedResult = result
                                DownloadScreenState.rememberCompletedSingleDownload(metadataDownloadKeys, result)
                                SoundoHaptics.success(view)
                                LibraryRepository.rememberSavedAudioAsync(context, result, meta.thumbnailUrl, meta.webpageUrl ?: meta.normalizedUrl)
                                AdManager.interstitial.noteSuccessfulSingleDownload(context)
                                activity?.let { RuStoreReviewHelper.onDownloadCompleted(it) }
                            } catch (t: Throwable) {
                                if (t is kotlinx.coroutines.CancellationException) throw t
                                error = t.userMessage(context, R.string.download_track_error_fallback)
                                if (t !is kotlinx.coroutines.CancellationException) SoundoHaptics.error(view)
                                AppLogger.e("UI", "Download failed: ${t.message}", t)
                            } finally {
                                DownloadScreenState.finishSingleDownload()
                            }
                        }
                    },
                    onCancel = { SoundCloudDownloadEngine.cancelDownload() },
                    onPlay = {
                        val res = downloadedResult ?: return@SoundoTrackResultCard
                        val playable = PlayableTrack(
                            id = res.trackId ?: meta.id,
                            title = meta.title,
                            artist = meta.artist ?: "",
                            uri = res.uri,
                            artworkUri = meta.thumbnailUrl?.let { Uri.parse(it) },
                            artworkUrl = meta.thumbnailUrl,
                            durationMs = res.durationMs.takeIf { it > 0L } ?: (meta.durationSeconds.toLong() * 1000L),
                            waveformUrl = meta.waveformUrl,
                        )
                        PlayerRepository.playTrack(context, playable)
                    },
                    onToggleFavorite = {
                        val trackId = downloadedResult?.trackId ?: meta.id
                        scope.launch {
                            LibraryRepository.toggleFavorite(context, trackId)
                        }
                    },
                    isFavorite = isCardFavorite,
                    onOpen = { uri -> openUri(context, uri) },
                    onShare = { uri -> shareUri(context, uri) },
                )
            }
        }
        }
        }
    }

    if (showNetworkLab) {
        ModalBottomSheet(
            onDismissRequest = { showNetworkLab = false },
            containerColor = MaterialTheme.colorScheme.background,
            dragHandle = null,
        ) {
            SoundoSystemBars()
            NetworkLabScreen(
                context = context,
                onDismiss = { showNetworkLab = false },
            )
        }
    }

}

private fun searchSourceLabel(source: SearchSource): String = when (source) {
    SearchSource.MUZOFOND -> "MF"
    SearchSource.LMUSIC -> "LM"
    SearchSource.ZVYKI -> "ZV"
    SearchSource.HITMO -> "HM"
    SearchSource.RUTUBE -> "RT"
    SearchSource.SOUNDCLOUD -> "SC"
}

private fun searchSourceColor(source: SearchSource): Color = when (source) {
    SearchSource.MUZOFOND -> Color(0xFF00BFA5)
    SearchSource.LMUSIC -> Color(0xFF448AFF)
    SearchSource.ZVYKI -> Color(0xFF7C4DFF)
    SearchSource.HITMO -> Color(0xFFFF4081)
    SearchSource.RUTUBE -> Color(0xFFFF5252)
    SearchSource.SOUNDCLOUD -> Color(0xFFFF5500)
}

@Composable
private fun SearchProviderStatusStrip(
    outcomes: Map<SearchSource, ProviderSearchOutcome>,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .testTag("search_provider_status_strip"),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        outcomes.values.forEach { outcome ->
            val accent = searchSourceColor(outcome.source)
            val statusColor = when (outcome.status) {
                ProviderStatus.SUCCESS -> accent
                ProviderStatus.SEARCHING -> SoundoColors.textSecondary
                ProviderStatus.EMPTY -> SoundoColors.textMuted
                ProviderStatus.TIMEOUT, ProviderStatus.RATE_LIMITED, ProviderStatus.FAILED -> SoundoColors.error
                ProviderStatus.DISABLED, ProviderStatus.CANCELLED -> SoundoColors.textMuted
            }
            val suffix = when (outcome.status) {
                ProviderStatus.SEARCHING -> "…"
                ProviderStatus.SUCCESS -> outcome.results.size.toString()
                ProviderStatus.EMPTY -> "0"
                ProviderStatus.TIMEOUT -> "⏱"
                ProviderStatus.RATE_LIMITED -> "429"
                ProviderStatus.FAILED -> "!"
                ProviderStatus.DISABLED, ProviderStatus.CANCELLED -> "–"
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = statusColor.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.25f)),
            ) {
                Text(
                    text = "${searchSourceLabel(outcome.source)} $suffix",
                    style = SoundoTypography.meta.copy(fontWeight = FontWeight.SemiBold, fontSize = 11.sp),
                    color = statusColor,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
    }
}

@Composable
private fun SearchResultItem(
    result: TrackSearchResult,
    sourceOptions: List<com.gxbriel.soundo.backend.TrackSourceOption> = emptyList(),
    selectedOptionIndex: Int = 0,
    onSelectSourceOption: (Int) -> Unit = {},
    isDownloading: Boolean = false,
    isDownloaded: Boolean = false,
    onClick: () -> Unit,
    onDownloadClick: () -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val targetSizePx = remember(density) { with(density) { 48.dp.roundToPx() } }
    val imageLoader = remember { SoundoArtworkImageLoaders.get(context) }
    val artworkRequest = remember(result.artworkUrl, targetSizePx) {
        stableSoundoArtworkRequest(
            context = context,
            url = result.artworkUrl,
            contextName = "search_item",
            targetSizePx = targetSizePx,
        )
    }

    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(SoundoRadius.small),
        color = SoundoColors.surface,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SoundoSpacing.m, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.m),
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(SoundoRadius.small))
                    .background(SoundoColors.surfaceElevated),
                contentAlignment = Alignment.Center,
            ) {
                if (artworkRequest != null) {
                    AsyncImage(
                        model = artworkRequest,
                        imageLoader = imageLoader,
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
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = result.title,
                    style = SoundoTypography.cardTitle,
                    color = SoundoColors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.xs),
                ) {
                    val displayedOptions = if (sourceOptions.size > 1) {
                        sourceOptions
                    } else {
                        listOf(
                            com.gxbriel.soundo.backend.TrackSourceOption(
                                id = result.id,
                                source = result.source,
                                canonicalUrl = result.canonicalUrl,
                                durationMs = result.durationMs,
                                artworkUrl = result.artworkUrl,
                                bitrateKbps = result.bitrateKbps,
                            ),
                        )
                    }
                    displayedOptions.forEachIndexed { idx, option ->
                        val isSelected = idx == selectedOptionIndex || displayedOptions.size == 1
                        val optColor = searchSourceColor(option.source)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(optColor.copy(alpha = if (isSelected) 0.22f else 0.08f))
                                .then(
                                    if (displayedOptions.size > 1 && isSelected) {
                                        Modifier.border(1.dp, optColor.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
                                    } else {
                                        Modifier
                                    },
                                )
                                .then(
                                    if (displayedOptions.size > 1) {
                                        Modifier.clickable { onSelectSourceOption(idx) }
                                    } else {
                                        Modifier
                                    },
                                )
                                .padding(horizontal = 4.dp, vertical = 1.dp),
                        ) {
                            Text(
                                text = searchSourceLabel(option.source),
                                style = SoundoTypography.meta.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp,
                                ),
                                color = if (isSelected) optColor else optColor.copy(alpha = 0.65f),
                            )
                        }
                    }
                    Text(
                        text = result.artist,
                        style = SoundoTypography.caption,
                        color = SoundoColors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (result.durationMs != null && result.durationMs > 0) {
                        Text(
                            text = "\u00B7",
                            style = SoundoTypography.caption,
                            color = SoundoColors.textMuted,
                        )
                        Text(
                            text = formatDuration(result.durationMs / 1000),
                            style = SoundoTypography.meta,
                            color = SoundoColors.textMuted,
                        )
                    }
                }
            }

            IconButton(
                onClick = onDownloadClick,
                enabled = !isDownloading,
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(if (isDownloaded) Color(0xFF51CF66).copy(alpha = 0.16f) else SoundoColors.primary.copy(alpha = 0.12f)),
            ) {
                if (isDownloading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = SoundoColors.primary,
                    )
                } else if (isDownloaded) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = stringResource(R.string.download_ready),
                        tint = Color(0xFF51CF66),
                        modifier = Modifier.size(20.dp),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = stringResource(R.string.download),
                        tint = SoundoColors.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun UnfinishedPlaylistBanner(
    session: com.gxbriel.soundo.library.PlaylistDownloadSessionEntity,
    onContinue: (String) -> Unit,
    onDismiss: (String) -> Unit,
    onCancel: (String) -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("restored_playlist_banner"),
        shape = RoundedCornerShape(SoundoRadius.medium),
        color = SoundoColors.surface,
        border = BorderStroke(1.dp, SoundoColors.outlineSubtle),
    ) {
        Column(Modifier.padding(SoundoSpacing.m), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.playlist_banner_title), style = SoundoTypography.bodySmall, color = SoundoColors.textSecondary)
                    Text(
                        if (session.status == "FAILED") stringResource(R.string.playlist_banner_failed)
                        else stringResource(R.string.playlist_banner_paused),
                        style = SoundoTypography.meta, color = SoundoColors.primary,
                    )
                }
                IconButton(
                    onClick = { onDismiss(session.id) },
                    modifier = Modifier.testTag("restored_playlist_banner_dismiss"),
                ) {
                    Icon(Icons.Rounded.Close, stringResource(R.string.playlist_banner_dismiss), tint = SoundoColors.textSecondary)
                }
            }
            Text(session.title, style = SoundoTypography.sectionTitle, color = SoundoColors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                stringResource(R.string.playlist_banner_progress, session.completedTracks + session.skippedTracks, session.totalTracks),
                style = SoundoTypography.bodySmall, color = SoundoColors.textSecondary,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = { onContinue(session.id) },
                    modifier = Modifier.testTag("restored_playlist_banner_continue"),
                ) { Text(stringResource(R.string.continue_action), color = SoundoColors.primary) }
                TextButton(
                    onClick = { onCancel(session.id) },
                    modifier = Modifier.testTag("restored_playlist_banner_cancel"),
                ) { Text(stringResource(R.string.cancel_download), color = SoundoColors.textSecondary) }
            }
        }
    }
}

@Composable
private fun UnfinishedPlaylistDialog(
    sessions: List<com.gxbriel.soundo.library.PlaylistDownloadSessionEntity>,
    onDismiss: () -> Unit,
    onContinue: (String) -> Unit,
    onCancel: (String) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.library_unfinished_downloads)) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                sessions.forEach { session ->
                    Text(session.title, style = SoundoTypography.sectionTitle, color = SoundoColors.textPrimary)
                    Text(stringResource(R.string.playlist_banner_progress, session.completedTracks + session.skippedTracks, session.totalTracks), color = SoundoColors.textSecondary)
                    Row {
                        TextButton(onClick = { onContinue(session.id) }) { Text(stringResource(R.string.continue_action)) }
                        TextButton(onClick = { onCancel(session.id) }) { Text(stringResource(R.string.cancel_download)) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}

@Composable
private fun PlaylistPreviewCard(
    queue: PlaylistQueue,
    items: List<TrackQueueItem>,
    isExpanded: Boolean,
    onToggleExpanded: () -> Unit,
    isDownloading: Boolean,
    isPaused: Boolean,
    canCancelSession: Boolean = false,
    progressProvider: () -> DownloadProgress,
    onDownload: () -> Unit,
    onPauseResume: () -> Unit,
    onSkip: () -> Unit,
    onCancel: () -> Unit,
    onRetryFailed: () -> Unit,
) {
    val progress = progressProvider()
    val totalTracks = queue.trackCount.coerceAtLeast(items.size).coerceAtLeast(1)
    val completedCount = remember(items) { items.count { it.downloadState == TrackQueueState.COMPLETED } }
    val skippedCount = remember(items) { items.count {
        it.downloadState == TrackQueueState.SKIPPED || it.downloadState == TrackQueueState.SKIPPED_EXISTS
    } }
    val failedCount = remember(items) { items.count { it.downloadState == TrackQueueState.FAILED } }
    val pendingCount = remember(items) { items.count {
        it.downloadState != TrackQueueState.COMPLETED &&
            it.downloadState != TrackQueueState.SKIPPED &&
            it.downloadState != TrackQueueState.SKIPPED_EXISTS
    } }
    val doneCount = completedCount + skippedCount
    val remainingCount = (totalTracks - doneCount - failedCount).coerceAtLeast(0)
    val isFinished = !isDownloading && doneCount + failedCount >= totalTracks
    val isComplete = isFinished && failedCount == 0

    val activeItem = remember(items, progress.trackId) {
        items.firstOrNull { it.downloadState == TrackQueueState.DOWNLOADING }
            ?: items.firstOrNull { progress.trackId != null && (it.url == progress.trackId || it.metadata?.id == progress.trackId) }
            ?: items.firstOrNull { it.downloadState == TrackQueueState.WAITING || it.downloadState == TrackQueueState.PREFETCHING }
    }

    val hasKnownTrackPercent = (progress.percent ?: -1) >= 0
    val currentTrackPercent = (progress.percent ?: 0).coerceIn(0, 100)
    val overallFraction = ((doneCount.toFloat() + (if (isDownloading) (currentTrackPercent.toFloat() / 100f).coerceIn(0f, 1f) else 0f)) / totalTracks.toFloat()).coerceIn(0f, 1f)
    val overallPercent = (overallFraction * 100).toInt().coerceIn(0, 100)

    val trackFraction = (currentTrackPercent.toFloat() / 100f).coerceIn(0f, 1f)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(SoundoRadius.medium),
        color = SoundoColors.surface,
        border = if (isDownloading) BorderStroke(1.dp, SoundoColors.primary.copy(alpha = 0.4f)) else null,
    ) {
        Column(
            modifier = Modifier.padding(SoundoSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(SoundoSpacing.m),
        ) {
            // в”Ђв”Ђ Playlist Header with Large Cover в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.m),
            ) {
                val coverUrl = queue.artworkUrl ?: items.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(SoundoRadius.medium))
                        .background(SoundoColors.surfaceElevated),
                    contentAlignment = Alignment.Center,
                ) {
                    if (!coverUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = coverUrl,
                            contentDescription = stringResource(R.string.cover),
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.LibraryMusic,
                            contentDescription = null,
                            tint = SoundoColors.primary,
                            modifier = Modifier.size(32.dp),
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = queue.title,
                        style = SoundoTypography.sectionTitle,
                        color = SoundoColors.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    queue.author?.takeIf { it.isNotBlank() }?.let { author ->
                        Text(
                            text = author,
                            style = SoundoTypography.bodySmall,
                            color = SoundoColors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val statusSubtitle = when {
                        isDownloading && isPaused -> stringResource(R.string.playlist_paused_percent, overallPercent)
                        isDownloading -> stringResource(R.string.playlist_progress, doneCount, totalTracks, overallPercent)
                        isComplete -> stringResource(R.string.playlist_complete_count, totalTracks)
                        doneCount > 0 -> stringResource(R.string.playlist_downloaded_count, doneCount, totalTracks)
                        else -> stringResource(R.string.playlist_total_count, totalTracks)
                    }
                    Text(
                        text = statusSubtitle,
                        style = SoundoTypography.caption,
                        color = if (isDownloading) SoundoColors.primary else SoundoColors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // в”Ђв”Ђ Overall Progress Section в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(SoundoRadius.small),
                color = SoundoColors.surfaceElevated,
            ) {
                Column(
                    modifier = Modifier.padding(SoundoSpacing.m),
                    verticalArrangement = Arrangement.spacedBy(SoundoSpacing.s),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = when {
                                isComplete -> stringResource(R.string.playlist_downloaded)
                                isFinished -> stringResource(R.string.playlist_stat_errors, failedCount)
                                isDownloading && isPaused -> stringResource(R.string.playlist_download_pause)
                                isDownloading -> stringResource(R.string.playlist_downloading)
                                else -> stringResource(R.string.playlist_ready)
                            },
                            style = SoundoTypography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                            color = if (isComplete) SoundoColors.success else SoundoColors.textPrimary,
                        )
                        Text(
                            text = "$overallPercent%",
                            style = SoundoTypography.bodySmall.copy(fontWeight = FontWeight.Bold),
                            color = if (isComplete) SoundoColors.success else SoundoColors.primary,
                        )
                    }

                    LinearProgressIndicator(
                        progress = { overallFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = if (isComplete) SoundoColors.success else SoundoColors.primary,
                        trackColor = SoundoColors.surface,
                    )

                    // Stats summary details
                    val statsSummary = if (isFinished) {
                        buildList {
                            if (completedCount > 0) add(stringResource(R.string.playlist_stat_downloaded, completedCount))
                            if (skippedCount > 0) add(stringResource(R.string.playlist_stat_existing, skippedCount))
                            if (failedCount > 0) add(stringResource(R.string.playlist_stat_failed, failedCount))
                        }.joinToString(" \u00B7 ")
                    } else {
                        val parts = mutableListOf<String>()
                        parts.add(stringResource(R.string.playlist_stat_done, doneCount, totalTracks))
                        if (remainingCount > 0 && isDownloading) parts.add(stringResource(R.string.playlist_stat_remaining, remainingCount))
                        if (failedCount > 0) parts.add(stringResource(R.string.playlist_stat_errors, failedCount))
                        parts.joinToString(" \u00B7 ")
                    }

                    Text(
                        text = statsSummary,
                        style = SoundoTypography.caption,
                        color = SoundoColors.textSecondary,
                    )
                }
            }

            // в”Ђв”Ђ Active Element (Highlighted Live Track Card) в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
            if (isDownloading && activeItem != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(SoundoRadius.small),
                    color = SoundoColors.primary.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, SoundoColors.primary.copy(alpha = 0.25f)),
                ) {
                    Column(
                        modifier = Modifier.padding(SoundoSpacing.m),
                        verticalArrangement = Arrangement.spacedBy(SoundoSpacing.xs),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.s),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(SoundoColors.primary),
                            )
                            Text(
                                text = activeItem.title ?: stringResource(R.string.playlist_track_preparing),
                                style = SoundoTypography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                color = SoundoColors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (hasKnownTrackPercent) {
                                Text(
                                    text = "$currentTrackPercent%",
                                    style = SoundoTypography.caption.copy(fontWeight = FontWeight.Bold),
                                    color = SoundoColors.primary,
                                )
                            }
                        }

                        activeItem.artist?.takeIf { it.isNotBlank() }?.let { artist ->
                            Text(
                                text = artist,
                                style = SoundoTypography.caption,
                                color = SoundoColors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        if (hasKnownTrackPercent) {
                            LinearProgressIndicator(
                                progress = { trackFraction },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp)),
                                color = SoundoColors.primary,
                                trackColor = SoundoColors.surfaceElevated,
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp)),
                                color = SoundoColors.primary,
                                trackColor = SoundoColors.surfaceElevated,
                            )
                        }

                        // Live metrics (bytes, speed, ETA)
                        val speedText = progress.speedBytesPerSec?.takeIf { it > 0L }?.let { stringResource(R.string.transfer_speed, formatBytes(it)) }
                        val sizeText = if (progress.downloadedBytes != null && progress.downloadedBytes > 0) {
                            val cur = formatBytes(progress.downloadedBytes)
                            val tot = progress.totalBytes?.takeIf { it > 0 }?.let { " / ${formatBytes(it)}" }.orEmpty()
                            "$cur$tot"
                        } else null
                        val etaText = progress.etaSeconds?.takeIf { it >= 0L }?.let { "ETA: ${formatEta(it)}" }
                        val statusText = if (isPaused) stringResource(R.string.download_paused) else stringResource(R.string.download_streaming)

                        val liveMetrics = listOfNotNull(sizeText, speedText, etaText, if (sizeText == null && speedText == null) statusText else null)
                            .joinToString("  \u00B7  ")

                        if (liveMetrics.isNotBlank()) {
                            Text(
                                text = liveMetrics,
                                style = SoundoTypography.meta,
                                color = SoundoColors.textSecondary,
                            )
                        }
                    }
                }
            }

            // в”Ђв”Ђ Controls: Download / Pause / Resume / Skip / Cancel / Retry в”Ђв”Ђ
            if (!isDownloading) {
                if (isFinished) {
                    if (failedCount > 0) {
                        SoundoPrimaryButton(
                            text = stringResource(R.string.playlist_retry_failed, failedCount),
                            onClick = onRetryFailed,
                            icon = Icons.Rounded.Refresh,
                        )
                    } else {
                        Button(
                            onClick = onDownload,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(SoundoRadius.small),
                            colors = ButtonDefaults.buttonColors(containerColor = SoundoColors.primary),
                        ) {
                            Icon(Icons.Rounded.Download, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.download_again), style = SoundoTypography.bodySmall.copy(fontWeight = FontWeight.SemiBold))
                        }
                    }
                } else {
                    SoundoPrimaryButton(
                        text = stringResource(R.string.playlist_download_count, pendingCount),
                        onClick = onDownload,
                        enabled = true,
                        loading = false,
                        icon = Icons.Rounded.Download,
                    )
                }
                if (!isComplete && (doneCount > 0 || failedCount > 0 || canCancelSession)) {
                    TextButton(
                        onClick = onCancel,
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .testTag("playlist_cancel_session_button"),
                    ) {
                        Text(
                            text = stringResource(R.string.cancel_download),
                            style = SoundoTypography.caption.copy(fontWeight = FontWeight.Medium),
                            color = SoundoColors.error,
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.s),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = onPauseResume,
                        modifier = Modifier.weight(if (isPaused) 1.15f else 0.9f),
                        shape = RoundedCornerShape(SoundoRadius.small),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isPaused) SoundoColors.primary else SoundoColors.surfaceElevated,
                            contentColor = if (isPaused) Color.White else SoundoColors.textPrimary,
                        ),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = SoundoSpacing.xs),
                    ) {
                        Icon(
                            imageVector = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (isPaused) stringResource(R.string.resume) else stringResource(R.string.pause),
                            style = SoundoTypography.caption.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    OutlinedButton(
                        onClick = onSkip,
                        modifier = Modifier.weight(1.15f),
                        shape = RoundedCornerShape(SoundoRadius.small),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = SoundoSpacing.xs),
                    ) {
                        Icon(Icons.Rounded.SkipNext, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = stringResource(R.string.skip),
                            style = SoundoTypography.caption.copy(fontWeight = FontWeight.Medium),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    TextButton(
                        onClick = onCancel,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = SoundoSpacing.xs),
                    ) {
                        Text(
                            text = stringResource(R.string.cancel),
                            style = SoundoTypography.caption.copy(fontWeight = FontWeight.Medium),
                            color = SoundoColors.error,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }

            // в”Ђв”Ђ Track List Collapsible в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
            val displayItems = if (isExpanded) emptyList() else items.take(if (isDownloading) 4 else 3)
            Column(verticalArrangement = Arrangement.spacedBy(SoundoSpacing.xs)) {
                displayItems.forEach { item ->
                    val isActiveTrack = isDownloading && item.downloadState == TrackQueueState.DOWNLOADING
                    PlaylistTrackRow(
                        item = item,
                        isActive = isActiveTrack,
                        currentPercent = if (isActiveTrack && hasKnownTrackPercent) currentTrackPercent else null,
                    )
                }
                val hiddenCount = items.size - displayItems.size
                if (items.size > 3) {
                    TextButton(
                        onClick = onToggleExpanded,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = if (isExpanded) stringResource(R.string.collapse_list) else stringResource(R.string.playlist_show_all, hiddenCount),
                            style = SoundoTypography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                            color = SoundoColors.primary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistTrackRow(
    item: TrackQueueItem,
    isActive: Boolean,
    currentPercent: Int?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val imageLoader = remember { SoundoArtworkImageLoaders.get(context) }
    val rowBorder = if (isActive) BorderStroke(1.dp, SoundoColors.primary.copy(alpha = 0.5f)) else null
    val rowBg = if (isActive) SoundoColors.primary.copy(alpha = 0.08f) else SoundoColors.surfaceElevated

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(SoundoRadius.small),
        color = rowBg,
        border = rowBorder,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SoundoSpacing.m, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.s),
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            isActive -> SoundoColors.primary.copy(alpha = 0.2f)
                            item.downloadState == TrackQueueState.COMPLETED -> SoundoColors.primary.copy(alpha = 0.15f)
                            item.downloadState == TrackQueueState.SKIPPED_EXISTS -> SoundoColors.surface
                            item.downloadState == TrackQueueState.SKIPPED -> SoundoColors.surface
                            item.downloadState == TrackQueueState.FAILED -> SoundoColors.error.copy(alpha = 0.15f)
                            else -> SoundoColors.surface
                        }
                    ),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    isActive -> {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = SoundoColors.primary,
                            strokeWidth = 2.dp,
                        )
                    }
                    item.downloadState == TrackQueueState.COMPLETED -> {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = stringResource(R.string.download_ready),
                            tint = SoundoColors.primary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    item.downloadState == TrackQueueState.SKIPPED_EXISTS -> {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = stringResource(R.string.already_exists),
                            tint = SoundoColors.textMuted,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    item.downloadState == TrackQueueState.SKIPPED -> {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = stringResource(R.string.status_skipped),
                            tint = SoundoColors.textMuted,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    item.downloadState == TrackQueueState.FAILED -> {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.status_error),
                            tint = SoundoColors.error,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    else -> {
                        Text(
                            text = "#${item.position}",
                            style = SoundoTypography.meta.copy(fontWeight = FontWeight.Bold),
                            color = SoundoColors.textMuted,
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(SoundoColors.surface),
                contentAlignment = Alignment.Center,
            ) {
                if (!item.thumbnailUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = item.thumbnailUrl,
                        imageLoader = imageLoader,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = SoundoColors.textMuted,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = item.title ?: stringResource(R.string.playlist_track_preparing),
                    style = SoundoTypography.bodySmall.copy(fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium),
                    color = if (isActive) SoundoColors.primary else SoundoColors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = item.artist?.takeIf { it.isNotBlank() } ?: stringResource(R.string.playlist_track_position, item.position),
                    style = SoundoTypography.meta,
                    color = SoundoColors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (isActive && currentPercent != null) {
                Text(
                    text = "$currentPercent%",
                    style = SoundoTypography.caption.copy(fontWeight = FontWeight.Bold),
                    color = SoundoColors.primary,
                )
            } else if (item.downloadState == TrackQueueState.COMPLETED) {
                Text(
                    text = stringResource(R.string.status_done),
                    style = SoundoTypography.meta,
                    color = SoundoColors.primary,
                )
            } else if (item.downloadState == TrackQueueState.SKIPPED_EXISTS) {
                Text(
                    text = stringResource(R.string.status_downloaded),
                    style = SoundoTypography.meta,
                    color = SoundoColors.textMuted,
                )
            } else if (item.downloadState == TrackQueueState.SKIPPED) {
                Text(
                    text = stringResource(R.string.status_skipped),
                    style = SoundoTypography.meta,
                    color = SoundoColors.textMuted,
                )
            } else if (item.downloadState == TrackQueueState.FAILED) {
                Text(
                    text = stringResource(R.string.status_error),
                    style = SoundoTypography.meta,
                    color = SoundoColors.error,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryScreen(
    onOpenUnfinishedDownload: (String) -> Unit,
    onSettingsClick: () -> Unit,
    onRequestAudioAccess: () -> Unit,
    audioAccessGranted: Boolean,
    permissionRefresh: Int,
    isProActive: Boolean,
    onProClick: () -> Unit,
    onOpenPlayer: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val sessionsFlow = remember(context) {
        com.gxbriel.soundo.library.SoundoDatabase.get(context).libraryDao().observeUnfinishedPlaylistSessions()
    }
    val sessions by sessionsFlow.collectAsTabActiveState(emptyList())
    var showSessions by remember { mutableStateOf(false) }
    var cancelSessionId by remember { mutableStateOf<String?>(null) }
    if (showSessions) {
        UnfinishedPlaylistDialog(sessions, { showSessions = false }, { id ->
            showSessions = false
            onOpenUnfinishedDownload(id)
        }, { id -> showSessions = false; cancelSessionId = id })
    }
    cancelSessionId?.let { id ->
        AlertDialog(
            onDismissRequest = { cancelSessionId = null },
            title = { Text(stringResource(R.string.cancel_download)) },
            confirmButton = { TextButton(onClick = {
                cancelSessionId = null
                if (!DownloadScreenState.isDownloading &&
                    (DownloadScreenState.playlistQueue?.sourceUrl ?: DownloadScreenState.playlistQueue?.title) == id
                ) {
                    DownloadScreenState.playlistQueue = null
                    DownloadScreenState.playlistItems = emptyList()
                    DownloadScreenState.hasSubmittedSearch = false
                }
                scope.launch { PlaylistDownloadOrchestrator.cancelSession(context, id) }
            }) { Text(stringResource(R.string.cancel_download)) } },
            dismissButton = { TextButton(onClick = { cancelSessionId = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    val trackModelsFlow = remember(context) { LibraryRepository.observeTrackUiModels(context) }
    val playlistsFlow = remember(context) { LibraryRepository.observePlaylists(context) }
    val currentTrackFlow = remember { PlayerRepository.currentTrackState }
    val trackModels by trackModelsFlow.collectAsTabActiveState(emptyList())
    val playlists by playlistsFlow.collectAsTabActiveState(emptyList())
    val currentTrackState by currentTrackFlow.collectAsTabActiveState(CurrentTrackState())
    var tab by rememberSaveable { mutableStateOf(LibraryTab.Tracks) }
    var librarySource by rememberSaveable { mutableStateOf(LibrarySource.All) }
    val librarySourceOptions = remember {
        listOf(
            LibrarySource.All to R.string.library_source_all,
            LibrarySource.Downloads to R.string.library_source_downloads,
            LibrarySource.Device to R.string.library_source_device,
        )
    }
    val deviceAudioPrefs = remember(context) { context.getSharedPreferences("device_audio_index", Context.MODE_PRIVATE) }
    var deviceAudioEnabled by remember(context) { mutableStateOf(deviceAudioPrefs.getBoolean("enabled", true)) }
    var deviceAudioItems by remember(context) { mutableStateOf<List<DeviceAudioEntity>>(emptyList()) }
    var deviceAudioCount by remember(context) { mutableIntStateOf(0) }
    var deviceAudioScanTrigger by remember { mutableIntStateOf(0) }
    var deviceAudioRevision by remember { mutableIntStateOf(0) }
    var isDeviceAudioScanning by remember { mutableStateOf(false) }
    var isLoadingMoreDeviceAudio by remember { mutableStateOf(false) }
    var deviceAudioError by remember { mutableStateOf<String?>(null) }
    var isPlaylistsGrid by rememberSaveable { mutableStateOf(false) }
    var sortOrder by rememberSaveable { mutableStateOf(TrackSortOrder.DATE_DESC) }
    var showSortMenu by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var selectedPlaylist by remember { mutableStateOf<PlaylistEntity?>(null) }
    var playlistTracks by remember { mutableStateOf<List<TrackEntity>>(emptyList()) }
    var selectedArtistName by remember { mutableStateOf<String?>(null) }
    var selectedTrackIds by remember { mutableStateOf(setOf<String>()) }
    var pendingDeletionIds by remember { mutableStateOf(setOf<String>()) }
    var selectedTrackForMenu by remember { mutableStateOf<TrackUiModel?>(null) }
    var trackToDelete by remember { mutableStateOf<TrackUiModel?>(null) }
    var trackToEdit by remember { mutableStateOf<TrackUiModel?>(null) }
    var trackToAddToPlaylist by remember { mutableStateOf<TrackUiModel?>(null) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var newPlaylistTitle by remember { mutableStateOf("") }
    var newPlaylistCoverUri by remember { mutableStateOf<Uri?>(null) }
    val coverPickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        newPlaylistCoverUri = uri
    }
    val favoriteIdsFlow = remember(context) { LibraryRepository.observeFavoriteTrackIds(context) }
    val favoriteIds by favoriteIdsFlow.collectAsTabActiveState(emptyList())

    fun connectDeviceAudio() {
        deviceAudioPrefs.edit().putBoolean("enabled", true).apply()
        deviceAudioEnabled = true
        librarySource = LibrarySource.Device
        deviceAudioError = null
        deviceAudioScanTrigger++
        onRequestAudioAccess()
    }

    DisposableEffect(context, deviceAudioEnabled, audioAccessGranted) {
        if (!deviceAudioEnabled || !audioAccessGranted) {
            onDispose { }
        } else {
            val handler = android.os.Handler(android.os.Looper.getMainLooper())
            val refresh = Runnable { deviceAudioScanTrigger++ }
            val observer = object : android.database.ContentObserver(handler) {
                override fun onChange(selfChange: Boolean) {
                    handler.removeCallbacks(refresh)
                    handler.postDelayed(refresh, 750L)
                }
            }
            val registered = try {
                context.contentResolver.registerContentObserver(
                    android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, observer,
                )
                true
            } catch (_: SecurityException) {
                false
            }
            onDispose {
                handler.removeCallbacks(refresh)
                if (registered) context.contentResolver.unregisterContentObserver(observer)
            }
        }
    }

    LaunchedEffect(deviceAudioEnabled, audioAccessGranted, permissionRefresh, deviceAudioScanTrigger) {
        if (!deviceAudioEnabled || !audioAccessGranted) {
            deviceAudioItems = emptyList()
            deviceAudioCount = 0
            isDeviceAudioScanning = false
            return@LaunchedEffect
        }
        isDeviceAudioScanning = true
        try {
            val result = withContext(Dispatchers.IO) {
                LocalAudioIndexRepository.scanAndStore(context)
            }
            deviceAudioError = result.failureReason
            if (result.isComplete) {
                deviceAudioRevision++
            }
        } finally {
            isDeviceAudioScanning = false
        }
    }

    LaunchedEffect(deviceAudioEnabled, audioAccessGranted, deviceAudioRevision, query, sortOrder) {
        if (!deviceAudioEnabled || !audioAccessGranted) return@LaunchedEffect
        val search = query.takeIf { it.isNotBlank() }
        if (search != null) kotlinx.coroutines.delay(200)
        val result = withContext(Dispatchers.IO) {
            LocalAudioIndexRepository.getCount(context) to if (search == null) {
                LocalAudioIndexRepository.getSortedPage(context, sortOrder.name, 250, 0)
            } else {
                LocalAudioIndexRepository.getMatching(context, search)
            }
        }
        deviceAudioCount = result.first
        deviceAudioItems = result.second
    }

    val deviceProjectionCache = remember {
        com.gxbriel.soundo.library.LibraryUiProjectionCache<DeviceAudioEntity, TrackUiModel>(
            keyOf = { it.contentUri },
            project = { it.toTrackUiModel() },
        )
    }
    val deviceTrackModels by androidx.compose.runtime.produceState(
        initialValue = emptyList<TrackUiModel>(),
        deviceAudioItems,
        trackModels,
        audioAccessGranted,
        deviceAudioEnabled,
    ) {
        value = if (!audioAccessGranted || !deviceAudioEnabled) {
            withContext(Dispatchers.Default) { deviceProjectionCache.clear() }
            emptyList()
        } else withContext(Dispatchers.Default) {
            val storedByUri = trackModels.associateBy { it.fileUri }
            val storedByStorageKey = trackModels.mapNotNull { track ->
                track.storageKey?.let { it to track }
            }.toMap()
            val projected = deviceProjectionCache.projectAll(deviceAudioItems)
            deviceAudioItems.mapIndexed { index, device ->
                val deviceTrack = projected[index]
                storedByUri[device.contentUri]
                    ?: deviceTrack.mediaStoreAliasUri?.let(storedByUri::get)
                    ?: deviceTrack.storageKey?.let(storedByStorageKey::get)
                    ?: deviceTrack
            }
        }
    }
    // produceState retains its previous value until the new producer runs.
    // Hide device rows immediately when access or indexing is disabled.
    val accessibleDeviceTracks = com.gxbriel.soundo.library.accessibleDeviceTracks(
        deviceTrackModels, audioAccessGranted, deviceAudioEnabled,
    )
    val libraryTrackModels = remember(trackModels, accessibleDeviceTracks, librarySource) {
        val downloads = trackModels.filter { it.origin != TrackOrigin.DEVICE_AUDIO }
        when (librarySource) {
            LibrarySource.All -> {
                val downloadUris = downloads.asSequence().map { it.fileUri }.toHashSet()
                val downloadStorageKeys = downloads.asSequence().mapNotNull { it.storageKey }.toHashSet()
                downloads + accessibleDeviceTracks.filterNot {
                    it.fileUri in downloadUris || it.storageKey?.let(downloadStorageKeys::contains) == true
                }
            }
            LibrarySource.Downloads -> downloads
            LibrarySource.Device -> accessibleDeviceTracks
        }
    }

    SideEffect {
        LibraryJankCounters.onLibraryComposed()
    }

    LaunchedEffect(selectedPlaylist?.id, favoriteIds) {
        val playlist = selectedPlaylist ?: return@LaunchedEffect
        playlistTracks = LibraryRepository.playlistTracks(context, playlist.id)
    }

    val smallProjection = remember(libraryTrackModels, query, tab, sortOrder) {
        if (tab == LibraryTab.Tracks && libraryTrackModels.size <= 30) {
            val tracks = filterAndSortLibraryTracks(libraryTrackModels, query, sortOrder)
            projectLibraryTracks(tracks)
        } else {
            null
        }
    }
    val projectionRequest = remember(libraryTrackModels, query, tab, sortOrder, librarySource) { Any() }
    val backgroundProjection by androidx.compose.runtime.produceState<Pair<Any?, LibraryTrackProjection>>(
        initialValue = null to LibraryTrackProjection(emptyList(), emptyList()),
        projectionRequest,
    ) {
        if (tab != LibraryTab.Tracks || smallProjection != null) return@produceState
        val result = withContext(Dispatchers.Default) {
            trace("SounDo:LibraryFilterSort") {
                val tracks = filterAndSortLibraryTracks(libraryTrackModels, query, sortOrder)
                projectLibraryTracks(tracks)
            }
        }
        value = projectionRequest to result
    }
    // A retained produceState value may belong to the previous filter or source.
    val projection = if (tab != LibraryTab.Tracks) {
        LibraryTrackProjection(emptyList(), emptyList())
    } else {
        smallProjection ?: backgroundProjection.takeIf { it.first === projectionRequest }?.second
            ?: LibraryTrackProjection(emptyList(), emptyList())
    }
    val filteredTracks = projection.tracks
    val playableTracks = projection.playable

    val favoritesTitle = stringResource(R.string.favorites_title)
    val favoritesPlaylist = remember(favoriteIds.size, favoritesTitle) {
        PlaylistEntity(
            id = FAVORITES_PLAYLIST_ID,
            title = favoritesTitle,
            coverUrl = null,
            localCoverUri = null,
            trackCount = favoriteIds.size,
            succeeded = favoriteIds.size,
            failed = 0,
            previewTracksJson = "[]",
            updatedAtMs = System.currentTimeMillis(),
        )
    }

    val filteredPlaylists = remember(playlists, favoritesPlaylist, query, tab) {
        if (tab == LibraryTab.Playlists) {
            val customAndDl = playlists.filterNot { it.id == FAVORITES_PLAYLIST_ID }
                .filter { query.isBlank() || it.title.contains(query, true) }
            val showFavorites = query.isBlank() || favoritesPlaylist.title.contains(query.trim(), ignoreCase = true)
            if (showFavorites) listOf(favoritesPlaylist) + customAndDl else customAndDl
        } else {
            emptyList()
        }
    }
    val playlistGridRows = remember(filteredPlaylists, isPlaylistsGrid) {
        if (isPlaylistsGrid) filteredPlaylists.chunked(2) else emptyList()
    }

    val unknownArtistLabel = stringResource(R.string.unknown_artist)
    val initiallyGroupedArtists = remember(libraryTrackModels, tab, selectedArtistName, unknownArtistLabel) {
        if ((tab == LibraryTab.Artists || selectedArtistName != null) && libraryTrackModels.size <= 30) {
            groupLibraryArtists(libraryTrackModels, unknownArtistLabel)
        } else {
            emptyList()
        }
    }
    val allArtists by androidx.compose.runtime.produceState(
        initialValue = initiallyGroupedArtists,
        libraryTrackModels,
        tab,
        selectedArtistName,
        unknownArtistLabel,
    ) {
        if (tab != LibraryTab.Artists && selectedArtistName == null) {
            value = emptyList()
            return@produceState
        }
        if (libraryTrackModels.size <= 30) {
            value = initiallyGroupedArtists
            return@produceState
        }
        value = withContext(Dispatchers.Default) {
            groupLibraryArtists(libraryTrackModels, unknownArtistLabel)
        }
    }

    val filteredArtists = remember(allArtists, query, tab) {
        if (tab != LibraryTab.Artists) {
            emptyList()
        } else if (query.isBlank()) {
            allArtists
        } else {
            allArtists.filter { it.name.contains(query, ignoreCase = true) }
        }
    }

    val selectedArtist = remember(allArtists, selectedArtistName) {
        selectedArtistName?.let { name -> allArtists.firstOrNull { it.name == name } }
    }

    val playableTracksRef = rememberUpdatedState(playableTracks)

    val pendingLibraryQueue = remember { com.gxbriel.soundo.library.PendingLibraryQueue() }
    DisposableEffect(query, sortOrder, librarySource, tab, selectedPlaylist?.id, selectedArtistName, audioAccessGranted, deviceAudioEnabled) {
        onDispose { pendingLibraryQueue.cancel() }
    }

    fun withCompleteLibraryQueue(action: (List<PlayableTrack>) -> Unit) {
        pendingLibraryQueue.cancel()
        if (tab != LibraryTab.Tracks || selectedPlaylist != null || selectedArtistName != null ||
            librarySource == LibrarySource.Downloads ||
            !audioAccessGranted || !deviceAudioEnabled || query.isNotBlank() || deviceAudioItems.size >= deviceAudioCount
        ) {
            action(playableTracksRef.value)
            return
        }
        val downloads = trackModels.filter { it.origin != TrackOrigin.DEVICE_AUDIO }
        val source = librarySource
        val sort = sortOrder
        pendingLibraryQueue.launch(scope) {
            val queue = withContext(Dispatchers.IO) {
                val devices = LocalAudioIndexRepository.getMatching(context, "")
                val byUri = downloads.associateBy { it.fileUri }
                val byKey = downloads.mapNotNull { track -> track.storageKey?.let { it to track } }.toMap()
                val models = devices.map { device ->
                    val model = device.toTrackUiModel()
                    byUri[device.contentUri] ?: model.mediaStoreAliasUri?.let(byUri::get)
                        ?: model.storageKey?.let(byKey::get) ?: model
                }
                val combined = if (source == LibrarySource.All) {
                    val uris = downloads.mapTo(HashSet()) { it.fileUri }
                    val keys = downloads.mapNotNullTo(HashSet()) { it.storageKey }
                    downloads + models.filterNot { it.fileUri in uris || it.storageKey?.let(keys::contains) == true }
                } else models
                filterAndSortLibraryTracks(combined, "", sort).map { it.toPlayableTrack() }
            }
            action(queue)
        }
    }

    val onLongPressTrackAction: (TrackUiModel) -> Unit = remember {
        { track ->
            selectedTrackIds = if (selectedTrackIds.contains(track.id)) {
                selectedTrackIds - track.id
            } else {
                selectedTrackIds + track.id
            }
        }
    }
    val onMenuClickTrackAction: (TrackUiModel) -> Unit = remember {
        { track ->
            selectedTrackForMenu = track
        }
    }

    if (pendingDeletionIds.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { pendingDeletionIds = emptySet() },
            title = { Text(stringResource(R.string.delete_selected_tracks_title)) },
            text = { Text(stringResource(R.string.delete_selected_tracks_message, pendingDeletionIds.size)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        val ids = pendingDeletionIds
                        pendingDeletionIds = emptySet()
                        selectedTrackIds = selectedTrackIds - ids
                        scope.launch {
                            ids.forEach { id ->
                                LibraryRepository.deleteDownloadedTrack(context, id)?.let { uri ->
                                    DownloadScreenState.forgetDeletedTrack(uri.toString())
                                    PlayerRepository.forgetUnavailableTrack(uri)
                                }
                            }
                        }
                    },
                ) { Text(stringResource(R.string.delete), color = SoundoColors.error) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeletionIds = emptySet() }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    if (selectedPlaylist != null) {
        val pl = selectedPlaylist ?: return
        PlaylistDetailScreen(
            playlist = pl,
            tracks = playlistTracks,
            onBack = { selectedPlaylist = null },
            onPlayAll = { shuffle ->
                PlayerRepository.playQueue(context, playlistTracks.map { it.toPlayableTrack() }, shuffle = shuffle)
                onOpenPlayer()
            },
            onPlayTrack = { index ->
                PlayerRepository.playQueueItemAt(context, playlistTracks.map { it.toPlayableTrack() }, index)
            },
            onRemoveTrack = { index ->
                val track = playlistTracks.getOrNull(index) ?: return@PlaylistDetailScreen
                scope.launch {
                    if (pl.id == FAVORITES_PLAYLIST_ID) {
                        LibraryRepository.toggleFavorite(context, track.id)
                    } else {
                        LibraryRepository.removePlaylistOccurrence(context, pl.id, track.id, index)
                    }
                    playlistTracks = LibraryRepository.playlistTracks(context, pl.id)
                }
            },
            onDeletePlaylist = if (pl.id.startsWith("custom_pl_")) {
                {
                    selectedPlaylist = null
                    scope.launch {
                        LibraryRepository.deletePlaylist(context, pl.id)
                    }
                }
            } else null,
        )
        return
    }

    if (selectedArtist != null) {
        val currentArtist = selectedArtist
        val artistPlayableTracks = remember(currentArtist.tracks) {
            currentArtist.tracks.map { it.toPlayableTrack() }
        }
        val artistPlayableTracksRef = rememberUpdatedState(artistPlayableTracks)

        ArtistDetailScreen(
            artist = currentArtist,
            selectedTrackIds = selectedTrackIds,
            onBack = {
                if (selectedTrackIds.isNotEmpty()) {
                    selectedTrackIds = emptySet()
                } else {
                    selectedArtistName = null
                }
            },
            onPlayAll = { shuffle ->
                PlayerRepository.playQueue(context, currentArtist.tracks.map { it.toPlayableTrack() }, shuffle = shuffle)
                onOpenPlayer()
            },
            onPlayTrack = { track ->
                if (selectedTrackIds.isNotEmpty()) {
                    selectedTrackIds = if (selectedTrackIds.contains(track.id)) {
                        selectedTrackIds - track.id
                    } else {
                        selectedTrackIds + track.id
                    }
                } else {
                    if (PlayerRepository.currentTrackState.value.trackId == track.id) {
                        PlayerRepository.playPause()
                    } else {
                        PlayerRepository.playTrack(context, track.toPlayableTrack(), artistPlayableTracksRef.value)
                    }
                }
            },
            onLongPressTrack = onLongPressTrackAction,
            onMenuClickTrack = onMenuClickTrackAction,
            onSelectAll = {
                val allIds = currentArtist.tracks.map { it.id }.toSet()
                selectedTrackIds = if (selectedTrackIds.size == allIds.size) emptySet() else allIds
            },
            onClearSelection = { selectedTrackIds = emptySet() },
            onPlaySelected = {
                val selected = currentArtist.tracks.filter { it.id in selectedTrackIds }
                if (selected.isNotEmpty()) {
                    PlayerRepository.playQueue(context, selected.map { it.toPlayableTrack() })
                    onOpenPlayer()
                }
            },
            onDeleteSelected = {
                pendingDeletionIds = selectedTrackIds.intersect(currentArtist.tracks.map { it.id }.toSet())
            },
        )

        selectedTrackForMenu?.let { track ->
            DropdownMenu(
                expanded = true,
                onDismissRequest = { selectedTrackForMenu = null },
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.play)) },
                    leadingIcon = { Icon(Icons.Rounded.PlayArrow, null) },
                    onClick = {
                        selectedTrackForMenu = null
                        PlayerRepository.playTrack(context, track.toPlayableTrack(), artistPlayableTracksRef.value)
                        onOpenPlayer()
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.play_next)) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, null) },
                    onClick = {
                        selectedTrackForMenu = null
                        PlayerRepository.playNext(track.toPlayableTrack(), context)
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.add_to_queue)) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null) },
                    onClick = {
                        selectedTrackForMenu = null
                        PlayerRepository.addToQueue(track.toPlayableTrack(), context)
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.share)) },
                    leadingIcon = { Icon(Icons.Rounded.Share, null) },
                    onClick = {
                        selectedTrackForMenu = null
                        shareUri(context, Uri.parse(track.fileUri))
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.delete_downloaded_file)) },
                    leadingIcon = { Icon(Icons.Rounded.Delete, null) },
                    onClick = {
                        selectedTrackForMenu = null
                        trackToDelete = track
                    },
                )
            }
        }

        trackToDelete?.let { track ->
            AlertDialog(
                onDismissRequest = { trackToDelete = null },
                title = { Text(stringResource(R.string.delete_track_title)) },
                text = { Text(stringResource(R.string.delete_track_message, track.title)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val toDelete = track
                            trackToDelete = null
                            scope.launch {
                                LibraryRepository.deleteDownloadedTrack(context, toDelete.id)?.let { uri ->
                                    DownloadScreenState.forgetDeletedTrack(uri.toString())
                                    PlayerRepository.forgetUnavailableTrack(uri)
                                }
                            }
                        },
                    ) { Text(stringResource(R.string.delete)) }
                },
                dismissButton = {
                    TextButton(onClick = { trackToDelete = null }) { Text(stringResource(R.string.cancel)) }
                },
            )
        }
        return
    }

    TabScopedBackHandler(enabled = selectedTrackIds.isNotEmpty()) {
        selectedTrackIds = emptySet()
    }

    val onPlayTrackAction: (TrackUiModel) -> Unit = { track ->
            pendingLibraryQueue.cancel()
            if (selectedTrackIds.isNotEmpty()) {
                selectedTrackIds = if (selectedTrackIds.contains(track.id)) {
                    selectedTrackIds - track.id
                } else {
                    selectedTrackIds + track.id
                }
            } else {
                if (PlayerRepository.currentTrackState.value.trackId == track.id) {
                    PlayerRepository.playPause()
                } else {
                    withCompleteLibraryQueue { queue ->
                        PlayerRepository.playTrack(context, track.toPlayableTrack(), queue)
                    }
                }
            }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Reserve a non-scrolling header row; the root owns the global PRO/settings actions.
        Column(modifier = Modifier.fillMaxSize()) {
            SoundoHeroHeader(
                modifier = Modifier
                    .padding(top = SoundoSpacing.headerTopGap)
                    .padding(horizontal = SoundoSpacing.outerHorizontal),
                title = stringResource(R.string.library),
                horizontalPadding = 0.dp,
            )
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds().testTag("library_list"),
                contentPadding = PaddingValues(
                    start = SoundoSpacing.outerHorizontal,
                    top = SoundoSpacing.l,
                    end = SoundoSpacing.outerHorizontal,
                    bottom = libraryContentBottomPadding(currentTrackState.currentTrack != null, selectedTrackIds.isNotEmpty()),
                ),
                verticalArrangement = Arrangement.spacedBy(SoundoSpacing.l),
            ) {
                item(
                    key = "library_header_content",
                    contentType = "library_header_content",
                ) {
                    val tracksLabel = stringResource(R.string.tracks)
                    val playlistsLabel = stringResource(R.string.playlists)
                    val artistsLabel = stringResource(R.string.artists)
                    val libraryTabs = remember(tracksLabel, playlistsLabel, artistsLabel) {
                        listOf(
                            LibraryTab.Tracks to tracksLabel,
                            LibraryTab.Playlists to playlistsLabel,
                            LibraryTab.Artists to artistsLabel,
                        )
                    }
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(SoundoSpacing.l),
                    ) {
                        Text(
                            text = stringResource(
                                R.string.library_tracks_count,
                                if (librarySource == LibrarySource.Device) deviceAudioCount else libraryTrackModels.size,
                            ),
                            style = SoundoTypography.bodySmall,
                            color = SoundoColors.textSecondary,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        SoundoTextField(
                            value = query,
                            onValueChange = { query = it },
                            modifier = Modifier.testTag("library_search"),
                            placeholderText = stringResource(R.string.library_search_placeholder),
                            leadingIcon = Icons.Rounded.Search,
                            onClear = if (query.isNotEmpty()) { { query = "" } } else null,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.s),
                        ) {
                            librarySourceOptions.forEach { (source, labelRes) ->
                                SoundoPillChip(
                                    label = stringResource(labelRes),
                                    selected = librarySource == source,
                                    modifier = Modifier.testTag("library_source_${source.name}"),
                                    onClick = {
                                        librarySource = source
                                        selectedTrackIds = emptySet()
                                    },
                                )
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.s),
                        ) {
                            libraryTabs.forEachIndexed { index, (tabItem, label) ->
                                SoundoPillChip(
                                    label = label,
                                    selected = tab == tabItem,
                                    onClick = { tab = tabItem },
                                    modifier = Modifier.testTag("segment_$index"),
                                )
                            }
                        }
                    }
                }
                if (sessions.isNotEmpty()) {
                    item(
                        key = "unfinished-downloads",
                        contentType = "unfinished-downloads",
                    ) {
                        Surface(
                            onClick = { showSessions = true },
                            shape = RoundedCornerShape(SoundoRadius.medium),
                            color = SoundoColors.surface,
                            border = BorderStroke(1.dp, SoundoColors.primary.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("library_unfinished_downloads_button"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = SoundoSpacing.m, vertical = SoundoSpacing.s),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "${stringResource(R.string.library_unfinished_downloads)} (${sessions.size})",
                                    style = SoundoTypography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = SoundoColors.primary,
                                )
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    tint = SoundoColors.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
                when (tab) {
                    LibraryTab.Tracks -> {
                        if (librarySource == LibrarySource.Device) {
                            item(
                                key = "library_device_audio_actions",
                                contentType = "library_device_audio_actions",
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(SoundoSpacing.xs),
                                ) {
                                    if (!deviceAudioEnabled) {
                                        Text(
                                            text = stringResource(R.string.library_device_connect_message),
                                            style = SoundoTypography.bodySmall,
                                            color = SoundoColors.textSecondary,
                                        )
                                        TextButton(onClick = ::connectDeviceAudio) {
                                            Text(stringResource(R.string.library_device_connect))
                                        }
                                    } else if (!audioAccessGranted) {
                                        Text(
                                            text = stringResource(R.string.library_device_connect_message),
                                            style = SoundoTypography.bodySmall,
                                            color = SoundoColors.textSecondary,
                                        )
                                        TextButton(onClick = {
                                            deviceAudioScanTrigger++
                                            onRequestAudioAccess()
                                        }) {
                                            Text(stringResource(R.string.library_device_permission))
                                        }
                                    } else {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = if (isDeviceAudioScanning) {
                                                    stringResource(R.string.library_device_loading)
                                                } else {
                                                    stringResource(R.string.library_tracks_count, deviceAudioCount)
                                                },
                                                style = SoundoTypography.bodySmall,
                                                color = SoundoColors.textSecondary,
                                            )
                                            TextButton(
                                                enabled = !isDeviceAudioScanning,
                                                onClick = { deviceAudioScanTrigger++ },
                                            ) {
                                                Text(stringResource(R.string.library_device_refresh))
                                            }
                                        }
                                        if (deviceAudioError != null) {
                                            Text(
                                                text = stringResource(R.string.library_device_scan_failed),
                                                style = SoundoTypography.bodySmall,
                                                color = SoundoColors.error,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        item(
                            key = "library_tracks_actions",
                            contentType = "library_tracks_actions",
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.library_tracks_count, filteredTracks.size),
                                    style = SoundoTypography.caption.copy(fontWeight = FontWeight.Medium),
                                    color = SoundoColors.textSecondary,
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (filteredTracks.isNotEmpty()) {
                                        Surface(
                                            onClick = {
                                                withCompleteLibraryQueue { queue ->
                                                    PlayerRepository.playQueue(context, queue, shuffle = true)
                                                }
                                            },
                                            shape = RoundedCornerShape(50),
                                            color = SoundoColors.surfaceStrong,
                                            border = BorderStroke(1.dp, SoundoColors.outlineSubtle),
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Shuffle,
                                                    contentDescription = stringResource(R.string.shuffle),
                                                    modifier = Modifier.size(16.dp),
                                                    tint = SoundoColors.primary,
                                                )
                                                Text(
                                                    text = stringResource(R.string.shuffle),
                                                    style = SoundoTypography.caption.copy(fontWeight = FontWeight.Medium),
                                                    color = SoundoColors.textPrimary,
                                                )
                                            }
                                        }
                                    }
                                    Box {
                                        Surface(
                                            onClick = { showSortMenu = true },
                                            shape = RoundedCornerShape(50),
                                            color = SoundoColors.surfaceStrong,
                                            border = BorderStroke(1.dp, SoundoColors.outlineSubtle),
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.SwapVert,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp),
                                                    tint = SoundoColors.primary,
                                                )
                                                Text(
                                                    text = stringResource(sortOrder.titleRes),
                                                    style = SoundoTypography.caption.copy(fontWeight = FontWeight.Medium),
                                                    color = SoundoColors.textPrimary,
                                                )
                                                Icon(
                                                    imageVector = Icons.Rounded.ArrowDropDown,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp),
                                                    tint = SoundoColors.textSecondary,
                                                )
                                            }
                                        }
                                        DropdownMenu(
                                            expanded = showSortMenu,
                                            onDismissRequest = { showSortMenu = false },
                                        ) {
                                            TrackSortOrder.entries.forEach { order ->
                                                DropdownMenuItem(
                                                    text = {
                                                        Text(
                                                            text = stringResource(order.titleRes),
                                                            style = SoundoTypography.bodySmall,
                                                            color = if (order == sortOrder) SoundoColors.primary else SoundoColors.textPrimary,
                                                            fontWeight = if (order == sortOrder) FontWeight.Bold else FontWeight.Normal,
                                                        )
                                                    },
                                                    onClick = {
                                                        sortOrder = order
                                                        showSortMenu = false
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (filteredTracks.isEmpty()) {
                            item(
                                key = "library_tracks_empty",
                                contentType = "library_tracks_empty",
                            ) {
                                if (!audioAccessGranted && librarySource == LibrarySource.All) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = SoundoSpacing.xl),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(SoundoSpacing.s),
                                    ) {
                                        Text("Нужен доступ к музыке", style = SoundoTypography.cardTitle, color = SoundoColors.textPrimary)
                                        Text(
                                            "Разрешите доступ, чтобы увидеть аудиофайлы устройства. Треки, скачанные в СаунДо, доступны и без этого разрешения.",
                                            style = SoundoTypography.bodySmall,
                                            color = SoundoColors.textSecondary,
                                            textAlign = TextAlign.Center,
                                        )
                                        TextButton(onClick = onRequestAudioAccess) { Text("Запросить доступ") }
                                    }
                                } else if (librarySource == LibrarySource.Device) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = SoundoSpacing.xl),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(SoundoSpacing.s),
                                    ) {
                                        Text(
                                            stringResource(
                                                if (deviceAudioCount == 0) R.string.library_device_empty_title
                                                else R.string.library_search_empty_title,
                                            ),
                                            style = SoundoTypography.cardTitle,
                                            color = SoundoColors.textPrimary,
                                        )
                                        Text(
                                            stringResource(
                                                if (deviceAudioCount == 0) R.string.library_device_empty_subtitle
                                                else R.string.library_search_empty_subtitle,
                                            ),
                                            style = SoundoTypography.bodySmall,
                                            color = SoundoColors.textSecondary,
                                            textAlign = TextAlign.Center,
                                        )
                                    }
                                } else SoundoEmptyRecentHint()
                            }
                        } else {
                            items(
                                items = filteredTracks,
                                key = { it.id },
                                contentType = { "track_row" },
                            ) { track ->
                                val isCurrent = currentTrackState.trackId == track.id
                                val isPlayingCurrent = isCurrent && currentTrackState.isPlaying
                                val isSelected = selectedTrackIds.contains(track.id)
                                LightweightTrackRow(
                                    track = track,
                                    isCurrentTrack = isCurrent,
                                    isPlayingCurrent = isPlayingCurrent,
                                    isSelected = isSelected,
                                    isSelectionMode = selectedTrackIds.isNotEmpty(),
                                    onPlay = onPlayTrackAction,
                                    onLongPress = if (track.origin != TrackOrigin.DEVICE_AUDIO) onLongPressTrackAction else null,
                                    onMenuClick = onMenuClickTrackAction,
                                )
                            }
                        }
                        if (
                            librarySource != LibrarySource.Downloads && audioAccessGranted &&
                            query.isBlank() && deviceAudioItems.size < deviceAudioCount
                        ) {
                            item(key = "device_audio_load_more", contentType = "device_audio_load_more") {
                                TextButton(
                                    enabled = !isLoadingMoreDeviceAudio,
                                    onClick = {
                                        if (isLoadingMoreDeviceAudio) return@TextButton
                                        scope.launch {
                                            isLoadingMoreDeviceAudio = true
                                            val offset = deviceAudioItems.size
                                            val sort = sortOrder
                                            val revision = deviceAudioRevision
                                            try {
                                                val nextPage = withContext(Dispatchers.IO) {
                                                    LocalAudioIndexRepository.getSortedPage(context, sort.name, 250, offset)
                                                }
                                                if (sortOrder == sort && deviceAudioRevision == revision &&
                                                    query.isBlank() && deviceAudioItems.size == offset && audioAccessGranted
                                                ) {
                                                    deviceAudioItems = deviceAudioItems + nextPage
                                                }
                                            } finally {
                                                isLoadingMoreDeviceAudio = false
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(stringResource(R.string.library_device_load_more))
                                }
                            }
                        }
                    }
                    LibraryTab.Playlists -> {
                        item(
                            key = "library_playlists_actions",
                            contentType = "library_playlists_actions",
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.playlists_count, filteredPlaylists.size),
                                    style = SoundoTypography.sectionTitle,
                                    color = SoundoColors.textPrimary,
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Surface(
                                        onClick = { isPlaylistsGrid = !isPlaylistsGrid },
                                        shape = RoundedCornerShape(10.dp),
                                        color = SoundoColors.surfaceStrong,
                                        border = BorderStroke(1.dp, SoundoColors.outlineSubtle),
                                        modifier = Modifier.testTag("playlists_view_toggle"),
                                    ) {
                                        Box(
                                            modifier = Modifier.size(34.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = if (isPlaylistsGrid) Icons.Rounded.FormatListBulleted else Icons.Rounded.GridView,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                                tint = SoundoColors.textPrimary,
                                            )
                                        }
                                    }
                                    TextButton(onClick = {
                                        newPlaylistTitle = ""
                                        newPlaylistCoverUri = null
                                        showCreatePlaylistDialog = true
                                    }) {
                                        Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp), tint = SoundoColors.primary)
                                        Spacer(Modifier.width(4.dp))
                                        Text(stringResource(R.string.create_action), style = SoundoTypography.caption.copy(fontWeight = FontWeight.SemiBold), color = SoundoColors.primary)
                                    }
                                }
                            }
                        }
                        if (filteredPlaylists.isEmpty()) {
                            item(
                                key = "library_playlists_empty",
                                contentType = "library_playlists_empty",
                            ) {
                                SoundoSectionHeader(
                                    title = stringResource(R.string.playlist_empty_title),
                                    subtitle = stringResource(R.string.playlist_empty_subtitle),
                                )
                            }
                        } else if (isPlaylistsGrid) {
                            items(playlistGridRows, key = { row -> row.joinToString("_") { it.id } }, contentType = { "playlist_grid_row" }) { rowPlaylists ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.m),
                                ) {
                                    rowPlaylists.forEach { playlist ->
                                        PlaylistGridCard(
                                            playlist = playlist,
                                            onClick = { selectedPlaylist = playlist },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    if (rowPlaylists.size == 1) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        } else {
                            items(filteredPlaylists, key = { it.id }, contentType = { "playlist" }) { playlist ->
                                PlaylistCard(playlist = playlist, onClick = { selectedPlaylist = playlist })
                            }
                        }
                    }
                    LibraryTab.Artists -> {
                        if (filteredArtists.isEmpty()) {
                            item(
                                key = "library_artists_empty",
                                contentType = "library_artists_empty",
                            ) {
                                SoundoSectionHeader(
                                    title = stringResource(R.string.artists_empty_title),
                                    subtitle = stringResource(R.string.artists_empty_subtitle),
                                )
                            }
                        } else {
                            items(filteredArtists, key = { it.name }, contentType = { "artist" }) { artist ->
                                ArtistCard(artist = artist, onClick = { selectedArtistName = artist.name })
                            }
                        }
                    }
                }
            }
        }

        // Floating multi-selection action bar
        AnimatedVisibility(
            visible = selectedTrackIds.isNotEmpty(),
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(SoundoSpacing.l)
                .padding(bottom = if (currentTrackState.currentTrack != null) 88.dp else 8.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(SoundoRadius.large),
                color = SoundoColors.surfaceStrong,
                border = BorderStroke(1.dp, SoundoColors.outlineSubtle),
                shadowElevation = 8.dp,
                modifier = Modifier.fillMaxWidth().testTag("selection_actions"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = SoundoSpacing.m, vertical = SoundoSpacing.s),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.xs),
                    ) {
                        IconButton(
                            onClick = { selectedTrackIds = emptySet() },
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.cancel),
                                tint = SoundoColors.textPrimary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Text(
                            text = "${selectedTrackIds.size}",
                            style = SoundoTypography.sectionTitle,
                            color = SoundoColors.primary,
                        )
                        Text(
                            text = stringResource(R.string.selection_label),
                            style = SoundoTypography.bodySmall,
                            color = SoundoColors.textSecondary,
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.xs),
                    ) {
                        TextButton(
                            onClick = {
                                SoundoHaptics.tap(view)
                                val allIds = filteredTracks.map { it.id }.toSet()
                                selectedTrackIds = if (selectedTrackIds.size == allIds.size) emptySet() else allIds
                            },
                        ) {
                            Text(
                                text = if (selectedTrackIds.size == filteredTracks.size) stringResource(R.string.deselect_all) else stringResource(R.string.select_all),
                                style = SoundoTypography.caption.copy(fontWeight = FontWeight.SemiBold),
                                color = SoundoColors.primary,
                            )
                        }

                        IconButton(
                            onClick = {
                                SoundoHaptics.tap(view)
                                val selected = filteredTracks.filter { it.id in selectedTrackIds }
                                if (selected.isNotEmpty()) {
                                    PlayerRepository.playQueue(context, selected.map { it.toPlayableTrack() })
                                    onOpenPlayer()
                                }
                            },
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = stringResource(R.string.play),
                                tint = SoundoColors.primary,
                                modifier = Modifier.size(22.dp),
                            )
                        }

                        IconButton(
                            onClick = {
                                SoundoHaptics.heavy(view)
                                pendingDeletionIds = selectedTrackIds.intersect(filteredTracks.map { it.id }.toSet())
                            },
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Delete,
                                contentDescription = stringResource(R.string.delete),
                                tint = SoundoColors.error,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    selectedTrackForMenu?.let { track ->
        val isFav = favoriteIds.contains(track.id)
        DropdownMenu(
            expanded = true,
            onDismissRequest = { selectedTrackForMenu = null },
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.play)) },
                leadingIcon = { Icon(Icons.Rounded.PlayArrow, null) },
                onClick = {
                    selectedTrackForMenu = null
                    withCompleteLibraryQueue { queue ->
                        PlayerRepository.playTrack(context, track.toPlayableTrack(), queue)
                        onOpenPlayer()
                    }
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.play_next)) },
                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, null) },
                onClick = {
                    selectedTrackForMenu = null
                    PlayerRepository.playNext(track.toPlayableTrack(), context)
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.add_to_queue)) },
                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null) },
                onClick = {
                    selectedTrackForMenu = null
                    PlayerRepository.addToQueue(track.toPlayableTrack(), context)
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(if (isFav) R.string.player_remove_favorite else R.string.player_add_favorite)) },
                leadingIcon = {
                    Icon(
                        if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        null,
                        tint = if (isFav) SoundoColors.primary else SoundoColors.textPrimary,
                    )
                },
                onClick = {
                    val t = track
                    selectedTrackForMenu = null
                    scope.launch {
                        val trackId = if (t.origin == TrackOrigin.DEVICE_AUDIO) {
                            LibraryRepository.ensureDeviceTrackInLibrary(context, t)
                        } else t.id
                        LibraryRepository.toggleFavorite(context, trackId)
                    }
                },
            )
            if (track.origin != TrackOrigin.DEVICE_AUDIO) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.edit_action)) },
                    leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                    onClick = {
                        trackToEdit = track
                        selectedTrackForMenu = null
                    },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.add_to_playlist)) },
                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null) },
                onClick = {
                    trackToAddToPlaylist = track
                    selectedTrackForMenu = null
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.share)) },
                leadingIcon = { Icon(Icons.Rounded.Share, null) },
                onClick = {
                    selectedTrackForMenu = null
                    shareUri(context, Uri.parse(track.fileUri))
                },
            )
            if (track.origin != TrackOrigin.DEVICE_AUDIO) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.delete_downloaded_file)) },
                    leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = SoundoColors.error) },
                    onClick = {
                        selectedTrackForMenu = null
                        trackToDelete = track
                    },
                )
            }
        }
    }

    trackToEdit?.let { track ->
        var editArtist by remember(track) { mutableStateOf(track.artist) }
        var editTitle by remember(track) { mutableStateOf(track.title) }
        AlertDialog(
            onDismissRequest = { trackToEdit = null },
            title = { Text(stringResource(R.string.edit_track)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(SoundoSpacing.m)) {
                    Text(stringResource(R.string.track_artist_label), style = SoundoTypography.caption, color = SoundoColors.textSecondary)
                    SoundoTextField(
                        value = editArtist,
                        onValueChange = { editArtist = it },
                        placeholderText = stringResource(R.string.track_artist_label),
                    )
                    Text(stringResource(R.string.track_title_label), style = SoundoTypography.caption, color = SoundoColors.textSecondary)
                    SoundoTextField(
                        value = editTitle,
                        onValueChange = { editTitle = it },
                        placeholderText = stringResource(R.string.track_title_label),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = editTitle.isNotBlank(),
                    onClick = {
                        val t = track
                        val newTitle = editTitle.trim()
                        val newArtist = editArtist.trim()
                        trackToEdit = null
                        scope.launch {
                            LibraryRepository.updateTrackMetadata(context, t.id, newTitle, newArtist)
                            PlayerRepository.updateTrackMetadata(t.id, newTitle, newArtist)
                        }
                    },
                ) { Text(stringResource(R.string.save_action)) }
            },
            dismissButton = {
                TextButton(onClick = { trackToEdit = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    trackToAddToPlaylist?.let { track ->
        val customPlaylists = playlists.filterNot { it.id == FAVORITES_PLAYLIST_ID }
        AlertDialog(
            onDismissRequest = { trackToAddToPlaylist = null },
            title = { Text(stringResource(R.string.add_to_playlist)) },
            text = {
                if (customPlaylists.isEmpty()) {
                    Text(stringResource(R.string.playlist_none_created), style = SoundoTypography.bodySmall, color = SoundoColors.textSecondary)
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(SoundoSpacing.xs), modifier = Modifier.heightIn(max = 300.dp)) {
                        items(
                            items = customPlaylists,
                            key = { it.id },
                            contentType = { "playlist_select" },
                        ) { pl ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val t = track
                                        trackToAddToPlaylist = null
                                        scope.launch {
                                            if (t.origin == TrackOrigin.DEVICE_AUDIO) {
                                                LibraryRepository.addDeviceTrackToPlaylist(context, pl.id, t)
                                            } else {
                                                LibraryRepository.addTrackToPlaylist(context, pl.id, t.id)
                                            }
                                            android.widget.Toast.makeText(context, context.getString(R.string.playlist_added_to, pl.title), android.widget.Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                shape = RoundedCornerShape(SoundoRadius.small),
                                color = SoundoColors.surfaceElevated,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = SoundoSpacing.m, vertical = SoundoSpacing.s),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.m),
                                ) {
                                    Icon(Icons.Rounded.LibraryMusic, null, tint = SoundoColors.primary, modifier = Modifier.size(20.dp))
                                    Text(pl.title, style = SoundoTypography.body, color = SoundoColors.textPrimary)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { trackToAddToPlaylist = null }) { Text(stringResource(R.string.close)) }
            },
        )
    }

    if (showCreatePlaylistDialog) {
        AlertDialog(
            onDismissRequest = { showCreatePlaylistDialog = false },
            title = { Text(stringResource(R.string.playlist_create_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(SoundoSpacing.m)) {
                    SoundoTextField(
                        value = newPlaylistTitle,
                        onValueChange = { newPlaylistTitle = it },
                        placeholderText = stringResource(R.string.playlist_name),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.m),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(SoundoRadius.small))
                                .background(SoundoColors.surfaceElevated)
                                .clickable { coverPickerLauncher.launch("image/*") },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (newPlaylistCoverUri != null) {
                                AsyncImage(model = newPlaylistCoverUri, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            } else {
                                Icon(Icons.Rounded.Add, null, tint = SoundoColors.textSecondary)
                            }
                        }
                        TextButton(onClick = { coverPickerLauncher.launch("image/*") }) {
                            Text(stringResource(if (newPlaylistCoverUri != null) R.string.playlist_change_cover else R.string.playlist_choose_cover))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = newPlaylistTitle.isNotBlank(),
                    onClick = {
                        val title = newPlaylistTitle.trim()
                        val cover = newPlaylistCoverUri
                        showCreatePlaylistDialog = false
                        scope.launch {
                            LibraryRepository.createPlaylist(context, title, cover)
                        }
                    },
                ) { Text(stringResource(R.string.create_action)) }
            },
            dismissButton = {
                TextButton(onClick = { showCreatePlaylistDialog = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    trackToDelete?.let { track ->
        AlertDialog(
            onDismissRequest = { trackToDelete = null },
            title = { Text(stringResource(R.string.delete_track_title)) },
            text = { Text(stringResource(R.string.delete_track_message, track.title)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        val toDelete = track
                        trackToDelete = null
                        scope.launch {
                            LibraryRepository.deleteDownloadedTrack(context, toDelete.id)?.let { uri ->
                                DownloadScreenState.forgetDeletedTrack(uri.toString())
                                PlayerRepository.forgetUnavailableTrack(uri)
                            }
                        }
                    },
                ) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { trackToDelete = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

private val TrackRowShape = RoundedCornerShape(SoundoRadius.small)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LightweightTrackRow(
    track: TrackUiModel,
    isCurrentTrack: Boolean,
    isPlayingCurrent: Boolean,
    isSelected: Boolean = false,
    isSelectionMode: Boolean = false,
    onPlay: (TrackUiModel) -> Unit,
    onLongPress: ((TrackUiModel) -> Unit)? = null,
    onMenuClick: (TrackUiModel) -> Unit,
) {
    SideEffect {
        LibraryJankCounters.onTrackRowComposed(track.id)
    }

    val artworkUrl = track.artworkSource
    val context = LocalContext.current
    val density = LocalDensity.current
    val targetSizePx = remember(density) { with(density) { 48.dp.roundToPx() } }
    val imageLoader = remember { SoundoArtworkImageLoaders.get(context) }
    val artworkRequest = remember(artworkUrl, targetSizePx) {
        stableSoundoArtworkRequest(
            context = context,
            url = artworkUrl,
            contextName = "lib_track",
            targetSizePx = targetSizePx,
            onBuild = { LibraryJankCounters.onArtworkRequestCreated(artworkUrl) },
        )
    }

    val view = LocalView.current
    val clickModifier = if (onLongPress != null) {
        Modifier.combinedClickable(
            onClick = {
                SoundoHaptics.tap(view)
                onPlay(track)
            },
            onLongClick = {
                SoundoHaptics.longPress(view)
                onLongPress(track)
            },
        )
    } else {
        Modifier.clickable(
            onClick = {
                SoundoHaptics.tap(view)
                onPlay(track)
            },
        )
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(TrackRowShape)
            .background(if (isSelected) SoundoColors.surfaceElevated else SoundoColors.surface)
            .then(if (isSelected) Modifier.border(1.5.dp, SoundoColors.primary.copy(alpha = 0.8f), TrackRowShape) else Modifier)
            .then(clickModifier)
            .padding(horizontal = SoundoSpacing.m, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.m),
    ) {
        if (isSelectionMode) {
            Icon(
                imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = stringResource(if (isSelected) R.string.selection_checked else R.string.selection_not_checked),
                tint = if (isSelected) SoundoColors.primary else SoundoColors.textMuted,
                modifier = Modifier.size(22.dp),
            )
        }

        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(TrackRowShape)
                .background(SoundoColors.surfaceElevated),
            contentAlignment = Alignment.Center,
        ) {
            if (artworkRequest != null) {
                AsyncImage(
                    model = artworkRequest,
                    imageLoader = imageLoader,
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
        }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = track.title,
                    style = SoundoTypography.cardTitle,
                    color = SoundoColors.textPrimary,
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = track.artist,
                    style = SoundoTypography.caption,
                    color = SoundoColors.textSecondary,
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (!isSelectionMode) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .clickable(onClick = {
                                SoundoHaptics.tap(view)
                                onPlay(track)
                            }),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (isPlayingCurrent) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = stringResource(if (isPlayingCurrent) R.string.pause else R.string.play),
                            tint = SoundoColors.primary,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .clickable(onClick = {
                                SoundoHaptics.tap(view)
                                onMenuClick(track)
                            }),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.more),
                            tint = SoundoColors.textSecondary,
                        )
                    }
                }
            }
        }
}

@Composable
private fun PlaylistCard(playlist: PlaylistEntity, onClick: () -> Unit) {
    val date = remember(playlist.updatedAtMs, Locale.getDefault(), java.util.TimeZone.getDefault().id) {
        dateLine(playlist.updatedAtMs)
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(SoundoRadius.medium),
        color = SoundoColors.surface,
    ) {
        Row(
            modifier = Modifier.padding(SoundoSpacing.l),
            horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.m),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(SoundoRadius.small))
                    .background(if (playlist.id == FAVORITES_PLAYLIST_ID) SoundoColors.primary.copy(alpha = 0.14f) else SoundoColors.surfaceElevated),
                contentAlignment = Alignment.Center,
            ) {
                if (playlist.id == FAVORITES_PLAYLIST_ID) {
                    Icon(Icons.Rounded.Favorite, null, tint = SoundoColors.primary, modifier = Modifier.size(36.dp))
                } else {
                    val cover = playlist.localCoverUri ?: playlist.coverUrl
                    if (!cover.isNullOrBlank()) {
                        val context = LocalContext.current
                        val density = LocalDensity.current
                        val imageLoader = remember { SoundoArtworkImageLoaders.get(context) }
                        val coverSizePx = remember(density) { with(density) { 72.dp.roundToPx() } }
                        val coverRequest = remember(cover, coverSizePx, context) {
                            stableSoundoArtworkRequest(
                                context = context,
                                url = cover,
                                contextName = "playlist_list",
                                targetSizePx = coverSizePx,
                            )
                        }
                        AsyncImage(
                            model = coverRequest,
                            imageLoader = imageLoader,
                            contentDescription = stringResource(R.string.cover),
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                        )
                    } else {
                        Icon(Icons.Rounded.LibraryMusic, null, tint = SoundoColors.primary, modifier = Modifier.size(32.dp))
                    }
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(playlist.title, style = SoundoTypography.cardTitle, color = SoundoColors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(pluralStringResource(R.plurals.track_count, playlist.succeeded.coerceAtLeast(playlist.trackCount), playlist.succeeded.coerceAtLeast(playlist.trackCount)), style = SoundoTypography.bodySmall, color = SoundoColors.textSecondary)
                Text(date, style = SoundoTypography.meta, color = SoundoColors.textMuted)
            }
        }
    }
}

@Composable
private fun PlaylistGridCard(
    playlist: PlaylistEntity,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(SoundoRadius.medium),
        color = SoundoColors.surface,
    ) {
        Column(
            modifier = Modifier.padding(SoundoSpacing.m),
            verticalArrangement = Arrangement.spacedBy(SoundoSpacing.s),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(SoundoRadius.small))
                    .background(if (playlist.id == FAVORITES_PLAYLIST_ID) SoundoColors.primary.copy(alpha = 0.14f) else SoundoColors.surfaceElevated),
                contentAlignment = Alignment.Center,
            ) {
                if (playlist.id == FAVORITES_PLAYLIST_ID) {
                    Icon(Icons.Rounded.Favorite, null, tint = SoundoColors.primary, modifier = Modifier.size(48.dp))
                } else {
                    val cover = playlist.localCoverUri ?: playlist.coverUrl
                    if (!cover.isNullOrBlank()) {
                        val context = LocalContext.current
                        val density = LocalDensity.current
                        val tileWidthDp = ((LocalConfiguration.current.screenWidthDp - 44).coerceAtLeast(96) / 2).dp
                        val tileSizePx = remember(density, tileWidthDp) { with(density) { tileWidthDp.roundToPx() } }
                        val imageLoader = remember { SoundoArtworkImageLoaders.get(context) }
                        val coverRequest = remember(cover, tileSizePx, context) {
                            stableSoundoArtworkRequest(
                                context = context,
                                url = cover,
                                contextName = "playlist_grid",
                                targetSizePx = tileSizePx,
                            )
                        }
                        AsyncImage(
                            model = coverRequest,
                            imageLoader = imageLoader,
                            contentDescription = stringResource(R.string.cover),
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                        )
                    } else {
                        Icon(Icons.Rounded.LibraryMusic, null, tint = SoundoColors.primary, modifier = Modifier.size(42.dp))
                    }
                }
            }
            Text(
                text = playlist.title,
                style = SoundoTypography.cardTitle,
                color = SoundoColors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = pluralStringResource(
                    R.plurals.track_count,
                    playlist.succeeded.coerceAtLeast(playlist.trackCount),
                    playlist.succeeded.coerceAtLeast(playlist.trackCount),
                ),
                style = SoundoTypography.bodySmall,
                color = SoundoColors.textSecondary,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun PlaylistDetailScreen(
    playlist: PlaylistEntity,
    tracks: List<TrackEntity>,
    onBack: () -> Unit,
    onPlayAll: (Boolean) -> Unit,
    onPlayTrack: (Int) -> Unit = {},
    onRemoveTrack: ((Int) -> Unit)? = null,
    onDeletePlaylist: (() -> Unit)? = null,
) {
    val currentTrackFlow = remember { PlayerRepository.currentTrackState }
    val currentTrackState by currentTrackFlow.collectAsTabActiveState(CurrentTrackState())
    var showDeleteConfirm by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = SoundoSpacing.outerHorizontal,
            top = SoundoSpacing.headerTopGap,
            end = SoundoSpacing.outerHorizontal,
            bottom = if (currentTrackState.currentTrack != null) 104.dp else SoundoSpacing.xxl,
        ),
        verticalArrangement = Arrangement.spacedBy(SoundoSpacing.l),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onBack) { Text(stringResource(R.string.back)) }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                val cover = playlist.localCoverUri ?: playlist.coverUrl
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.62f)
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(SoundoRadius.artwork))
                        .background(if (playlist.id == FAVORITES_PLAYLIST_ID) SoundoColors.primary.copy(alpha = 0.14f) else SoundoColors.surfaceElevated),
                    contentAlignment = Alignment.Center,
                ) {
                    if (playlist.id == FAVORITES_PLAYLIST_ID) {
                        Icon(Icons.Rounded.Favorite, null, tint = SoundoColors.primary, modifier = Modifier.size(64.dp))
                    } else if (!cover.isNullOrBlank()) {
                        AsyncImage(model = cover, contentDescription = stringResource(R.string.cover), modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    } else {
                        Icon(Icons.Rounded.LibraryMusic, null, tint = SoundoColors.primary, modifier = Modifier.size(64.dp))
                    }
                }
                Spacer(Modifier.height(SoundoSpacing.l))
                Text(playlist.title, style = SoundoTypography.screenTitle, color = SoundoColors.textPrimary, textAlign = TextAlign.Center)
                Text(pluralStringResource(R.plurals.track_count, tracks.size, tracks.size), style = SoundoTypography.body, color = SoundoColors.textSecondary)
                if (onDeletePlaylist != null) {
                    Spacer(Modifier.height(SoundoSpacing.xs))
                    TextButton(
                        onClick = { showDeleteConfirm = true },
                        modifier = Modifier.testTag("playlist_delete"),
                    ) {
                        Text(stringResource(R.string.delete_playlist), color = SoundoColors.error)
                    }
                }
            }
        }
        item {
            SoundoPlaybackActions(
                enabled = tracks.isNotEmpty(),
                onPlayAll = onPlayAll,
            )
        }
        itemsIndexed(tracks, key = { index, track -> "$index:${track.id}" }, contentType = { _, _ -> "track_row" }) { index, track ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(SoundoRadius.medium)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    SoundoTrackRow(
                        title = track.title,
                        artist = track.artist,
                        metaLine = formatDuration((track.durationMs / 1000).takeIf { it > 0 }),
                        thumbnailUrl = track.localArtworkUri ?: track.artworkUrl,
                        modifier = Modifier.testTag("playlist_track_$index"),
                        onClick = { onPlayTrack(index) },
                    )
                }
                if (onRemoveTrack != null) {
                    IconButton(onClick = { onRemoveTrack(index) }, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.remove_action),
                            tint = SoundoColors.textSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }

    if (showDeleteConfirm && onDeletePlaylist != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.playlist_delete_title)) },
            text = { Text(stringResource(R.string.playlist_delete_message, playlist.title)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDeletePlaylist()
                    },
                ) { Text(stringResource(R.string.delete), color = SoundoColors.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun DownloadHistoryCard(item: DownloadHistoryEntity) {
    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(SoundoRadius.medium), color = SoundoColors.surface) {
        Column(modifier = Modifier.padding(SoundoSpacing.l), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(item.title, style = SoundoTypography.cardTitle, color = SoundoColors.textPrimary)
            Text("${item.status} \u00B7 ${item.downloaded}/${item.total}", style = SoundoTypography.bodySmall, color = SoundoColors.textSecondary)
            if (!item.failureReason.isNullOrBlank()) {
                Text(item.failureReason, style = SoundoTypography.meta, color = SoundoColors.error)
            }
        }
    }
}

@Composable
private fun ArtistCard(artist: ArtistUiModel, onClick: () -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val targetSizePx = remember(density) { with(density) { 56.dp.roundToPx() } }
    val imageLoader = remember { SoundoArtworkImageLoaders.get(context) }
    val artworkRequest = remember(artist.artworkUrl, targetSizePx) {
        stableSoundoArtworkRequest(
            context = context,
            url = artist.artworkUrl,
            contextName = "artist_card",
            targetSizePx = targetSizePx,
        )
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(SoundoRadius.medium),
        color = SoundoColors.surface,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = SoundoSpacing.l, vertical = SoundoSpacing.m),
            horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.m),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(SoundoColors.surfaceElevated),
                contentAlignment = Alignment.Center,
            ) {
                if (artworkRequest != null) {
                    AsyncImage(
                        model = artworkRequest,
                        imageLoader = imageLoader,
                        contentDescription = stringResource(R.string.cover),
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Person,
                        contentDescription = null,
                        tint = SoundoColors.primary,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    artist.name,
                    style = SoundoTypography.cardTitle,
                    color = SoundoColors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    pluralStringResource(R.plurals.track_count, artist.tracks.size, artist.tracks.size),
                    style = SoundoTypography.bodySmall,
                    color = SoundoColors.textSecondary,
                )
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = SoundoColors.textMuted,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ArtistDetailScreen(
    artist: ArtistUiModel,
    selectedTrackIds: Set<String>,
    onBack: () -> Unit,
    onPlayAll: (Boolean) -> Unit,
    onPlayTrack: (TrackUiModel) -> Unit,
    onLongPressTrack: (TrackUiModel) -> Unit,
    onMenuClickTrack: (TrackUiModel) -> Unit,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onPlaySelected: () -> Unit,
    onDeleteSelected: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val currentTrackFlow = remember { PlayerRepository.currentTrackState }
    val playbackState by currentTrackFlow.collectAsTabActiveState(CurrentTrackState())
    val density = LocalDensity.current
    val targetSizePx = remember(density) { with(density) { 140.dp.roundToPx() } }
    val imageLoader = remember { SoundoArtworkImageLoaders.get(context) }
    val artworkRequest = remember(artist.artworkUrl, targetSizePx) {
        stableSoundoArtworkRequest(
            context = context,
            url = artist.artworkUrl,
            contextName = "artist_detail",
            targetSizePx = targetSizePx,
        )
    }

    TabScopedBackHandler(enabled = true) {
        onBack()
    }

    val currentTrackState = playbackState

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = SoundoSpacing.outerHorizontal,
                top = SoundoSpacing.headerTopGap,
                end = SoundoSpacing.outerHorizontal,
                bottom = libraryContentBottomPadding(currentTrackState.currentTrack != null, selectedTrackIds.isNotEmpty()),
            ),
            verticalArrangement = Arrangement.spacedBy(SoundoSpacing.l),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = onBack,
                        contentPadding = PaddingValues(horizontal = 0.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = null,
                            tint = SoundoColors.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(SoundoSpacing.s))
                        Text(
                            text = stringResource(R.string.back),
                            style = SoundoTypography.body.copy(fontWeight = FontWeight.SemiBold),
                            color = SoundoColors.primary,
                        )
                    }
                }

                Spacer(Modifier.height(SoundoSpacing.s))

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(
                        modifier = Modifier
                            .size(132.dp)
                            .clip(CircleShape)
                            .background(SoundoColors.surfaceElevated)
                            .shadow(8.dp, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (artworkRequest != null) {
                            AsyncImage(
                                model = artworkRequest,
                                imageLoader = imageLoader,
                                contentDescription = stringResource(R.string.cover),
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = null,
                                tint = SoundoColors.primary,
                                modifier = Modifier.size(60.dp),
                            )
                        }
                    }

                    Spacer(Modifier.height(SoundoSpacing.m))

                    Text(
                        text = artist.name,
                        style = SoundoTypography.screenTitle,
                        color = SoundoColors.textPrimary,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Spacer(Modifier.height(4.dp))

                    Text(
                        text = pluralStringResource(R.plurals.track_count, artist.tracks.size, artist.tracks.size),
                        style = SoundoTypography.body,
                        color = SoundoColors.textSecondary,
                    )
                }
            }

            item {
                SoundoPlaybackActions(
                    enabled = artist.tracks.isNotEmpty(),
                    onPlayAll = onPlayAll,
                )
            }

            items(
                items = artist.tracks,
                key = { it.id },
                contentType = { "artist_track" },
            ) { track ->
                val isCurrent = playbackState.trackId == track.id
                val isPlayingCurrent = isCurrent && playbackState.isPlaying
                val isSelected = selectedTrackIds.contains(track.id)
                LightweightTrackRow(
                    track = track,
                    isCurrentTrack = isCurrent,
                    isPlayingCurrent = isPlayingCurrent,
                    isSelected = isSelected,
                    isSelectionMode = selectedTrackIds.isNotEmpty(),
                    onPlay = onPlayTrack,
                    onLongPress = onLongPressTrack,
                    onMenuClick = onMenuClickTrack,
                )
            }
        }

        // Floating multi-selection action bar
        AnimatedVisibility(
            visible = selectedTrackIds.isNotEmpty(),
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(SoundoSpacing.l)
                .padding(bottom = if (currentTrackState.currentTrack != null) 88.dp else 8.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(SoundoRadius.large),
                color = SoundoColors.surfaceStrong,
                border = BorderStroke(1.dp, SoundoColors.outlineSubtle),
                shadowElevation = 8.dp,
                modifier = Modifier.fillMaxWidth().testTag("selection_actions"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = SoundoSpacing.m, vertical = SoundoSpacing.s),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.xs),
                    ) {
                        IconButton(
                            onClick = {
                                SoundoHaptics.tap(view)
                                onClearSelection()
                            },
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.cancel),
                                tint = SoundoColors.textPrimary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Text(
                            text = "${selectedTrackIds.size}",
                            style = SoundoTypography.sectionTitle,
                            color = SoundoColors.primary,
                        )
                        Text(
                            text = stringResource(R.string.selection_label),
                            style = SoundoTypography.bodySmall,
                            color = SoundoColors.textSecondary,
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.xs),
                    ) {
                        TextButton(onClick = {
                            SoundoHaptics.tap(view)
                            onSelectAll()
                        }) {
                            Text(
                                text = if (selectedTrackIds.size == artist.tracks.size) stringResource(R.string.deselect_all) else stringResource(R.string.select_all),
                                style = SoundoTypography.caption.copy(fontWeight = FontWeight.SemiBold),
                                color = SoundoColors.primary,
                            )
                        }

                        IconButton(
                            onClick = {
                                SoundoHaptics.tap(view)
                                onPlaySelected()
                            },
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = stringResource(R.string.play),
                                tint = SoundoColors.primary,
                                modifier = Modifier.size(22.dp),
                            )
                        }

                        IconButton(
                            onClick = {
                                SoundoHaptics.heavy(view)
                                onDeleteSelected()
                            },
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Delete,
                                contentDescription = stringResource(R.string.delete),
                                tint = SoundoColors.error,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** The sheet keeps the same outline geometry throughout the player transition. */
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
private fun UnifiedPlayerHost(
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


@Composable
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
private fun SettingsSheet(
    language: String,
    themeMode: AppThemeMode,
    isProActive: Boolean,
    audioAccessGranted: Boolean,
    downloadStorageGranted: Boolean,
    notificationsGranted: Boolean,
    onRequestPermission: (PermissionCapability) -> Unit,
    onOpenPro: () -> Unit,
    onOpenNetworkLab: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val showLastTrackOnStart by SettingsRepository.showLastTrackOnStart(context).collectAsState(initial = true)
    val networkTestAtMs by SettingsRepository.networkTestAtMs(context).collectAsState(initial = null)
    var showDeleteAudioDialog by remember { mutableStateOf(false) }
    var deleteInProgress by remember { mutableStateOf(false) }
    var deleteResultText by remember { mutableStateOf<String?>(null) }

    val locale = context.resources.configuration.locales[0]
    val networkTestDateStr = remember(networkTestAtMs, locale) {
        networkTestAtMs?.let { SimpleDateFormat("dd.MM.yyyy HH:mm", locale).format(Date(it)) }
    }
    val networkTestLabel = networkTestDateStr?.let {
        stringResource(R.string.settings_network_checked_at, it)
    } ?: stringResource(R.string.settings_network_not_configured)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
            SoundoSystemBars()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_content")
                .verticalScroll(rememberScrollState())
                .padding(SoundoSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(SoundoSpacing.l),
        ) {
            SoundoSectionHeader(stringResource(R.string.settings), stringResource(R.string.settings_subtitle))

            SettingsGroup(title = "Разрешения") {
                @Composable
                fun permissionRow(title: String, capability: PermissionCapability, granted: Boolean, required: Boolean) {
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onRequestPermission(capability) }
                            .padding(vertical = SoundoSpacing.s, horizontal = SoundoSpacing.xs),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(title, style = SoundoTypography.body, color = SoundoColors.textPrimary)
                            Text(
                                when { !required -> "Не требуется на этой версии Android"; granted -> "Разрешено"; else -> "Не разрешено — нажмите для настройки" },
                                style = SoundoTypography.bodySmall,
                                color = SoundoColors.textSecondary,
                            )
                        }
                        if (required && !granted) TextButton(onClick = { onRequestPermission(capability) }) { Text("Открыть") }
                    }
                }
                permissionRow("Музыка и аудио на устройстве", PermissionCapability.AUDIO_LIBRARY, audioAccessGranted, true)
                permissionRow("Сохранение файлов", PermissionCapability.DOWNLOAD_STORAGE, downloadStorageGranted,
                    PermissionCoordinator.permissionsFor(PermissionCapability.DOWNLOAD_STORAGE, Build.VERSION.SDK_INT).isNotEmpty())
                permissionRow("Уведомления о загрузке", PermissionCapability.DOWNLOAD_NOTIFICATIONS, notificationsGranted, true)
            }

            // SounDo PRO Entry
            SettingsGroup(title = stringResource(R.string.pro_title)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(SoundoRadius.small))
                        .clickable { onOpenPro() }
                        .padding(vertical = SoundoSpacing.s, horizontal = SoundoSpacing.xs)
                        .testTag("settings_pro_row"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.pro_title),
                            style = SoundoTypography.cardTitle,
                            color = SoundoColors.textPrimary,
                        )
                        Text(
                            text = stringResource(
                                if (isProActive) R.string.pro_settings_subtitle_active else R.string.pro_settings_subtitle_free,
                            ),
                            style = SoundoTypography.bodySmall,
                            color = SoundoColors.textSecondary,
                        )
                    }
                    com.gxbriel.soundo.ui.components.HeaderProBadgeButton(
                        isProActive = isProActive,
                        onClick = onOpenPro,
                    )
                }
            }

            // в”Ђв”Ђ Language Section в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
            SettingsGroup(title = stringResource(R.string.language)) {
                val russianLabel = stringResource(R.string.russian)
                val englishLabel = stringResource(R.string.english)
                CompactChoiceRow(
                    tagPrefix = "settings_language",
                    options = listOf(
                        russianLabel to (language == SettingsRepository.LANGUAGE_RU),
                        englishLabel to (language == SettingsRepository.LANGUAGE_EN)
                    ),
                    onSelected = { selected ->
                        scope.launch {
                            SettingsRepository.setLanguage(context, if (selected == russianLabel) SettingsRepository.LANGUAGE_RU else SettingsRepository.LANGUAGE_EN)
                        }
                    },
                )
            }

            // в”Ђв”Ђ Theme Section (Dark, Light, Mint) в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
            SettingsGroup(title = stringResource(R.string.theme_section)) {
                val darkLabel = stringResource(R.string.theme_dark)
                val lightLabel = stringResource(R.string.theme_light)
                val mintLabel = stringResource(R.string.theme_mint)
                CompactChoiceRow(
                    tagPrefix = "settings_theme",
                    options = listOf(
                        darkLabel to (themeMode == AppThemeMode.Dark),
                        lightLabel to (themeMode == AppThemeMode.Light),
                        mintLabel to (themeMode == AppThemeMode.Mint),
                    ),
                    onSelected = { selected ->
                        val value = when (selected) {
                            lightLabel -> SettingsRepository.THEME_LIGHT
                            mintLabel -> SettingsRepository.THEME_MINT
                            else -> SettingsRepository.THEME_DARK
                        }
                        scope.launch { SettingsRepository.setTheme(context, value) }
                    },
                )
            }

            // в”Ђв”Ђ Player Section в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
            SettingsGroup(title = stringResource(R.string.settings_player_section)) {
                SettingsToggleRow(
                    title = stringResource(R.string.settings_restore_last_track),
                    checked = showLastTrackOnStart,
                    onCheckedChange = { enabled ->
                        scope.launch { SettingsRepository.setShowLastTrackOnStart(context, enabled) }
                    },
                )
            }

            // в”Ђв”Ђ Network Lab & Diagnostics в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
            SettingsGroup(title = stringResource(R.string.settings_network_section)) {
                SettingsOption(
                    icon = Icons.Rounded.NetworkCheck,
                    title = stringResource(R.string.settings_network_configure),
                    subtitle = networkTestLabel,
                    onClick = {
                        SoundCloudCalibrationManager.reset()
                        onOpenNetworkLab()
                    },
                )
            }

            // в”Ђв”Ђ Storage Cleanup Section в”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђв”Ђ
            SettingsGroup(title = stringResource(R.string.settings_storage_section)) {
                SettingsOption(
                    modifier = Modifier.testTag("settings_storage_cleanup"),
                    icon = Icons.Rounded.Delete,
                    title = stringResource(R.string.settings_storage_cleanup),
                    subtitle = deleteResultText ?: stringResource(R.string.settings_storage_description),
                    onClick = { if (!deleteInProgress) showDeleteAudioDialog = true },
                )
                if (deleteInProgress) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = SoundoColors.primary,
                    )
                }
            }

            Spacer(Modifier.height(SoundoSpacing.xxl))
        }
    }

    if (showDeleteAudioDialog) {
        AlertDialog(
            onDismissRequest = { if (!deleteInProgress) showDeleteAudioDialog = false },
            title = { Text(stringResource(R.string.settings_storage_confirm_title)) },
            text = {
                Text(stringResource(R.string.settings_storage_confirm_message))
            },
            confirmButton = {
                TextButton(
                    enabled = !deleteInProgress,
                    onClick = {
                        showDeleteAudioDialog = false
                        deleteInProgress = true
                        deleteResultText = null
                        scope.launch {
                            if (!PlayerRepository.clearQueue(context).await()) {
                                AppLogger.e("UI", "Could not durably clear the playback queue before deleting audio")
                                deleteResultText = context.getString(R.string.queue_clear_failed)
                                deleteInProgress = false
                                return@launch
                            }
                            val result = LibraryRepository.deleteAllDownloadedAudio(context)
                            DownloadScreenState.clearCompletedSingleDownloads()
                            deleteResultText = context.getString(R.string.settings_storage_result, result.deletedFiles, result.foundFiles)
                            deleteInProgress = false
                        }
                    },
                ) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(
                    enabled = !deleteInProgress,
                    onClick = { showDeleteAudioDialog = false },
                ) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun SettingsGroup(title: String, content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(SoundoRadius.medium),
        color = SoundoColors.surface,
    ) {
        Column(
            modifier = Modifier.padding(SoundoSpacing.m),
            verticalArrangement = Arrangement.spacedBy(SoundoSpacing.xs),
        ) {
            Text(
                text = title,
                style = SoundoTypography.caption.copy(fontWeight = FontWeight.SemiBold),
                color = SoundoColors.textSecondary,
            )
            content()
        }
    }
}

@Composable
private fun CompactChoiceRow(
    options: List<Pair<String, Boolean>>,
    onSelected: (String) -> Unit,
    tagPrefix: String,
) {
    val view = LocalView.current
    Row(
        modifier = Modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.s),
    ) {
        options.forEachIndexed { index, (label, selected) ->
            val borderColor = if (selected) {
                SoundoColors.primary
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
            }
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(SoundoRadius.small))
                    .testTag("${tagPrefix}_$index")
                    .selectable(selected = selected, role = Role.RadioButton, onClick = {
                        if (!selected) SoundoHaptics.segmentChange(view)
                        onSelected(label)
                    }),
                shape = RoundedCornerShape(SoundoRadius.small),
                color = if (selected) SoundoColors.primary.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceVariant,
                contentColor = if (selected) SoundoColors.primary else SoundoColors.textPrimary,
                border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
                tonalElevation = 0.dp,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = SoundoSpacing.s, vertical = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = when (label) {
                            stringResource(R.string.theme_light) -> Icons.Rounded.LightMode
                            stringResource(R.string.theme_mint) -> Icons.Rounded.CheckCircle
                            stringResource(R.string.theme_dark) -> Icons.Rounded.DarkMode
                            else -> Icons.Rounded.Language
                        },
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(SoundoSpacing.xs))
                    Text(
                        text = label,
                        style = SoundoTypography.bodySmall.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsToggleRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val view = LocalView.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(SoundoRadius.small))
            .toggleable(value = checked, role = Role.Switch, onValueChange = {
                SoundoHaptics.toggle(view, it)
                onCheckedChange(it)
            })
            .padding(horizontal = SoundoSpacing.m, vertical = SoundoSpacing.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(title, style = SoundoTypography.body, color = SoundoColors.textPrimary, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun SettingsOption(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String?, onClick: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    val view = LocalView.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(SoundoRadius.small))
            .clickable(enabled = onClick != null) {
                SoundoHaptics.tap(view)
                onClick?.invoke()
            }
            .padding(horizontal = SoundoSpacing.m, vertical = SoundoSpacing.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.m),
    ) {
        Icon(icon, null, tint = SoundoColors.primary)
        Column {
            Text(title, style = SoundoTypography.body.copy(fontWeight = FontWeight.SemiBold), color = SoundoColors.textPrimary)
            if (!subtitle.isNullOrBlank()) Text(subtitle, style = SoundoTypography.meta, color = SoundoColors.textSecondary)
        }
    }
}

internal fun TrackEntity.toPlayableTrack(): PlayableTrack =
    PlayableTrack(
        id = id,
        title = title,
        artist = artist,
        uri = Uri.parse(fileUri),
        artworkUri = (localArtworkUri ?: artworkUrl)?.takeIf { it.isNotBlank() }?.let(Uri::parse),
        artworkUrl = artworkUrl,
        durationMs = durationMs,
        waveformUrl = soundcloudId?.let { SoundCloudTrackRegistry.get(it)?.waveformUrl },
    )

private fun openUri(context: android.content.Context, uri: Uri) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "audio/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        })
    }.onFailure { AppLogger.w("UI", "OPEN_URI_FAILED ${it.message}") }
}

private fun shareUri(context: android.content.Context, uri: Uri) {
    runCatching {
        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "audio/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }, context.getString(R.string.share_chooser)))
    }.onFailure { AppLogger.w("UI", "SHARE_URI_FAILED ${it.message}") }
}

private fun dateLine(ms: Long): String =
    SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date(ms))
