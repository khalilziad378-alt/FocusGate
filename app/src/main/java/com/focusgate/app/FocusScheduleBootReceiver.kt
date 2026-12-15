package com.focusgate.app

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class FocusScheduleBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> {
                val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S ||
                    manager.canScheduleExactAlarms()
                ) {
                    FocusScheduleManager.scheduleNext(context)
                } else {
                    FocusScheduleManager.scheduleNext(context)
                }
            }
        }
    }
}
