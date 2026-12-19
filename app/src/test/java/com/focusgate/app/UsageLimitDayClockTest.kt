package com.focusgate.app

import org.junit.Assert.assertEquals
import org.junit.Test

class UsageLimitDayClockTest {
    @Test
    fun trustedTimeAdvancesOnlyWithElapsedTime() {
        assertEquals(
            1_700_000_060_000L,
            UsageLimitDayClock.trustedNowFromElapsed(
                anchorWallMillis = 1_700_000_000_000L,
                anchorElapsedMillis = 10_000L,
                nowElapsedMillis = 70_000L
            )
        )
    }

    @Test
    fun elapsedTimeNeverMovesTrustedTimeBackwards() {
        assertEquals(
            1_700_000_000_000L,
            UsageLimitDayClock.trustedNowFromElapsed(
                anchorWallMillis = 1_700_000_000_000L,
                anchorElapsedMillis = 70_000L,
                nowElapsedMillis = 10_000L
            )
        )
    }
}
