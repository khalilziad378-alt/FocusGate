package com.focusgate.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FocusServiceReadinessTest {
    @Test
    fun acceptsRecentHeartbeatFromCurrentBoot() {
        assertTrue(FocusServiceReadiness.isHeartbeatFresh(10_000L, 42, 15_000L, 42))
    }

    @Test
    fun rejectsHeartbeatOlderThanTimeout() {
        assertFalse(FocusServiceReadiness.isHeartbeatFresh(10_000L, 42, 16_001L, 42))
    }

    @Test
    fun rejectsHeartbeatFromPreviousBoot() {
        assertFalse(FocusServiceReadiness.isHeartbeatFresh(10_000L, 41, 10_500L, 42))
    }

    @Test
    fun rejectsFutureOrMissingHeartbeat() {
        assertFalse(FocusServiceReadiness.isHeartbeatFresh(10_001L, 42, 10_000L, 42))
        assertFalse(FocusServiceReadiness.isHeartbeatFresh(0L, 42, 10_000L, 42))
    }
}
