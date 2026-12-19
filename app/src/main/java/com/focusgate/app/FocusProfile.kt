package com.focusgate.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class FocusProfile(
    val id: String,
    val name: String,
    val mode: String,
    val durationMinutes: Int,
    val allowedPackages: Set<String>,
    val appListMode: String = "allow",
    val blockedDomains: Set<String>,
    val pomodoroEnabled: Boolean,
    val focusMinutes: Int,
    val breakMinutes: Int,
    val rounds: Int,
    val scheduleEnabled: Boolean = false,
    val scheduleTimeMinutes: Int = 9 * 60,
    val scheduleDaysMask: Int = 0x7F,
    val durationSeconds: Int = durationMinutes.coerceIn(1, 720) * 60,
    val blockAppsEnabled: Boolean = true,
    val blockWebsitesEnabled: Boolean = false,
    val blockNotificationsEnabled: Boolean = false,
    val blockPomodoroEnabled: Boolean = false
)

object FocusProfileStore {
    private const val PREFS = "focusgate_settings"
    private const val KEY_PROFILES = "focus_profiles"
    private const val KEY_MODE = "focus_mode"
    private const val KEY_DURATION = "session_duration_minutes"
    private const val KEY_ALLOWED = "allowed_packages"
    private const val KEY_APP_LIST_MODE = "app_list_mode"
    private const val KEY_BLOCKED_DOMAINS = "blocked_sites"
    private const val KEY_PROFILE_ID = "selected_profile_id"

    fun all(context: Context): List<FocusProfile> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_PROFILES, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    add(item.toProfile())
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun save(context: Context, profile: FocusProfile) {
        val profiles = all(context).filterNot { it.id == profile.id } + profile
        persist(context, profiles)
    }

