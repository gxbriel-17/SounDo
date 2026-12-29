package com.gxbriel.soundo.pro

import android.content.Context
import com.gxbriel.soundo.BuildConfig
import com.gxbriel.soundo.ads.AdManager
import com.gxbriel.soundo.analytics.AnalyticsManager
import com.gxbriel.soundo.backend.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import ru.yoomoney.sdk.kassa.payments.checkoutParameters.Amount
import ru.yoomoney.sdk.kassa.payments.checkoutParameters.PaymentMethodType
import ru.yoomoney.sdk.kassa.payments.checkoutParameters.PaymentParameters
import ru.yoomoney.sdk.kassa.payments.checkoutParameters.SavePaymentMethod
import java.math.BigDecimal
import java.security.SecureRandom
import java.util.Currency

sealed interface ProLicenseStatus {
    data object Free : ProLicenseStatus
    data object Pending : ProLicenseStatus
    data class Pro(val activatedAtMs: Long? = null) : ProLicenseStatus
    data class Error(val reason: ProPaymentNotice) : ProLicenseStatus
}

enum class ProPaymentNotice {
    GATEWAY_NOT_CONNECTED,
    PAYMENTS_DISABLED,
    RESTORE_NOT_CONNECTED,
    RESTORE_NOT_FOUND,
    PAYMENT_CANCELED,
    PAYMENT_FAILED,
    PAYMENT_REJECTED,
    MOBILE_PAYMENT_TOKEN_REJECTED,
    PAYMENT_RECONCILIATION_REQUIRED,
    LICENSE_REJECTED,
}

internal data class ProCheckoutSession(
    val order: YooKassaOrder,
    val recoveryCode: String,
    val existingResult: YooKassaResult? = null,
)

object ProEntitlementRepository {
    const val PRICE_RUB = 99
    const val PRODUCT_ID = "soundo_pro_lifetime"
    private const val KEY_LICENSE = "signed_license"
    private const val KEY_RECOVERY_CODE = "recovery_code"
    private const val KEY_ORDER_ID = "checkout_order_id"
    private const val KEY_ORDER_ACCESS = "checkout_order_access"
    private const val KEY_PAYMENT_TOKEN = "checkout_payment_token"
    private const val KEY_SMART_PAYMENT = "checkout_smart_payment"

    private val lock = Mutex()
    private val reconciliationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _status = MutableStateFlow<ProLicenseStatus>(ProLicenseStatus.Free)
    private val _initialized = MutableStateFlow(false)
    val status: StateFlow<ProLicenseStatus> = _status.asStateFlow()
    val initialized: StateFlow<Boolean> = _initialized.asStateFlow()
    private var secureStore: ProLicenseStore? = null
    private val backend = YooKassaBackendClient()

    val isProActive: Boolean get() = _status.value is ProLicenseStatus.Pro
    val publicClientConfigured: Boolean
        get() = BuildConfig.YOOKASSA_SHOP_ID.isNotBlank() && BuildConfig.YOOKASSA_CLIENT_KEY.isNotBlank()
    internal fun usesSmartPaymentFor(
        checkoutMode: String = BuildConfig.PRO_CHECKOUT_MODE,
        serverCheckoutFlow: String? = null,
    ): Boolean = when (checkoutMode.trim().lowercase()) {
        "sdk", "legacy_sdk" -> false
        "smart" -> true
        else -> serverCheckoutFlow?.equals("smart", ignoreCase = true) ?: true
    }

    val usesSmartPayment: Boolean
        get() = usesSmartPaymentFor()
    val backendConfigured: Boolean
        get() = BuildConfig.PRO_BACKEND_URL.startsWith("https://", ignoreCase = true)

