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

    fun packagesInSlots(context: Context): List<String?> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return (0 until SLOT_COUNT).map { slot ->
            val packageName = prefs.getString(key(slot), null)?.trim()?.takeIf(String::isNotEmpty)
            if (packageName == null) {
                null
            } else {
                try {
                    packageName.takeIf { context.packageManager.getLaunchIntentForPackage(it) != null }
                } catch (_: Exception) {
                    null
                }
            }
        }
    }

    fun resolve(context: Context): Set<String> =
        packagesInSlots(context).filterNotNull().toSet()
}
