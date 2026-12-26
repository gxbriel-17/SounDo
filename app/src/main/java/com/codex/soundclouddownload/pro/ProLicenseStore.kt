package com.gxbriel.soundo.pro

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Small encrypted local cache for signed licenses and resumable checkout credentials. */
internal class ProLicenseStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun get(key: String): String? = prefs.getString(key, null)?.let(::decrypt)

    fun put(key: String, value: String) {
        check(prefs.edit().putString(key, encrypt(value)).commit()) { "Could not persist encrypted PRO data" }
    }

    fun remove(key: String) {
        check(prefs.edit().remove(key).commit()) { "Could not clear encrypted PRO data" }
    }

    // A signed license is verified against the embedded public key on every read.
    // Keep a private copy so a temporarily unavailable Android Keystore cannot
    // make a previously verified lifetime license unreadable.
    fun signedLicenseCandidates(encryptedKey: String): List<String> = listOfNotNull(
        prefs.getString(KEY_SIGNED_LICENSE_COPY, null),
        get(encryptedKey),
    ).distinct()

    fun saveSignedLicense(encryptedKey: String, license: String) {
        check(prefs.edit().putString(KEY_SIGNED_LICENSE_COPY, license).commit()) {
            "Could not persist signed PRO license"
        }
        runCatching { put(encryptedKey, license) }
    }

    fun removeSignedLicense(encryptedKey: String) {
        check(prefs.edit().remove(KEY_SIGNED_LICENSE_COPY).remove(encryptedKey).commit()) {
            "Could not remove signed PRO license"
        }
    }

    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
        val data = Base64.encodeToString(encrypted, Base64.NO_WRAP)
        return "$iv:$data"
    }

    private fun decrypt(value: String): String? = runCatching {
        val parts = value.split(':', limit = 2)
        require(parts.size == 2)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE,
            existingSecretKey(),
            GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)),
        )
        cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)).toString(Charsets.UTF_8)
    }.getOrNull()

    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    private fun existingSecretKey(): SecretKey {
        val store = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        return requireNotNull(store.getKey(KEY_ALIAS, null) as? SecretKey) {
            "PRO encryption key unavailable"
        }
    }

    private companion object {
        const val PREFS = "soundo_pro_secure"
        const val KEY_ALIAS = "soundo_pro_secure_v1"
        const val KEY_SIGNED_LICENSE_COPY = "verified_signed_license_v1"
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
