package com.gxbriel.soundo.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gxbriel.soundo.R
import com.gxbriel.soundo.pro.ProLicenseStatus
import com.gxbriel.soundo.pro.ProPaymentNotice
import com.gxbriel.soundo.ui.theme.SoundoColors
import com.gxbriel.soundo.ui.theme.SoundoHaptics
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
    val pillShape = RoundedCornerShape(22.dp)
    val accent = if (isProActive) SoundoColors.success else SoundoColors.primary

    Surface(
        modifier = modifier
            .height(44.dp)
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(pillShape)
            .clickable(
                role = Role.Button,
                onClick = {
                    SoundoHaptics.tap(view)
                    onClick()
                },
            )
            .semantics { contentDescription = badgeDesc }
            .testTag("header_pro_button"),
        shape = pillShape,
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = if (isProActive) Icons.Rounded.CheckCircle else Icons.Rounded.Lock,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = stringResource(R.string.pro_badge_label),
                style = SoundoTypography.meta.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.3.sp,
                ),
                color = accent,
                maxLines = 1,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoundoProDialog(
    status: ProLicenseStatus,
    onBuyClick: () -> Unit,
    onRestoreClick: () -> Unit,
    onDismiss: () -> Unit,
) {
    val view = LocalView.current
    var openDoc by rememberSaveable { mutableStateOf<ProLegalDoc?>(null) }
    val isPro = status is ProLicenseStatus.Pro

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = SoundoColors.surface,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = SoundoSpacing.xl, vertical = SoundoSpacing.l)
                .testTag("pro_dialog"),
            verticalArrangement = Arrangement.spacedBy(SoundoSpacing.m),
        ) {
            // Header row: Title + Subtitle + Close X button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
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

            // Benefits list matching screenshot layout
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(SoundoSpacing.m),
            ) {
                ProBenefitRow(
                    title = stringResource(R.string.pro_benefit_no_ads_title),
                    subtitle = stringResource(R.string.pro_benefit_no_ads_desc),
                )
                ProBenefitRow(
                    title = stringResource(R.string.pro_benefit_lifetime_title),
                    subtitle = stringResource(R.string.pro_benefit_lifetime_desc),
                )
                ProBenefitRow(
                    title = stringResource(R.string.pro_benefit_support),
                    subtitle = stringResource(R.string.pro_benefit_support_desc),
                )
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
                    shape = RoundedCornerShape(24.dp),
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
                    verticalArrangement = Arrangement.spacedBy(4.dp),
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
    title: String,
    subtitle: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.m),
    ) {
        Icon(
            imageVector = Icons.Rounded.CheckCircle,
            contentDescription = null,
            tint = SoundoColors.primary,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(20.dp),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = SoundoTypography.body.copy(fontWeight = FontWeight.SemiBold),
                color = SoundoColors.textPrimary,
            )
            Text(
                text = subtitle,
                style = SoundoTypography.bodySmall,
                color = SoundoColors.textSecondary,
            )
        }
    }
}
