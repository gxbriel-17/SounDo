package com.gxbriel.soundo.backend

import java.io.IOException
import java.nio.ByteBuffer
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class HlsIdentityEncryptionTest {
    @Test fun sequenceRotationAndReset() {
        val keys = HlsIdentityEncryption.parse("""
            #EXTM3U
            #EXT-X-MEDIA-SEQUENCE:42
            #EXT-X-KEY:METHOD=AES-128,URI="first",IV=0x01
            #EXT-X-MAP:URI="init"
            #EXTINF:1,
            a
            #EXT-X-KEY:METHOD=AES-128,URI="second"
            #EXTINF:1,
            b
            #EXT-X-KEY:METHOD=NONE
            #EXTINF:1,
            c
            #EXT-X-ENDLIST
        """.trimIndent())
        assertEquals("first", keys.init!!.uri)
        assertEquals(1, keys.init!!.iv().last().toInt())
        assertEquals("first", keys.media[0]!!.uri)
        assertEquals("second", keys.media[1]!!.uri)
        assertArrayEquals(ByteBuffer.allocate(16).putLong(8, 43).array(), keys.media[1]!!.iv())
        assertNull(keys.media[2])
    }

    @Test fun decryptsAndRejectsInvalidData() {
        val key = ByteArray(16) { it.toByte() }
        val spec = HlsIdentityEncryption.SegmentKey("key", null, 42)
        val plain = "segment audio".toByteArray()
        val encrypted = Cipher.getInstance("AES/CBC/PKCS5Padding").run {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(spec.iv()))
            doFinal(plain)
        }
        assertArrayEquals(plain, HlsIdentityEncryption.decrypt(encrypted, key, spec))
        assertThrows(IOException::class.java) { HlsIdentityEncryption.decrypt(encrypted, ByteArray(15), spec) }
        assertThrows(IOException::class.java) { HlsIdentityEncryption.decrypt(encrypted.copyOf(7), key, spec) }
    }

    @Test fun rejectsUnsupportedKeysAndMissingMapIv() {
        assertThrows(IOException::class.java) {
            HlsIdentityEncryption.parse("#EXT-X-KEY:METHOD=AES-128,URI=\"key\"\n#EXT-X-MAP:URI=\"init\"")
        }
        assertThrows(IOException::class.java) {
            HlsIdentityEncryption.parse("#EXT-X-KEY:METHOD=SAMPLE-AES,URI=\"key\"")
        }
    }
}
