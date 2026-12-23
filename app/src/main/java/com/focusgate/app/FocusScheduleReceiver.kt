package com.focusgate.app

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.Manifest
import android.content.pm.PackageManager
import java.util.Calendar

object FocusScheduleManager {
    private const val PREFS = "focusgate_settings"
    private const val KEY_SCHEDULED_IDS = "scheduled_profile_alarm_ids"
    private const val KEY_PENDING_REMINDER_IDS = "pending_schedule_reminder_ids"

    /**
     * Retains due profiles when Android cannot show a scheduled reminder.
     * The pending item is presented the next time the user opens FocusGate.
     */
    @Synchronized
    fun recordMissedReminder(context: Context, profileId: String) {
        if (profileId.isBlank()) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val pending = prefs.getStringSet(KEY_PENDING_REMINDER_IDS, emptySet())?.toMutableSet()
            ?: mutableSetOf()
        pending.add(profileId)
        prefs.edit().putStringSet(KEY_PENDING_REMINDER_IDS, pending).commit()
    }

    @Synchronized
    fun consumeMissedReminderNames(context: Context): List<String> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val pending = prefs.getStringSet(KEY_PENDING_REMINDER_IDS, emptySet())?.toSet()
            ?: emptySet()
        if (pending.isEmpty()) return emptyList()

