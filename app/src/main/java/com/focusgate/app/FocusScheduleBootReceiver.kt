package com.focusgate.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class FocusScheduleBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED" -> {
                // scheduleNext chooses exact or reminder-style inexact alarms
                // based on the current special app access state.
                FocusScheduleManager.scheduleNext(context)
            }
        }
    }
}
