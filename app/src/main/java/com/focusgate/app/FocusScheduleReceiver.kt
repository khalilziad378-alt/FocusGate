package com.focusgate.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import java.util.Calendar

object FocusScheduleManager {
    private const val REQUEST_CODE = 7301

    fun scheduleNext(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = pendingIntent(context, null)
        alarmManager.cancel(pending)

        val now = System.currentTimeMillis()
        val next = FocusProfileStore.all(context)
            .filter { it.scheduleEnabled && it.scheduleDaysMask != 0 }
            .flatMap { profile ->
                (0..7).mapNotNull { offset ->
                    val candidate = Calendar.getInstance().apply {
                        timeInMillis = now
                        add(Calendar.DAY_OF_YEAR, offset)
                        set(Calendar.HOUR_OF_DAY, profile.scheduleTimeMinutes / 60)
                        set(Calendar.MINUTE, profile.scheduleTimeMinutes % 60)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }
                    val dayBit = 1 shl (candidate.get(Calendar.DAY_OF_WEEK) - 1)
                    if (profile.scheduleDaysMask and dayBit != 0 &&
                        candidate.timeInMillis > now + 30_000L
                    ) candidate.timeInMillis to profile else null
                }
            }
            .minByOrNull { it.first }

        if (next != null) {
            val trigger = pendingIntent(context, next.second.id)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.first, trigger)
            } else {
                alarmManager.set(AlarmManager.RTC_WAKEUP, next.first, trigger)
            }
        }
    }

    private fun pendingIntent(context: Context, profileId: String?): PendingIntent {
        val intent = Intent(context, FocusScheduleReceiver::class.java).apply {
            action = ACTION_START_PROFILE
            if (profileId != null) putExtra(EXTRA_PROFILE_ID, profileId)
        }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    const val ACTION_RECHECK = "com.focusgate.app.RECHECK_SCHEDULES"
    const val ACTION_START_PROFILE = "com.focusgate.app.START_SCHEDULED_PROFILE"
    const val EXTRA_PROFILE_ID = "profile_id"
}

class FocusScheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == Intent.ACTION_BOOT_COMPLETED ||
            intent?.action == Intent.ACTION_TIME_CHANGED ||
            intent?.action == Intent.ACTION_TIMEZONE_CHANGED ||
            intent?.action == FocusScheduleManager.ACTION_RECHECK
        ) {
            FocusScheduleManager.scheduleNext(context)
            return
        }

        if (intent?.action == FocusScheduleManager.ACTION_START_PROFILE) {
            val id = intent.getStringExtra(FocusScheduleManager.EXTRA_PROFILE_ID)
            val profile = FocusProfileStore.all(context).firstOrNull {
                it.id == id && it.scheduleEnabled
            }
            if (profile != null) startProfile(context, profile)
            FocusScheduleManager.scheduleNext(context)
        }
    }

    private fun startProfile(context: Context, profile: FocusProfile) {
        val prefs = context.getSharedPreferences("focusgate_settings", Context.MODE_PRIVATE)
        val existingEnd = prefs.getLong("session_end_at", 0L)
        // Never replace an already-running session with a scheduled one.
        if (existingEnd > System.currentTimeMillis()) return

        FocusProfileStore.apply(context, profile)
        val duration = if (profile.pomodoroEnabled) {
            profile.focusMinutes.coerceIn(1, 180)
        } else {
            profile.durationMinutes.coerceIn(1, 720)
        }
        val endAt = System.currentTimeMillis() + duration * 60_000L
        prefs.edit()
            .putLong("session_end_at", endAt)
            .putInt("session_duration_minutes", duration)
            .putInt("pomodoro_current_round", 1)
            .putBoolean("pomodoro_is_break", false)
            .apply()

        val service = Intent(context, FocusSessionService::class.java)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(service)
            } else {
                context.startService(service)
            }
        } catch (_: Exception) {
            prefs.edit().remove("session_end_at").apply()
        }
    }
}
