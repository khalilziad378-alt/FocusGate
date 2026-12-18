package com.focusgate.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FocusServiceReadinessTest {
    @Test
    fun acceptsRecentHeartbeatFromCurrentBoot() {
        assertTrue(FocusServiceReadiness.isHeartbeatFresh(10_000L, 15_000L))
    }

    @Test
    fun rejectsHeartbeatOlderThanTimeout() {
        assertFalse(FocusServiceReadiness.isHeartbeatFresh(10_000L, 16_001L))
    }

    @Test
    fun rejectsHeartbeatFromPreviousBoot() {
        assertFalse(FocusServiceReadiness.isHeartbeatFresh(10_000L, 10_500L))
    }

    @Test
    fun rejectsFutureOrMissingHeartbeat() {
        assertFalse(FocusServiceReadiness.isHeartbeatFresh(10_001L, 10_000L))
        assertFalse(FocusServiceReadiness.isHeartbeatFresh(0L, 10_000L))
    }
}
