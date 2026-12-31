package com.focusgate.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PomodoroPhaseTest {
    @Test
    fun focusAndRestAdvanceAcrossRoundsInOrder() {
        val firstRest = PomodoroPhaseLogic.next(
            currentRound = 1,
            isBreak = false,
            totalRounds = 3,
            focusMinutes = 40,
            breakMinutes = 8
        )
        assertEquals(PomodoroPhase(1, true, 8), firstRest)

        val secondFocus = PomodoroPhaseLogic.next(
            currentRound = firstRest!!.round,
            isBreak = firstRest.isBreak,
            totalRounds = 3,
            focusMinutes = 40,
            breakMinutes = 8
        )
        assertEquals(PomodoroPhase(2, false, 40), secondFocus)

        val secondRest = PomodoroPhaseLogic.next(
            currentRound = secondFocus!!.round,
            isBreak = secondFocus.isBreak,
            totalRounds = 3,
            focusMinutes = 40,
            breakMinutes = 8
        )
        assertEquals(PomodoroPhase(2, true, 8), secondRest)

        val thirdFocus = PomodoroPhaseLogic.next(
            currentRound = secondRest!!.round,
            isBreak = secondRest.isBreak,
            totalRounds = 3,
            focusMinutes = 40,
            breakMinutes = 8
        )
        assertEquals(PomodoroPhase(3, false, 40), thirdFocus)

        val thirdFocusEnd = PomodoroPhaseLogic.next(
            currentRound = thirdFocus!!.round,
            isBreak = thirdFocus.isBreak,
            totalRounds = 3,
            focusMinutes = 40,
            breakMinutes = 8
        )
        assertNull("The final focus round must finish without another break", thirdFocusEnd)
    }

    @Test
    fun oneRoundSessionEndsAfterItsFirstFocusPhase() {
        assertNull(
            PomodoroPhaseLogic.next(
                currentRound = 1,
                isBreak = false,
                totalRounds = 1,
                focusMinutes = 25,
                breakMinutes = 5
            )
        )
    }

    @Test
    fun invalidStoredValuesAreSafelyClamped() {
        assertEquals(
            PomodoroPhase(1, true, 60),
            PomodoroPhaseLogic.next(
                currentRound = 0,
                isBreak = false,
                totalRounds = 4,
                focusMinutes = 0,
                breakMinutes = 90
            )
        )
    }


    @Test
    fun anExpiredIntermediateFocusPhaseDoesNotCompleteTheWholeSession() {
        assertFalse(PomodoroSessionCompletionPolicy.isCompleted(
            deadlineExpired = true, pomodoroEnabled = true, currentRound = 1,
            isBreak = false, totalRounds = 3, focusMinutes = 25, breakMinutes = 5
        ))
    }

    @Test
    fun anExpiredBreakDoesNotCompleteTheWholeSession() {
        assertFalse(PomodoroSessionCompletionPolicy.isCompleted(
            deadlineExpired = true, pomodoroEnabled = true, currentRound = 2,
            isBreak = true, totalRounds = 3, focusMinutes = 25, breakMinutes = 5
        ))
    }

    @Test
    fun onlyTheExpiredFinalFocusPhaseCompletesPomodoro() {
        assertTrue(PomodoroSessionCompletionPolicy.isCompleted(
            deadlineExpired = true, pomodoroEnabled = true, currentRound = 3,
            isBreak = false, totalRounds = 3, focusMinutes = 25, breakMinutes = 5
        ))
    }

    @Test
    fun oneRoundPomodoroCompletesAfterItsOnlyFocusPhase() {
        assertTrue(PomodoroSessionCompletionPolicy.isCompleted(
            deadlineExpired = true, pomodoroEnabled = true, currentRound = 1,
            isBreak = false, totalRounds = 1, focusMinutes = 25, breakMinutes = 5
        ))
    }

    @Test
    fun manualStopBeforeDeadlineIsNeverACompletedSession() {
        assertFalse(PomodoroSessionCompletionPolicy.isCompleted(
            deadlineExpired = false, pomodoroEnabled = false, currentRound = 1,
            isBreak = false, totalRounds = 1, focusMinutes = 25, breakMinutes = 5
        ))
    }

    @Test
    fun ordinarySessionCompletesWhenItsDeadlineExpires() {
        assertTrue(PomodoroSessionCompletionPolicy.isCompleted(
            deadlineExpired = true, pomodoroEnabled = false, currentRound = 1,
            isBreak = false, totalRounds = 1, focusMinutes = 25, breakMinutes = 5
        ))
    }


    @Test
    fun anExpiredFinalRoundBreakDoesNotCompletePomodoro() {
        assertFalse(PomodoroSessionCompletionPolicy.isCompleted(
            deadlineExpired = true, pomodoroEnabled = true, currentRound = 3,
            isBreak = true, totalRounds = 3, focusMinutes = 25, breakMinutes = 5
        ))
    }


    @Test
    fun anExpiredRoundBeyondTheConfiguredCountDoesNotCompletePomodoro() {
        assertFalse(PomodoroSessionCompletionPolicy.isCompleted(
            deadlineExpired = true, pomodoroEnabled = true, currentRound = 99,
            isBreak = false, totalRounds = 3, focusMinutes = 25, breakMinutes = 5
        ))
    }

    @Test
    fun anExpiredRoundBelowTheConfiguredFinalRoundDoesNotCompletePomodoro() {
        assertFalse(PomodoroSessionCompletionPolicy.isCompleted(
            deadlineExpired = true, pomodoroEnabled = true, currentRound = 2,
            isBreak = false, totalRounds = 3, focusMinutes = 25, breakMinutes = 5
        ))
    }


    @Test
    fun anExpiredPomodoroWithInvalidRoundCountDoesNotCompleteSession() {
        assertFalse(PomodoroSessionCompletionPolicy.isCompleted(
            deadlineExpired = true, pomodoroEnabled = true, currentRound = 1,
            isBreak = false, totalRounds = 0, focusMinutes = 25, breakMinutes = 5
        ))
    }


    @Test
    fun deepSleepCatchUpSkipsAllElapsedPhasesWithoutRestartingAtWakeTime() {
        var round = 1
        var isBreak = false
        var deadlineElapsed = 25L * 60_000L
        val nowElapsed = 35L * 60_000L
        var transitions = 0

        while (deadlineElapsed <= nowElapsed && transitions < 24) {
            val next = PomodoroPhaseLogic.next(
                currentRound = round,
                isBreak = isBreak,
                totalRounds = 4,
                focusMinutes = 25,
                breakMinutes = 5
            ) ?: break

            round = next.round
            isBreak = next.isBreak
            deadlineElapsed += next.durationMinutes * 60_000L
            transitions++
        }

        assertEquals(2, round)
        assertFalse(isBreak)
        assertEquals(55L * 60_000L, deadlineElapsed)
        assertEquals(2, transitions)
        assertEquals(20L * 60_000L, deadlineElapsed - nowElapsed)
    }

}
