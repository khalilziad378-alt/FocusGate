package com.focusgate.app

import android.content.Context
import android.os.SystemClock
import android.provider.Settings

/**
 * Monotonic session deadline. Wall-clock timestamps remain mirrored for display
 * and calendar statistics, but enforcement uses elapsedRealtime within a boot.
 * A reboot intentionally ends an active session rather than trusting a mutable
 * wall clock to reconstruct its remaining duration.
 */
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
     * Wall-clock fallback is reserved for legacy sessions or devices where
     * BOOT_COUNT was unavailable when the session was created. If a previously
     * valid boot count becomes unreadable, fail closed instead of trusting a
     * mutable wall clock to revive a session across a reboot.
     */
    fun shouldUseWallClockFallback(
        deadlineElapsed: Long,
        savedBootCount: Int,
        currentBootCount: Int
    ): Boolean = deadlineElapsed <= 0L || savedBootCount < 0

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
            !SessionClockMath.shouldUseWallClockFallback(elapsedDeadline, savedBoot, bootCount)
        ) {
            if (bootCount < 0) return 0L
            SessionClockMath.remainingMillis(
                deadlineElapsed = elapsedDeadline,
                nowElapsed = SystemClock.elapsedRealtime(),
                savedBootCount = savedBoot,
                currentBootCount = bootCount
            )
        } else {
            // Backward compatibility for legacy sessions and devices that never
            // exposed BOOT_COUNT. A transient read failure for a known boot does
            // not enter this branch.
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

    @Synchronized
    fun clear(context: Context) {
        // Clear all session clock state in one preferences transaction.
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(KEY_END_AT, 0L)
            .remove(KEY_END_ELAPSED)
            .remove(KEY_BOOT_COUNT)
            .apply()
    }

    private fun currentBootCount(context: Context): Int = try {
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
    } catch (_: Exception) {
        -1
    }
}
