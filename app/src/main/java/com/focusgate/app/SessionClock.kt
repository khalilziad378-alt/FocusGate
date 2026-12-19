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
}

internal object SessionClock {
    private const val PREFS = "focusgate_settings"
    private const val KEY_END_AT = "session_end_at"
    private const val KEY_END_ELAPSED = "session_end_elapsed_realtime"
    private const val KEY_BOOT_COUNT = "session_boot_count"

    fun start(context: Context, durationMillis: Long, wallStartMillis: Long = System.currentTimeMillis()) {
        val app = context.applicationContext
        val duration = durationMillis.coerceAtLeast(0L)
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(KEY_END_AT, wallStartMillis + duration)
            .putLong(KEY_END_ELAPSED, SystemClock.elapsedRealtime() + duration)
            .putInt(KEY_BOOT_COUNT, currentBootCount(app))
            .apply()
    }

    fun remainingMillis(context: Context): Long {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val elapsedDeadline = prefs.getLong(KEY_END_ELAPSED, 0L)
        val savedBoot = prefs.getInt(KEY_BOOT_COUNT, -1)
        val bootCount = currentBootCount(app)
        val remaining = if (elapsedDeadline > 0L && savedBoot >= 0 && bootCount >= 0) {
            SessionClockMath.remainingMillis(
                deadlineElapsed = elapsedDeadline,
                nowElapsed = SystemClock.elapsedRealtime(),
                savedBootCount = savedBoot,
                currentBootCount = bootCount
            )
        } else {
            // Backward compatibility for sessions created by older app versions.
            (prefs.getLong(KEY_END_AT, 0L) - System.currentTimeMillis()).coerceAtLeast(0L)
        }
        if (elapsedDeadline > 0L && savedBoot >= 0 && savedBoot == bootCount) {
            prefs.edit().putLong(KEY_END_AT, System.currentTimeMillis() + remaining).apply()
        }
        return remaining
    }

    fun isActive(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_END_AT, 0L) > 0L &&
            remainingMillis(context) > 0L

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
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
