package com.focusgate.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import java.util.Locale

class FocusSessionService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("focusgate_settings", MODE_PRIVATE) }
    private var lastNotificationMinute = -1L
    private val tick = object : Runnable {
        override fun run() {
            val endAt = prefs.getLong("session_end_at", 0L)
            val remaining = endAt - System.currentTimeMillis()
            if (endAt <= 0L) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return
            }
            if (remaining <= 0L) {
                if (advancePomodoroPhase()) {
                    lastNotificationMinute = -1L
                    val nextEnd = prefs.getLong("session_end_at", 0L)
                    val seconds = (nextEnd - System.currentTimeMillis()).coerceAtLeast(0L) / 1000L
                    val nextTime = String.format(Locale.getDefault(), "%02d:%02d", seconds / 60L, seconds % 60L)
                    getSystemService(NotificationManager::class.java)
                        .notify(NOTIFICATION_ID, buildNotification(nextTime))
                    handler.postDelayed(this, 1_000L)
                    return
                }
                FocusSoundController.play(this@FocusSessionService, FocusSoundController.Cue.COMPLETE)
                FocusStatsManager.finish(this@FocusSessionService, completed = true)
                if (isStrictSession()) CommitmentUsageStore.reset(this@FocusSessionService)
                prefs.edit()
                    .remove("session_end_at")
                    .remove("session_start_at")
                    .remove(KEY_ACTIVE_SESSION_MODE)
                    .remove("strict_exit_unlock_at")
                    .apply()
                val manager = getSystemService(NotificationManager::class.java)
                manager.notify(COMPLETION_NOTIFICATION_ID, buildCompletionNotification())
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return
            }
            val sessionStartedAt = prefs.getLong("session_start_at", 0L)
            val lastWarningEndAt = prefs.getLong(KEY_LAST_WARNING_END_AT, 0L)
            if (remaining in 1L..60_000L &&
                sessionStartedAt > 0L &&
                System.currentTimeMillis() - sessionStartedAt > 5_000L &&
                lastWarningEndAt != endAt
            ) {
                // Play at most once per phase when it enters its final minute.
                prefs.edit().putLong(KEY_LAST_WARNING_END_AT, endAt).apply()
                FocusSoundController.play(this@FocusSessionService, FocusSoundController.Cue.WARNING)
            }

            val total = remaining / 1000L
            val time = String.format(Locale.getDefault(), "%02d:%02d", total / 60L, total % 60L)
            val minute = (total + 59L) / 60L
            if (minute != lastNotificationMinute) {
                lastNotificationMinute = minute
                getSystemService(NotificationManager::class.java)
                    .notify(NOTIFICATION_ID, buildNotification(time))
            }
            // Refresh once per minute, or exactly at the end of this phase.
            handler.postDelayed(this, minOf(remaining, NOTIFICATION_REFRESH_MS))
        }
    }

    private fun advancePomodoroPhase(): Boolean {
        if (!prefs.getBoolean("pomodoro_enabled", false)) return false

        val next = PomodoroPhaseLogic.next(
            currentRound = prefs.getInt("pomodoro_current_round", 1),
            isBreak = prefs.getBoolean("pomodoro_is_break", false),
            totalRounds = prefs.getInt("pomodoro_rounds", 4),
            focusMinutes = prefs.getInt("pomodoro_focus_minutes", 25),
            breakMinutes = prefs.getInt("pomodoro_break_minutes", 5)
        ) ?: return false

        prefs.edit()
            .putBoolean("pomodoro_is_break", next.isBreak)
            .putInt("pomodoro_current_round", next.round)
            .putLong("session_end_at", System.currentTimeMillis() + next.durationMinutes * 60_000L)
            .apply()
        FocusSoundController.play(
            this,
            if (next.isBreak) FocusSoundController.Cue.BREAK else FocusSoundController.Cue.FOCUS
        )
        return true
    }

    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "جلسة التركيز", NotificationManager.IMPORTANCE_LOW))
            manager.createNotificationChannel(
                NotificationChannel(
                    COMPLETION_CHANNEL,
                    "انتهاء جلسة التركيز",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    setSound(null, null)
                }
            )
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!FocusRuntimeManager.isEnabled(this)) {
            handler.removeCallbacks(tick)
            FocusStatsManager.finish(this, completed = false)
            if (isStrictSession()) CommitmentUsageStore.reset(this)
            prefs.edit()
                .putLong("session_end_at", 0L)
                .remove("session_start_at")
                .remove(KEY_ACTIVE_SESSION_MODE)
                .apply()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_STOP) {
            if (isStrictSession()) {
                // Ignore stale in-app stop intents; the commitment countdown
                // remains responsible for normal session completion.
                val remaining = (prefs.getLong("session_end_at", 0L) - System.currentTimeMillis()).coerceAtLeast(0L) / 1000L
                val time = String.format(Locale.getDefault(), "%02d:%02d", remaining / 60L, remaining % 60L)
                getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(time))
                return START_STICKY
            }
            FocusStatsManager.finish(this, completed = false)
            prefs.edit().remove("session_end_at").remove(KEY_ACTIVE_SESSION_MODE).apply()
            handler.removeCallbacks(tick)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        val endAt = prefs.getLong("session_end_at", 0L)
        if (endAt <= 0L) {
            // A sticky service restart can arrive without an active session.
            startForeground(NOTIFICATION_ID, buildNotification("00:00"))
            if (isStrictSession()) CommitmentUsageStore.reset(this)
            prefs.edit().remove("session_start_at").apply()
            FocusStatsManager.finish(this, completed = false)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        val remaining = endAt - System.currentTimeMillis()
        val seconds = remaining.coerceAtLeast(0L) / 1000L
        val time = String.format(Locale.getDefault(), "%02d:%02d", seconds / 60L, seconds % 60L)
        startForeground(NOTIFICATION_ID, buildNotification(time))
        handler.removeCallbacks(tick)
        handler.post(tick)
        return START_STICKY
    }

    private fun buildCompletionNotification(): Notification {
        val open = Intent(this, MainActivity::class.java)
        val pending = PendingIntent.getActivity(
            this, 2, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, COMPLETION_CHANNEL)
        } else {
            Notification.Builder(this)
        }
        return builder
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("انتهت جلسة التركيز")
            .setContentText("أكملت الوقت المحدد لجلسة المذاكرة.")
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
    }

    private fun isStrictSession(): Boolean {
        val mode = prefs.getString(
            KEY_ACTIVE_SESSION_MODE,
            prefs.getString("focus_mode", "study")
        ) ?: "study"
        return mode == "strict"
    }

    private fun buildNotification(time: String): Notification {
        val open = Intent(
            this,
            if (isStrictSession()) CommitmentHomeActivity::class.java else MainActivity::class.java
        )
        val pending = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL_ID) else Notification.Builder(this)
        builder
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(
                when {
                    prefs.getBoolean("pomodoro_enabled", false) -> {
                        val isBreak = prefs.getBoolean("pomodoro_is_break", false)
                        val round = prefs.getInt("pomodoro_current_round", 1)
                        val rounds = prefs.getInt("pomodoro_rounds", 4)
                        val mode = prefs.getString(KEY_ACTIVE_SESSION_MODE, prefs.getString("focus_mode", "study")) ?: "study"
                        val prefix = if (mode == MODE_BLOCKING) "الحظر · " else "بومودورو · "
                        "FocusGate · " + prefix + (if (isBreak) "استراحة" else "تركيز") + " · الجولة " + round + "/" + rounds
                    }
                    isStrictSession() -> "FocusGate · وضع الالتزام"
                    prefs.getString(KEY_ACTIVE_SESSION_MODE, prefs.getString("focus_mode", "study")) == MODE_BLOCKING ->
                        "FocusGate · جلسة الحظر"
                    else -> "FocusGate · وضع بومودورو"
                }
            )
            .setContentText(notificationStatusText(time))
            .setContentIntent(pending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
        if (!isStrictSession()) {
            val stopIntent = Intent(this, FocusSessionService::class.java).setAction(ACTION_STOP)
            val stopPending = PendingIntent.getService(
                this, 1, stopIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(android.R.drawable.ic_media_pause, "إيقاف الجلسة", stopPending)
        }
        return builder.build()
    }

    private fun notificationStatusText(time: String): String {
        val warnings = mutableListOf<String>()
        val mode = prefs.getString(KEY_ACTIVE_SESSION_MODE, prefs.getString("focus_mode", "study")) ?: "study"
        val appBlockingRequired = mode == MODE_STRICT ||
            (mode == MODE_BLOCKING && prefs.getBoolean(KEY_BLOCK_APPS_ENABLED, true))
        if (appBlockingRequired && !isAccessibilityBlockingEnabled()) {
            warnings.add("حظر التطبيقات غير مفعّل")
        }
        val blockedDomains = prefs.getStringSet("blocked_sites", emptySet()) ?: emptySet()
        val websitesRequired = mode == MODE_BLOCKING &&
            prefs.getBoolean(KEY_BLOCK_WEBSITES_ENABLED, false)
        if (websitesRequired) {
            when {
                blockedDomains.isEmpty() -> warnings.add("قائمة المواقع فارغة")
                !prefs.getBoolean("site_vpn_active", false) -> warnings.add("حظر المواقع يحتاج تشغيل VPN")
            }
        }
        return if (warnings.isEmpty()) {
            "الوقت المتبقي: $time"
        } else {
            warnings.joinToString(" · ") + " | " + time
        }
    }

    private fun isAccessibilityBlockingEnabled(): Boolean {
        val enabledServices = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        val target = ComponentName(this, FocusBlockAccessibilityService::class.java)
        return enabledServices.split(':').any { component ->
            ComponentName.unflattenFromString(component) == target
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_STOP = "com.focusgate.app.STOP_SESSION"
        private const val CHANNEL_ID = "focus_session"
        private const val NOTIFICATION_ID = 4107
        private const val COMPLETION_CHANNEL = "focus_session_complete_audio_v2"
        private const val COMPLETION_NOTIFICATION_ID = 4109
        private const val KEY_ACTIVE_SESSION_MODE = "active_session_mode"
        private const val MODE_BLOCKING = "determined"
        private const val MODE_STRICT = "strict"
        private const val KEY_BLOCK_APPS_ENABLED = "block_apps_enabled"
        private const val KEY_BLOCK_WEBSITES_ENABLED = "block_websites_in_session"
        private const val NOTIFICATION_REFRESH_MS = 60_000L
        private const val KEY_LAST_WARNING_END_AT = "last_warning_end_at"
    }
}
