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
    fun acceptsHeartbeatAtExactFreshnessBoundary() {
        assertTrue(
            FocusServiceReadiness.isHeartbeatFresh(
                heartbeatElapsed = 10_000L,
                nowElapsed = 10_000L + FocusServiceReadiness.HEARTBEAT_MAX_AGE_MS
            )
        )
    }

    @Test
    fun rejectsNotificationListenerWithoutConnectionEvenWithFreshHeartbeat() {
        assertFalse(
            FocusServiceReadiness.isConnectionHeartbeatReady(
                connectionActive = false,
                heartbeatElapsed = 10_000L,
                nowElapsed = 11_000L
            )
        )
    }

    @Test
    fun acceptsConnectedNotificationListenerWithFreshHeartbeat() {
        assertTrue(
            FocusServiceReadiness.isConnectionHeartbeatReady(
                connectionActive = true,
                heartbeatElapsed = 10_000L,
                nowElapsed = 11_000L
            )
        )
    }

    @Test
    fun rejectsConnectedNotificationListenerWithStaleHeartbeat() {
        assertFalse(
            FocusServiceReadiness.isConnectionHeartbeatReady(
                connectionActive = true,
                heartbeatElapsed = 10_000L,
                nowElapsed = 16_001L
            )
        )
    }

    @Test
    fun rejectsFutureOrMissingHeartbeat() {
        assertFalse(FocusServiceReadiness.isHeartbeatFresh(10_001L, 10_000L))
        assertFalse(FocusServiceReadiness.isHeartbeatFresh(0L, 10_000L))
    }
}
