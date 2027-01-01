package com.focusgate.app

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process
import org.json.JSONObject
import kotlin.math.abs

data class AppUsageLimit(
    val packageName: String,
    val minutesPerDay: Int = 0,
    val launchesPerDay: Int = 0
)

internal object UsageLimitPolicy {
    /** Launch counters are collected only for explicitly configured limits. */
    fun shouldRecordLaunch(featureEnabled: Boolean, launchesPerDay: Int): Boolean =
        featureEnabled && launchesPerDay > 0

    /** The configured number is the allowed count; the next launch exceeds it. */
    fun isLaunchLimitReached(launchesToday: Int, launchesPerDay: Int): Boolean =
        launchesPerDay > 0 && launchesToday > launchesPerDay

    /** Saturate at one over the quota so corrupt/extreme counts cannot overflow. */
    fun nextLaunchCount(launchesToday: Int, launchesPerDay: Int): Int {
        if (launchesPerDay <= 0) return 0
        return if (launchesToday >= launchesPerDay) launchesPerDay + 1
        else launchesToday.coerceAtLeast(0) + 1
    }
}

object UsageLimitManager {
    private const val PREFS = "focusgate_settings"
    private const val KEY_LIMITS = "app_usage_limits"
    private const val KEY_COUNTS = "app_launch_counts"
    private const val KEY_COUNTS_DAY = "app_launch_counts_day"
    // Finds an app that was already open when the day began.
    private const val EVENT_LOOKBACK_MS = 24 * 60 * 60 * 1000L
    private const val REREAD_MS = 2_000L
    private const val CLOCK_JITTER_MS = 60_000L
    private val readers = HashMap<String, Pair<ForegroundTime, Long>>()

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

        val previousLaunchLimit = all(context)
            .firstOrNull { it.packageName == limit.packageName }
            ?.launchesPerDay ?: 0
        val minutes = limit.minutesPerDay.coerceIn(0, 1440)
        val launches = limit.launchesPerDay.coerceIn(0, 500)
        if (minutes == 0 && launches == 0) {
            json.remove(limit.packageName)
        } else {
            json.put(limit.packageName, JSONObject()
                .put("minutes", minutes)
                .put("launches", launches))
        }

