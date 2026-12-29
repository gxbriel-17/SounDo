package com.gxbriel.soundo.ui.components

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalClipboardManager
import com.gxbriel.soundo.pro.ProRecoveryTxtFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.gxbriel.soundo.R
import com.gxbriel.soundo.pro.ProLicenseStatus
import com.gxbriel.soundo.pro.ProPaymentNotice
import com.gxbriel.soundo.ui.theme.*

@Composable
fun HeaderProBadgeButton(
    isProActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val badgeDesc = stringResource(if (isProActive) R.string.pro_badge_active_desc else R.string.pro_badge_locked_desc)
    Box(
        modifier = modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button) { SoundoHaptics.tap(view); onClick() }
            .semantics { contentDescription = badgeDesc }
            .testTag("header_pro_button"),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = CircleShape,
            color = if (isProActive) SoundoColors.successContainer else SoundoColors.primaryContainer.copy(alpha = 0.72f),
            border = BorderStroke(1.dp, if (isProActive) SoundoColors.success.copy(alpha = 0.55f) else SoundoColors.primary.copy(alpha = 0.45f)),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(if (isProActive) Icons.Rounded.CheckCircle else Icons.Rounded.Lock, null,
                    tint = if (isProActive) SoundoColors.success else SoundoColors.primary, modifier = Modifier.size(13.dp))
                Text(stringResource(R.string.pro_badge_label),
                    style = SoundoTypography.caption.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = 0.4.sp),
                    color = if (isProActive) SoundoColors.success else SoundoColors.primary, maxLines = 1)
            }
        }
    }
}

