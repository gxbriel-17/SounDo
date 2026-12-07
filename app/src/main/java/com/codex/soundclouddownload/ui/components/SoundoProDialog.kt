package com.gxbriel.soundo.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.gxbriel.soundo.R
import com.gxbriel.soundo.pro.ProLicenseStatus
import com.gxbriel.soundo.pro.ProPaymentNotice
import com.gxbriel.soundo.ui.theme.SoundoColors
import com.gxbriel.soundo.ui.theme.SoundoHaptics
import com.gxbriel.soundo.ui.theme.SoundoMotion
import com.gxbriel.soundo.ui.theme.SoundoRadius
import com.gxbriel.soundo.ui.theme.SoundoSpacing
import com.gxbriel.soundo.ui.theme.SoundoTypography

private enum class ProLegalDoc {
    TERMS,
    PRIVACY,
}

@Composable
fun HeaderProBadgeButton(
    isProActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val badgeDesc = if (isProActive) {
        stringResource(R.string.pro_badge_active_desc)
    } else {
        stringResource(R.string.pro_badge_locked_desc)
    }

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(CircleShape)
            .clickable(
                role = Role.Button,
                onClick = {
                    SoundoHaptics.tap(view)
                    onClick()
                },
            )
            .semantics { contentDescription = badgeDesc }
            .testTag("header_pro_button"),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = CircleShape,
            color = if (isProActive) SoundoColors.successContainer else SoundoColors.primaryContainer.copy(alpha = 0.72f),
            border = BorderStroke(
                width = 1.dp,
                color = if (isProActive) SoundoColors.success.copy(alpha = 0.55f) else SoundoColors.primary.copy(alpha = 0.45f),
            ),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(R.string.pro_badge_label),
                    style = SoundoTypography.caption.copy(
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.4.sp,
                    ),
                    color = if (isProActive) SoundoColors.success else SoundoColors.primary,
                    maxLines = 1,
                )
                Icon(
                    imageVector = if (isProActive) Icons.Rounded.CheckCircle else Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = if (isProActive) SoundoColors.success else SoundoColors.primary,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
    }
}

