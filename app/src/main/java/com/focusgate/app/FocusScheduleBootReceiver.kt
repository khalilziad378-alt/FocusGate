package com.focusgate.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class FocusScheduleBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_BOOT_COMPLETED -> {
                // A reboot terminates foreground sessions. Detect the persisted
                // session from any of its markers, not only the wall-clock deadline:
                // a partial stop may already have cleared that deadline.
                val prefs = context.getSharedPreferences("focusgate_settings", Context.MODE_PRIVATE)
                val activeMode = prefs.getString("active_session_mode", null)
                val hasPersistedSession =
                    prefs.getLong("session_start_at", 0L) > 0L ||
                    prefs.getLong("session_end_at", 0L) > 0L ||
                    activeMode != null

                if (hasPersistedSession) {
                    // finish() is safe when the stats start marker was already cleared.
                    FocusStatsManager.finish(context, completed = false)
                    if (activeMode == "strict") {
                        // Usage belongs to the interrupted Commitment session only.
                        CommitmentUsageStore.reset(context)
                    }
                    prefs.edit()
                        .remove("session_start_at")
                        .remove("active_session_mode")
                        .remove("strict_exit_unlock_at")
                        .putBoolean("session_mute_blocked_notifications", false)
                        .putBoolean("pomodoro_enabled", false)
                        .apply()
                }

                SessionClock.clear(context)
                FocusProfileVpnController.stop(context)
                FocusScheduleManager.scheduleNext(context)
            }
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED" -> {
                // Session alarms use RTC_WAKEUP for AlarmClock visibility, while
                // SessionClock keeps the authoritative deadline in elapsed time.
                // Refresh the AlarmManager trigger after clock/time-zone edits.
                // Android broadcasts the exact-alarm action on grant; the helper
                // rechecks permission and safely falls back if access is absent.
                SessionAlarms.rescheduleActiveSession(context)
                FocusScheduleManager.scheduleNext(context)
            }
        }
    }
}
