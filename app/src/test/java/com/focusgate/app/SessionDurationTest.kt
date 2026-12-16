package com.focusgate.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SessionDurationTest {
    @Test
    fun parsesSecondsMinutesAndHoursIntoSeconds() {
        assertEquals(45, SessionDuration.parse("45", "seconds"))
        assertEquals(1_500, SessionDuration.parse("25", "minutes"))
        assertEquals(7_200, SessionDuration.parse("2", "hours"))
    }

    @Test
    fun fractionalUnitsPreserveSecondPrecision() {
        assertEquals(45, SessionDuration.parse("0.75", "minutes"))
        assertEquals(45, SessionDuration.parse("0.0125", "hours"))
        assertEquals("0.75", SessionDuration.convertInput(45, "minutes"))
        assertEquals("0.0125", SessionDuration.convertInput(45, "hours"))
    }

    @Test
    fun rejectsInvalidAndOverTwelveHourValues() {
        assertNull(SessionDuration.parse("", "minutes"))
        assertNull(SessionDuration.parse("0", "seconds"))
        assertNull(SessionDuration.parse("-1", "minutes"))
        assertNull(SessionDuration.parse("13", "hours"))
        assertNull(SessionDuration.parse("43201", "seconds"))
    }

    @Test
    fun formatsShortAndLongCountdowns() {
        assertEquals("01:05", SessionDuration.formatCountdown(65_000L))
        assertEquals("01:02:03", SessionDuration.formatCountdown(3_723_000L))
    }
}
