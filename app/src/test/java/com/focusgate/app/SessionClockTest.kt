package com.focusgate.app

import org.junit.Assert.assertEquals
import org.junit.Test

class SessionClockTest {
    @Test
    fun remainingTimeUsesElapsedClockInsteadOfWallClock() {
        assertEquals(
            45_000L,
            SessionClockMath.remainingMillis(
                deadlineElapsed = 90_000L,
                nowElapsed = 45_000L,
                savedBootCount = 12,
                currentBootCount = 12
            )
        )
    }

    @Test
    fun expiredDeadlineNeverReturnsNegativeTime() {
        assertEquals(
            0L,
            SessionClockMath.remainingMillis(
                deadlineElapsed = 20_000L,
                nowElapsed = 21_000L,
                savedBootCount = 4,
                currentBootCount = 4
            )
        )
    }

    @Test
    fun rebootInvalidatesPersistedMonotonicDeadline() {
        assertEquals(
            0L,
            SessionClockMath.remainingMillis(
                deadlineElapsed = 900_000L,
                nowElapsed = 10_000L,
                savedBootCount = 7,
                currentBootCount = 8
            )
        )
    }

    @Test
    fun missingDeadlineIsInactive() {
        assertEquals(
            0L,
            SessionClockMath.remainingMillis(
                deadlineElapsed = 0L,
                nowElapsed = 0L,
                savedBootCount = 1,
                currentBootCount = 1
            )
        )
    }
}
