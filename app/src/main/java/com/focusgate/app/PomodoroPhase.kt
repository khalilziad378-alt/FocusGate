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