        val editor = prefs.edit().putString(KEY_LIMITS, json.toString())
        // A new launch limit must start from zero; historical observations made
        // before the owner selected this app are not part of its quota.
        if (launches == 0 || previousLaunchLimit == 0) {
            removeLaunchCount(editor, prefs, limit.packageName)
        }
        editor.apply()
        if (prefs.getBoolean("usage_limits_enabled", false)) {
            pruneLaunchCounts(context, all(context))
        }
    }

    fun recordLaunch(context: Context, packageName: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean("usage_limits_enabled", false)) {
            // Also erase unscoped counters left by older versions, but avoid a
            // write on every foreground transition once the data is gone.
            if (prefs.contains(KEY_COUNTS) || prefs.contains(KEY_COUNTS_DAY)) {
                prefs.edit().remove(KEY_COUNTS).remove(KEY_COUNTS_DAY).apply()
            }
            return
        }

        val limits = all(context)
        // Prune any legacy/unselected package counters before deciding whether
        // the package which just entered foreground has a launch limit.
        pruneLaunchCounts(context, limits)
        val launchLimit = limits.firstOrNull { it.packageName == packageName }?.launchesPerDay ?: 0
        if (!UsageLimitPolicy.shouldRecordLaunch(true, launchLimit)) return

        val today = todayKey(context)
        val currentDay = prefs.getString(KEY_COUNTS_DAY, null)
        val counts = if (currentDay == today) {
            try { JSONObject(prefs.getString(KEY_COUNTS, "{}") ?: "{}") }
            catch (_: Exception) { JSONObject() }
        } else JSONObject()

        counts.put(
            packageName,
            UsageLimitPolicy.nextLaunchCount(counts.optInt(packageName, 0), launchLimit)
        )
        prefs.edit()
            .putString(KEY_COUNTS_DAY, today)
            .putString(KEY_COUNTS, counts.toString())
            .apply()
    }

    private fun removeLaunchCount(
        editor: android.content.SharedPreferences.Editor,
        prefs: android.content.SharedPreferences,
        packageName: String
    ) {
        val counts = try {
            JSONObject(prefs.getString(KEY_COUNTS, "{}") ?: "{}")
        } catch (_: Exception) {
            JSONObject()
        }
        counts.remove(packageName)
        if (counts.length() == 0) {
            editor.remove(KEY_COUNTS).remove(KEY_COUNTS_DAY)
        } else {
            editor.putString(KEY_COUNTS, counts.toString())
        }
    }

    private fun pruneLaunchCounts(
        context: Context,
        configuredLimits: List<AppUsageLimit> = all(context)
    ) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val currentDay = prefs.getString(KEY_COUNTS_DAY, null)
        if (currentDay != todayKey(context)) {
            if (prefs.contains(KEY_COUNTS) || prefs.contains(KEY_COUNTS_DAY)) {
                prefs.edit().remove(KEY_COUNTS).remove(KEY_COUNTS_DAY).apply()
            }
            return
        }
        val allowedPackages = configuredLimits.asSequence()
            .filter { it.launchesPerDay > 0 }
            .map { it.packageName }
            .toSet()
        val counts = try {
            JSONObject(prefs.getString(KEY_COUNTS, "{}") ?: "{}")
        } catch (_: Exception) {
            JSONObject()
        }
        val staleKeys = mutableListOf<String>()
        val keys = counts.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (key !in allowedPackages) staleKeys.add(key)
        }
        if (staleKeys.isEmpty()) return
        staleKeys.forEach(counts::remove)
        val editor = prefs.edit()
        if (counts.length() == 0) {
            editor.remove(KEY_COUNTS).remove(KEY_COUNTS_DAY)
        } else {
            editor.putString(KEY_COUNTS, counts.toString())
        }
        editor.apply()
    }

    fun launchesToday(context: Context, packageName: String): Int {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getString(KEY_COUNTS_DAY, null) != todayKey(context)) return 0
        return try {
            JSONObject(prefs.getString(KEY_COUNTS, "{}") ?: "{}")
                .optInt(packageName, 0)
                .coerceAtLeast(0)
                .coerceAtMost(501)
        } catch (_: Exception) {
            0
        }
    }

    fun usedMillisToday(context: Context, packageName: String): Long {
        if (!isUsageAccessGranted(context)) return 0L
        val manager = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val now = System.currentTimeMillis()
        // Android moves usage records when the device clock changes, so express
        // the trusted day in the current clock's terms.
        val dayStart = UsageLimitDayClock.dayStartMillis(context) +
            (now - UsageLimitDayClock.trustedNowMillis(context))
        return synchronized(readers) {
            // A new day or a changed clock starts again from the event history.
            val previous = readers[packageName]?.takeIf { (reader, readUntil) ->
                abs(reader.from - dayStart) < CLOCK_JITTER_MS && readUntil <= now
            }
            val reader = previous?.first ?: ForegroundTime(packageName, dayStart)
            // Later checks read only new events, plus a little overlap for late ones.
            val begin = previous?.second?.minus(REREAD_MS) ?: (dayStart - EVENT_LOOKBACK_MS)
            try {
                val events = manager.queryEvents(begin, now)
                val event = UsageEvents.Event()
                while (events.getNextEvent(event)) {
                    reader.add(event.eventType, event.timeStamp, event.packageName, event.className)
                }
                readers[packageName] = reader to now
                reader.total(now)
            } catch (_: Exception) {
                readers.remove(packageName)
                0L
            }
        }
    }

    fun isDailyLaunchLimitReached(context: Context, packageName: String): Boolean {
        if (!context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean("usage_limits_enabled", false)
        ) return false
        val limit = all(context).firstOrNull { it.packageName == packageName } ?: return false
        return UsageLimitPolicy.isLaunchLimitReached(
            launchesToday(context, packageName),
            limit.launchesPerDay
        )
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
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val editor = prefs.edit().putBoolean("usage_limits_enabled", enabled)
        if (!enabled) {
            // Disabling collection also removes the daily launch observations.
            editor.remove(KEY_COUNTS).remove(KEY_COUNTS_DAY)
            // Drop incremental cursors; re-enabling reconstructs today's totals
            // from the day boundary instead of resuming a stale in-memory reader.
            synchronized(readers) { readers.clear() }
        }
        editor.apply()
        if (enabled) pruneLaunchCounts(app)
        // Wake the connected service only when the setting changes; it will
        // schedule or remove its polling callback based on the new preference.
        app.sendBroadcast(
            android.content.Intent(FocusBlockAccessibilityService.ACTION_REFRESH_USAGE_LIMITS)
                .setPackage(app.packageName)
        )
    }

    private fun todayKey(context: Context): String = UsageLimitDayClock.dayKey(context)
}
