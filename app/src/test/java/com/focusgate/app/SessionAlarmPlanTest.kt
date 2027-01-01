package com.focusgate.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionAlarmPlanTest {
    @Test
    fun longPhaseGetsWarningAndEndAlarms() {
        assertEquals(1_440_250L, SessionAlarmPlan.warningDelayMillis(1_500_000L))
        assertEquals(1_500_250L, SessionAlarmPlan.endDelayMillis(1_500_000L))
    }

    @Test
    fun lastMinuteNeedsOnlyTheEndAlarm() {
        assertNull(SessionAlarmPlan.warningDelayMillis(60_000L))
        assertNull(SessionAlarmPlan.warningDelayMillis(5_000L))
        assertEquals(250L, SessionAlarmPlan.endDelayMillis(-10L))
    }

    @Test
    fun sameDeadlineIsNotArmedAgain() {
        assertTrue(SessionAlarmPlan.needsRearm(-1L, 90_000L))
        assertFalse(SessionAlarmPlan.needsRearm(90_000L, 90_005L))
        assertTrue(SessionAlarmPlan.needsRearm(90_000L, 390_000L))
    }
}
