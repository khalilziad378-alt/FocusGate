package com.focusgate.app

import android.app.NotificationManager
import android.content.Context
import android.content.Intent

/**
 * Global user-controlled pause for FocusGate's active work.
 * Android permissions remain user-controlled; app callbacks become no-ops while paused.
 */
object FocusRuntimeManager {
    const val KEY_ENABLED = "focusgate_runtime_enabled"
    private const val PREFS = "focusgate_settings"

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, true)

    fun setEnabled(context: Context, enabled: Boolean) {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
        // Notify the connected Accessibility service so its daily-limit poller
        // can stop immediately on pause and resume without a permanent wakeup loop.
        app.sendBroadcast(Intent(FocusBlockAccessibilityService.ACTION_REFRESH_USAGE_LIMITS).setPackage(app.packageName))

        if (!enabled) {
            val activeMode = prefs.getString(
                "active_session_mode",
                prefs.getString("focus_mode", "study")
            )
            // A partial stop can leave the statistics start marker or active-mode
            // marker even after the wall-clock deadline has already been cleared.
            val hasPersistedSession =
                prefs.getLong("session_start_at", 0L) > 0L ||
                prefs.getLong("session_end_at", 0L) > 0L ||
                prefs.getString("active_session_mode", null) != null
            if (hasPersistedSession) {
                FocusStatsManager.finish(app, completed = false)
            }
            if (activeMode == "strict") CommitmentUsageStore.reset(app)
            prefs.edit()
                .remove("session_start_at")
                .remove("active_session_mode")
                .remove("strict_exit_unlock_at")
                .putBoolean("session_mute_blocked_notifications", false)
                .putBoolean("pomodoro_enabled", false)
                .apply()
            // Clears wall-clock and monotonic deadlines together under SessionClock's lock.
            SessionClock.clear(app)
            FocusServiceReadiness.markVpnStopped(app)

            FocusSoundController.stopAll()
            app.stopService(Intent(app, FocusSessionService::class.java))
            app.stopService(Intent(app, VpnDnsBlockService::class.java))
            val notifications = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notifications.cancel(4107)
            notifications.cancel(4201)
        }
        FocusScheduleManager.scheduleNext(app)
    }
}
