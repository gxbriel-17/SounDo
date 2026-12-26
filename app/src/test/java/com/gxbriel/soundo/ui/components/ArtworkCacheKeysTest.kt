package com.gxbriel.soundo.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ArtworkCacheKeysTest {
    @Test fun sourceBytesAreSharedAcrossSizesButDecodedImagesAreSeparate() {
        val source = "https://example.org/cover?variant=one"
        assertEquals("artwork_$source", ArtworkCacheKeys.disk(source))
        assertNotEquals(ArtworkCacheKeys.sized(source, 48), ArtworkCacheKeys.sized(source, 512))
        assertNotEquals(ArtworkCacheKeys.sized(source, 36), ArtworkCacheKeys.softwarePalette(source, 36))
    }

    @Test fun differentSourceVariantsRemainDistinct() {
        assertNotEquals(ArtworkCacheKeys.disk("https://example.org/cover?variant=one"),
            ArtworkCacheKeys.disk("https://example.org/cover?variant=two"))
    }
}
