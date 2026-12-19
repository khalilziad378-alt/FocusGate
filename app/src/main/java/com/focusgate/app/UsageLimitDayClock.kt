package com.focusgate.app

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Keeps the daily usage window tied to elapsed time during one boot. This
 * prevents changing the device clock or timezone mid-boot from resetting the
 * launch counter or moving the UsageStats query window.
 *
 * Android exposes no trusted offline wall clock. After reboot, the baseline
 * must be re-established from the device clock; that limitation is documented.
 */
internal object UsageLimitDayClock {
    private const val PREFS = "focusgate_settings"
    private const val KEY_ANCHOR_WALL = "usage_day_anchor_wall"
    private const val KEY_ANCHOR_ELAPSED = "usage_day_anchor_elapsed"
    private const val KEY_BOOT_COUNT = "usage_day_boot_count"
    private const val KEY_TIME_ZONE = "usage_day_timezone"

    fun trustedNowMillis(context: Context): Long {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val nowElapsed = SystemClock.elapsedRealtime()
        val bootCount = currentBootCount(app)
        val savedBoot = prefs.getInt(KEY_BOOT_COUNT, -1)
        val anchorWall = prefs.getLong(KEY_ANCHOR_WALL, 0L)
        val anchorElapsed = prefs.getLong(KEY_ANCHOR_ELAPSED, 0L)

        if (bootCount >= 0 && savedBoot == bootCount && anchorWall > 0L && anchorElapsed > 0L) {
            return trustedNowFromElapsed(anchorWall, anchorElapsed, nowElapsed)
        }

        val nowWall = System.currentTimeMillis()
        prefs.edit()
            .putLong(KEY_ANCHOR_WALL, nowWall)
            .putLong(KEY_ANCHOR_ELAPSED, nowElapsed)
            .putInt(KEY_BOOT_COUNT, bootCount)
            .putString(KEY_TIME_ZONE, TimeZone.getDefault().id)
            .apply()
        return nowWall
    }

    fun timeZone(context: Context): TimeZone {
        val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_TIME_ZONE, null)
        return if (saved.isNullOrBlank()) TimeZone.getDefault() else TimeZone.getTimeZone(saved)
    }

    fun dayKey(context: Context): String {
        val trustedNow = trustedNowMillis(context)
        val formatter = SimpleDateFormat("yyyyMMdd", Locale.US).apply {
            timeZone = timeZone(context)
        }
        return formatter.format(Date(trustedNow))
    }

    fun dayStartMillis(context: Context): Long {
        val trustedNow = trustedNowMillis(context)
        val calendar = Calendar.getInstance(timeZone(context)).apply {
            timeInMillis = trustedNow
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return calendar.timeInMillis
    }

    internal fun trustedNowFromElapsed(
        anchorWallMillis: Long,
        anchorElapsedMillis: Long,
        nowElapsedMillis: Long
    ): Long = anchorWallMillis + (nowElapsedMillis - anchorElapsedMillis).coerceAtLeast(0L)

    private fun currentBootCount(context: Context): Int = try {
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
    } catch (_: Exception) {
        -1
    }
}
