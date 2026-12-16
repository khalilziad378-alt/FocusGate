package com.focusgate.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StrictExitPolicyTest {
    @Test
    fun normalExitRemainsLockedUntilThirtySecondsHavePassed() {
        val requestedAt = 1_000L
        assertFalse(StrictExitPolicy.canEndNormally(requestedAt, requestedAt + 29_999L))
        assertTrue(StrictExitPolicy.canEndNormally(requestedAt, requestedAt + 30_000L))
    }

    @Test
    fun everyNewExitRequestStartsANewCooldown() {
        val firstRequest = 1_000L
        val secondRequest = 90_000L
        assertTrue(StrictExitPolicy.canEndNormally(firstRequest, secondRequest))
        assertEquals(secondRequest + 30_000L, StrictExitPolicy.unlockAt(secondRequest))
        assertFalse(StrictExitPolicy.canEndNormally(secondRequest, secondRequest))
    }
}
