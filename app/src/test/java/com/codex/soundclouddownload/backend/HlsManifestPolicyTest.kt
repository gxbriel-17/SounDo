package com.gxbriel.soundo.backend

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HlsManifestPolicyTest {
    @Test fun rejectsUnsafeManifestsAndAllowsUnencryptedKeyReset() {
        val vod = "#EXTM3U\n#EXTINF:10,\na.m4s\n#EXT-X-ENDLIST"
        assertNull(HlsManifestPolicy.unsupportedReason(vod))
        assertNull(HlsManifestPolicy.unsupportedReason(vod.replace("#EXTINF", "#EXT-X-KEY:METHOD=NONE\n#EXTINF")))
        assertEquals("AES128_IDENTITY", HlsManifestPolicy.unsupportedReason(vod.replace("#EXTINF", "#EXT-X-KEY:METHOD=AES-128,URI=\"key\"\n#EXTINF")))
        assertEquals("INCOMPLETE", HlsManifestPolicy.unsupportedReason(vod.replace("#EXT-X-ENDLIST", "")))
    }
}