    fun buildPaymentParameters(
        title: String,
        subtitle: String,
        clientApplicationKey: String = BuildConfig.YOOKASSA_CLIENT_KEY,
        shopId: String = BuildConfig.YOOKASSA_SHOP_ID,
    ): PaymentParameters = PaymentParameters(
        amount = Amount(BigDecimal("99.00"), Currency.getInstance("RUB")),
        title = title,
        subtitle = subtitle,
        clientApplicationKey = clientApplicationKey,
        shopId = shopId,
        savePaymentMethod = SavePaymentMethod.OFF,
        // YooMoney Wallet requires an OAuth authCenterClientId; omit it until configured so SDK 8.4.0 does not throw.
        paymentMethodTypes = setOf(
            PaymentMethodType.BANK_CARD,
            PaymentMethodType.SBP,
            PaymentMethodType.SBERBANK,
        ),
    )

    internal suspend fun currentOrder(context: Context): YooKassaOrder? = lock.withLock {
        val store = store(context)
        val id = store.get(KEY_ORDER_ID)
        val access = store.get(KEY_ORDER_ACCESS)
        if (!id.isNullOrBlank() && !access.isNullOrBlank()) YooKassaOrder(id, access) else null
    }

    suspend fun initialize(context: Context) = lock.withLock {
        val store = store(context)
        val keys = publicKeys(context)
        val verified = selectVerifiedLicense(store.signedLicenseCandidates(KEY_LICENSE)) { license ->
            ProLicenseVerifier.verify(license, keys, allowTestPayments = BuildConfig.DEBUG)
        }
        if (verified != null) {
            runCatching { store.saveSignedLicense(KEY_LICENSE, verified.first) }
        }
        _status.value = verified?.second ?: ProLicenseStatus.Free
        _initialized.value = true
        // A lost or unreadable local license must not prevent reconciliation
        // of an existing order or recovery code. This only queries status.
        if (backendConfigured && shouldReconcileLicense(
                verified != null, store.get(KEY_RECOVERY_CODE),
                store.get(KEY_ORDER_ID), store.get(KEY_ORDER_ACCESS),
            )) {
            reconciliationScope.launch { runCatching { refreshPending(context.applicationContext) } }
        }
    }

    internal suspend fun preparePurchase(context: Context): ProCheckoutSession? = lock.withLock {
        if (isProActive || _status.value is ProLicenseStatus.Pending) return null
        if ((!usesSmartPayment && !publicClientConfigured) || !backendConfigured) {
            _status.value = ProLicenseStatus.Error(ProPaymentNotice.GATEWAY_NOT_CONNECTED)
            return null
        }
        _status.value = ProLicenseStatus.Pending
        runCatching {
            val store = store(context)
            val recoveryCode = store.get(KEY_RECOVERY_CODE) ?: newRecoveryCode().also { store.put(KEY_RECOVERY_CODE, it) }
            val existingId = store.get(KEY_ORDER_ID)
            val existingAccess = store.get(KEY_ORDER_ACCESS)
            var existingResult: YooKassaResult? = null
            val order = if (!existingId.isNullOrBlank() && !existingAccess.isNullOrBlank()) {
                YooKassaOrder(existingId, existingAccess)
            } else {
                val (newOrder, result) = backend.createOrder(recoveryCode)
                existingResult = result
                if (existingResult?.status == "succeeded" && existingResult.license != null) {
                    activate(context, existingResult.license)
                    return null
                }
                if (existingResult?.status == "refunded") {
                    applyResult(context, existingResult)
                    return null
                }
                requireNotNull(newOrder) { "order_unavailable" }.also {
                    store.put(KEY_ORDER_ID, it.id)
                    store.put(KEY_ORDER_ACCESS, it.accessToken)
                }
            }
            if (!existingId.isNullOrBlank() && !existingAccess.isNullOrBlank()) {
                existingResult = backend.status(order)
                if (existingResult.status == "succeeded" && existingResult.license != null) {
                    activate(context, existingResult.license!!)
                    return null
                }
                if (existingResult.status == "refunded") {
                    applyResult(context, existingResult)
                    return null
                }
                if (existingResult.status !in setOf("ready", "rejected", "canceled", "pending") ||
                    (existingResult.status == "pending" && existingResult.confirmationUrl == null)) {
                    _status.value = ProLicenseStatus.Error(ProPaymentNotice.PAYMENT_FAILED)
                    return null
                }
            }
            ProCheckoutSession(order, recoveryCode, existingResult)
        }.onFailure {
            if (it is CancellationException) throw it
            val notice = if ((it as? YooKassaBackendException)?.code == "checkout_not_enabled") {
                ProPaymentNotice.PAYMENTS_DISABLED
            } else ProPaymentNotice.PAYMENT_FAILED
            _status.value = ProLicenseStatus.Error(notice)
        }.getOrNull()
    }

