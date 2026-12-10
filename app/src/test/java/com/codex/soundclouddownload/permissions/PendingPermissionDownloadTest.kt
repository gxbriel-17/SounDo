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
}
