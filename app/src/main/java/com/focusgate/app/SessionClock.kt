package com.focusgate.app

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import android.provider.Settings

/**
 * Monotonic session deadline. Wall-clock timestamps remain mirrored for display
 * and calendar statistics, but enforcement uses elapsedRealtime within a boot.
 * A reboot intentionally ends an active session rather than trusting a mutable
 * wall clock to reconstruct its remaining duration.
 */
internal data class SessionClockDeadline(
    val wallClockEndAt: Long,
    val elapsedRealtimeEndAt: Long
)

internal object SessionClockMath {
    fun remainingMillis(
        deadlineElapsed: Long,
        nowElapsed: Long,
        savedBootCount: Int,
        currentBootCount: Int
    ): Long = if (deadlineElapsed <= 0L || savedBootCount != currentBootCount) {
        0L
    } else {
        (deadlineElapsed - nowElapsed).coerceAtLeast(0L)
    }

    /**
     * Wall-clock fallback is reserved for legacy sessions and devices where
     * BOOT_COUNT was unavailable when the session was created. A known boot
     * count paired with a missing monotonic deadline is inconsistent state and
     * must fail closed rather than trusting a mutable wall clock.
     */
    fun shouldUseWallClockFallback(
        deadlineElapsed: Long,
        savedBootCount: Int
    ): Boolean = savedBootCount < 0

    /**
     * True only when the stored deadline can be trusted and has actually elapsed.
     * An inconsistent or cross-boot monotonic state is inactive, not completed.
     */
    fun isDeadlineExpired(
        wallClockEndAt: Long,
        deadlineElapsed: Long,
        nowElapsed: Long,
        nowWallClock: Long,
        savedBootCount: Int,
        currentBootCount: Int
    ): Boolean {
        if (wallClockEndAt <= 0L) return false
        return if (savedBootCount < 0) {
            nowWallClock >= wallClockEndAt
        } else {
            deadlineElapsed > 0L &&
                currentBootCount >= 0 &&
                savedBootCount == currentBootCount &&
                nowElapsed >= deadlineElapsed
        }
    }

    fun shouldUpdateWallClockMirror(
        savedEndAt: Long,
        newEndAt: Long,
        minimumDeltaMillis: Long = 1_000L
    ): Boolean {
        val delta = newEndAt - savedEndAt
        return delta >= minimumDeltaMillis || delta <= -minimumDeltaMillis
    }

    /**
     * The wall-clock mirror may only be refreshed for a live session in the
     * same boot. A cleared session must never be reconstructed from stale data.
     */
    fun shouldMirrorWallClock(
        savedEndAt: Long,
        deadlineElapsed: Long,
        savedBootCount: Int,
        currentBootCount: Int
    ): Boolean = savedEndAt > 0L &&
        deadlineElapsed > 0L &&
        savedBootCount >= 0 &&
        savedBootCount == currentBootCount
    fun appendPhaseDuration(
        wallClockEndAt: Long,
        elapsedRealtimeEndAt: Long,
        durationMillis: Long,
        nowElapsedRealtime: Long,
        nowWallClock: Long,
        savedBootCount: Int,
        currentBootCount: Int
    ): SessionClockDeadline? {
        val duration = durationMillis.coerceAtLeast(0L)
        if (wallClockEndAt <= 0L || duration <= 0L) return null

        // Legacy sessions created when BOOT_COUNT was unavailable use the
        // existing wall-clock deadline. Never rebase an overdue phase on "now".
        if (savedBootCount < 0) {
            val nextWallEndAt = safeAdd(wallClockEndAt, duration) ?: return null
            return SessionClockDeadline(nextWallEndAt, elapsedRealtimeEndAt)
        }

        // For current sessions, extend the monotonic deadline itself. This
        // preserves the original phase boundary even if the device slept.
        if (
            elapsedRealtimeEndAt <= 0L ||
            currentBootCount < 0 ||
            savedBootCount != currentBootCount
        ) return null

        val nextElapsedEndAt = safeAdd(elapsedRealtimeEndAt, duration) ?: return null
        val remainingFromNow = nextElapsedEndAt - nowElapsedRealtime
        val nextWallEndAt = safeAdd(nowWallClock, remainingFromNow) ?: return null
        if (nextWallEndAt <= 0L) return null
        return SessionClockDeadline(nextWallEndAt, nextElapsedEndAt)
    }

    private fun safeAdd(left: Long, right: Long): Long? {
        if (right > 0L && left > Long.MAX_VALUE - right) return null
        if (right < 0L && left < Long.MIN_VALUE - right) return null
        return left + right
    }

}

internal object SessionClock {
    private const val PREFS = "focusgate_settings"
    private const val KEY_END_AT = "session_end_at"
    private const val KEY_END_ELAPSED = "session_end_elapsed_realtime"
    private const val KEY_BOOT_COUNT = "session_boot_count"

