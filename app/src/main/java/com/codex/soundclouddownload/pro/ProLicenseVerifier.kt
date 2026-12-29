package com.gxbriel.soundo.pro

import android.util.Base64
import org.json.JSONObject
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec

/** Verifies lifetime PRO licenses offline. The matching private key exists only on the backend. */
object ProLicenseVerifier {
    private const val EXPECTED_AUDIENCE = "com.gxbriel.soundo"
    private const val EXPECTED_SKU = "soundo_pro_lifetime"
    const val LEGACY_KEY_ID = "soundo-pro-2026-12"
    const val YANDEX_KEY_ID = "soundo-pro-yc-2026-12"

    fun verify(token: String, publicKeys: Map<String, String>, allowTestPayments: Boolean): ProLicenseStatus.Pro? =
        verifiedClaims(token, publicKeys, allowTestPayments)?.status

    internal fun verifiedOrderId(
        token: String,
        publicKeys: Map<String, String>,
        allowTestPayments: Boolean,
    ): String? = verifiedClaims(token, publicKeys, allowTestPayments)?.orderId

    private fun verifiedClaims(
        token: String,
        publicKeys: Map<String, String>,
        allowTestPayments: Boolean,
    ): VerifiedClaims? = runCatching {
        val parts = token.split('.')
        require(parts.size == 3)
        val header = JSONObject(decode(parts[0]).toString(Charsets.UTF_8))
        val payload = JSONObject(decode(parts[1]).toString(Charsets.UTF_8))
        require(header.getString("alg") == "RS256")
        val publicKeyPem = publicKeys[header.getString("kid")] ?: error("unknown_license_key")
        require(payload.getString("iss") == "soundo-pro")
        require(payload.getString("aud") == EXPECTED_AUDIENCE)
        require(payload.getString("sku") == EXPECTED_SKU)
        require(payload.getString("orderId").isNotBlank())
        require(payload.getString("paymentId").isNotBlank())
        require(payload.getString("status") == "succeeded")
        require(payload.getBoolean("paid"))
        require(payload.getString("amount") == "99.00")
        require(payload.getString("currency") == "RUB")
        val issuedAt = payload.getLong("issuedAt")
        require(isValidLicenseIssueTime(issuedAt))
        require(allowTestPayments || !payload.optBoolean("test", false))

        val keyBytes = publicKeyPem
            .replace("-----BEGIN PUBLIC KEY-----", "")
            .replace("-----END PUBLIC KEY-----", "")
            .filterNot(Char::isWhitespace)
            .let { Base64.decode(it, Base64.DEFAULT) }
        val publicKey = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(keyBytes))
        val verifier = Signature.getInstance("SHA256withRSA")
        verifier.initVerify(publicKey)
        verifier.update("${parts[0]}.${parts[1]}".toByteArray(Charsets.UTF_8))
        require(verifier.verify(decode(parts[2])))
        VerifiedClaims(
            orderId = payload.getString("orderId"),
            status = ProLicenseStatus.Pro(activatedAtMs = issuedAt * 1000L),
        )
    }.getOrNull()

    private data class VerifiedClaims(
        val orderId: String,
        val status: ProLicenseStatus.Pro,
    )

    // Lifetime entitlements must remain valid when the device clock is incorrect.
    internal fun isValidLicenseIssueTime(seconds: Long): Boolean = seconds in 1L..(Long.MAX_VALUE / 1000L)

    private fun decode(value: String): ByteArray = Base64.decode(value, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
}
