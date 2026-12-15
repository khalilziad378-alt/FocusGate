package com.focusgate.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import java.util.Calendar

object FocusScheduleManager {
    private const val PREFS = "focusgate_settings"
    private const val KEY_SCHEDULED_IDS = "scheduled_profile_alarm_ids"

    fun scheduleNext(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val profiles = FocusProfileStore.all(context)
        val previouslyScheduled = prefs.getStringSet(KEY_SCHEDULED_IDS, emptySet())?.toSet() ?: emptySet()

        // Cancel every previously registered profile alarm, including profiles
        // that have since been deleted or had scheduling disabled.
        previouslyScheduled.forEach { id ->
            alarmManager.cancel(profilePendingIntent(context, id))
        }

        val now = System.currentTimeMillis()
        val newlyScheduled = profiles
            .filter { it.scheduleEnabled && it.scheduleDaysMask != 0 }
            .mapNotNull { profile ->
                nextOccurrence(profile, now)?.let { profile.id to (profile to it) }
            }

        newlyScheduled.forEach { (_, value) ->
            val (profile, triggerAt) = value
            val operation = profilePendingIntent(context, profile.id)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                // Inexact alarms are intentional: study schedules do not require
                // alarm-clock precision and avoid requesting exact-alarm access.
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, operation)
            } else {
                alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAt, operation)
            }
        }

        prefs.edit().putStringSet(KEY_SCHEDULED_IDS, newlyScheduled.map { it.first }.toSet()).apply()
    }

    fun findOverlappingProfile(context: Context, candidate: FocusProfile): FocusProfile? {
        if (!candidate.scheduleEnabled || candidate.scheduleDaysMask == 0) return null
        val existing = FocusProfileStore.all(context).filter {
            it.id != candidate.id && it.scheduleEnabled && it.scheduleDaysMask != 0
        }
        val now = System.currentTimeMillis()
        val candidateIntervals = occurrences(candidate, now, 15)
        for (profile in existing) {
            val otherIntervals = occurrences(profile, now, 15)
            val overlap = candidateIntervals.any { a ->
                otherIntervals.any { b -> a.first < b.second && b.first < a.second }
            }
            if (overlap) return profile
        }
        return null
    }

    private fun nextOccurrence(profile: FocusProfile, afterMillis: Long): Long? =
        occurrences(profile, afterMillis, 8).minOfOrNull { it.first }

    private fun occurrences(
        profile: FocusProfile,
        afterMillis: Long,
        daysAhead: Int
    ): List<Pair<Long, Long>> {
        val duration = if (profile.pomodoroEnabled) {
            profile.focusMinutes.coerceIn(1, 180) * profile.rounds.coerceIn(1, 12) +
                profile.breakMinutes.coerceIn(1, 60) * (profile.rounds.coerceIn(1, 12) - 1)
        } else {
            profile.durationMinutes.coerceIn(1, 720)
        }
        return (0..daysAhead).mapNotNull { offset ->
            val start = Calendar.getInstance().apply {
                timeInMillis = afterMillis
                add(Calendar.DAY_OF_YEAR, offset)
                set(Calendar.HOUR_OF_DAY, profile.scheduleTimeMinutes / 60)
                set(Calendar.MINUTE, profile.scheduleTimeMinutes % 60)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val dayBit = 1 shl (start.get(Calendar.DAY_OF_WEEK) - 1)
            val startAt = start.timeInMillis
            if (profile.scheduleDaysMask and dayBit == 0 || startAt <= afterMillis + 30_000L) {
                null
            } else {
                startAt to (startAt + duration * 60_000L)
            }
        }
    }

    private fun profilePendingIntent(context: Context, profileId: String): PendingIntent {
        val intent = Intent(context, FocusScheduleReceiver::class.java).apply {
            action = ACTION_START_PROFILE
            data = Uri.parse("focusgate://scheduled-profile/$profileId")
            putExtra(EXTRA_PROFILE_ID, profileId)
        }
        return PendingIntent.getBroadcast(
            context,
            profileId.hashCode(),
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
        // A scheduled profile never silently replaces a session the user started.
        if (existingEnd > System.currentTimeMillis()) return

        FocusProfileStore.apply(context, profile)
        if (profile.blockedDomains.isNotEmpty()) {
            // A scheduled receiver cannot display a VPN consent screen. Start only
            // when the user has already approved Android's VPN dialog; otherwise
            // the session notification will explain that website blocking is pending.
            FocusProfileVpnController.startIfAlreadyAuthorized(context)
        } else {
            FocusProfileVpnController.stop(context)
        }
        val duration = if (profile.pomodoroEnabled) {
            profile.focusMinutes.coerceIn(1, 180)
        } else {
            profile.durationMinutes.coerceIn(1, 720)
        }
        val endAt = System.currentTimeMillis() + duration * 60_000L
        FocusStatsManager.start(context)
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
            FocusStatsManager.finish(context, completed = false)
            prefs.edit().remove("session_end_at").apply()
        }
    }
}
