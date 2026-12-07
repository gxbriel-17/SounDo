package com.gxbriel.soundo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gxbriel.soundo.R
import com.gxbriel.soundo.network.SoundCloudCalibrationManager
import com.gxbriel.soundo.ui.components.SoundoPrimaryButton
import com.gxbriel.soundo.ui.theme.SoundoColors
import com.gxbriel.soundo.ui.theme.SoundoRadius
import com.gxbriel.soundo.ui.theme.SoundoSpacing
import com.gxbriel.soundo.ui.theme.SoundoTypography
import kotlinx.coroutines.delay

@Composable
fun NetworkLabScreen(
    context: android.content.Context,
    modifier: Modifier = Modifier,
    onDismiss: (() -> Unit)? = null,
) {
    val calibrationState by SoundCloudCalibrationManager.state.collectAsState()
    val runningHints = listOf(
            stringResource(R.string.network_hint_routes),
            stringResource(R.string.network_hint_search),
            stringResource(R.string.network_hint_media),
            stringResource(R.string.network_hint_backups),
            stringResource(R.string.network_hint_save),
    )
    var hintIndex by remember { mutableIntStateOf(0) }

    LaunchedEffect(calibrationState.isRunning) {
        hintIndex = 0
        while (calibrationState.isRunning) {
            delay(3200)
            hintIndex = (hintIndex + 1) % runningHints.size
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = 620.dp)
            .padding(horizontal = SoundoSpacing.l, vertical = SoundoSpacing.s),
        verticalArrangement = Arrangement.spacedBy(SoundoSpacing.m),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.s),
        ) {
            Surface(
                modifier = Modifier.size(42.dp),
                shape = CircleShape,
                color = SoundoColors.primary.copy(alpha = 0.14f),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (calibrationState.isComplete) Icons.Rounded.Check else Icons.Rounded.NetworkCheck,
                        contentDescription = null,
                        tint = SoundoColors.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (calibrationState.isRunning) stringResource(R.string.network_checking) else if (calibrationState.isComplete) stringResource(R.string.network_configured) else stringResource(R.string.network_connection),
                    style = SoundoTypography.sectionTitle.copy(fontSize = 21.sp),
                    color = SoundoColors.textPrimary,
                )
                Text(
                    text = if (calibrationState.isRunning) {
                        stringResource(R.string.network_tuning)
                    } else if (calibrationState.isComplete) {
                        stringResource(R.string.network_tip_applied)
                    } else {
                        stringResource(R.string.network_check_description)
                    },
                    style = SoundoTypography.caption,
                    color = SoundoColors.textSecondary,
                )
            }
            if (onDismiss != null) {
                IconButton(onClick = onDismiss, modifier = Modifier.size(40.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.close),
                        tint = SoundoColors.textSecondary,
                    )
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(SoundoRadius.medium),
            color = SoundoColors.surfaceElevated,
        ) {
            Column(
                modifier = Modifier.padding(SoundoSpacing.l),
                verticalArrangement = Arrangement.spacedBy(SoundoSpacing.s),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when {
                                calibrationState.isComplete -> stringResource(R.string.network_check_complete)
                                calibrationState.isRunning -> calibrationState.stageText.ifBlank { stringResource(R.string.network_preparing) }
                                calibrationState.error != null -> stringResource(R.string.network_check_failed)
                                else -> stringResource(R.string.network_check_ready)
                            },
                            style = SoundoTypography.body.copy(fontWeight = FontWeight.SemiBold),
                            color = SoundoColors.textPrimary,
                        )
                        if (calibrationState.isRunning) {
                            Text(
                                text = runningHints[hintIndex],
                                style = SoundoTypography.meta,
                                color = SoundoColors.textSecondary,
                            )
                        } else if (calibrationState.isComplete) {
                            Text(
                                text = stringResource(R.string.network_tip_applied),
                                style = SoundoTypography.meta,
                                color = SoundoColors.textSecondary,
                            )
                        }
                    }
                    if (calibrationState.isRunning || calibrationState.isComplete) {
                        Text(
                            text = "${calibrationState.percent}%",
                            style = SoundoTypography.body.copy(fontWeight = FontWeight.Bold),
                            color = SoundoColors.primary,
                        )
                    }
                }

                if (calibrationState.isRunning || calibrationState.isComplete) {
                    LinearProgressIndicator(
                        progress = { (calibrationState.percent / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp),
                        color = SoundoColors.primary,
                        trackColor = SoundoColors.surface,
                    )
                }

                if (calibrationState.topStrategyName.isNotBlank()) {
                    Text(
                        text = stringResource(R.string.network_selected_mode, calibrationState.topStrategyName),
                        style = SoundoTypography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = SoundoColors.primary,
                    )
                }
            }
        }

        calibrationState.error?.let { error ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(SoundoRadius.small),
                color = MaterialTheme.colorScheme.errorContainer,
            ) {
                Text(
                    text = error,
                    modifier = Modifier.padding(SoundoSpacing.m),
                    style = SoundoTypography.meta,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }

        if (calibrationState.isRunning) {
            Button(
                onClick = { SoundCloudCalibrationManager.cancel() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(SoundoRadius.small),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ),
                contentPadding = PaddingValues(horizontal = SoundoSpacing.l),
            ) {
                Text(
                    text = stringResource(R.string.network_check_stop),
                    style = SoundoTypography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                )
            }
        } else if (calibrationState.isComplete) {
            Column(verticalArrangement = Arrangement.spacedBy(SoundoSpacing.xs)) {
                SoundoPrimaryButton(
                    text = stringResource(R.string.close),
                    onClick = { onDismiss?.invoke() },
                    icon = Icons.Rounded.Check,
                    modifier = Modifier.height(48.dp),
                )
                TextButton(
                    onClick = { SoundCloudCalibrationManager.start(context) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.network_check_again),
                        style = SoundoTypography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = SoundoColors.textSecondary,
                    )
                }
            }
        } else {
            SoundoPrimaryButton(
                text = stringResource(R.string.network_check_start),
                onClick = { SoundCloudCalibrationManager.start(context) },
                icon = Icons.Rounded.Speed,
                modifier = Modifier.height(48.dp),
            )
        }
    }
}

@Composable
private fun SheetHandle() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = SoundoSpacing.xs, bottom = SoundoSpacing.xs),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(width = 38.dp, height = 4.dp)
                .background(
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f),
                    shape = RoundedCornerShape(50),
                ),
        )
    }
}
