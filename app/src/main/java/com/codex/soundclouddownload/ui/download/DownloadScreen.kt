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

private fun isSoundCloudUrl(input: String): Boolean {
    return SoundCloudProvider.isSoundCloudUrl(input)
}

internal object DownloadScreenState {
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
internal fun DownloadScreen(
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
internal fun UnfinishedPlaylistDialog(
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