@Composable
fun SoundoProDialog(
    status: ProLicenseStatus,
    onBuyClick: () -> Unit,
    onRestoreClick: () -> Unit,
    onDismiss: () -> Unit,
) {
    val view = LocalView.current
    var appeared by remember { mutableStateOf(false) }
    var openDoc by rememberSaveable { mutableStateOf<ProLegalDoc?>(null) }

    LaunchedEffect(Unit) {
        appeared = true
    }

    val cardAlpha by animateFloatAsState(
        targetValue = if (appeared) 1f else 0f,
        animationSpec = SoundoMotion.NormalFloatSpec,
        label = "proDialogAlpha",
    )
    val cardScale by animateFloatAsState(
        targetValue = if (appeared) 1f else 0.94f,
        animationSpec = SoundoMotion.NormalFloatSpec,
        label = "proDialogScale",
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.62f * cardAlpha))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                )
                .padding(horizontal = SoundoSpacing.l, vertical = SoundoSpacing.xl),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .graphicsLayer {
                        alpha = cardAlpha
                        scaleX = cardScale
                        scaleY = cardScale
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .testTag("pro_dialog"),
                shape = RoundedCornerShape(SoundoRadius.large),
                color = SoundoColors.surface,
                tonalElevation = 8.dp,
                shadowElevation = 16.dp,
                border = BorderStroke(1.dp, SoundoColors.outlineSubtle),
            ) {
                    val isPro = status is ProLicenseStatus.Pro
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(SoundoSpacing.xl),
                        verticalArrangement = Arrangement.spacedBy(SoundoSpacing.m),
                    ) {
                        // Top bar: PRO pill + close button (48dp touch target)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (isPro) SoundoColors.successContainer else SoundoColors.primaryContainer,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = if (isPro) Icons.Rounded.CheckCircle else Icons.Rounded.Lock,
                                        contentDescription = null,
                                        tint = if (isPro) SoundoColors.success else SoundoColors.primary,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Text(
                                        text = if (isPro) {
                                            stringResource(R.string.pro_status_active_pill)
                                        } else {
                                            stringResource(R.string.pro_one_time_badge)
                                        },
                                        style = SoundoTypography.caption.copy(fontWeight = FontWeight.Bold),
                                        color = if (isPro) SoundoColors.success else SoundoColors.primary,
                                    )
                                }
                            }

                            IconButton(
                                onClick = {
                                    SoundoHaptics.tap(view)
                                    onDismiss()
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("pro_close_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.close),
                                    tint = SoundoColors.textSecondary,
                                )
                            }
                        }

                        // Title & Subtitle
                        Column(verticalArrangement = Arrangement.spacedBy(SoundoSpacing.xs)) {
                            Text(
                                text = stringResource(R.string.pro_title),
                                style = SoundoTypography.screenTitle,
                                color = SoundoColors.textPrimary,
                            )
                            Text(
                                text = stringResource(R.string.pro_subtitle),
                                style = SoundoTypography.body,
                                color = SoundoColors.textSecondary,
                            )
                        }

                        // Benefits
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(SoundoRadius.medium),
                            color = SoundoColors.surfaceElevated,
                        ) {
                            Column(
                                modifier = Modifier.padding(SoundoSpacing.l),
                                verticalArrangement = Arrangement.spacedBy(SoundoSpacing.m),
                            ) {
                                ProBenefitRow(
                                    icon = Icons.Rounded.Block,
                                    text = stringResource(R.string.pro_benefit_no_ads),
                                )
                                ProBenefitRow(
                                    icon = Icons.Rounded.AllInclusive,
                                    text = stringResource(R.string.pro_benefit_lifetime),
                                )
                                ProBenefitRow(
                                    icon = Icons.Rounded.Favorite,
                                    text = stringResource(R.string.pro_benefit_support),
                                )
                            }
                        }

                        if (isPro) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(SoundoRadius.medium),
                                color = SoundoColors.successContainer,
                                border = BorderStroke(1.dp, SoundoColors.success.copy(alpha = 0.4f)),
                            ) {
                                Row(
                                    modifier = Modifier.padding(SoundoSpacing.l),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.m),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.VerifiedUser,
                                        contentDescription = null,
                                        tint = SoundoColors.success,
                                        modifier = Modifier.size(22.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.pro_active_license_message),
                                        style = SoundoTypography.body.copy(fontWeight = FontWeight.Medium),
                                        color = SoundoColors.textPrimary,
                                    )
                                }
                            }
                        } else {
                            // Honest notice when payment gateway is not yet connected
                            if (status is ProLicenseStatus.Error) {
                                val noticeRes = when (status.reason) {
                                    ProPaymentNotice.GATEWAY_NOT_CONNECTED -> R.string.pro_gateway_unavailable_notice
                                    ProPaymentNotice.RESTORE_NOT_CONNECTED -> R.string.pro_restore_unavailable_notice
                                }
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("pro_payment_notice"),
                                    shape = RoundedCornerShape(SoundoRadius.small),
                                    color = SoundoColors.surfaceElevated,
                                    border = BorderStroke(1.dp, SoundoColors.outline),
                                ) {
                                    Text(
                                        text = stringResource(noticeRes),
                                        style = SoundoTypography.bodySmall,
                                        color = SoundoColors.textSecondary,
                                        modifier = Modifier.padding(SoundoSpacing.m),
                                    )
                                }
                            }

                            Button(
                                onClick = {
                                    SoundoHaptics.tap(view)
                                    onBuyClick()
                                },
                                enabled = status !is ProLicenseStatus.Pending,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 52.dp)
                                    .testTag("pro_buy_button"),
                                shape = RoundedCornerShape(SoundoRadius.medium),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = SoundoColors.primary,
                                    contentColor = SoundoColors.onPrimary,
                                ),
                            ) {
                                Text(
                                    text = stringResource(R.string.pro_buy_cta),
                                    style = SoundoTypography.cardTitle.copy(fontWeight = FontWeight.Bold),
                                    textAlign = TextAlign.Center,
                                )
                            }

                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.pro_one_time_caption),
                                    style = SoundoTypography.caption,
                                    color = SoundoColors.textSecondary,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    text = stringResource(R.string.pro_yookassa_info),
                                    style = SoundoTypography.meta,
                                    color = SoundoColors.textMuted,
                                    textAlign = TextAlign.Center,
                                )
                            }

                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                TextButton(
                                    onClick = {
                                        SoundoHaptics.tap(view)
                                        onRestoreClick()
                                    },
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("pro_restore_button"),
                                ) {
                                    Text(
                                        text = stringResource(R.string.pro_restore_purchase),
                                        style = SoundoTypography.body.copy(fontWeight = FontWeight.SemiBold),
                                        color = SoundoColors.primary,
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(2.dp))

                        // Legal links (Terms of purchase & Privacy policy)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.m, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(
                                onClick = {
                                    SoundoHaptics.tap(view)
                                    openDoc = ProLegalDoc.TERMS
                                },
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("pro_terms_link"),
                            ) {
                                Text(
                                    text = stringResource(R.string.pro_terms_link),
                                    style = SoundoTypography.caption.copy(textDecoration = TextDecoration.Underline),
                                    color = SoundoColors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            TextButton(
                                onClick = {
                                    SoundoHaptics.tap(view)
                                    openDoc = ProLegalDoc.PRIVACY
                                },
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("pro_privacy_link"),
                            ) {
                                Text(
                                    text = stringResource(R.string.pro_privacy_link),
                                    style = SoundoTypography.caption.copy(textDecoration = TextDecoration.Underline),
                                    color = SoundoColors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }

    openDoc?.let { doc ->
        AlertDialog(
            onDismissRequest = { openDoc = null },
            title = {
                Text(
                    text = stringResource(
                        if (doc == ProLegalDoc.TERMS) R.string.pro_terms_title else R.string.pro_privacy_title,
                    ),
                )
            },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        text = stringResource(
                            if (doc == ProLegalDoc.TERMS) R.string.pro_terms_body else R.string.pro_privacy_body,
                        ),
                        style = SoundoTypography.bodySmall,
                        color = SoundoColors.textSecondary,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { openDoc = null },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(stringResource(R.string.close))
                }
            },
        )
    }
}

@Composable
private fun ProBenefitRow(
    icon: ImageVector,
    text: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.m),
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(SoundoColors.primaryContainer.copy(alpha = 0.7f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = SoundoColors.primary,
                modifier = Modifier.size(18.dp),
            )
        }
        Text(
            text = text,
            style = SoundoTypography.body,
            color = SoundoColors.textPrimary,
            modifier = Modifier.weight(1f),
        )
    }
}
