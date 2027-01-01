package com.focusgate.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import kotlin.math.abs

/** Pure timing rules for the session alarms. */
internal object SessionAlarmPlan {
    private const val WARNING_LEAD_MS = 60_000L
    // Fire just after the boundary so the service sees it as reached.
    private const val AFTER_MS = 250L
    private const val SAME_DEADLINE_MS = 1_000L

    fun endDelayMillis(remainingMillis: Long): Long = remainingMillis.coerceAtLeast(0L) + AFTER_MS

    /** Null when the one-minute warning moment has already passed. */
    fun warningDelayMillis(remainingMillis: Long): Long? =
        if (remainingMillis > WARNING_LEAD_MS) remainingMillis - WARNING_LEAD_MS + AFTER_MS else null

    /**
     * A session marker is persisted separately from its remaining time. Keep an
     * expired-but-still-marked session eligible for an immediate service tick:
     * the service decides whether it completed or its monotonic clock is invalid.
     */
    fun refreshRemainingMillis(hasActiveSessionMarker: Boolean, remainingMillis: Long): Long? =
        if (hasActiveSessionMarker) remainingMillis.coerceAtLeast(0L) else null

    /** The service ticks often; the same deadline must not be armed again. */
    fun needsRearm(armedEndElapsed: Long, endElapsed: Long): Boolean =
        armedEndElapsed < 0L || abs(endElapsed - armedEndElapsed) >= SAME_DEADLINE_MS
}

/**
 * Handler delays stop counting while the CPU sleeps. These alarms wake the phone
 * for the end of each phase and for its one-minute warning.
 */
internal object SessionAlarms {
    private const val ACTION_END = "com.focusgate.app.SESSION_PHASE_END"
    private const val ACTION_WARNING = "com.focusgate.app.SESSION_PHASE_WARNING"
    private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    private const val PREFS_NAME = "focusgate_settings"
    private const val KEY_SESSION_END_AT = "session_end_at"

    fun schedule(context: Context, remainingMillis: Long): Boolean {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return false
        val exact = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()
        val warningDelay = SessionAlarmPlan.warningDelayMillis(remainingMillis)
        // Arm one signal at a time: the final-minute warning first, then the
        // phase-end alarm when the warning wakes and restarts the service.
        val warning = broadcast(context, ACTION_WARNING)
        val end = broadcast(context, ACTION_END)
        val operation = if (warningDelay != null) warning else end
        // Remove the previous stage's PendingIntent so only one alarm remains.
        if (warningDelay != null) alarms.cancel(end) else alarms.cancel(warning)
        val delay = warningDelay ?: SessionAlarmPlan.endDelayMillis(remainingMillis)
        val triggerAt = System.currentTimeMillis() + delay

        return try {
            if (exact) {
                // A user-started Pomodoro timer must remain punctual between
                // short focus/rest phases, even after the device enters Doze.
                // AlarmClock is visible in the system UI by design.
                val show = PendingIntent.getActivity(
                    context, 31, Intent(context, MainActivity::class.java), FLAGS
                )
                alarms.setAlarmClock(AlarmManager.AlarmClockInfo(triggerAt, show), operation)
            } else {
                // Best-effort fallback. Android may defer inexact idle alarms.
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, operation)
            }
            true
        } catch (_: SecurityException) {
            // Exact access can be revoked between the check and scheduling.
            try {
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, operation)
                true
            } catch (_: SecurityException) {
                false
            }
        }
    }

    /**
     * Re-arm a live session after exact-alarm access is granted or the wall
     * clock/time zone changes. remainingMillis() is based on elapsedRealtime
     * for current sessions, so the timer duration is not reset by clock edits.
     */
    fun rescheduleActiveSession(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val remaining = SessionAlarmPlan.refreshRemainingMillis(
            hasActiveSessionMarker = prefs.getLong(KEY_SESSION_END_AT, 0L) > 0L,
            remainingMillis = SessionClock.remainingMillis(context)
        ) ?: return false
        return schedule(context, remaining)
    }

    fun cancel(context: Context) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        alarms.cancel(broadcast(context, ACTION_END))
        alarms.cancel(broadcast(context, ACTION_WARNING))
    }

    private fun broadcast(context: Context, action: String): PendingIntent =
        PendingIntent.getBroadcast(
            context, 0,
            Intent(context, SessionAlarmReceiver::class.java).setAction(action),
            FLAGS
        )
}

internal object SessionAlarmWakeLock {
    private var held: PowerManager.WakeLock? = null

    @Synchronized
    fun acquire(context: Context) {
        release()
        val power = context.getSystemService(PowerManager::class.java) ?: return
        val wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FocusGate:SessionAlarm")
        wakeLock.setReferenceCounted(false)
        wakeLock.acquire(10_000L)
        held = wakeLock
    }

    @Synchronized
    fun release() {
        val current = held
        held = null
        if (current?.isHeld == true) {
            try { current.release() } catch (_: RuntimeException) {}
        }
    }
}

class SessionAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val prefs = context.getSharedPreferences("focusgate_settings", Context.MODE_PRIVATE)
        // A stale alarm must not start the service without a session.
        if (prefs.getLong("session_end_at", 0L) <= 0L || !FocusRuntimeManager.isEnabled(context)) return
        // Stay awake until the service has run its tick and started any sound.
        SessionAlarmWakeLock.acquire(context)
        try {
            context.startForegroundService(
                Intent(context, FocusSessionService::class.java)
                    .setAction(FocusSessionService.ACTION_TIMER_ALARM)
            )
        } catch (_: RuntimeException) {
            SessionAlarmWakeLock.release()
            // Background start can be refused on restricted device configurations.
        }
    }
}