    internal suspend fun submitSmartPayment(context: Context, order: YooKassaOrder): YooKassaResult = lock.withLock {
        val store = store(context)
        store.put(KEY_SMART_PAYMENT, "true")
        _status.value = ProLicenseStatus.Pending
        try {
            checkoutDiagnostic("smart_payment_request_started")
            val result = backend.createSmartPayment(order)
            checkoutDiagnostic("smart_payment_response", result.status)
            applyResult(context, result)
            if (result.status == "pending" && result.confirmationUrl == null) {
                _status.value = ProLicenseStatus.Error(ProPaymentNotice.PAYMENT_FAILED)
            }
            if (result.status != "pending") store.remove(KEY_SMART_PAYMENT)
            result
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            checkoutFailureDiagnostic(error)
            val backendError = error as? YooKassaBackendException
            checkoutDiagnostic("smart_payment_failed")
            val notice = when (backendError?.code) {
                "checkout_not_enabled" -> ProPaymentNotice.PAYMENTS_DISABLED
                "payment_rejected" -> ProPaymentNotice.PAYMENT_REJECTED
                "payment_reconciliation_required" -> ProPaymentNotice.PAYMENT_RECONCILIATION_REQUIRED
                else -> ProPaymentNotice.PAYMENT_FAILED
            }
            if (backendError?.code in setOf("payment_rejected", "checkout_not_enabled")) store.remove(KEY_SMART_PAYMENT)
            _status.value = ProLicenseStatus.Error(notice)
            throw error
        }
    }

    internal suspend fun submitPayment(context: Context, order: YooKassaOrder, token: String): YooKassaResult = lock.withLock {
        require(token.isNotBlank())
        val store = store(context)
        checkoutDiagnostic("token_received")
        store.put(KEY_PAYMENT_TOKEN, token)
        _status.value = ProLicenseStatus.Pending
        try {
            checkoutDiagnostic("payment_request_started")
            val result = backend.createPayment(order, token)
            checkoutDiagnostic("payment_response", result.status)
            applyResult(context, result)
            if (result.status != "pending") store.remove(KEY_PAYMENT_TOKEN)
            result
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            val backendError = error as? YooKassaBackendException
            val notice = when (backendError?.code) {
                "checkout_not_enabled" -> ProPaymentNotice.PAYMENTS_DISABLED
                "new_payment_token_required" -> {
                    store.remove(KEY_PAYMENT_TOKEN)
                    ProPaymentNotice.PAYMENT_REJECTED
                }
                "payment_rejected" -> {
                    store.remove(KEY_PAYMENT_TOKEN)
                    if (backendError.providerCode == "invalid_request" && backendError.providerParameter == "payment_token") {
                        ProPaymentNotice.MOBILE_PAYMENT_TOKEN_REJECTED
                    } else ProPaymentNotice.PAYMENT_REJECTED
                }
                "payment_reconciliation_required" -> {
                    store.remove(KEY_PAYMENT_TOKEN)
                    ProPaymentNotice.PAYMENT_RECONCILIATION_REQUIRED
                }
                else -> ProPaymentNotice.PAYMENT_FAILED
            }
            _status.value = ProLicenseStatus.Error(notice)
            throw error
        }
    }

