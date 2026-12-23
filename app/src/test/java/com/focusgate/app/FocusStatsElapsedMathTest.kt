package com.focusgate.app

import org.junit.Assert.assertEquals
import org.junit.Test

class FocusStatsElapsedMathTest {
    @Test
    fun sameBootDurationIgnoresWallClockMovingBackward() {
        assertEquals(
            60_000L,
            FocusStatsElapsedMath.elapsedMillis(
                startedAtWallMillis = 1_700_000_000_000L,
                finishedAtWallMillis = 1_600_000_000_000L,
                startedAtElapsedMillis = 10_000L,
                finishedAtElapsedMillis = 70_000L,
                savedBootCount = 12,
                currentBootCount = 12,
                plannedMaximumMillis = 300_000L
            )
        )
    }

    @Test
    fun sameBootDurationIgnoresWallClockMovingForward() {
        assertEquals(
            60_000L,
            FocusStatsElapsedMath.elapsedMillis(
                startedAtWallMillis = 1_700_000_000_000L,
                finishedAtWallMillis = 1_900_000_000_000L,
                startedAtElapsedMillis = 10_000L,
                finishedAtElapsedMillis = 70_000L,
                savedBootCount = 12,
                currentBootCount = 12,
                plannedMaximumMillis = 300_000L
            )
        )
    }

    @Test
    fun sameBootDurationIsCappedAtThePlannedTotalPomodoroDuration() {
        assertEquals(
            90 * 60_000L,
            FocusStatsElapsedMath.elapsedMillis(
                startedAtWallMillis = 1_700_000_000_000L,
                finishedAtWallMillis = 1_700_010_000_000L,
                startedAtElapsedMillis = 10_000L,
                finishedAtElapsedMillis = 10_000L + 3 * 60 * 60_000L,
                savedBootCount = 12,
                currentBootCount = 12,
                plannedMaximumMillis = 90 * 60_000L
            )
        )
    }

    @Test
    fun rebootUsesBoundedWallClockFallback() {
        assertEquals(
            10 * 60_000L,
            FocusStatsElapsedMath.elapsedMillis(
                startedAtWallMillis = 1_700_000_000_000L,
                finishedAtWallMillis = 1_700_000_600_000L,
                startedAtElapsedMillis = 8_000_000L,
                finishedAtElapsedMillis = 12_000L,
                savedBootCount = 12,
                currentBootCount = 13,
                plannedMaximumMillis = 25 * 60_000L
            )
        )
    }

    @Test
    fun rebootFallbackCannotExceedThePlannedTotalDuration() {
        assertEquals(
            25 * 60_000L,
            FocusStatsElapsedMath.elapsedMillis(
                startedAtWallMillis = 1_700_000_000_000L,
                finishedAtWallMillis = 1_700_004_000_000L,
                startedAtElapsedMillis = 8_000_000L,
                finishedAtElapsedMillis = 12_000L,
                savedBootCount = 12,
                currentBootCount = 13,
                plannedMaximumMillis = 25 * 60_000L
            )
        )
    }

    @Test
    fun temporarilyUnavailableCurrentBootFailsClosedWhenStartBootWasKnown() {
        assertEquals(
            0L,
            FocusStatsElapsedMath.elapsedMillis(
                startedAtWallMillis = 1_700_000_000_000L,
                finishedAtWallMillis = 1_900_000_000_000L,
                startedAtElapsedMillis = 10_000L,
                finishedAtElapsedMillis = 70_000L,
                savedBootCount = 12,
                currentBootCount = -1,
                plannedMaximumMillis = 300_000L
            )
        )
    }

    @Test
    fun unavailableBootCountUsesBoundedWallClockFallback() {
        assertEquals(
            45_000L,
            FocusStatsElapsedMath.elapsedMillis(
                startedAtWallMillis = 1_700_000_000_000L,
                finishedAtWallMillis = 1_700_000_045_000L,
                startedAtElapsedMillis = 10_000L,
                finishedAtElapsedMillis = 70_000L,
                savedBootCount = -1,
                currentBootCount = -1,
                plannedMaximumMillis = 60_000L
            )
        )
    }

    @Test
    fun invalidSameBootElapsedMetadataFailsClosed() {
        assertEquals(
            0L,
            FocusStatsElapsedMath.elapsedMillis(
                startedAtWallMillis = 1_700_000_000_000L,
                finishedAtWallMillis = 1_700_000_300_000L,
                startedAtElapsedMillis = 70_000L,
                finishedAtElapsedMillis = 10_000L,
                savedBootCount = 12,
                currentBootCount = 12,
                plannedMaximumMillis = 300_000L
            )
        )
    }

    @Test
    fun legacySessionWithoutMonotonicMetadataUsesBoundedWallTime() {
        assertEquals(
            30 * 60_000L,
            FocusStatsElapsedMath.elapsedMillis(
                startedAtWallMillis = 1_700_000_000_000L,
                finishedAtWallMillis = 1_700_003_600_000L,
                startedAtElapsedMillis = 0L,
                finishedAtElapsedMillis = 80_000L,
                savedBootCount = -1,
                currentBootCount = 12,
                plannedMaximumMillis = 30 * 60_000L
            )
        )
    }
}
