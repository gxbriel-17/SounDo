package com.gxbriel.soundo.library

import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceAudioProjectionTest {
    private val commonColumns = setOf(
        "_id", "title", "artist", "album", "album_id", "_display_name",
        "duration", "_size", "mime_type", "date_modified",
    )

    @Test
    fun legacyAndroidRequestsMetadataAndLegacyPathOnly() {
        for (api in 24..28) {
            assertProjection(api, commonColumns + "_data")
        }
    }

    @Test
    fun androidTenRequestsRelativePathAndVolumeButNotGeneration() {
        assertProjection(29, commonColumns + setOf("relative_path", "volume_name"))
    }

    @Test
    fun modernAndroidRequestsGenerationWithoutLegacyPath() {
        for (api in listOf(30, 32, 33, 36)) {
            assertProjection(
                api,
                commonColumns + setOf("relative_path", "volume_name", "generation_modified"),
            )
        }
    }

    private fun assertProjection(api: Int, expected: Set<String>) {
        val projection = deviceAudioProjection(api)
        assertEquals("columns for API $api", expected, projection.toSet())
        assertEquals("no duplicate columns for API $api", expected.size, projection.size)
    }
}
