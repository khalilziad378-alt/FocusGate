package com.focusgate.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class FocusScheduleBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_BOOT_COMPLETED -> {
                // A reboot terminates foreground sessions. Close a persisted
                // session as interrupted before rebuilding its future alarms.
                val prefs = context.getSharedPreferences("focusgate_settings", Context.MODE_PRIVATE)
                if (prefs.getLong("session_end_at", 0L) > 0L) {
                    FocusStatsManager.finish(context, completed = false)
                    prefs.edit()
                        .remove("session_end_at")
                        .remove("active_session_mode")
                        .remove("strict_exit_unlock_at")
                        .apply()
                }
                SessionClock.clear(context)
                FocusProfileVpnController.stop(context)
                FocusScheduleManager.scheduleNext(context)
            }
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED" -> {
                FocusScheduleManager.scheduleNext(context)
            }
        }
    }
}
