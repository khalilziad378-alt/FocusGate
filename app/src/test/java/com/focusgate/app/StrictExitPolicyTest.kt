package com.focusgate.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StrictExitPolicyTest {
    @Test
    fun ordinaryExitIsDeniedBeforeTheConfiguredSessionEnd() {
        val sessionEndAt = 120_000L
        assertFalse(StrictExitPolicy.canEndNormally(sessionEndAt, 1_000L))
        assertFalse(StrictExitPolicy.canEndNormally(sessionEndAt, 119_999L))
    }

    @Test
    fun ordinaryExitBecomesAvailableOnlyWhenTheTimerEnds() {
        val sessionEndAt = 120_000L
        assertTrue(StrictExitPolicy.canEndNormally(sessionEndAt, sessionEndAt))
        assertTrue(StrictExitPolicy.canEndNormally(sessionEndAt, 150_000L))
    }

    @Test
    fun missingOrInvalidSessionDeadlineNeverUnlocksOrdinaryExit() {
        assertFalse(StrictExitPolicy.canEndNormally(0L, 50_000L))
        assertFalse(StrictExitPolicy.canEndNormally(-1L, 50_000L))
    }
}
