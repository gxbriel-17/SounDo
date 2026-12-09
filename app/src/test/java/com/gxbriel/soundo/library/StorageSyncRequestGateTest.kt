package com.gxbriel.soundo.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StorageSyncRequestGateTest {
    @Test
    fun requestArrivingDuringScanIsConsumedByTheSameWorkerBeforeRelease() {
        val gate = StorageSyncRequestGate()
        val worker = requireNotNull(gate.request(force = false))
        assertEquals(StorageSyncRequestGate.Pass(force = false, bypassCooldown = false), gate.nextPass(worker))

        assertNull(gate.request(force = true))
        assertEquals(StorageSyncRequestGate.Pass(force = true, bypassCooldown = true), gate.nextPass(worker))
        assertNull(gate.nextPass(worker))

        val nextWorker = requireNotNull(gate.request(force = false))
        assertNotEquals(worker, nextWorker)
    }

    @Test
    fun cancelledWorkerTransfersPendingRequestAndStaleWorkerCannotReleaseNewOwner() {
        val gate = StorageSyncRequestGate()
        val worker = requireNotNull(gate.request(force = false))
        assertEquals(StorageSyncRequestGate.Pass(force = false, bypassCooldown = false), gate.nextPass(worker))
        assertNull(gate.request(force = true))

        val replacement = requireNotNull(gate.recoverCancelledWorker(worker))
        assertNotEquals(worker, replacement)
        assertNull(gate.nextPass(worker))
        assertEquals(StorageSyncRequestGate.Pass(force = true, bypassCooldown = true), gate.nextPass(replacement))
        assertNull(gate.nextPass(replacement))
    }

    @Test
    fun unstableGenerationSchedulesForcedPassWithoutDroppingConcurrentRequests() {
        val gate = StorageSyncRequestGate()
        val worker = requireNotNull(gate.request(force = false))
        assertEquals(StorageSyncRequestGate.Pass(force = false, bypassCooldown = false), gate.nextPass(worker))
        assertNull(gate.request(force = false))

        assertEquals(
            StorageSyncRequestGate.Pass(force = true, bypassCooldown = true),
            gate.nextPass(worker, retryUnstableScan = true),
        )
        assertNull(gate.nextPass(worker))
    }
}
