package com.gxbriel.soundo.backend

import java.io.IOException
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/** AES-128 identity keys as defined by RFC 8216. Other key formats remain unsupported. */
internal object HlsIdentityEncryption {
    data class SegmentKey(val uri: String, val explicitIv: ByteArray?, val sequence: Long) {
        fun iv(): ByteArray = explicitIv ?: ByteBuffer.allocate(16).putLong(8, sequence).array()
    }

    data class Keys(val init: SegmentKey?, val media: List<SegmentKey?>)

    private val attribute = Regex("""(?:^|,)\s*([A-Z0-9-]+)=("[^"]*"|[^,]*)""")

    fun parse(content: String): Keys {
        var sequence = 0L
        var keyUri: String? = null
        var iv: ByteArray? = null
        var init: SegmentKey? = null
        val media = mutableListOf<SegmentKey?>()
        fun current() = keyUri?.let { SegmentKey(it, iv, sequence) }
        for (line in content.lineSequence().map { it.trim() }) {
            when {
                line.startsWith("#EXT-X-MEDIA-SEQUENCE:") -> {
                    if (media.isNotEmpty()) throw IOException("Invalid HLS sequence")
                    sequence = line.substringAfter(':').toLongOrNull()?.takeIf { it >= 0 }
                        ?: throw IOException("Invalid HLS sequence")
                }
                line.startsWith("#EXT-X-KEY:") -> {
                    val fields = attribute.findAll(line.substringAfter(':')).associate {
                        it.groupValues[1] to it.groupValues[2].trim()
                    }
                    when (fields["METHOD"]) {
                        "NONE" -> {
                            if (fields.size != 1) throw IOException("Invalid HLS key")
                            keyUri = null
                            iv = null
                        }
                        "AES-128" -> {
                            if (fields["KEYFORMAT"] != null && fields["KEYFORMAT"] != "\"identity\"")
                                throw IOException("Unsupported HLS key format")
                            keyUri = fields["URI"]?.takeIf { it.startsWith('"') && it.endsWith('"') }
                                ?.removeSurrounding("\"")?.takeIf { it.isNotBlank() }
                                ?: throw IOException("Invalid HLS key URI")
                            iv = fields["IV"]?.let { raw ->
                                val hex = raw.removePrefix("0x").removePrefix("0X")
                                if (!raw.startsWith("0x", true) || hex.length !in 1..32 ||
                                    hex.any { it.digitToIntOrNull(16) == null }) throw IOException("Invalid HLS IV")
                                val padded = hex.padStart(32, '0')
                                ByteArray(16) { padded.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
                            }
                        }
                        else -> throw IOException("Unsupported HLS encryption")
                    }
                }
                line.startsWith("#EXT-X-MAP:") -> {
                    if (keyUri != null && iv == null) throw IOException("Encrypted HLS init requires IV")
                    init = current()
                }
                line.isNotEmpty() && !line.startsWith("#") -> {
                    media.add(current())
                    if (sequence == Long.MAX_VALUE) throw IOException("Invalid HLS sequence")
                    sequence++
                }
            }
        }
        return Keys(init, media)
    }

    fun decrypt(bytes: ByteArray, key: ByteArray, spec: SegmentKey): ByteArray {
        if (key.size != 16 || bytes.isEmpty() || bytes.size % 16 != 0) throw HlsUnsupportedManifestException("AES_DATA")
        return try {
            Cipher.getInstance("AES/CBC/PKCS5Padding").run {
                init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(spec.iv()))
                doFinal(bytes)
            }
        } catch (e: GeneralSecurityException) {
            throw HlsUnsupportedManifestException("AES_DECRYPT")
        }
    }
}
