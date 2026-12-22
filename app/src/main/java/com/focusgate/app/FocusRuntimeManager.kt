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

    /**
     * Persists the global stop and all session cleanup markers atomically.
     * The durable branch is intentionally used only for an explicit user stop;
     * ordinary timer/service cleanup continues to use asynchronous preferences writes.
     *
     * @return false when Android could not confirm that the stop was written to disk.
     */
    fun setEnabled(context: Context, enabled: Boolean): Boolean {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        val persisted = if (enabled) {
            prefs.edit().putBoolean(KEY_ENABLED, true).apply()
            true
        } else {
            val activeMode = prefs.getString(
                "active_session_mode",
                prefs.getString("focus_mode", "study")
            )
            SessionClock.clear(app, durable = true) { editor ->
                // Finalize statistics before removing their start marker, but
                // stage all changes in the same editor as the stopped clock.
                FocusStatsManager.finishIntoEditor(
                    app,
                    completed = false,
                    finishedAt = System.currentTimeMillis(),
                    editor = editor
                )
                if (activeMode == "strict") {
                    CommitmentUsageStore.appendReset(editor)
                }
                editor.putBoolean(KEY_ENABLED, false)
                    .remove("session_start_at")
                    .remove("active_session_mode")
                    .remove("strict_exit_unlock_at")
                    .putBoolean("session_mute_blocked_notifications", false)
                    .putBoolean("pomodoro_enabled", false)
            }
        }

        // Publish the new state only after the persisted stop has been attempted.
        app.sendBroadcast(
            Intent(FocusBlockAccessibilityService.ACTION_REFRESH_USAGE_LIMITS)
                .setPackage(app.packageName)
        )

        if (!enabled) {
            FocusServiceReadiness.markVpnStopped(app)
            FocusSoundController.stopAll()
            app.stopService(Intent(app, FocusSessionService::class.java))
            app.stopService(Intent(app, VpnDnsBlockService::class.java))
            val notifications =
                app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notifications.cancel(4107)
            notifications.cancel(4201)
        }
        FocusScheduleManager.scheduleNext(app)
        return persisted
    }
}
