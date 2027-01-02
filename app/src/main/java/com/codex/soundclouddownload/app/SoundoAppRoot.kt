package com.gxbriel.soundo

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.view.ViewTreeObserver
import androidx.activity.compose.BackHandler
import androidx.activity.compose.ReportDrawnWhen
import com.gxbriel.soundo.permissions.PermissionActionViewModel
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import ru.yoomoney.sdk.kassa.payments.Checkout
import ru.yoomoney.sdk.kassa.payments.checkoutParameters.PaymentMethodType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.gxbriel.soundo.R
import com.gxbriel.soundo.SettingsRepository
import com.gxbriel.soundo.ads.AdBannerHost
import com.gxbriel.soundo.ads.AdManager
import com.gxbriel.soundo.ads.AdPlacement
import com.gxbriel.soundo.library.LibraryRepository
import com.gxbriel.soundo.permissions.PermissionCapability
import com.gxbriel.soundo.permissions.PermissionCoordinator
import com.gxbriel.soundo.permissions.PermissionDecision
import com.gxbriel.soundo.ui.NetworkLabScreen
import com.gxbriel.soundo.ui.components.SoundoAnimatedAuroraBackground
import com.gxbriel.soundo.ui.components.SoundoBottomNavigationBar
import com.gxbriel.soundo.ui.theme.SoundoSystemBars
import com.gxbriel.soundo.ui.theme.SoundoDarkColorScheme
import com.gxbriel.soundo.ui.theme.SoundoLightColorScheme
import com.gxbriel.soundo.ui.theme.SoundoMintColorScheme
import com.gxbriel.soundo.ui.theme.SoundoSpacing
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
internal fun SoundoAppRoot(
    permissionActionViewModel: PermissionActionViewModel,
    incomingSharedUrl: String? = null,
    onIncomingSharedUrlConsumed: () -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val view = LocalView.current
    val languageFlow = remember(context) { SettingsRepository.language(context) }
    val themeFlow = remember(context) { SettingsRepository.theme(context) }
    val performanceModeFlow = remember(context) { SettingsRepository.performanceMode(context) }
    val languageState = languageFlow.collectAsStateWithLifecycle(initialValue = null)
    val persistedThemeState = themeFlow.collectAsStateWithLifecycle(initialValue = null)
    val performanceModeState = performanceModeFlow.collectAsStateWithLifecycle(initialValue = null)
    val performanceMode = performanceModeState.value ?: true
    val visualEffectsPolicy = remember(performanceMode) {
        com.gxbriel.soundo.ui.theme.VisualEffectsPolicy(performanceMode = performanceMode)
    }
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
        val proStatus by com.gxbriel.soundo.pro.ProEntitlementRepository.status.collectAsStateWithLifecycle()
        val proInitialized by com.gxbriel.soundo.pro.ProEntitlementRepository.initialized.collectAsStateWithLifecycle()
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
        val playerTrackFlow = remember {
            com.gxbriel.soundo.playback.PlayerRepository.hostState.map { it.currentTrack != null }.distinctUntilChanged()
        }
        val playerTrack by playerTrackFlow.collectAsStateWithLifecycle(initialValue = false)
        val density = androidx.compose.ui.platform.LocalDensity.current
        val miniHeight = maxOf(72.dp, with(density) {
            com.gxbriel.soundo.ui.theme.SoundoTypography.body.lineHeight.toDp() + 14.sp.toDp()
        } + com.gxbriel.soundo.ui.theme.SoundoSpacing.s * 2)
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

        LaunchedEffect(incomingSharedUrl) {
            if (!incomingSharedUrl.isNullOrBlank()) {
                DownloadUiState.receiveSharedUrl(incomingSharedUrl)
                onIncomingSharedUrlConsumed()
                selectedTab = AppTab.Download
                playerPresentation = PlayerPresentationState.COLLAPSED
            }
        }

        LaunchedEffect(DownloadUiState.pendingSharedUrl) {
            if (DownloadUiState.pendingSharedUrl != null) {
                selectedTab = AppTab.Download
                playerPresentation = PlayerPresentationState.COLLAPSED
            }
        }

        BackHandler(enabled = playerPresentation == PlayerPresentationState.EXPANDED) {
            playerPresentation = PlayerPresentationState.COLLAPSED
        }

        Box(modifier = Modifier.fillMaxSize()) {
            androidx.compose.runtime.CompositionLocalProvider(
                com.gxbriel.soundo.ui.theme.LocalVisualEffectsPolicy provides visualEffectsPolicy,
            ) {
            SoundoAnimatedAuroraBackground(
                glowIntensity = if (selectedTab == AppTab.Download) 1f else 0.55f,
                paused = playerPresentation == PlayerPresentationState.EXPANDED,
                modifier = Modifier.fillMaxSize(),
            )
            }
            Scaffold(
                containerColor = Color.Transparent,
                bottomBar = {
                    Column {
                        if (playerTrack) Spacer(Modifier.height(miniHeight + SoundoSpacing.s))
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
                                    PlaylistScreenState.requestedSessionId = id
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

            androidx.compose.runtime.CompositionLocalProvider(
                com.gxbriel.soundo.ui.theme.LocalVisualEffectsPolicy provides visualEffectsPolicy,
            ) {
            UnifiedPlayerHost(
                presentationState = playerPresentation,
                bottomChromeHeightPx = bottomChromeHeightPx.toFloat(),
                onPresentationChange = { playerPresentation = it },
            )
            }
        }

        if (showSettings) {
            SettingsSheet(
                language = language,
                themeMode = themeMode,
                performanceMode = performanceMode,
                onPerformanceModeChange = { enabled -> proScope.launch { SettingsRepository.setPerformanceMode(context, enabled) } },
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
                        if (result?.status == "succeeded" && com.gxbriel.soundo.pro.ProEntitlementRepository.isProActive) {
                            recoveryCode = code.trim().uppercase()
                        }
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
