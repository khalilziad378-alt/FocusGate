package com.focusgate.app

/**
 * Computes recorded session duration without trusting the mutable wall clock
 * during a boot. After reboot (or when BOOT_COUNT was unavailable), wall time
 * is the only persisted cross-boot estimate, so that fallback is bounded by
 * the session's planned total duration.
 */
internal object FocusStatsElapsedMath {
    const val MAX_SESSION_DURATION_MILLIS = SessionDuration.MAX_SECONDS * 1_000L

    fun elapsedMillis(
        startedAtWallMillis: Long,
        finishedAtWallMillis: Long,
        startedAtElapsedMillis: Long,
        finishedAtElapsedMillis: Long,
        savedBootCount: Int,
        currentBootCount: Int,
        plannedMaximumMillis: Long
    ): Long {
        val maximum = plannedMaximumMillis
            .takeIf { it > 0L }
            ?.coerceAtMost(MAX_SESSION_DURATION_MILLIS)
            ?: MAX_SESSION_DURATION_MILLIS

        val elapsed = when {
            savedBootCount >= 0 && currentBootCount < 0 -> {
                // SessionClock also fails closed when a known boot count cannot
                // be verified at read time. Do not trust wall time in this state.
                0L
            }
            savedBootCount >= 0 && savedBootCount == currentBootCount -> {
                // A same-boot monotonic clock cannot move backwards. Treat corrupt
                // monotonic metadata as zero rather than trusting a mutable clock.
                if (startedAtElapsedMillis <= 0L || finishedAtElapsedMillis < startedAtElapsedMillis) {
                    0L
                } else {
                    finishedAtElapsedMillis - startedAtElapsedMillis
                }
            }
            else -> {
                // A reboot resets elapsedRealtime. The wall-clock fallback is only
                // an estimate, and the planned total duration prevents unbounded
                // inflation if the device clock changed while the process was down.
                (finishedAtWallMillis - startedAtWallMillis).coerceAtLeast(0L)
            }
        }

        return elapsed.coerceAtMost(maximum)
    }
}