    // Serialize start/read/clear so a stale read cannot write a deadline after clear().
    @Synchronized
    fun start(context: Context, durationMillis: Long, wallStartMillis: Long = System.currentTimeMillis()) {
        val app = context.applicationContext
        val duration = durationMillis.coerceAtLeast(0L)
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(KEY_END_AT, wallStartMillis + duration)
            .putLong(KEY_END_ELAPSED, SystemClock.elapsedRealtime() + duration)
            .putInt(KEY_BOOT_COUNT, currentBootCount(app))
            .apply()
    }

    @Synchronized
    fun appendPhaseDuration(
        context: Context,
        durationMillis: Long,
        additionalEdits: ((SharedPreferences.Editor) -> Unit)? = null
    ): Boolean {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val savedBoot = prefs.getInt(KEY_BOOT_COUNT, -1)
        val nextDeadline = SessionClockMath.appendPhaseDuration(
            wallClockEndAt = prefs.getLong(KEY_END_AT, 0L),
            elapsedRealtimeEndAt = prefs.getLong(KEY_END_ELAPSED, 0L),
            durationMillis = durationMillis,
            nowElapsedRealtime = SystemClock.elapsedRealtime(),
            nowWallClock = System.currentTimeMillis(),
            savedBootCount = savedBoot,
            currentBootCount = currentBootCount(app)
        ) ?: return false

        val editor = prefs.edit()
            .putLong(KEY_END_AT, nextDeadline.wallClockEndAt)
            .putLong(KEY_END_ELAPSED, nextDeadline.elapsedRealtimeEndAt)
        additionalEdits?.invoke(editor)
        editor.apply()
        return true
    }

    @Synchronized
    fun remainingMillis(context: Context): Long {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val savedEndAt = prefs.getLong(KEY_END_AT, 0L)
        // No wall-clock end means the session was stopped/cleared: never rebuild it
        // from a leftover monotonic deadline.
        if (savedEndAt <= 0L) return 0L

        val elapsedDeadline = prefs.getLong(KEY_END_ELAPSED, 0L)
        val savedBoot = prefs.getInt(KEY_BOOT_COUNT, -1)
        val bootCount = currentBootCount(app)
        val remaining = if (
            !SessionClockMath.shouldUseWallClockFallback(elapsedDeadline, savedBoot)
        ) {
            if (elapsedDeadline <= 0L || bootCount < 0) return 0L
            SessionClockMath.remainingMillis(
                deadlineElapsed = elapsedDeadline,
                nowElapsed = SystemClock.elapsedRealtime(),
                savedBootCount = savedBoot,
                currentBootCount = bootCount
            )
        } else {
            // Backward compatibility is allowed only when no boot count was
            // available at creation; a transient read failure for a known boot
            // does not enter this branch.
            (savedEndAt - System.currentTimeMillis()).coerceAtLeast(0L)
        }

        val newEndAt = System.currentTimeMillis() + remaining
        if (
            SessionClockMath.shouldMirrorWallClock(savedEndAt, elapsedDeadline, savedBoot, bootCount) &&
            SessionClockMath.shouldUpdateWallClockMirror(savedEndAt, newEndAt)
        ) {
            prefs.edit().putLong(KEY_END_AT, newEndAt).apply()
        }
        return remaining
    }

    @Synchronized
    fun isActive(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_END_AT, 0L) > 0L &&
            remainingMillis(context) > 0L

    /**
     * Distinguishes a real deadline expiration from a clock state that failed closed.
     * The latter must interrupt the session rather than complete or advance Pomodoro.
     */
    @Synchronized
    fun isExpired(context: Context): Boolean {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return SessionClockMath.isDeadlineExpired(
            wallClockEndAt = prefs.getLong(KEY_END_AT, 0L),
            deadlineElapsed = prefs.getLong(KEY_END_ELAPSED, 0L),
            nowElapsed = SystemClock.elapsedRealtime(),
            nowWallClock = System.currentTimeMillis(),
            savedBootCount = prefs.getInt(KEY_BOOT_COUNT, -1),
            currentBootCount = currentBootCount(app)
        )
    }

    /**
     * Clears the deadline while holding the same process-wide lock used by
     * start/read. Additional session markers can be staged in the same editor
     * so a global stop is persisted as one atomic SharedPreferences update.
     *
     * Routine cleanup remains asynchronous. User-initiated global stop requests
     * a durable commit and must check the returned result.
     */
    @Synchronized
    fun clear(
        context: Context,
        durable: Boolean = false,
        additionalEdits: ((SharedPreferences.Editor) -> Unit)? = null
    ): Boolean {
        SessionAlarms.cancel(context) // Every way of ending a session comes here.
        val editor = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(KEY_END_AT, 0L)
            .remove(KEY_END_ELAPSED)
            .remove(KEY_BOOT_COUNT)
        additionalEdits?.invoke(editor)
        return if (durable) {
            editor.commit()
        } else {
            editor.apply()
            true
        }
    }

    private fun currentBootCount(context: Context): Int = try {
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
    } catch (_: Exception) {
        -1
    }
}
