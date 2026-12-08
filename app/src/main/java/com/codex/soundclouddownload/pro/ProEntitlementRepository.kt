package com.gxbriel.soundo.pro

import android.content.Context
import android.content.SharedPreferences
import com.gxbriel.soundo.BuildConfig
import com.gxbriel.soundo.ads.AdManager
import com.gxbriel.soundo.backend.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Single source of truth for SounDo PRO entitlement state (#42).
 *
 * Persists verified PRO entitlements locally for instant offline/cold-start ad gating,
 * while all payment creation, 3DS confirmation, and restore verification go through
 * the trusted serverless backend.
 */
sealed interface ProLicenseStatus {
    data object Free : ProLicenseStatus
    data object Pending : ProLicenseStatus
    data class Pro(
        val activatedAtMs: Long? = null,
        val paymentId: String? = null,
    ) : ProLicenseStatus
    data class Error(val reason: ProPaymentNotice) : ProLicenseStatus
}

enum class ProPaymentNotice {
    GATEWAY_NOT_CONNECTED,
    RESTORE_NOT_CONNECTED,
    PAYMENT_CANCELED,
    PAYMENT_FAILED,
    RESTORE_NOT_FOUND,
}

object ProEntitlementRepository {

    private const val TAG = "ProEntitlement"
    private const val PREFS_NAME = "soundo_pro_prefs"
    private const val KEY_PRO_ACTIVE = "pro_active"
    private const val KEY_ACTIVATED_AT_MS = "pro_activated_at_ms"
    private const val KEY_PAYMENT_ID = "pro_payment_id"
    private const val KEY_PENDING_PAYMENT_ID = "pending_payment_id"
    private const val KEY_INSTALL_ID = "install_id"

    const val PRICE_RUB = 99
    const val PRODUCT_ID = "soundo_pro_lifetime"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _status = MutableStateFlow<ProLicenseStatus>(ProLicenseStatus.Free)
    val status: StateFlow<ProLicenseStatus> = _status.asStateFlow()

    @Volatile
    private var appContextRef: Context? = null

    val isProActive: Boolean
        get() = _status.value is ProLicenseStatus.Pro

    fun isSdkConfigured(): Boolean =
        BuildConfig.YOOKASSA_SHOP_ID.isNotBlank() &&
            BuildConfig.YOOKASSA_CLIENT_KEY.isNotBlank() &&
            ProBackendClient.isConfigured()

    fun init(context: Context) {
        val appContext = context.applicationContext
        appContextRef = appContext
        val prefs = prefs(appContext)
        ensureInstallId(prefs)
        if (prefs.getBoolean(KEY_PRO_ACTIVE, false)) {
            val activatedAt = prefs.getLong(KEY_ACTIVATED_AT_MS, 0L).takeIf { it > 0L }
            val paymentId = prefs.getString(KEY_PAYMENT_ID, null)
            _status.value = ProLicenseStatus.Pro(activatedAtMs = activatedAt, paymentId = paymentId)
            AdManager.enabled = false
            AppLogger.i(TAG, "PRO_LOADED_FROM_CACHE paymentId=${paymentId ?: "cached"}")
        } else {
            AdManager.enabled = BuildConfig.ENABLE_ADS
        }
    }

    fun getOrCreateInstallId(context: Context): String {
        val appContext = context.applicationContext
        appContextRef = appContext
        return ensureInstallId(prefs(appContext))
    }

    fun getPendingPaymentId(context: Context): String? =
        prefs(context.applicationContext).getString(KEY_PENDING_PAYMENT_ID, null)

    fun requestPurchase(): Boolean {
        val current = _status.value
        if (current is ProLicenseStatus.Pro || current is ProLicenseStatus.Pending) return false
        if (!isSdkConfigured()) {
            _status.value = ProLicenseStatus.Error(ProPaymentNotice.GATEWAY_NOT_CONNECTED)
            return false
        }
        return true
    }

    fun onTokenizationStarted() {
        if (_status.value is ProLicenseStatus.Pro) return
        _status.value = ProLicenseStatus.Pending
    }

    fun onTokenizationCanceled() {
        if (_status.value is ProLicenseStatus.Pro) return
        _status.value = ProLicenseStatus.Error(ProPaymentNotice.PAYMENT_CANCELED)
    }

    fun onTokenizationFailed() {
        if (_status.value is ProLicenseStatus.Pro) return
        _status.value = ProLicenseStatus.Error(ProPaymentNotice.PAYMENT_FAILED)
    }

    fun submitPaymentToken(
        context: Context,
        paymentToken: String,
        paymentMethodType: String,
        onConfirmationRequired: (confirmationUrl: String, paymentId: String) -> Unit,
    ) {
        val appContext = context.applicationContext
        appContextRef = appContext
        if (_status.value is ProLicenseStatus.Pro) return
        _status.value = ProLicenseStatus.Pending
        val installId = getOrCreateInstallId(appContext)
        val idempotenceKey = UUID.randomUUID().toString()

        scope.launch {
            val result = ProBackendClient.createPayment(
                paymentToken = paymentToken,
                paymentMethodType = paymentMethodType,
                installId = installId,
                idempotenceKey = idempotenceKey,
            )
            result.onSuccess { response ->
                handleBackendResponse(
                    appContext = appContext,
                    response = response,
                    isRestore = false,
                    onConfirmationRequired = onConfirmationRequired,
                )
            }.onFailure { error ->
                AppLogger.e(TAG, "PRO_PAYMENT_CREATE_FAILED: ${error.message}", error)
                _status.value = ProLicenseStatus.Error(ProPaymentNotice.PAYMENT_FAILED)
            }
        }
    }

    fun confirmPendingPayment(context: Context) {
        val appContext = context.applicationContext
        appContextRef = appContext
        if (_status.value is ProLicenseStatus.Pro) return
        val paymentId = getPendingPaymentId(appContext)
        if (paymentId.isNullOrBlank()) {
            _status.value = ProLicenseStatus.Error(ProPaymentNotice.PAYMENT_FAILED)
            return
        }
        _status.value = ProLicenseStatus.Pending
        val installId = getOrCreateInstallId(appContext)

        scope.launch {
            val result = ProBackendClient.getPaymentStatus(paymentId = paymentId, installId = installId)
            result.onSuccess { response ->
                handleBackendResponse(appContext = appContext, response = response, isRestore = false)
            }.onFailure { error ->
                AppLogger.e(TAG, "PRO_PAYMENT_CONFIRM_FAILED: ${error.message}", error)
                _status.value = ProLicenseStatus.Error(ProPaymentNotice.PAYMENT_FAILED)
            }
        }
    }

    fun requestRestore(paymentIdOverride: String? = null) {
        val current = _status.value
        if (current is ProLicenseStatus.Pro || current is ProLicenseStatus.Pending) return
        val appContext = appContextRef
        if (!ProBackendClient.isConfigured() || appContext == null) {
            _status.value = ProLicenseStatus.Error(ProPaymentNotice.RESTORE_NOT_CONNECTED)
            return
        }
        _status.value = ProLicenseStatus.Pending
        val installId = getOrCreateInstallId(appContext)

        scope.launch {
            val result = ProBackendClient.restorePurchase(
                installId = installId,
                paymentId = paymentIdOverride,
            )
            result.onSuccess { response ->
                handleBackendResponse(appContext = appContext, response = response, isRestore = true)
            }.onFailure { error ->
                AppLogger.e(TAG, "PRO_RESTORE_FAILED: ${error.message}", error)
                _status.value = ProLicenseStatus.Error(ProPaymentNotice.RESTORE_NOT_FOUND)
            }
        }
    }

    fun clearNotice() {
        if (_status.value is ProLicenseStatus.Error) {
            _status.value = ProLicenseStatus.Free
        }
    }

    private fun handleBackendResponse(
        appContext: Context,
        response: ProPaymentResponse,
        isRestore: Boolean,
        onConfirmationRequired: ((String, String) -> Unit)? = null,
    ) {
        if (response.proActive || response.status == "succeeded") {
            val activatedAt = response.activatedAtMs ?: System.currentTimeMillis()
            activatePro(appContext, activatedAt, response.paymentId)
            return
        }
        if (response.status == "pending" && !response.confirmationUrl.isNullOrBlank() && !response.paymentId.isNullOrBlank()) {
            prefs(appContext).edit().putString(KEY_PENDING_PAYMENT_ID, response.paymentId).apply()
            onConfirmationRequired?.invoke(response.confirmationUrl, response.paymentId)
            return
        }
        if (response.status == "canceled") {
            prefs(appContext).edit().remove(KEY_PENDING_PAYMENT_ID).apply()
            _status.value = ProLicenseStatus.Error(ProPaymentNotice.PAYMENT_CANCELED)
            return
        }
        _status.value = ProLicenseStatus.Error(
            if (isRestore) ProPaymentNotice.RESTORE_NOT_FOUND else ProPaymentNotice.PAYMENT_FAILED,
        )
    }

    internal fun activatePro(
        context: Context? = appContextRef,
        activatedAtMs: Long = System.currentTimeMillis(),
        paymentId: String? = null,
    ) {
        context?.applicationContext?.let { appContext ->
            prefs(appContext).edit()
                .putBoolean(KEY_PRO_ACTIVE, true)
                .putLong(KEY_ACTIVATED_AT_MS, activatedAtMs)
                .putString(KEY_PAYMENT_ID, paymentId)
                .remove(KEY_PENDING_PAYMENT_ID)
                .apply()
        }
        AdManager.enabled = false
        _status.value = ProLicenseStatus.Pro(activatedAtMs = activatedAtMs, paymentId = paymentId)
        AppLogger.i(TAG, "PRO_ACTIVATED paymentId=${paymentId ?: "unknown"}")
    }

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun ensureInstallId(prefs: SharedPreferences): String {
        val existing = prefs.getString(KEY_INSTALL_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val created = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_INSTALL_ID, created).apply()
        return created
    }

    internal fun setStatusForTest(newStatus: ProLicenseStatus) {
        _status.value = newStatus
        AdManager.enabled = newStatus !is ProLicenseStatus.Pro && BuildConfig.ENABLE_ADS
    }
}
