package com.focusgate.app

import android.content.Context

/**
 * Reads the three optional user-selected apps for Commitment mode.
 * The basic communication apps are resolved separately.
 */
internal object CommitmentAppSlots {
    const val SLOT_COUNT = 3
    private const val PREFS_NAME = "focusgate_settings"
    private const val KEY_PREFIX = "commitment_app_slot_"

    fun key(slot: Int): String {
        require(slot in 0 until SLOT_COUNT) { "Invalid Commitment app slot: $slot" }
        return KEY_PREFIX + (slot + 1)
    }

    /** Pure helper: ignore blank entries and anything beyond the three supported slots. */
    fun selectedPackages(values: List<String?>): Set<String> =
        values.take(SLOT_COUNT)
            .mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }
            .toSet()

    fun resolve(context: Context): Set<String> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = selectedPackages(
            (0 until SLOT_COUNT).map { slot -> prefs.getString(key(slot), null) }
        )
        return saved.filterTo(linkedSetOf()) { packageName ->
            try {
                context.packageManager.getLaunchIntentForPackage(packageName) != null
            } catch (_: Exception) {
                false
            }
        }
    }
}
