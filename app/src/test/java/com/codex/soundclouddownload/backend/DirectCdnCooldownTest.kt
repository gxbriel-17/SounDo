package com.gxbriel.soundo.backend

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DirectCdnCooldownTest {
    @Test fun backoffIsBoundedAndSuccessResetsIt() {
        var now = 0L
        val cooldown = DirectCdnCooldown { now }
        cooldown.failed("cdn")
        assertFalse(cooldown.available("cdn"))
        assertTrue(cooldown.available("other"))
        now = 30_000
        assertTrue(cooldown.available("cdn"))
        cooldown.failed("cdn")
        now = 89_999
        assertFalse(cooldown.available("cdn"))
        now = 90_000
        assertTrue(cooldown.available("cdn"))
        cooldown.failed("cdn")
        now = 210_000
        assertTrue(cooldown.available("cdn"))
        cooldown.failed("cdn")
        now = 330_000
        assertTrue(cooldown.available("cdn"))
        cooldown.succeeded("cdn")
        cooldown.failed("cdn")
        now = 360_000
        assertTrue(cooldown.available("cdn"))
        cooldown.failed("cdn")
        cooldown.networkChanged("wifi")
        assertTrue(cooldown.available("cdn"))
    }
}
