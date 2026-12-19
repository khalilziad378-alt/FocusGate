package com.focusgate.app

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class AppUsageLimit(
    val packageName: String,
    val minutesPerDay: Int = 0,
    val launchesPerDay: Int = 0
)

object UsageLimitManager {
    private const val PREFS = "focusgate_settings"
    private const val KEY_LIMITS = "app_usage_limits"
    private const val KEY_COUNTS = "app_launch_counts"
    private const val KEY_COUNTS_DAY = "app_launch_counts_day"

    fun isUsageAccessGranted(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        @Suppress("DEPRECATION")
        val mode = appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName
        )
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun all(context: Context): List<AppUsageLimit> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_LIMITS, null) ?: return emptyList()
        return try {
            val json = JSONObject(raw)
            buildList {
                val keys = json.keys()
                while (keys.hasNext()) {
                    val packageName = keys.next()
                    val item = json.optJSONObject(packageName) ?: continue
                    val minutes = item.optInt("minutes", 0).coerceIn(0, 1440)
                    val launches = item.optInt("launches", 0).coerceIn(0, 500)
                    if (minutes > 0 || launches > 0) {
                        add(AppUsageLimit(packageName, minutes, launches))
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun save(context: Context, limit: AppUsageLimit) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val json = try { JSONObject(prefs.getString(KEY_LIMITS, "{}") ?: "{}") }
        catch (_: Exception) { JSONObject() }

        val minutes = limit.minutesPerDay.coerceIn(0, 1440)
        val launches = limit.launchesPerDay.coerceIn(0, 500)
        if (minutes == 0 && launches == 0) {
            json.remove(limit.packageName)
        } else {
            json.put(limit.packageName, JSONObject()
                .put("minutes", minutes)
                .put("launches", launches))
        }
        prefs.edit().putString(KEY_LIMITS, json.toString()).apply()
    }

    fun recordLaunch(context: Context, packageName: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val today = todayKey()
        val currentDay = prefs.getString(KEY_COUNTS_DAY, null)
        val counts = if (currentDay == today) {
            try { JSONObject(prefs.getString(KEY_COUNTS, "{}") ?: "{}") }
            catch (_: Exception) { JSONObject() }
        } else JSONObject()

        counts.put(packageName, counts.optInt(packageName, 0) + 1)
        prefs.edit()
            .putString(KEY_COUNTS_DAY, today)
            .putString(KEY_COUNTS, counts.toString())
            .apply()
    }

    fun launchesToday(context: Context, packageName: String): Int {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getString(KEY_COUNTS_DAY, null) != todayKey()) return 0
        return try {
            JSONObject(prefs.getString(KEY_COUNTS, "{}") ?: "{}")
                .optInt(packageName, 0)
        } catch (_: Exception) {
            0
        }
    }

    fun usedMillisToday(context: Context, packageName: String): Long {
        if (!isUsageAccessGranted(context)) return 0L
        val manager = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val start = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        return try {
            manager.queryAndAggregateUsageStats(
                start,
                System.currentTimeMillis()
            )[packageName]?.totalTimeInForeground ?: 0L
        } catch (_: Exception) {
            0L
        }
    }

    fun isDailyLaunchLimitReached(context: Context, packageName: String): Boolean {
        if (!context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean("usage_limits_enabled", false)
        ) return false
        val limit = all(context).firstOrNull { it.packageName == packageName } ?: return false
        return limit.launchesPerDay > 0 &&
            launchesToday(context, packageName) > limit.launchesPerDay
    }

    fun isDailyTimeLimitReached(context: Context, packageName: String): Boolean {
        if (!context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean("usage_limits_enabled", false)
        ) return false
        val limit = all(context).firstOrNull { it.packageName == packageName } ?: return false
        return limit.minutesPerDay > 0 &&
            isUsageAccessGranted(context) &&
            usedMillisToday(context, packageName) >= limit.minutesPerDay * 60_000L
    }

    fun isLimitReached(context: Context, packageName: String): Boolean =
        isDailyLaunchLimitReached(context, packageName) ||
            isDailyTimeLimitReached(context, packageName)

    fun setEnabled(context: Context, enabled: Boolean) {
        val app = context.applicationContext
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean("usage_limits_enabled", enabled).apply()
        // Wake the connected service only when the setting changes; it will
        // schedule or remove its polling callback based on the new preference.
        app.sendBroadcast(
            android.content.Intent(FocusBlockAccessibilityService.ACTION_REFRESH_USAGE_LIMITS)
                .setPackage(app.packageName)
        )
    }

    private fun todayKey(): String =
        SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
}
