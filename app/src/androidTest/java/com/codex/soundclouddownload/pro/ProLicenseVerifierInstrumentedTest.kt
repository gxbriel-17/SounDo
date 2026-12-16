package com.gxbriel.soundo.pro

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64

@RunWith(AndroidJUnit4::class)
class ProLicenseVerifierInstrumentedTest {
    @Test
    fun validYandexKeyIdIsAcceptedAndUnknownIdsAreRejected() {
        val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val header = encode("""{"alg":"RS256","typ":"JWT","kid":"${ProLicenseVerifier.YANDEX_KEY_ID}"}""")
        val payload = encode(
            """{"iss":"soundo-pro","aud":"com.gxbriel.soundo","sku":"soundo_pro_lifetime","orderId":"order-1","paymentId":"payment-1","status":"succeeded","paid":true,"amount":"99.00","currency":"RUB","issuedAt":${System.currentTimeMillis() / 1000},"test":false}""",
        )
        val unsigned = "$header.$payload"
        val signer = Signature.getInstance("SHA256withRSA").apply {
            initSign(pair.private)
            update(unsigned.toByteArray(Charsets.UTF_8))
        }
        val token = "$unsigned.${Base64.getUrlEncoder().withoutPadding().encodeToString(signer.sign())}"
        val publicPem = "-----BEGIN PUBLIC KEY-----\n${Base64.getMimeEncoder(64, byteArrayOf('\n'.code.toByte())).encodeToString(pair.public.encoded)}\n-----END PUBLIC KEY-----"

        assertNotNull(ProLicenseVerifier.verify(token, mapOf(ProLicenseVerifier.YANDEX_KEY_ID to publicPem), allowTestPayments = false))
        assertNull(ProLicenseVerifier.verify(token, mapOf(ProLicenseVerifier.LEGACY_KEY_ID to publicPem), allowTestPayments = false))
    }

    private fun encode(value: String): String = Base64.getUrlEncoder().withoutPadding()
        .encodeToString(value.toByteArray(Charsets.UTF_8))
}