    internal suspend fun refreshPending(
        context: Context,
        retryUncertainPayment: Boolean = false,
    ): YooKassaResult? = lock.withLock {
        val store = store(context)
        val cachedPro = _status.value as? ProLicenseStatus.Pro
        val id = store.get(KEY_ORDER_ID)
        val access = store.get(KEY_ORDER_ACCESS)
        if (id.isNullOrBlank() || access.isNullOrBlank()) {
            val recoveryCode = store.get(KEY_RECOVERY_CODE) ?: return null
            val restored = try {
                backend.restore(recoveryCode)
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                if ((error as? YooKassaBackendException)?.code == "purchase_not_found") {
                    store.remove(KEY_PAYMENT_TOKEN)
                    _status.value = ProLicenseStatus.Free
                    return null
                }
                _status.value = cachedPro ?: ProLicenseStatus.Error(ProPaymentNotice.PAYMENT_FAILED)
                throw error
            }
            applyReconciledResult(context, restored, cachedPro)
            return restored
        }
        val order = YooKassaOrder(id, access)
        if (cachedPro == null) _status.value = ProLicenseStatus.Pending
        checkoutDiagnostic(if (retryUncertainPayment) "retry_status_started" else "status_started")
        val result = try {
            backend.status(order)
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            _status.value = cachedPro ?: ProLicenseStatus.Error(ProPaymentNotice.PAYMENT_FAILED)
            throw error
        }
        checkoutDiagnostic("status_response", result.status)
        if (result.status == "ready") {
            if (cachedPro != null) {
                _status.value = cachedPro
                return result
            }
            store.remove(KEY_ORDER_ID)
            store.remove(KEY_ORDER_ACCESS)
            store.remove(KEY_PAYMENT_TOKEN)
            store.remove(KEY_SMART_PAYMENT)
            _status.value = ProLicenseStatus.Free
            return result
        }
        if (result.status == "rejected") {
            store.remove(KEY_SMART_PAYMENT)
            store.remove(KEY_PAYMENT_TOKEN)
            _status.value = cachedPro ?: ProLicenseStatus.Error(ProPaymentNotice.PAYMENT_REJECTED)
            return result
        }
        if (result.status == "pending" && result.confirmationUrl == null) {
            val smartPayment = store.get(KEY_SMART_PAYMENT) == "true"
            if ((smartPayment || result.checkoutFlow == "smart") && retryUncertainPayment) {
                checkoutDiagnostic("smart_payment_retry_started")
                val retried = try {
                    backend.createSmartPayment(order)
                } catch (error: Throwable) {
                    if (error is CancellationException) throw error
                    val code = (error as? YooKassaBackendException)?.code
                    if (code == "payment_rejected") store.remove(KEY_SMART_PAYMENT)
                    _status.value = cachedPro ?: ProLicenseStatus.Error(
                        if (code == "payment_reconciliation_required") ProPaymentNotice.PAYMENT_RECONCILIATION_REQUIRED
                        else if (code == "payment_rejected") ProPaymentNotice.PAYMENT_REJECTED
                        else ProPaymentNotice.PAYMENT_FAILED
                    )
                    throw error
                }
                applyReconciledResult(context, retried, cachedPro)
                if (retried.status != "pending") store.remove(KEY_SMART_PAYMENT)
                return retried
            }
            val token = store.get(KEY_PAYMENT_TOKEN)
            if (retryUncertainPayment) checkoutDiagnostic("retry_token_available", (!token.isNullOrBlank()).toString())
            if (retryUncertainPayment && token.isNullOrBlank()) {
                _status.value = cachedPro ?: ProLicenseStatus.Error(ProPaymentNotice.PAYMENT_RECONCILIATION_REQUIRED)
                return result
            }
            if (!shouldRetryUncertainPayment(retryUncertainPayment, token)) {
                _status.value = cachedPro ?: ProLicenseStatus.Error(ProPaymentNotice.PAYMENT_FAILED)
                return result
            }
            if (!token.isNullOrBlank()) {
                checkoutDiagnostic("retry_payment_request_started")
                val retry = try {
                    backend.createPayment(order, token)
                } catch (error: Throwable) {
                    if (error is CancellationException) throw error
                    val backendError = error as? YooKassaBackendException
                    if (backendError?.code in setOf("payment_rejected", "payment_reconciliation_required", "new_payment_token_required")) {
                        store.remove(KEY_PAYMENT_TOKEN)
                    }
                    val notice = when (backendError?.code) {
                        "checkout_not_enabled" -> ProPaymentNotice.PAYMENTS_DISABLED
                        "payment_rejected" -> if (backendError.providerCode == "invalid_request" && backendError.providerParameter == "payment_token") {
                            ProPaymentNotice.MOBILE_PAYMENT_TOKEN_REJECTED
                        } else ProPaymentNotice.PAYMENT_REJECTED
                        "new_payment_token_required" -> ProPaymentNotice.PAYMENT_REJECTED
                        "payment_reconciliation_required" -> ProPaymentNotice.PAYMENT_RECONCILIATION_REQUIRED
                        else -> ProPaymentNotice.PAYMENT_FAILED
                    }
                    _status.value = cachedPro ?: ProLicenseStatus.Error(notice)
                    throw error
                }
                applyReconciledResult(context, retry, cachedPro)
                if (retry.status != "pending" || retry.confirmationUrl != null) store.remove(KEY_PAYMENT_TOKEN)
                return retry
            }
        }
        applyReconciledResult(context, result, cachedPro)
        if (result.status != "pending" || result.confirmationUrl != null) store.remove(KEY_PAYMENT_TOKEN)
        result
    }

