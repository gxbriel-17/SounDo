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

internal enum class LibraryTab { Tracks, Playlists, Artists }
internal enum class LibrarySource { All, Downloads, Device }
internal enum class TrackSortOrder(val titleRes: Int) {
    DATE_DESC(R.string.sort_newest),
    DATE_ASC(R.string.sort_oldest),
    TITLE_ASC(R.string.sort_title),
    ARTIST_ASC(R.string.sort_artist),
    DURATION_DESC(R.string.sort_duration),
}

private fun libraryContentBottomPadding(hasPlayer: Boolean, hasSelection: Boolean): Dp = when {
    hasPlayer && hasSelection -> 184.dp
    hasPlayer || hasSelection -> 104.dp
    else -> SoundoSpacing.xxl
}

internal fun hasAudioLibraryPermission(context: android.content.Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
    val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}

internal fun audioLibraryPermissionName(): String =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

internal data class ArtistUiModel(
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


@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LibraryScreen(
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
