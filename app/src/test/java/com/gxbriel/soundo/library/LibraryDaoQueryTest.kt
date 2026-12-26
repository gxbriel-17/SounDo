package com.gxbriel.soundo.library

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class LibraryDaoQueryTest {

    @Test
    fun downloadedByMetadataIdentityBatchesGetTracksByIdsAndSortsDesc() = runBlocking {
        val tracks = listOf(
            sampleTrack(id = "t1", title = "Fade (Remix)", artist = "Alan Walker", createdAt = 100L),
            sampleTrack(id = "t2", title = "Fade (Remix)", artist = "  alan walker ", createdAt = 300L),
            sampleTrack(id = "t3", title = "Other", artist = "Alan Walker", createdAt = 500L),
        ).associateBy { it.id }

        val getTracksByIdsCalls = mutableListOf<List<String>>()
        val getTrackByIdCalls = mutableListOf<String>()

        val dao = createFakeDao(
            onCandidatesPage = { _, _, _, afterId, _ ->
                if (afterId == null) {
                    tracks.values.map { TrackIdentityCandidate(it.id, it.title, it.artist) }
                } else {
                    emptyList()
                }
            },
            onGetTracksByIds = { ids ->
                getTracksByIdsCalls.add(ids)
                ids.mapNotNull { tracks[it] }
            },
            onGetTrackById = { id ->
                getTrackByIdCalls.add(id)
                tracks[id]
            },
        )

        val result = dao.downloadedByMetadataIdentity("Fade (Remix)", "Alan Walker")

        assertEquals(listOf("t2", "t1"), result.map { it.id })
        assertEquals(listOf(listOf("t1", "t2")), getTracksByIdsCalls)
        assertTrue("Expected no N+1 getTrackById calls", getTrackByIdCalls.isEmpty())
    }

    @Test
    fun downloadedByMetadataIdentitySkipsGetTracksByIdsWhenNoMatch() = runBlocking {
        val getTracksByIdsCalls = mutableListOf<List<String>>()
        val dao = createFakeDao(
            onCandidatesPage = { _, _, _, _, _ -> emptyList() },
            onGetTracksByIds = { ids ->
                getTracksByIdsCalls.add(ids)
                emptyList()
            },
        )

        val result = dao.downloadedByMetadataIdentity("Missing", "Artist")

        assertTrue(result.isEmpty())
        assertTrue(getTracksByIdsCalls.isEmpty())
    }

    @Test
    fun staleTrackIdBatchesSplitsLargeLists() {
        val ids = (1..1205).map { "id_$it" }
        val batches = staleTrackIdBatches(ids)
        assertEquals(3, batches.size)
        assertEquals(500, batches[0].size)
        assertEquals(500, batches[1].size)
        assertEquals(205, batches[2].size)
    }

    private fun createFakeDao(
        onCandidatesPage: (String, String, Boolean, String?, Int) -> List<TrackIdentityCandidate>,
        onGetTracksByIds: (List<String>) -> List<TrackEntity>,
        onGetTrackById: (String) -> TrackEntity? = { null },
    ): LibraryDao {
        return Proxy.newProxyInstance(
            LibraryDao::class.java.classLoader,
            arrayOf(LibraryDao::class.java),
        ) { proxy, method, args ->
            when (method.name) {
                "downloadedByMetadataIdentity" -> {
                    // Invoke the Kotlin DefaultImpls for the interface default method
                    val defaultImpls = Class.forName("${LibraryDao::class.java.name}\$DefaultImpls")
                    val implMethod = defaultImpls.getMethod(
                        "downloadedByMetadataIdentity",
                        LibraryDao::class.java,
                        String::class.java,
                        String::class.java,
                        kotlin.coroutines.Continuation::class.java,
                    )
                    implMethod.invoke(null, proxy, args[0], args[1], args[2])
                }
                "downloadedMetadataCandidatesPage" -> onCandidatesPage(
                    args[0] as String,
                    args[1] as String,
                    args[2] as Boolean,
                    args[3] as String?,
                    args[4] as Int,
                )
                "getTracksByIds" -> @Suppress("UNCHECKED_CAST") onGetTracksByIds(args[0] as List<String>)
                "getTrackById" -> onGetTrackById(args[0] as String)
                else -> error("Unexpected DAO call: ${method.name}")
            }
        } as LibraryDao
    }

    private fun sampleTrack(
        id: String,
        title: String,
        artist: String,
        createdAt: Long,
    ) = TrackEntity(
        id = id,
        soundcloudId = null,
        title = title,
        artist = artist,
        artworkUrl = null,
        localArtworkUri = null,
        fileUri = "content://media/external/audio/media/$id",
        displayName = "$id.mp3",
        relativePath = "Music/SaunDo/",
        bytes = 1024L,
        durationMs = 180_000L,
        sourceUrl = null,
        downloadState = "DOWNLOADED",
        origin = TrackOrigin.SOUNDO_DOWNLOAD,
        createdAt = createdAt,
        updatedAt = createdAt,
    )
}
