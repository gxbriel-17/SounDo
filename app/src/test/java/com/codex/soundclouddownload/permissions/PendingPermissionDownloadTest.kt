package com.gxbriel.soundo.permissions

import androidx.lifecycle.SavedStateHandle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingPermissionDownloadTest {
    @Test
    fun grantedActionIsClaimedOnceAcrossRecreationAndKeepsStableId() {
        val savedState = SavedStateHandle()
        val firstProcess = PendingPermissionActionStateMachine(savedState, processToken = "process-a")
        val action = PendingPermissionDownloadAction.create(
            type = PermissionDownloadActionType.QUICK_TRACK,
            url = "https://rutube.ru/video/example",
            sourceId = "result-42",
        )

        assertTrue(firstProcess.enqueue(action))
        assertFalse(firstProcess.enqueue(action.copy(id = "other")))
        assertNull(firstProcess.claim(storageGranted = false))
        assertEquals(action, firstProcess.claim(storageGranted = true))
        assertNull(firstProcess.claim(storageGranted = true))

        val restoredHandle = SavedStateHandle(savedState.keys().associateWith { key -> savedState.get<Any?>(key) })
        val restoredInSameProcess = PendingPermissionActionStateMachine(restoredHandle, processToken = "process-a")
        assertNull(restoredInSameProcess.claim(storageGranted = true))

        val restoredAfterProcessDeath = PendingPermissionActionStateMachine(restoredHandle, processToken = "process-b")
        assertEquals(action, restoredAfterProcessDeath.claim(storageGranted = true))
        assertNull(restoredAfterProcessDeath.claim(storageGranted = true))
        assertFalse(restoredAfterProcessDeath.finish("other"))
        assertTrue(restoredAfterProcessDeath.finish(action.id))
        assertNull(restoredAfterProcessDeath.current())
    }

    @Test
    fun explicitCancellationDoesNotResumeAfterRecreation() {
        val savedState = SavedStateHandle()
        val machine = PendingPermissionActionStateMachine(savedState, processToken = "process-a")
        val action = PendingPermissionDownloadAction.create(
            type = PermissionDownloadActionType.PLAYLIST,
            url = "https://soundcloud.com/user/sets/list",
        )

        assertTrue(machine.enqueue(action))
        machine.cancel()

        val restored = PendingPermissionActionStateMachine(
            SavedStateHandle(savedState.keys().associateWith { key -> savedState.get<Any?>(key) }),
            processToken = "process-b",
        )
        assertNull(restored.current())
        assertNull(restored.claim(storageGranted = true))
    }
    @Test fun selectedSearchSourceSurvivesPermissionRecreation() {
        val state = SavedStateHandle()
        val machine = PendingPermissionActionStateMachine(state, "first")
        val row = com.gxbriel.soundo.backend.TrackSearchResult(
            "mz_1", com.gxbriel.soundo.backend.SearchSource.MUZOFOND, "Song", "Artist",
            200_000L, null, "https://cdn.example/audio", downloadUrl = "https://cdn.example/audio")
        val action = PendingPermissionDownloadAction.create(PermissionDownloadActionType.QUICK_TRACK,
            row.canonicalUrl, row.id, searchResult = row)
        assertTrue(machine.enqueue(action))
        val restored = PendingPermissionActionStateMachine(state, "second").claim(true)!!
        assertEquals(row.source, restored.searchResult?.source)
        assertEquals(row.downloadUrl, restored.searchResult?.downloadUrl)
        assertEquals(row.canonicalUrl, restored.searchResult?.canonicalUrl)
    }
}
