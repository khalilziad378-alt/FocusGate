package com.focusgate.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import java.util.Locale

class FocusSessionService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("focusgate_settings", MODE_PRIVATE) }
    private var lastNotificationMinute = -1L
    private var accessibilityUnavailableSinceElapsed = -1L
    private var armedEndElapsed = -1L
    private val tick = object : Runnable {
        override fun run() {
            // Keep the CPU awake until the alarm-triggered tick has actually begun.
            SessionAlarmWakeLock.release()
            val endAt = prefs.getLong("session_end_at", 0L)
            var remaining = SessionClock.remainingMillis(this@FocusSessionService)
            if (endAt <= 0L) {
                // Missing deadline means this is not a live session. Run the
                // same idempotent cleanup as other invalid-clock states so a
                // stale Commitment marker cannot keep Accessibility blocking.
                stopSessionForInvalidClock()
                return
            }
            if (remaining > 0L) armAlarms(remaining)
            if (remaining > 0L && isStrictSession()) {
                val accessibilityReady =
                    FocusServiceReadiness.isAccessibilityReady(this@FocusSessionService) &&
                        !prefs.getBoolean(FocusServiceReadiness.KEY_COMMITMENT_ACCESSIBILITY_LOST, false)
                if (!accessibilityReady) {
                    val nowElapsed = SystemClock.elapsedRealtime()
                    if (accessibilityUnavailableSinceElapsed < 0L) {
                        accessibilityUnavailableSinceElapsed = nowElapsed
                    }
                    val unavailableFor = (nowElapsed - accessibilityUnavailableSinceElapsed).coerceAtLeast(0L)
                    if (FocusModePolicy.shouldAbortCommitmentSession(
                            sessionMode = MODE_STRICT,
                            sessionRemainingMillis = remaining,
                            accessibilityReady = false,
                            unavailableDurationMillis = unavailableFor,
                            gracePeriodMillis = ACCESSIBILITY_LOSS_GRACE_MS
                        )
                    ) {
                        stopCommitmentForAccessibilityLoss()
                        return
                    }
                    val graceRemaining = (ACCESSIBILITY_LOSS_GRACE_MS - unavailableFor).coerceAtLeast(1L)
                    handler.postDelayed(this, minOf(ACCESSIBILITY_HEALTH_CHECK_INTERVAL_MS, graceRemaining))
                    return
                }
            }
            accessibilityUnavailableSinceElapsed = -1L
            if (remaining <= 0L) {
                if (!SessionClock.isExpired(this@FocusSessionService)) {
                    stopSessionForInvalidClock()
                    return
                }

                // A Handler callback can be delayed by deep sleep. Advance every
                // elapsed phase from its previous monotonic deadline, not from
                // the moment the device wakes.
                var advancedTransitions = 0
                val maximumTransitions = prefs.getInt("pomodoro_rounds", 4)
                    .coerceIn(1, 12) * 2
                while (remaining <= 0L && advancedTransitions < maximumTransitions) {
                    if (!SessionClock.isExpired(this@FocusSessionService)) {
                        stopSessionForInvalidClock()
                        return
                    }
                    if (!advancePomodoroPhase(playCue = false)) break

                    advancedTransitions++
                    remaining = SessionClock.remainingMillis(this@FocusSessionService)
                }

                if (remaining > 0L) {
                    armAlarms(remaining) // The phase that is running now.
                    if (advancedTransitions > 0) {
                        lastNotificationMinute = -1L
                        FocusSoundController.play(
                            this@FocusSessionService,
                            if (prefs.getBoolean("pomodoro_is_break", false)) {
                                FocusSoundController.Cue.BREAK
                            } else {
                                FocusSoundController.Cue.FOCUS
                            }
                        )
                    }
                } else {
                    if (!SessionClock.isExpired(this@FocusSessionService)) {
                        stopSessionForInvalidClock()
                        return
                    }
                    val sessionCompleted = PomodoroSessionCompletionPolicy.isCompleted(
                        deadlineExpired = SessionClock.isExpired(this@FocusSessionService),
                        pomodoroEnabled = prefs.getBoolean("pomodoro_enabled", false),
                        currentRound = prefs.getInt("pomodoro_current_round", 1),
                        isBreak = prefs.getBoolean("pomodoro_is_break", false),
                        totalRounds = prefs.getInt("pomodoro_rounds", 4),
                        focusMinutes = prefs.getInt("pomodoro_focus_minutes", 25),
                        breakMinutes = prefs.getInt("pomodoro_break_minutes", 5)
                    )
                    if (sessionCompleted) {
                        FocusSoundController.play(this@FocusSessionService, FocusSoundController.Cue.COMPLETE)
                    }
                    FocusStatsManager.finish(this@FocusSessionService, completed = sessionCompleted)
                    if (isStrictSession()) CommitmentUsageStore.reset(this@FocusSessionService)
                    prefs.edit()
                        .remove("session_start_at")
                        .remove(KEY_ACTIVE_SESSION_MODE)
                        .remove("strict_exit_unlock_at")
                        .apply()
                    if (sessionCompleted) {
                        val manager = getSystemService(NotificationManager::class.java)
                        manager.notify(COMPLETION_NOTIFICATION_ID, buildCompletionNotification())
                    }
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    SessionClock.clear(this@FocusSessionService)
                    stopSelf()
                    return
                }
            }

            val sessionStartedAt = prefs.getLong("session_start_at", 0L)
            val warningPhase = "${sessionStartedAt}:${prefs.getInt("pomodoro_current_round", 1)}:${prefs.getBoolean("pomodoro_is_break", false)}"
            val lastWarningPhase = prefs.getString(KEY_LAST_WARNING_PHASE, null)
            if (remaining in 1L..60_000L &&
                sessionStartedAt > 0L &&
                System.currentTimeMillis() - sessionStartedAt > 5_000L &&
                lastWarningPhase != warningPhase
            ) {
                // Use a stable session/phase identity; the mirrored wall deadline
                // may be refreshed for display and is not a warning identity.
                prefs.edit().putString(KEY_LAST_WARNING_PHASE, warningPhase).apply()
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
            val nextCheck = if (isStrictSession()) {
                ACCESSIBILITY_HEALTH_CHECK_INTERVAL_MS
            } else {
                NOTIFICATION_REFRESH_MS
            }
            handler.postDelayed(this, minOf(remaining, nextCheck))
        }
    }

    private fun advancePomodoroPhase(playCue: Boolean = true): Boolean {
        if (!prefs.getBoolean("pomodoro_enabled", false)) return false

        val next = PomodoroPhaseLogic.next(
            currentRound = prefs.getInt("pomodoro_current_round", 1),
            isBreak = prefs.getBoolean("pomodoro_is_break", false),
            totalRounds = prefs.getInt("pomodoro_rounds", 4),
            focusMinutes = prefs.getInt("pomodoro_focus_minutes", 25),
            breakMinutes = prefs.getInt("pomodoro_break_minutes", 5)
        ) ?: return false

        val advanced = SessionClock.appendPhaseDuration(
            context = this,
            durationMillis = next.durationMinutes * 60_000L
        ) { editor ->
            editor
                .putBoolean("pomodoro_is_break", next.isBreak)
                .putInt("pomodoro_current_round", next.round)
        }
        if (!advanced) return false

        if (playCue) {
            FocusSoundController.play(
                this,
                if (next.isBreak) FocusSoundController.Cue.BREAK else FocusSoundController.Cue.FOCUS
            )
        }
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
                .remove("session_start_at")
                .remove(KEY_ACTIVE_SESSION_MODE)
                .remove("strict_exit_unlock_at")
                .putBoolean("session_mute_blocked_notifications", false)
                .putBoolean("pomodoro_enabled", false)
                .apply()
            stopForeground(STOP_FOREGROUND_REMOVE)
            SessionClock.clear(this)
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_STOP) {
            if (isStrictSession()) {
                // Ignore stale in-app stop intents; the commitment countdown
                // remains responsible for normal session completion.
                val remaining = SessionClock.remainingMillis(this) / 1000L
                val time = String.format(Locale.getDefault(), "%02d:%02d", remaining / 60L, remaining % 60L)
                getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(time))
                return START_STICKY
            }
            val sessionCompleted = PomodoroSessionCompletionPolicy.isCompleted(
                deadlineExpired = SessionClock.isExpired(this),
                pomodoroEnabled = prefs.getBoolean("pomodoro_enabled", false),
                currentRound = prefs.getInt("pomodoro_current_round", 1),
                isBreak = prefs.getBoolean("pomodoro_is_break", false),
                totalRounds = prefs.getInt("pomodoro_rounds", 4),
                focusMinutes = prefs.getInt("pomodoro_focus_minutes", 25),
                breakMinutes = prefs.getInt("pomodoro_break_minutes", 5)
            )
            FocusStatsManager.finish(this, completed = sessionCompleted)
            prefs.edit().remove(KEY_ACTIVE_SESSION_MODE).apply()
            handler.removeCallbacks(tick)
            stopForeground(STOP_FOREGROUND_REMOVE)
            SessionClock.clear(this)
            stopSelf()
            return START_NOT_STICKY
        }
        val endAt = prefs.getLong("session_end_at", 0L)
        if (endAt <= 0L) {
            // A sticky service restart can arrive without an active session.
            startForeground(NOTIFICATION_ID, buildNotification("00:00"))
            if (isStrictSession()) CommitmentUsageStore.reset(this)
            // Close stats while the start marker still exists. finish() removes it
            // atomically with the interrupted-session counters; deleting it first
            // would make finish() treat this as an already-closed session.
            FocusStatsManager.finish(this, completed = false)
            prefs.edit()
                .remove("session_start_at")
                .remove(KEY_ACTIVE_SESSION_MODE)
                .remove("strict_exit_unlock_at")
                .putBoolean("session_mute_blocked_notifications", false)
                .apply()
            SessionClock.clear(this)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        val remaining = SessionClock.remainingMillis(this)
        val seconds = remaining.coerceAtLeast(0L) / 1000L
        val time = String.format(Locale.getDefault(), "%02d:%02d", seconds / 60L, seconds % 60L)
        startForeground(NOTIFICATION_ID, buildNotification(time))
        handler.removeCallbacks(tick)
        armedEndElapsed = -1L // A delivered alarm is used up, so arm again.
        handler.post(tick)
        return START_STICKY
    }

    private fun armAlarms(remainingMillis: Long) {
        val endElapsed = SystemClock.elapsedRealtime() + remainingMillis
        if (!SessionAlarmPlan.needsRearm(armedEndElapsed, endElapsed)) return
        armedEndElapsed = if (SessionAlarms.schedule(this, remainingMillis)) {
            endElapsed
        } else {
            -1L // Retry on the next service tick if AlarmManager rejected scheduling.
        }
    }

    private fun stopSessionForInvalidClock() {
        handler.removeCallbacks(tick)
        FocusStatsManager.finish(this, completed = false)
        if (isStrictSession()) CommitmentUsageStore.reset(this)
        prefs.edit()
            .remove("session_start_at")
            .remove(KEY_ACTIVE_SESSION_MODE)
            .remove("strict_exit_unlock_at")
            .putBoolean("session_mute_blocked_notifications", false)
            .apply()
        SessionClock.clear(this)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun stopCommitmentForAccessibilityLoss() {
        handler.removeCallbacks(tick)
        FocusStatsManager.finish(this, completed = false)
        CommitmentUsageStore.reset(this)
        prefs.edit()
            .remove("session_start_at")
            .remove(KEY_ACTIVE_SESSION_MODE)
            .remove("strict_exit_unlock_at")
            .putBoolean("session_mute_blocked_notifications", false)
            .apply()
        SessionClock.clear(this)

        getSystemService(NotificationManager::class.java).notify(
            ACCESSIBILITY_LOST_NOTIFICATION_ID,
            buildCommitmentAccessibilityLostNotification()
        )
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun buildCommitmentAccessibilityLostNotification(): Notification {
        val open = Intent(this, MainActivity::class.java)
        val pending = PendingIntent.getActivity(
            this,
            3,
            open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            Notification.Builder(this)
        }
        return builder
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("توقف وضع الالتزام")
            .setContentText("انقطعت خدمة حظر التطبيقات؛ أوقف FocusGate الجلسة حتى لا تستمر دون حماية.")
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            !getSystemService(android.app.AlarmManager::class.java).canScheduleExactAlarms()
        ) {
            warnings.add("تنبيه مراحل الجلسة قد يتأخر أثناء نوم الهاتف؛ إذن المنبّهات الدقيقة غير متاح")
        }
        val mode = prefs.getString(KEY_ACTIVE_SESSION_MODE, prefs.getString("focus_mode", "study")) ?: "study"
        val appBlockingRequired = mode == MODE_STRICT ||
            (mode == MODE_BLOCKING && prefs.getBoolean(KEY_BLOCK_APPS_ENABLED, true))
        if (appBlockingRequired && !isAccessibilityBlockingEnabled()) {
            warnings.add("حظر التطبيقات غير مفعّل")
        }
        if (prefs.getBoolean("session_mute_blocked_notifications", false) &&
            !FocusServiceReadiness.isNotificationListenerReady(this)
        ) {
            warnings.add(
                if (!FocusServiceReadiness.isNotificationListenerSupported(this)) {
                    "تأجيل إشعارات التطبيقات غير مدعوم على هذا الجهاز"
                } else {
                    "تأجيل إشعارات التطبيقات غير متصل"
                }
            )
        }
        val blockedDomains = prefs.getStringSet("blocked_sites", emptySet()) ?: emptySet()
        val websitesRequired = mode == MODE_BLOCKING &&
            prefs.getBoolean(KEY_BLOCK_WEBSITES_ENABLED, false)
        if (websitesRequired) {
            when {
                blockedDomains.isEmpty() -> warnings.add("قائمة المواقع فارغة")
                !FocusServiceReadiness.isVpnReady(this) -> warnings.add("حظر المواقع يحتاج تشغيل VPN")
            }
        }
        return if (warnings.isEmpty()) {
            "الوقت المتبقي: $time"
        } else {
            warnings.joinToString(" · ") + " | " + time
        }
    }

    private fun isAccessibilityBlockingEnabled(): Boolean =
        FocusServiceReadiness.isAccessibilityReady(this)

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_STOP = "com.focusgate.app.STOP_SESSION"
        const val ACTION_TIMER_ALARM = "com.focusgate.app.SESSION_TIMER_ALARM"
        const val CHANNEL_ID = "focus_session"
        private const val NOTIFICATION_ID = 4107
        private const val COMPLETION_CHANNEL = "focus_session_complete_audio_v2"
        private const val COMPLETION_NOTIFICATION_ID = 4109
        private const val KEY_ACTIVE_SESSION_MODE = "active_session_mode"
        private const val MODE_BLOCKING = "determined"
        private const val MODE_STRICT = "strict"
        private const val KEY_BLOCK_APPS_ENABLED = "block_apps_enabled"
        private const val KEY_BLOCK_WEBSITES_ENABLED = "block_websites_in_session"
        private const val NOTIFICATION_REFRESH_MS = 60_000L
        private const val ACCESSIBILITY_HEALTH_CHECK_INTERVAL_MS = 2_000L
        private const val ACCESSIBILITY_LOSS_GRACE_MS = 6_000L
        private const val ACCESSIBILITY_LOST_NOTIFICATION_ID = 4110
        private const val KEY_LAST_WARNING_PHASE = "last_warning_phase"
    }
}
