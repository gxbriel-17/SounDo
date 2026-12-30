package com.gxbriel.soundo

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gxbriel.soundo.R
import com.gxbriel.soundo.SettingsRepository
import com.gxbriel.soundo.backend.AppLogger
import com.gxbriel.soundo.backend.SoundCloudTrackRegistry
import com.gxbriel.soundo.library.LibraryRepository
import com.gxbriel.soundo.library.TrackEntity
import com.gxbriel.soundo.library.toPlayableTrack
import com.gxbriel.soundo.network.SoundCloudCalibrationManager
import com.gxbriel.soundo.permissions.PermissionCapability
import com.gxbriel.soundo.permissions.PermissionCoordinator
import com.gxbriel.soundo.playback.PlayableTrack
import com.gxbriel.soundo.playback.PlayerRepository
import com.gxbriel.soundo.ui.theme.SoundoSystemBars
import com.gxbriel.soundo.ui.components.SoundoSectionHeader
import com.gxbriel.soundo.ui.theme.SoundoColors
import com.gxbriel.soundo.ui.theme.SoundoRadius
import com.gxbriel.soundo.ui.theme.SoundoSpacing
import com.gxbriel.soundo.ui.theme.SoundoTypography
import com.gxbriel.soundo.ui.theme.SoundoHaptics
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal enum class AppThemeMode { Dark, Light, Mint }

@Composable
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
internal fun SettingsSheet(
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

            SettingsGroup(title = stringResource(R.string.settings_permissions_title)) {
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
                                stringResource(when {
                                    !required -> R.string.settings_permission_not_required
                                    granted -> R.string.settings_permission_granted
                                    else -> R.string.settings_permission_denied
                                }),
                                style = SoundoTypography.bodySmall,
                                color = SoundoColors.textSecondary,
                            )
                        }
                        if (required && !granted) TextButton(onClick = { onRequestPermission(capability) }) { Text(stringResource(R.string.settings_permission_open)) }
                    }
                }
                permissionRow(stringResource(R.string.settings_permission_audio), PermissionCapability.AUDIO_LIBRARY, audioAccessGranted, true)
                permissionRow(stringResource(R.string.settings_permission_storage), PermissionCapability.DOWNLOAD_STORAGE, downloadStorageGranted,
                    PermissionCoordinator.permissionsFor(PermissionCapability.DOWNLOAD_STORAGE, Build.VERSION.SDK_INT).isNotEmpty())
                permissionRow(stringResource(R.string.settings_permission_notifications), PermissionCapability.DOWNLOAD_NOTIFICATIONS, notificationsGranted, true)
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

            // РІвЂќР‚РІвЂќР‚ Language Section РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚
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

            // РІвЂќР‚РІвЂќР‚ Theme Section (Dark, Light, Mint) РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚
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

            // РІвЂќР‚РІвЂќР‚ Player Section РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚
            SettingsGroup(title = stringResource(R.string.settings_player_section)) {
                SettingsToggleRow(
                    title = stringResource(R.string.settings_restore_last_track),
                    checked = showLastTrackOnStart,
                    onCheckedChange = { enabled ->
                        scope.launch { SettingsRepository.setShowLastTrackOnStart(context, enabled) }
                    },
                )
            }

            // РІвЂќР‚РІвЂќР‚ Network Lab & Diagnostics РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚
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

            // РІвЂќР‚РІвЂќР‚ Storage Cleanup Section РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚РІвЂќР‚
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
                            SingleDownloadState.clearCompletedSingleDownloads()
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

internal fun openUri(context: android.content.Context, uri: Uri) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "audio/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        })
    }.onFailure { AppLogger.w("UI", "OPEN_URI_FAILED ${it.message}") }
}

internal fun shareUri(context: android.content.Context, uri: Uri) {
    runCatching {
        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "audio/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }, context.getString(R.string.share_chooser)))
    }.onFailure { AppLogger.w("UI", "SHARE_URI_FAILED ${it.message}") }
}

internal fun dateLine(ms: Long): String =
    SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date(ms))