    internal suspend fun requestRestore(context: Context, recoveryCode: String): YooKassaResult? = lock.withLock {
        if (!backendConfigured || recoveryCode.isBlank()) {
            if (_status.value !is ProLicenseStatus.Pro) {
                _status.value = ProLicenseStatus.Error(ProPaymentNotice.RESTORE_NOT_CONNECTED)
            }
            return@withLock null
        }
        val store = store(context)
        val verifiedCurrent = selectVerifiedLicense(store.signedLicenseCandidates(KEY_LICENSE)) { license ->
            ProLicenseVerifier.verify(license, publicKeys(context), allowTestPayments = BuildConfig.DEBUG)
        }
        val currentPro = verifiedCurrent?.second ?: (_status.value as? ProLicenseStatus.Pro)
        val currentOrderId = verifiedCurrent?.first?.let { license ->
            ProLicenseVerifier.verifiedOrderId(
                license,
                publicKeys(context),
                allowTestPayments = BuildConfig.DEBUG,
            )
        }
        if (currentPro == null) _status.value = ProLicenseStatus.Pending
        val normalizedCode = recoveryCode.trim().uppercase()
        val result = try {
            backend.restore(normalizedCode)
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            val notice = if ((error as? YooKassaBackendException)?.code == "purchase_not_found") {
                ProPaymentNotice.RESTORE_NOT_FOUND
            } else ProPaymentNotice.PAYMENT_FAILED
            _status.value = currentPro ?: ProLicenseStatus.Error(notice)
            return@withLock null
        }
        when {
            result.status == "succeeded" && result.license != null -> {
                val responseOrderId = result.orderId
                val licenseOrderId = ProLicenseVerifier.verifiedOrderId(
                    result.license,
                    publicKeys(context),
                    allowTestPayments = BuildConfig.DEBUG,
                )
                val mayApplyRestore = ProRestorePolicy.mayPersistRecoveryCode(
                    status = result.status,
                    licenseVerified = licenseOrderId != null,
                    responseOrderId = responseOrderId,
                    licenseOrderId = licenseOrderId,
                    currentProOrderId = currentOrderId,
                    hasCurrentPro = currentPro != null,
                )
                if (!mayApplyRestore) {
                    _status.value = currentPro ?: ProLicenseStatus.Error(ProPaymentNotice.LICENSE_REJECTED)
                    return@withLock result
                }
                if (activate(context, result.license)) {
                    store.put(KEY_RECOVERY_CODE, normalizedCode)
                } else if (currentPro != null) {
                    _status.value = currentPro
                }
            }
            result.status == "refunded" -> {
                if (ProRestorePolicy.mayRevokeCurrentLicense(result.status, result.orderId, currentOrderId)) {
                    store.removeSignedLicense(KEY_LICENSE)
                    _status.value = ProLicenseStatus.Free
                    applyAds(context)
                } else if (currentPro == null) {
                    _status.value = ProLicenseStatus.Free
                } else {
                    _status.value = currentPro
                }
            }
            result.status == "pending" -> _status.value = currentPro ?: ProLicenseStatus.Pending
            else -> _status.value = currentPro ?: ProLicenseStatus.Error(ProPaymentNotice.RESTORE_NOT_FOUND)
        }
        result
    }

