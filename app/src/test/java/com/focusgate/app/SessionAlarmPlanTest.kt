package com.focusgate.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionAlarmPlanTest {
    @Test
    fun longPhaseSchedulesWarningBeforePhaseEnd() {
        val remaining = 1_500_000L
        assertEquals(1_440_250L, SessionAlarmPlan.warningDelayMillis(remaining))
        assertEquals(1_500_250L, SessionAlarmPlan.endDelayMillis(remaining))
    }

    @Test
    fun finalMinuteSkipsWarningAndSchedulesOnlyTheEndSignal() {
        assertNull(SessionAlarmPlan.warningDelayMillis(60_000L))
        assertNull(SessionAlarmPlan.warningDelayMillis(5_000L))
        assertEquals(250L, SessionAlarmPlan.endDelayMillis(-10L))
    }

    @Test
    fun activeSessionAlarmRefreshUsesCurrentMonotonicRemainingTime() {
        assertEquals(42_000L, SessionAlarmPlan.refreshRemainingMillis(true, 42_000L))
    }

    @Test
    fun expiredButPersistedSessionGetsImmediateAlarmForServiceCleanup() {
        assertEquals(0L, SessionAlarmPlan.refreshRemainingMillis(true, -10L))
    }

    @Test
    fun noPersistedSessionDoesNotArmAnAlarm() {
        assertNull(SessionAlarmPlan.refreshRemainingMillis(false, 42_000L))
    }

    @Test
    fun samePhaseDeadlineIsNotRearmedByRoutineTicks() {
        assertTrue(SessionAlarmPlan.needsRearm(-1L, 90_000L))
        assertFalse(SessionAlarmPlan.needsRearm(90_000L, 90_005L))
        assertTrue(SessionAlarmPlan.needsRearm(90_000L, 390_000L))
    }
}