@Composable
fun SoundoProDialog(
    status: ProLicenseStatus,
    recoveryCode: String?,
    onCheckPaymentClick: () -> Unit,
    onRetryPaymentClick: () -> Unit,
    onBuyClick: () -> Unit,
    onRestoreClick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val view = LocalView.current
    var appeared by remember { mutableStateOf(false) }
    var showRestoreDialog by rememberSaveable { mutableStateOf(false) }
    var restoreCode by rememberSaveable { mutableStateOf("") }
    var recoveryFeedback by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val createTxtLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val code = recoveryCode ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        val txt = ProRecoveryTxtFormatter.formatRecoveryTxt(
            recoveryCode = code,
            activatedAtMs = (status as? ProLicenseStatus.Pro)?.activatedAtMs,
        )
        val saved = runCatching {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(txt.toByteArray(Charsets.UTF_8))
            } != null
        }.getOrDefault(false)
        recoveryFeedback = if (saved) "Ключ сохранён в TXT" else "Не удалось сохранить файл"
    }
    val openTxtLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val extracted = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use(ProRecoveryTxtFormatter::readRecoveryTxt)
                        ?.let(ProRecoveryTxtFormatter::parseRecoveryTxt)
                }.getOrNull()
            }
            if (extracted != null) {
                restoreCode = extracted
                recoveryFeedback = null
            } else {
                recoveryFeedback = context.getString(R.string.pro_recovery_txt_import_invalid)
            }
        }
    }
    val clipboard = LocalClipboardManager.current
    LaunchedEffect(Unit) { appeared = true }
    val alpha by animateFloatAsState(if (appeared) 1f else 0f, animationSpec = SoundoMotion.NormalFloatSpec, label = "proSheetAlpha")

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = true, dismissOnClickOutside = true),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.62f * alpha))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
            )
            Surface(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().widthIn(max = 480.dp)
                    .requiredHeight(560.dp)
                    .graphicsLayer { this.alpha = alpha; translationY = size.height * (1f - alpha) }
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {})
                    .testTag("pro_dialog"),
                shape = RoundedCornerShape(topStart = SoundoRadius.large, topEnd = SoundoRadius.large),
                color = SoundoColors.sheetBackground,
                border = BorderStroke(1.dp, SoundoColors.outlineSubtle),
            ) {
                val isPro = status is ProLicenseStatus.Pro
                val paymentsDisabled = (status as? ProLicenseStatus.Error)?.reason == ProPaymentNotice.PAYMENTS_DISABLED
                val mustCheckPayment = status is ProLicenseStatus.Pending ||
                    (status as? ProLicenseStatus.Error)?.reason == ProPaymentNotice.PAYMENT_FAILED ||
                    (status as? ProLicenseStatus.Error)?.reason == ProPaymentNotice.PAYMENT_RECONCILIATION_REQUIRED ||
                    (status as? ProLicenseStatus.Error)?.reason == ProPaymentNotice.LICENSE_REJECTED
                Column(
                    Modifier.fillMaxWidth().fillMaxHeight().navigationBarsPadding()
                        .verticalScroll(rememberScrollState()).padding(horizontal = SoundoSpacing.xl, vertical = SoundoSpacing.s),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.pro_title),
                            style = SoundoTypography.sectionTitle.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold),
                            color = SoundoColors.textPrimary, modifier = Modifier.weight(1f))
                        IconButton(onClick = { SoundoHaptics.tap(view); onDismiss() },
                            modifier = Modifier.size(48.dp).testTag("pro_close_button")) {
                            Icon(Icons.Rounded.Close, stringResource(R.string.close), tint = SoundoColors.textSecondary)
                        }
                    }
                    Text(stringResource(R.string.pro_subtitle),
                        style = SoundoTypography.bodySmall.copy(fontSize = 14.sp), color = SoundoColors.textSecondary)
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        ProBenefitRow(R.string.pro_benefit_no_ads_title, R.string.pro_benefit_no_ads_description)
                        ProBenefitRow(R.string.pro_benefit_lifetime_title, R.string.pro_benefit_lifetime_description)
                        ProBenefitRow(R.string.pro_benefit_support_title, R.string.pro_benefit_support_description)
                    }
                    if (isPro) {
                        Row(Modifier.fillMaxWidth().testTag("pro_active_license"),
                            horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.s), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.VerifiedUser, null, tint = SoundoColors.success, modifier = Modifier.size(20.dp))
                            Text(stringResource(R.string.pro_active_license_message),
                                style = SoundoTypography.bodySmall.copy(fontWeight = FontWeight.Medium), color = SoundoColors.textPrimary)
                        }
                    } else {
                        Button(
                            onClick = { SoundoHaptics.tap(view); onBuyClick() },
                            enabled = !mustCheckPayment && !paymentsDisabled,
                            modifier = Modifier.fillMaxWidth().height(52.dp).testTag("pro_buy_button"),
                            shape = RoundedCornerShape(SoundoRadius.pill),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isDarkTheme()) SoundoColors.primary.copy(alpha = 0.36f) else SoundoColors.primary,
                                contentColor = SoundoColors.textPrimary,
                                disabledContainerColor = SoundoColors.disabledContainer,
                                disabledContentColor = SoundoColors.disabledContent,
                            ),
                        ) {
                            Text(stringResource(R.string.pro_buy_cta),
                                style = SoundoTypography.bodySmall.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
                                textAlign = TextAlign.Center)
                        }
                        Text(stringResource(R.string.pro_one_time_caption), style = SoundoTypography.meta,
                            color = SoundoColors.textSecondary, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                        val notice = if (status is ProLicenseStatus.Error) {
                            when (status.reason) {
                                ProPaymentNotice.GATEWAY_NOT_CONNECTED -> R.string.pro_gateway_unavailable_notice
                                ProPaymentNotice.PAYMENTS_DISABLED -> R.string.pro_payments_disabled_notice
                                ProPaymentNotice.RESTORE_NOT_CONNECTED -> R.string.pro_restore_unavailable_notice
                                ProPaymentNotice.RESTORE_NOT_FOUND -> R.string.pro_restore_not_found_notice
                                ProPaymentNotice.PAYMENT_CANCELED -> R.string.pro_payment_canceled_notice
                                ProPaymentNotice.PAYMENT_FAILED -> R.string.pro_payment_failed_notice
                                ProPaymentNotice.PAYMENT_REJECTED -> R.string.pro_payment_rejected_notice
                                ProPaymentNotice.MOBILE_PAYMENT_TOKEN_REJECTED -> R.string.pro_mobile_payment_token_rejected_notice
                                ProPaymentNotice.PAYMENT_RECONCILIATION_REQUIRED -> R.string.pro_payment_reconciliation_required_notice
                                ProPaymentNotice.LICENSE_REJECTED -> R.string.pro_license_rejected_notice
                            }
                        } else R.string.pro_yookassa_info
                        Text(stringResource(notice), style = SoundoTypography.meta.copy(lineHeight = 14.sp),
                            color = SoundoColors.textMuted, textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().testTag("pro_payment_notice"))
                        if (mustCheckPayment) {
                            TextButton(onClick = onCheckPaymentClick, modifier = Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp)) {
                                Text(stringResource(R.string.pro_check_payment_status), color = SoundoColors.primary)
                            }
                        }
                        if ((status as? ProLicenseStatus.Error)?.reason == ProPaymentNotice.PAYMENT_FAILED) {
                            TextButton(onClick = onRetryPaymentClick, modifier = Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp)) {
                                Text(stringResource(R.string.pro_retry_payment_request), color = SoundoColors.primary)
                            }
                        }
                        TextButton(onClick = { SoundoHaptics.tap(view); recoveryFeedback = null; showRestoreDialog = true },
                            modifier = Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp).testTag("pro_restore_button")) {
                            Text(stringResource(R.string.pro_restore_purchase),
                                style = SoundoTypography.bodySmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
                                color = SoundoColors.primary)
                        }
                    }
                    if (!recoveryCode.isNullOrBlank()) {
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(SoundoRadius.medium))
                                .background(SoundoColors.primaryContainer.copy(alpha = 0.3f)).padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(stringResource(R.string.pro_recovery_code_title),
                                style = SoundoTypography.bodySmall.copy(fontWeight = FontWeight.Bold), color = SoundoColors.textPrimary)
                            Text(recoveryCode, style = SoundoTypography.meta, color = SoundoColors.textSecondary)
                            Text(stringResource(R.string.pro_recovery_code_warning),
                                style = SoundoTypography.meta, color = SoundoColors.textMuted)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = {
                                    clipboard.setText(AnnotatedString(recoveryCode))
                                    recoveryFeedback = "Ключ скопирован"
                                }) {
                                    Text(stringResource(R.string.pro_recovery_code_copy), color = SoundoColors.primary)
                                }
                                TextButton(onClick = {
                                    createTxtLauncher.launch("soundo-pro-recovery.txt")
                                }) {
                                    Text("Сохранить в TXT", color = SoundoColors.primary)
                                }
                                TextButton(onClick = {
                                    val txt = ProRecoveryTxtFormatter.formatRecoveryTxt(
                                        recoveryCode = recoveryCode,
                                        activatedAtMs = (status as? ProLicenseStatus.Pro)?.activatedAtMs,
                                    )
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, "СаунДо PRO — Ключ восстановления")
                                        putExtra(Intent.EXTRA_TEXT, txt)
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "Поделиться ключом восстановления"))
                                }) {
                                    Text("Поделиться", color = SoundoColors.textSecondary)
                                }
                            }
                            recoveryFeedback?.let { feedback ->
                                Text(feedback, style = SoundoTypography.meta, color = SoundoColors.primary)
                            }
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(stringResource(R.string.pro_legal_placeholder),
                        style = SoundoTypography.meta.copy(lineHeight = 14.sp), color = SoundoColors.textMuted,
                        modifier = Modifier.fillMaxWidth().testTag("pro_legal_placeholder"))
                }
            }
        }
    }

    if (showRestoreDialog) {
        AlertDialog(
            onDismissRequest = {
                recoveryFeedback = null
                showRestoreDialog = false
            },
            title = { Text(stringResource(R.string.pro_restore_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = restoreCode,
                        onValueChange = { value ->
                            restoreCode = ProRecoveryTxtFormatter.extractRecoveryCode(value)
                            recoveryFeedback = null
                        },
                        label = { Text(stringResource(R.string.pro_recovery_code_label)) },
                        singleLine = true,
                    )
                    TextButton(onClick = { openTxtLauncher.launch(arrayOf("text/plain", "*/*")) }) {
                        Text("Загрузить из TXT-файла", color = SoundoColors.primary)
                    }
                    recoveryFeedback?.takeIf { it.isNotBlank() }?.let { feedback ->
                        Text(feedback, style = SoundoTypography.meta, color = SoundoColors.error)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = restoreCode.length >= 32,
                    onClick = {
                        onRestoreClick(restoreCode)
                        recoveryFeedback = null
                        showRestoreDialog = false
                    },
                ) { Text(stringResource(R.string.pro_restore_purchase)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    recoveryFeedback = null
                    showRestoreDialog = false
                }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun ProBenefitRow(titleRes: Int, descriptionRes: Int) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(SoundoSpacing.s), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.CheckCircle, null, tint = SoundoColors.primary, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(0.dp)) {
            Text(stringResource(titleRes), style = SoundoTypography.bodySmall.copy(fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold), color = SoundoColors.textPrimary)
            Text(stringResource(descriptionRes), style = SoundoTypography.meta.copy(fontSize = 11.sp, lineHeight = 13.sp), color = SoundoColors.textMuted)
        }
    }
}