    fun delete(context: Context, id: String) {
        persist(context, all(context).filterNot { it.id == id })
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getString(KEY_PROFILE_ID, null) == id) {
            prefs.edit().remove(KEY_PROFILE_ID).apply()
        }
        FocusScheduleManager.scheduleNext(context)
    }

    fun createFromCurrent(context: Context, name: String): FocusProfile {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val profile = FocusProfile(
            id = System.currentTimeMillis().toString(36),
            name = name.trim().ifEmpty { "ملف تركيز جديد" }.take(32),
            mode = prefs.getString(KEY_MODE, "study") ?: "study",
            durationMinutes = prefs.getInt(KEY_DURATION, 25).coerceIn(1, 720),
            durationSeconds = prefs.getInt("session_duration_seconds", prefs.getInt(KEY_DURATION, 25) * 60)
                .coerceIn(1, SessionDuration.MAX_SECONDS),
            allowedPackages = prefs.getStringSet(KEY_ALLOWED, emptySet())?.toSet() ?: emptySet(),
            appListMode = prefs.getString(KEY_APP_LIST_MODE, "allow") ?: "allow",
            blockedDomains = prefs.getStringSet(KEY_BLOCKED_DOMAINS, emptySet())?.toSet() ?: emptySet(),
            pomodoroEnabled = prefs.getBoolean("pomodoro_enabled", false),
            blockAppsEnabled = prefs.getBoolean("block_apps_enabled", true),
            blockWebsitesEnabled = prefs.getBoolean("block_websites_in_session",
                (prefs.getStringSet(KEY_BLOCKED_DOMAINS, emptySet())?.isNotEmpty() == true)),
            blockNotificationsEnabled = prefs.getBoolean("mute_blocked_app_notifications", false),
            blockPomodoroEnabled = prefs.getBoolean("block_pomodoro_enabled", false),
            focusMinutes = prefs.getInt("pomodoro_focus_minutes", 25).coerceIn(1, 180),
            breakMinutes = prefs.getInt("pomodoro_break_minutes", 5).coerceIn(1, 60),
            rounds = prefs.getInt("pomodoro_rounds", 4).coerceIn(1, 12)
        )
        save(context, profile)
        return profile
    }

    fun apply(context: Context, profile: FocusProfile) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val editor = prefs.edit()
            .putString(KEY_MODE, profile.mode)
            .putInt(KEY_DURATION, (profile.durationSeconds.coerceIn(1, SessionDuration.MAX_SECONDS) + 59) / 60)
            .putInt("session_duration_seconds", profile.durationSeconds.coerceIn(1, SessionDuration.MAX_SECONDS))
            .putString(
                "session_duration_unit",
                when {
                    profile.durationSeconds % 3600 == 0 -> "hours"
                    profile.durationSeconds % 60 == 0 -> "minutes"
                    else -> "seconds"
                }
            )
            .putStringSet(KEY_ALLOWED, profile.allowedPackages)
            .putString(KEY_APP_LIST_MODE, if (profile.appListMode == "block") "block" else "allow")
            .putBoolean("pomodoro_enabled", profile.pomodoroEnabled)
            .putBoolean("block_apps_enabled", profile.blockAppsEnabled)
            .putBoolean("block_websites_in_session", profile.blockWebsitesEnabled)
            .putBoolean("mute_blocked_app_notifications", profile.blockAppsEnabled && profile.blockNotificationsEnabled)
            .putBoolean("block_pomodoro_enabled", profile.blockPomodoroEnabled)
            .putInt("pomodoro_focus_minutes", profile.focusMinutes.coerceIn(1, 180))
            .putInt("pomodoro_break_minutes", profile.breakMinutes.coerceIn(1, 60))
            .putInt("pomodoro_rounds", profile.rounds.coerceIn(1, 12))
            .putString(KEY_PROFILE_ID, profile.id)

        // The VPN website list is also a standalone app-wide feature. Only
        // replace that list when this profile explicitly includes website rules.
        if (profile.mode == "determined" && profile.blockWebsitesEnabled &&
            profile.blockedDomains.isNotEmpty()
        ) {
            editor.putStringSet(KEY_BLOCKED_DOMAINS, profile.blockedDomains)
        }
        editor.apply()
        FocusScheduleManager.scheduleNext(context)
    }

    fun update(context: Context, profile: FocusProfile) = save(context, profile)

    private fun persist(context: Context, profiles: List<FocusProfile>) {
        val array = JSONArray()
        profiles.forEach { profile -> array.put(profile.toJson()) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_PROFILES, array.toString()).apply()
    }

    private fun FocusProfile.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("mode", mode)
        put("durationMinutes", durationMinutes)
        put("durationSeconds", durationSeconds.coerceIn(1, SessionDuration.MAX_SECONDS))
        put("allowedPackages", JSONArray(allowedPackages.toList()))
        put("appListMode", if (appListMode == "block") "block" else "allow")
        put("blockedDomains", JSONArray(blockedDomains.toList()))
        put("pomodoroEnabled", pomodoroEnabled)
        put("focusMinutes", focusMinutes)
        put("breakMinutes", breakMinutes)
        put("rounds", rounds)
        put("scheduleEnabled", scheduleEnabled)
        put("scheduleTimeMinutes", scheduleTimeMinutes)
        put("scheduleDaysMask", scheduleDaysMask)
        put("blockAppsEnabled", blockAppsEnabled)
        put("blockWebsitesEnabled", blockWebsitesEnabled)
        put("blockNotificationsEnabled", blockNotificationsEnabled)
        put("blockPomodoroEnabled", blockPomodoroEnabled)
    }

    private fun JSONObject.toProfile(): FocusProfile {
        fun stringSet(key: String): Set<String> {
            val array = optJSONArray(key) ?: return emptySet()
            return buildSet {
                for (i in 0 until array.length()) {
                    array.optString(i).takeIf { it.isNotBlank() }?.let(::add)
                }
            }
        }
        val blockedDomains = stringSet("blockedDomains")
        return FocusProfile(
            id = optString("id"),
            name = optString("name", "ملف تركيز"),
            mode = optString("mode", "study").let {
                if (it in setOf("study", "determined", "strict")) it else "study"
            },
            durationMinutes = optInt("durationMinutes", 25).coerceIn(1, 720),
            durationSeconds = optInt(
                "durationSeconds",
                optInt("durationMinutes", 25).coerceIn(1, 720) * 60
            ).coerceIn(1, SessionDuration.MAX_SECONDS),
            allowedPackages = stringSet("allowedPackages"),
            appListMode = optString("appListMode", "allow").let { if (it == "block") "block" else "allow" },
            blockedDomains = blockedDomains,
            pomodoroEnabled = optBoolean("pomodoroEnabled", false),
            focusMinutes = optInt("focusMinutes", 25).coerceIn(1, 180),
            breakMinutes = optInt("breakMinutes", 5).coerceIn(1, 60),
            rounds = optInt("rounds", 4).coerceIn(1, 12),
            scheduleEnabled = optBoolean("scheduleEnabled", false),
            scheduleTimeMinutes = optInt("scheduleTimeMinutes", 540).coerceIn(0, 1439),
            scheduleDaysMask = optInt("scheduleDaysMask", 0x7F).and(0x7F),
            blockAppsEnabled = optBoolean("blockAppsEnabled", true),
            blockWebsitesEnabled = optBoolean("blockWebsitesEnabled", blockedDomains.isNotEmpty()),
            blockNotificationsEnabled = optBoolean("blockNotificationsEnabled", false),
            blockPomodoroEnabled = optBoolean("blockPomodoroEnabled", false)
        )
    }
}
