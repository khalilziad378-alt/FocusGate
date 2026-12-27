package com.focusgate.app

/**
 * Pure Pomodoro phase transition logic.
 * A null result means the final focus phase has completed.
 */
internal data class PomodoroPhase(
    val round: Int,
    val isBreak: Boolean,
    val durationMinutes: Int
)

internal object PomodoroPhaseLogic {
    fun next(
        currentRound: Int,
        isBreak: Boolean,
        totalRounds: Int,
        focusMinutes: Int,
        breakMinutes: Int
    ): PomodoroPhase? {
        val rounds = totalRounds.coerceIn(1, 12)
        val round = currentRound.coerceIn(1, rounds)
        val focus = focusMinutes.coerceIn(1, 180)
        val rest = breakMinutes.coerceIn(1, 60)

        // Never insert a rest after the final focus phase.
        if (!isBreak && round >= rounds) return null

        // A rest is followed by the next focus round.
        if (isBreak) {
            if (round >= rounds) return null
            return PomodoroPhase(
                round = round + 1,
                isBreak = false,
                durationMinutes = focus
            )
        }

        // Every non-final focus phase is followed by a rest in the same round.
        return PomodoroPhase(
            round = round,
            isBreak = true,
            durationMinutes = rest
        )
    }
}

/**
 * A phase deadline is not necessarily the end of the whole Pomodoro session.
 * Only the final focus phase completes the session; an expired intermediate
 * focus/rest phase must remain an interrupted session if the user stops there.
 */
internal object PomodoroSessionCompletionPolicy {
    fun isCompleted(
        deadlineExpired: Boolean,
        pomodoroEnabled: Boolean,
        currentRound: Int,
        isBreak: Boolean,
        totalRounds: Int,
        focusMinutes: Int,
        breakMinutes: Int
    ): Boolean {
        if (!deadlineExpired) return false
        if (!pomodoroEnabled) return true
        // Completion is valid only for the exact final focus round.
        // Do not let PomodoroPhaseLogic's input clamping turn corrupt persisted
        // round values into a completed session.
        if (totalRounds !in 1..12) return false
        val rounds = totalRounds
        if (isBreak || currentRound != rounds) return false
        return PomodoroPhaseLogic.next(
            currentRound = currentRound,
            isBreak = false,
            totalRounds = rounds,
            focusMinutes = focusMinutes,
            breakMinutes = breakMinutes
        ) == null
    }
}