    fun cancelTokenization() {
        if (_status.value !is ProLicenseStatus.Pro) _status.value = ProLicenseStatus.Free
    }

    internal fun checkoutFailureDiagnostic(error: Throwable) {
        val backend = error as? YooKassaBackendException
        val code = backend?.code?.takeIf { it in setOf("checkout_not_enabled", "payment_rejected", "payment_outcome_unknown", "payment_attempt_uncertain", "payment_reconciliation_required", "temporarily_unavailable", "new_payment_token_required") }
        val providerCode = backend?.providerCode?.takeIf { it in setOf("invalid_request", "invalid_credentials", "forbidden", "not_found", "too_many_requests") }
        val parameter = backend?.providerParameter?.takeIf { it in setOf("payment_token", "amount", "currency", "capture", "metadata", "confirmation", "description") }
        AppLogger.w("SounDoCheckout", "stage=payment_failed http=" + (backend?.statusCode ?: 0) + " code=" + (code ?: "unknown") + " provider=" + (providerCode ?: "unknown") + " parameter=" + (parameter ?: "unknown") + " exception=" + error.javaClass.simpleName)
        AnalyticsManager.event("pro_checkout_failure", mapOf("http" to (backend?.statusCode ?: 0), "code" to (code ?: "unknown")))
    }

    internal fun checkoutDiagnostic(stage: String, detail: String? = null) {
        val safeDetail = detail?.takeIf { it in setOf("ready", "pending", "succeeded", "canceled", "rejected", "refunded", "true", "false") }
        AppLogger.i("SounDoCheckout", "stage=$stage detail=${safeDetail ?: "none"}")
        AnalyticsManager.event("pro_checkout_stage", buildMap<String, Any> {
            put("stage", stage)
            safeDetail?.let { put("detail", it) }
        })
    }

    fun reportCheckoutFailure() {
        checkoutDiagnostic("checkout_failed")
        if (_status.value !is ProLicenseStatus.Pro && _status.value !is ProLicenseStatus.Error) {
            _status.value = ProLicenseStatus.Error(ProPaymentNotice.PAYMENT_FAILED)
        }
    }

    fun clearNotice() {
        val error = _status.value as? ProLicenseStatus.Error
        if (error != null && error.reason != ProPaymentNotice.PAYMENT_FAILED && error.reason != ProPaymentNotice.LICENSE_REJECTED) {
            _status.value = ProLicenseStatus.Free
        }
    }

    internal fun setStatusForTest(newStatus: ProLicenseStatus) {
        _status.value = newStatus
        AdManager.enabled = BuildConfig.ENABLE_ADS && newStatus !is ProLicenseStatus.Pro
    }

    suspend fun recoveryCode(context: Context): String? = lock.withLock { store(context).get(KEY_RECOVERY_CODE) }

