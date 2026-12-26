package com.gxbriel.soundo.library

import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryDaoPointLookupTest {
    @Test
    fun pointLookupMethodsExistOnLibraryDao() {
        val methodNames = LibraryDao::class.java.declaredMethods.mapTo(HashSet()) { it.name }
        val expected = listOf(
            "trackExists",
            "trackExistsByFileUri",
            "getTrackFileUriById",
            "getTrackOriginById",
            "hasDownloadedBySource",
            "getTracksByIds",
            "downloadedByMetadataIdentity",
        )
        for (name in expected) {
            assertTrue("Expected $name on LibraryDao", name in methodNames)
        }
    }
}
