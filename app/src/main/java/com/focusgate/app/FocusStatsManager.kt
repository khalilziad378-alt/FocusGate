package com.focusgate.app

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import android.provider.Settings
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class FocusStats(
    val sessionsStarted: Int,
    val sessionsCompleted: Int,
    val sessionsStoppedEarly: Int,
    val totalElapsedSeconds: Long,
    val todaySessions: Int,
    val todayElapsedSeconds: Long
)

data class FocusDailyStat(
    val dayKey: String,
    val dayLabel: String,
    val sessions: Int,
    val elapsedSeconds: Long
)

object FocusStatsManager {
    private const val PREFS = "focusgate_settings"
    private const val KEY_START_AT = "session_start_at"
    private const val KEY_START_ELAPSED = "stats_session_start_elapsed_realtime"
    private const val KEY_START_BOOT_COUNT = "stats_session_start_boot_count"
    private const val KEY_MAX_DURATION = "stats_session_max_duration_ms"
    private const val KEY_STARTED = "stats_sessions_started"
    private const val KEY_COMPLETED = "stats_sessions_completed"
    private const val KEY_STOPPED = "stats_sessions_stopped"
    private const val KEY_TOTAL_SECONDS = "stats_total_elapsed_seconds"
    private const val KEY_TODAY = "stats_today_key"
    private const val KEY_TODAY_SESSIONS = "stats_today_sessions"
    private const val KEY_TODAY_SECONDS = "stats_today_elapsed_seconds"
    private const val DAILY_SECONDS_PREFIX = "stats_daily_seconds_"
    private const val DAILY_SESSIONS_PREFIX = "stats_daily_sessions_"

    @Synchronized
    fun start(
        context: Context,
        startedAt: Long = System.currentTimeMillis(),
        plannedMaximumMillis: Long = FocusStatsElapsedMath.MAX_SESSION_DURATION_MILLIS
    ) {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getLong(KEY_START_AT, 0L) > 0L) {
            // Finalize an orphaned session using the actual finish time rather
            // than the new session's supplied wall-clock start timestamp.
            finish(app, completed = false)
        }