    private suspend fun applyResult(context: Context, result: YooKassaResult) {
        when (result.status) {
            "succeeded" -> {
                val license = result.license
                if (license == null) _status.value = ProLicenseStatus.Error(ProPaymentNotice.LICENSE_REJECTED)
                else activate(context, license)
            }
            "canceled" -> _status.value = ProLicenseStatus.Error(ProPaymentNotice.PAYMENT_CANCELED)
            "rejected" -> _status.value = ProLicenseStatus.Error(ProPaymentNotice.PAYMENT_REJECTED)
            "refunded" -> {
                store(context).removeSignedLicense(KEY_LICENSE)
                _status.value = ProLicenseStatus.Free
                applyAds(context)
            }
            else -> _status.value = ProLicenseStatus.Pending
        }
    }

    private suspend fun applyReconciledResult(
        context: Context,
        result: YooKassaResult,
        cachedPro: ProLicenseStatus.Pro?,
    ) {
        if (cachedPro == null) {
            applyResult(context, result)
            return
        }
        when (result.status) {
            "refunded" -> {
                store(context).removeSignedLicense(KEY_LICENSE)
                _status.value = ProLicenseStatus.Free
                applyAds(context)
            }
            "succeeded" -> {
                val token = result.license
                if (token == null || !activate(context, token)) _status.value = cachedPro
            }
            else -> _status.value = cachedPro
        }
    }

    private suspend fun activate(context: Context, token: String): Boolean {
        val valid = ProLicenseVerifier.verify(token, publicKeys(context), allowTestPayments = BuildConfig.DEBUG)
        if (valid == null) {
            _status.value = ProLicenseStatus.Error(ProPaymentNotice.LICENSE_REJECTED)
            return false
        }
        store(context).saveSignedLicense(KEY_LICENSE, token)
        AdManager.enabled = false
        _status.value = valid
        return true
    }

    private suspend fun applyAds(context: Context) = withContext(Dispatchers.Main.immediate) {
        AdManager.enabled = BuildConfig.ENABLE_ADS && !isProActive
        if (AdManager.enabled) AdManager.initialize(context.applicationContext)
    }

    private suspend fun store(context: Context): ProLicenseStore = withContext(Dispatchers.IO) {
        secureStore ?: ProLicenseStore(context).also { secureStore = it }
    }

    private fun publicKeys(context: Context): Map<String, String> = mapOf(
        ProLicenseVerifier.LEGACY_KEY_ID to readPublicKey(context, com.gxbriel.soundo.R.raw.pro_license_public_key),
        ProLicenseVerifier.YANDEX_KEY_ID to readPublicKey(context, com.gxbriel.soundo.R.raw.pro_license_public_key_yc),
    )

    private fun readPublicKey(context: Context, resourceId: Int): String = context.resources.openRawResource(resourceId)
        .bufferedReader(Charsets.UTF_8).use { it.readText() }

    private fun newRecoveryCode(): String {
        val bytes = ByteArray(20).also(SecureRandom()::nextBytes)
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        val out = StringBuilder(32)
        var buffer = 0
        var bits = 0
        for (byte in bytes) {
            buffer = (buffer shl 8) or (byte.toInt() and 0xff)
            bits += 8
            while (bits >= 5) {
                bits -= 5
                out.append(alphabet[(buffer shr bits) and 31])
            }
        }
        return out.toString()
    }
}

internal fun shouldRetryUncertainPayment(explicitRetry: Boolean, paymentToken: String?): Boolean =
    explicitRetry && !paymentToken.isNullOrBlank()

internal fun canStartNewTokenization(status: String?): Boolean = status in setOf("ready", "rejected", "canceled")

internal fun selectVerifiedLicense(
    candidates: List<String>,
    verify: (String) -> ProLicenseStatus.Pro?,
): Pair<String, ProLicenseStatus.Pro>? = candidates.firstNotNullOfOrNull { license ->
    verify(license)?.let { license to it }
}

internal fun shouldReconcileLicense(
    hasVerifiedLicense: Boolean,
    recoveryCode: String?,
    orderId: String?,
    orderAccess: String?,
): Boolean = hasVerifiedLicense || !recoveryCode.isNullOrBlank() ||
    (!orderId.isNullOrBlank() && !orderAccess.isNullOrBlank())
