package com.focusgate.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionClockTest {
    @Test
    fun unknownCurrentBootDoesNotFallBackWhenSavedBootWasKnown() {
        assertFalse(SessionClockMath.shouldUseWallClockFallback(900_000L, 5))
        assertEquals(0L, SessionClockMath.remainingMillis(900_000L, 10_000L, 5, -1))
    }

    @Test
    fun legacySessionOrUnavailableBootAtCreationCanUseWallClockFallback() {
        assertTrue(SessionClockMath.shouldUseWallClockFallback(0L, -1))
        assertTrue(SessionClockMath.shouldUseWallClockFallback(900_000L, -1))
    }

    @Test
    fun missingMonotonicDeadlineWithKnownBootFailsClosed() {
        assertFalse(SessionClockMath.shouldUseWallClockFallback(0L, 5))
    }

    @Test
    fun wallClockMirrorSkipsSubSecondJitter() {
        assertFalse(SessionClockMath.shouldUpdateWallClockMirror(100_000L, 100_999L))
        assertFalse(SessionClockMath.shouldUpdateWallClockMirror(100_000L, 99_001L))
    }

    @Test
    fun wallClockMirrorUpdatesAfterMeaningfulDrift() {
        assertTrue(SessionClockMath.shouldUpdateWallClockMirror(100_000L, 101_000L))
        assertTrue(SessionClockMath.shouldUpdateWallClockMirror(100_000L, 99_000L))
    }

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
    fun sameBootElapsedDeadlineIsRecognizedAsExpired() {
        assertTrue(
            SessionClockMath.isDeadlineExpired(
                wallClockEndAt = 2_000L,
                deadlineElapsed = 1_000L,
                nowElapsed = 1_000L,
                nowWallClock = 1_500L,
                savedBootCount = 4,
                currentBootCount = 4
            )
        )
    }

    @Test
    fun missingMonotonicDeadlineIsNotMistakenForSuccessfulExpiry() {
        assertFalse(
            SessionClockMath.isDeadlineExpired(
                wallClockEndAt = 1L,
                deadlineElapsed = 0L,
                nowElapsed = 10_000L,
                nowWallClock = 20_000L,
                savedBootCount = 4,
                currentBootCount = 4
            )
        )
    }

    @Test
    fun rebootedOrUnknownCurrentBootIsNotMistakenForSuccessfulExpiry() {
        assertFalse(SessionClockMath.isDeadlineExpired(1L, 1_000L, 2_000L, 3_000L, 4, 5))
        assertFalse(SessionClockMath.isDeadlineExpired(1L, 1_000L, 2_000L, 3_000L, 4, -1))
    }

    @Test
    fun legacyDeadlineUsesWallClockToDetermineExpiry() {
        assertTrue(SessionClockMath.isDeadlineExpired(2_000L, 5_000L, 1_000L, 2_000L, -1, -1))
        assertFalse(SessionClockMath.isDeadlineExpired(2_000L, 5_000L, 1_000L, 1_999L, -1, -1))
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

    @Test
    fun clearedSessionIsNeverMirroredBackToWallClock() {
        assertFalse(
            SessionClockMath.shouldMirrorWallClock(
                savedEndAt = 0L,
                deadlineElapsed = 900_000L,
                savedBootCount = 5,
                currentBootCount = 5
            )
        )
    }

    @Test
    fun liveSessionInSameBootIsMirrored() {
        assertTrue(
            SessionClockMath.shouldMirrorWallClock(
                savedEndAt = 1_800_000_000_000L,
                deadlineElapsed = 900_000L,
                savedBootCount = 5,
                currentBootCount = 5
            )
        )
    }

    @Test
    fun rebootedOrLegacySessionIsNotMirrored() {
        assertFalse(SessionClockMath.shouldMirrorWallClock(1_800_000_000_000L, 900_000L, 5, 6))
        assertFalse(SessionClockMath.shouldMirrorWallClock(1_800_000_000_000L, 0L, 5, 5))
        assertFalse(SessionClockMath.shouldMirrorWallClock(1_800_000_000_000L, 900_000L, -1, -1))
    }

    @Test
    fun deadlineReachedExactlyNowHasNoTimeLeft() {
        assertEquals(0L, SessionClockMath.remainingMillis(60_000L, 60_000L, 3, 3))
    }

    @Test
    fun missingDeadlineMeansNoSession() {
        assertEquals(0L, SessionClockMath.remainingMillis(0L, 1_000L, 3, 3))
    }

    @Test
    fun newSessionDeadlineIsIndependentOfAnOlderOne() {
        val oldDeadline = 10_000L
        val newDeadline = 1_500_000L
        val now = 20_000L
        assertEquals(0L, SessionClockMath.remainingMillis(oldDeadline, now, 3, 3))
        assertEquals(1_480_000L, SessionClockMath.remainingMillis(newDeadline, now, 3, 3))
    }

    @Test
    fun appendingPhaseDurationKeepsTheOriginalDeadlineAcrossDeepSleep() {
        val originalElapsedDeadline = 25L * 60_000L
        val nowElapsed = 35L * 60_000L
        val nowWall = 1_800_000_000_000L
        val result = SessionClockMath.appendPhaseDuration(
            wallClockEndAt = nowWall - 10L * 60_000L,
            elapsedRealtimeEndAt = originalElapsedDeadline,
            durationMillis = 5L * 60_000L,
            nowElapsedRealtime = nowElapsed,
            nowWallClock = nowWall,
            savedBootCount = 8,
            currentBootCount = 8
        )

        assertEquals(30L * 60_000L, result?.elapsedRealtimeEndAt)
        assertEquals(nowWall - 5L * 60_000L, result?.wallClockEndAt)
    }

    @Test
    fun repeatedPhaseAdvancesRemainAnchoredToThePreviousPhaseBoundary() {
        val first = SessionClockMath.appendPhaseDuration(
            wallClockEndAt = 1_800_000_000_000L,
            elapsedRealtimeEndAt = 25L * 60_000L,
            durationMillis = 5L * 60_000L,
            nowElapsedRealtime = 35L * 60_000L,
            nowWallClock = 1_800_000_000_000L,
            savedBootCount = 2,
            currentBootCount = 2
        )!!

        val second = SessionClockMath.appendPhaseDuration(
            wallClockEndAt = first.wallClockEndAt,
            elapsedRealtimeEndAt = first.elapsedRealtimeEndAt,
            durationMillis = 25L * 60_000L,
            nowElapsedRealtime = 35L * 60_000L,
            nowWallClock = 1_800_000_000_000L,
            savedBootCount = 2,
            currentBootCount = 2
        )

        assertEquals(55L * 60_000L, second?.elapsedRealtimeEndAt)
        assertEquals(20L * 60_000L, second!!.elapsedRealtimeEndAt - 35L * 60_000L)
    }

    @Test
    fun phaseDeadlineCannotBeExtendedAcrossAnUnverifiedBoot() {
        assertEquals(
            null,
            SessionClockMath.appendPhaseDuration(
                wallClockEndAt = 1_800_000_000_000L,
                elapsedRealtimeEndAt = 25L * 60_000L,
                durationMillis = 5L * 60_000L,
                nowElapsedRealtime = 35L * 60_000L,
                nowWallClock = 1_800_000_000_000L,
                savedBootCount = 2,
                currentBootCount = -1
            )
        )
    }

    @Test
    fun legacyPhaseDeadlineUsesItsSavedWallBoundary() {
        val savedWallDeadline = 1_800_000_000_000L + 25L * 60_000L
        val result = SessionClockMath.appendPhaseDuration(
            wallClockEndAt = savedWallDeadline,
            elapsedRealtimeEndAt = 0L,
            durationMillis = 5L * 60_000L,
            nowElapsedRealtime = 90L * 60_000L,
            nowWallClock = savedWallDeadline + 10L * 60_000L,
            savedBootCount = -1,
            currentBootCount = 8
        )

        assertEquals(savedWallDeadline + 5L * 60_000L, result?.wallClockEndAt)
        assertEquals(0L, result?.elapsedRealtimeEndAt)
    }

}