        val refreshed = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val maximum = plannedMaximumMillis
            .takeIf { it > 0L }
            ?.coerceAtMost(FocusStatsElapsedMath.MAX_SESSION_DURATION_MILLIS)
            ?: FocusStatsElapsedMath.MAX_SESSION_DURATION_MILLIS
        refreshed.edit()
            .putLong(KEY_START_AT, startedAt)
            .putLong(KEY_START_ELAPSED, SystemClock.elapsedRealtime())
            .putInt(KEY_START_BOOT_COUNT, readCurrentBootCount(app))
            .putLong(KEY_MAX_DURATION, maximum)
            .putInt(KEY_STARTED, refreshed.getInt(KEY_STARTED, 0) + 1)
            .apply()
    }

    @Synchronized
    fun finish(
        context: Context,
        completed: Boolean,
        finishedAt: Long = System.currentTimeMillis(),
        finishedAtElapsedMillis: Long = SystemClock.elapsedRealtime()
    ) {
        val editor = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        if (finishIntoEditor(
                context,
                completed,
                finishedAt,
                editor,
                finishedAtElapsedMillis = finishedAtElapsedMillis
            )
        ) {
            editor.apply()
        }
    }

    /**
     * Adds the session-finalization statistics to a caller-owned editor without
     * committing it. Global stop uses this to persist statistics and all session
     * tombstones in the same durable preferences transaction.
     */
    @Synchronized
    internal fun finishIntoEditor(
        context: Context,
        completed: Boolean,
        finishedAt: Long,
        editor: SharedPreferences.Editor,
        finishedAtElapsedMillis: Long = SystemClock.elapsedRealtime(),
        finishBootCount: Int = readCurrentBootCount(context)
    ): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val startedAt = prefs.getLong(KEY_START_AT, 0L)
        if (startedAt <= 0L) return false

        val elapsedMillis = FocusStatsElapsedMath.elapsedMillis(
            startedAtWallMillis = startedAt,
            finishedAtWallMillis = finishedAt,
            startedAtElapsedMillis = prefs.getLong(KEY_START_ELAPSED, 0L),
            finishedAtElapsedMillis = finishedAtElapsedMillis,
            savedBootCount = prefs.getInt(KEY_START_BOOT_COUNT, -1),
            currentBootCount = finishBootCount,
            plannedMaximumMillis = prefs.getLong(
                KEY_MAX_DURATION,
                FocusStatsElapsedMath.MAX_SESSION_DURATION_MILLIS
            )
        )
        val elapsedSeconds = elapsedMillis / 1_000L
        val today = dayKey(Date(startedAt))
        val todayKey = prefs.getString(KEY_TODAY, null)
        val sameDay = todayKey == today
        val dailySecondsKey = DAILY_SECONDS_PREFIX + today
        val dailySessionsKey = DAILY_SESSIONS_PREFIX + today

        editor.remove(KEY_START_AT)
            .remove(KEY_START_ELAPSED)
            .remove(KEY_START_BOOT_COUNT)
            .remove(KEY_MAX_DURATION)
            .putLong(KEY_TOTAL_SECONDS, prefs.getLong(KEY_TOTAL_SECONDS, 0L) + elapsedSeconds)
            .putInt(
                KEY_COMPLETED,
                prefs.getInt(KEY_COMPLETED, 0) + if (completed) 1 else 0
            )
            .putInt(
                KEY_STOPPED,
                prefs.getInt(KEY_STOPPED, 0) + if (completed) 0 else 1
            )
            .putString(KEY_TODAY, today)
            .putInt(
                KEY_TODAY_SESSIONS,
                (if (sameDay) prefs.getInt(KEY_TODAY_SESSIONS, 0) else 0) + 1
            )
            .putLong(
                KEY_TODAY_SECONDS,
                (if (sameDay) prefs.getLong(KEY_TODAY_SECONDS, 0L) else 0L) + elapsedSeconds
            )
            .putLong(dailySecondsKey, prefs.getLong(dailySecondsKey, 0L) + elapsedSeconds)
            .putInt(dailySessionsKey, prefs.getInt(dailySessionsKey, 0) + 1)
        return true
    }

    fun read(context: Context): FocusStats {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val today = dayKey(Date())
        val sameDay = prefs.getString(KEY_TODAY, null) == today
        return FocusStats(
            sessionsStarted = prefs.getInt(KEY_STARTED, 0),
            sessionsCompleted = prefs.getInt(KEY_COMPLETED, 0),
            sessionsStoppedEarly = prefs.getInt(KEY_STOPPED, 0),
            totalElapsedSeconds = prefs.getLong(KEY_TOTAL_SECONDS, 0L),
            todaySessions = if (sameDay) prefs.getInt(KEY_TODAY_SESSIONS, 0) else 0,
            todayElapsedSeconds = if (sameDay) prefs.getLong(KEY_TODAY_SECONDS, 0L) else 0L
        )
    }

    /** Returns real locally recorded session totals for the last seven calendar days. */
    fun readLastSevenDays(
        context: Context,
        now: Long = System.currentTimeMillis()
    ): List<FocusDailyStat> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val calendar = Calendar.getInstance().apply { timeInMillis = now }
        val dayFormatter = SimpleDateFormat("EEE", Locale.getDefault())
        return (6 downTo 0).map { daysAgo ->
            val day = (calendar.clone() as Calendar).apply {
                add(Calendar.DAY_OF_YEAR, -daysAgo)
            }
            val date = Date(day.timeInMillis)
            val key = dayKey(date)
            FocusDailyStat(
                dayKey = key,
                dayLabel = dayFormatter.format(date),
                sessions = prefs.getInt(DAILY_SESSIONS_PREFIX + key, 0),
                elapsedSeconds = prefs.getLong(DAILY_SECONDS_PREFIX + key, 0L)
            )
        }
    }

    private fun readCurrentBootCount(context: Context): Int = try {
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
    } catch (_: Exception) {
        -1
    }

    private fun dayKey(date: Date): String =
        SimpleDateFormat("yyyyMMdd", Locale.US).format(date)
}