        val namesById = FocusProfileStore.all(context).associate { it.id to it.name }
        val names = pending.map { id -> namesById[id] ?: "ملف محذوف أو غير متاح" }
        prefs.edit().remove(KEY_PENDING_REMINDER_IDS).commit()
        return names.distinct()
    }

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

        if (!FocusRuntimeManager.isEnabled(context)) {
            prefs.edit().putStringSet(KEY_SCHEDULED_IDS, emptySet()).apply()
            return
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
            val canUseExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                alarmManager.canScheduleExactAlarms()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                if (canUseExact) {
                    try {
                        alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, operation)
                    } catch (_: SecurityException) {
                        // The user may revoke special access between the
                        // canScheduleExactAlarms() check and this call.
                        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, operation)
                    }
                } else {
                    // Without exact-alarm access this becomes a reminder, not a
                    // guaranteed background foreground-service start.
                    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, operation)
                }
            } else {
                alarmManager.setExact(AlarmManager.RTC_WAKEUP, triggerAt, operation)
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
        val pomodoroEnabled = FocusModePolicy.shouldUsePomodoro(
            sessionMode = profile.mode,
            pomodoroEnabled = profile.pomodoroEnabled,
            blockModePomodoroEnabled = profile.blockPomodoroEnabled
        )
        val durationSeconds = if (pomodoroEnabled) {
            (profile.focusMinutes.coerceIn(1, 180) * profile.rounds.coerceIn(1, 12) +
                profile.breakMinutes.coerceIn(1, 60) * (profile.rounds.coerceIn(1, 12) - 1)) * 60
        } else {
            profile.durationSeconds.coerceIn(1, SessionDuration.MAX_SECONDS)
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
                startAt to (startAt + durationSeconds * 1_000L)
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
        if (!FocusRuntimeManager.isEnabled(context)) {
            FocusScheduleManager.scheduleNext(context)
            return
        }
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
            if (profile != null) {
                val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                val exactAlarmAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                    alarmManager.canScheduleExactAlarms()
                val appBlockingReady = !requiresAppBlocking(profile) ||
                    FocusServiceReadiness.isAccessibilityReady(context)
                val deviceAdminReady = profile.mode != "strict" ||
                    FocusServiceReadiness.isDeviceAdminActive(context)
                // A stored VPN consent is not proof that the TUN is live.
                // Auto-start only when the tunnel was already established; otherwise
                // send a reminder so the user-visible activity can start and verify it.
                val websiteBlockingReady = !requiresWebsiteBlocking(profile) ||
                    (profile.blockedDomains.isNotEmpty() &&
                        FocusServiceReadiness.isVpnReady(context))
                val notificationBlockingReady = !requiresNotificationBlocking(profile) ||
                    FocusServiceReadiness.isNotificationListenerReady(context)
                // Do not silently start a scheduled session when Android will hide
                // the foreground notification from the user.
                val notificationSurfaceReady = canNotifyUser(context, FocusSessionService.CHANNEL_ID)
                if (exactAlarmAllowed && appBlockingReady && deviceAdminReady &&
                    websiteBlockingReady && notificationBlockingReady && notificationSurfaceReady
                ) {
                    if (!startProfile(context, profile)) {
                        val pendingResult = goAsync()
                        try {
                            postScheduledReminder(context, profile, pendingResult)
                        } catch (_: Exception) {
                            pendingResult.finish()
                        }
                    }
                } else {
                    // Missing exact-alarm, Device Admin, Accessibility, or VPN readiness requires
                    // a user-visible reminder and a foreground consent flow.
                    val pendingResult = goAsync()
                    try {
                        postScheduledReminder(context, profile, pendingResult)
                    } catch (_: Exception) {
                        pendingResult.finish()
                    }
                }
            }
            FocusScheduleManager.scheduleNext(context)
        }
    }

    private fun requiresAppBlocking(profile: FocusProfile): Boolean =
        profile.mode == "strict" ||
            (profile.mode == "determined" && profile.blockAppsEnabled)

    private fun requiresWebsiteBlocking(profile: FocusProfile): Boolean =
        profile.mode == "determined" && profile.blockWebsitesEnabled

    private fun requiresNotificationBlocking(profile: FocusProfile): Boolean =
        profile.mode == "determined" && profile.blockAppsEnabled && profile.blockNotificationsEnabled

    private fun usesPomodoro(profile: FocusProfile): Boolean =
        FocusModePolicy.shouldUsePomodoro(
            sessionMode = profile.mode,
            pomodoroEnabled = profile.pomodoroEnabled,
            blockModePomodoroEnabled = profile.blockPomodoroEnabled
        )

    private fun hasNotificationListenerAccess(context: Context): Boolean =
        context.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(
            ComponentName(context, FocusGateNotificationListenerService::class.java)
        )

    private fun canNotifyUser(context: Context, channelId: String): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java)
        val permissionGranted = Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        val channel = if (Build.VERSION.SDK_INT >= 26) {
            manager.getNotificationChannel(channelId)
        } else {
            null
        }
        return FocusModePolicy.notificationChannelReady(
            permissionGranted = permissionGranted,
            appNotificationsEnabled = manager.areNotificationsEnabled(),
            channelImportance = channel?.importance,
            importanceNone = NotificationManager.IMPORTANCE_NONE
        )
    }

    private fun postScheduledReminder(
        context: Context,
        profile: FocusProfile,
        pendingResult: BroadcastReceiver.PendingResult
    ) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (!canNotifyUser(context, SCHEDULE_CHANNEL)) {
            FocusScheduleManager.recordMissedReminder(context, profile.id)
            pendingResult.finish()
            return
        }
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(
                    SCHEDULE_CHANNEL,
                    "مواعيد جلسات FocusGate",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    // The user-selected FocusGate audio cue is played below.
                    setSound(null, null)
                }
            )
        }

        val open = Intent(context, ScheduledStartActivity::class.java).apply {
            putExtra(FocusScheduleManager.EXTRA_PROFILE_ID, profile.id)
            data = Uri.parse("focusgate://start-reminder/" + profile.id)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pending = PendingIntent.getActivity(
            context,
            profile.id.hashCode(),
            open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(context, SCHEDULE_CHANNEL)
        } else {
            Notification.Builder(context)
        }
        manager.notify(
            profile.id.hashCode(),
            builder
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle("حان موعد " + profile.name)
                .setContentText("اضغط لفتح FocusGate وبدء الجلسة. فعّل المنبّهات الدقيقة للتشغيل التلقائي.")
                .setContentIntent(pending)
                .addAction(android.R.drawable.ic_media_play, "بدء الجلسة", pending)
                .setAutoCancel(true)
                .build()
        )
        FocusSoundController.play(context, FocusSoundController.Cue.SCHEDULE_REMINDER) { _, _ ->
            pendingResult.finish()
        }
    }

    companion object {
            private const val SCHEDULE_CHANNEL = "scheduled_focus_profiles_custom_audio_v2"
    }

    private fun startProfile(context: Context, profile: FocusProfile): Boolean {
        // Defend against a pause racing the receiver's initial runtime check.
        if (!FocusRuntimeManager.isEnabled(context)) return false
        val prefs = context.getSharedPreferences("focusgate_settings", Context.MODE_PRIVATE)
        // Never replace an active session. Return false so the caller posts
        // a reminder instead of silently discarding this scheduled occurrence.
        if (!FocusModePolicy.canAutoStartScheduledProfile(SessionClock.isActive(context))) {
            return false
        }
        val previousActiveMode = prefs.getString("active_session_mode", null)
        val hasPersistedSession =
            prefs.getLong("session_start_at", 0L) > 0L ||
            prefs.getLong("session_end_at", 0L) > 0L ||
            previousActiveMode != null
        if (hasPersistedSession) {
            // A cleared or expired deadline does not prove that every other
            // session marker was cleaned. Close orphaned state before replacing it.
            FocusStatsManager.finish(context, completed = false)
            if (previousActiveMode == "strict") {
                CommitmentUsageStore.reset(context)
            }
            prefs.edit()
                .remove("session_start_at")
                .remove("active_session_mode")
                .remove("strict_exit_unlock_at")
                .putBoolean("session_mute_blocked_notifications", false)
                .putBoolean("pomodoro_enabled", false)
                .apply()
            SessionClock.clear(context)
        }

        FocusProfileStore.apply(context, profile)
        val websitesRequired = requiresWebsiteBlocking(profile)
        if (websitesRequired && !FocusServiceReadiness.isVpnReady(context)) {
            // Broadcast receivers cannot run an interactive consent flow. Auto-start
            // only when the existing tunnel has a fresh heartbeat; otherwise the
            // reminder activity will start VPN and verify its readiness.
            return false
        }
        // Do not stop a separately enabled website blocker when this profile
        // does not include website restrictions.

        val pomodoro = usesPomodoro(profile)
        val durationSeconds = if (pomodoro) {
            profile.focusMinutes.coerceIn(1, 180) * 60
        } else {
            profile.durationSeconds.coerceIn(1, SessionDuration.MAX_SECONDS)
        }
        if (profile.mode == "strict") CommitmentUsageStore.reset(context)
        val plannedStatisticsDurationMillis = if (pomodoro) {
            val rounds = profile.rounds.coerceIn(1, 12)
            (
                profile.focusMinutes.coerceIn(1, 180).toLong() * rounds +
                    profile.breakMinutes.coerceIn(1, 60).toLong() * (rounds - 1)
                ) * 60_000L
        } else {
            durationSeconds.toLong() * 1_000L
        }
        val sessionStartedAt = System.currentTimeMillis()
        FocusStatsManager.start(
            context,
            startedAt = sessionStartedAt,
            plannedMaximumMillis = plannedStatisticsDurationMillis
        )
        prefs.edit()
            .putString("active_session_mode", profile.mode)
            .putBoolean("block_apps_enabled", requiresAppBlocking(profile))
            .putBoolean("block_websites_in_session", websitesRequired)
            .putBoolean("block_pomodoro_enabled", profile.mode == "determined" && profile.blockPomodoroEnabled)
            // Preserve the profile's requested feature in session state.
            // The preflight gate checks live readiness; if it disconnects in the
            // small gap before start, the foreground notification must still warn.
            .putBoolean("session_mute_blocked_notifications",
                requiresNotificationBlocking(profile))
            .putBoolean("pomodoro_enabled", pomodoro)
            .putInt("pomodoro_focus_minutes", profile.focusMinutes.coerceIn(1, 180))
            .putInt("pomodoro_break_minutes", profile.breakMinutes.coerceIn(1, 60))
            .putInt("pomodoro_rounds", profile.rounds.coerceIn(1, 12))
            .putLong("session_start_at", sessionStartedAt)
            .putInt("session_duration_seconds", durationSeconds)
            .putInt("session_duration_minutes", (durationSeconds + 59) / 60)
            .putInt("pomodoro_current_round", 1)
            .putBoolean("pomodoro_is_break", false)
            .apply()
        SessionClock.start(context, durationSeconds * 1_000L, sessionStartedAt)

        val service = Intent(context, FocusSessionService::class.java)
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(service)
            } else {
                context.startService(service)
            }
            FocusSoundController.play(context, FocusSoundController.Cue.START)
            true
        } catch (_: Exception) {
            FocusStatsManager.finish(context, completed = false)
            prefs.edit()
                .remove("session_start_at")
                .remove("active_session_mode")
                .remove("strict_exit_unlock_at")
                .putBoolean("session_mute_blocked_notifications", false)
                .putBoolean("pomodoro_enabled", false)
                .apply()
            SessionClock.clear(context)
            if (profile.mode == "strict") CommitmentUsageStore.reset(context)
            false
        }
    }
}
