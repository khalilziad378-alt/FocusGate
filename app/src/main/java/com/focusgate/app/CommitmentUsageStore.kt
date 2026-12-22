package com.focusgate.app

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import org.json.JSONObject

/**
 * Persists per-app foreground time for the current Commitment session.
 * The quota is cumulative per app, and is cleared only when a new Commitment
 * session starts or the active session completes.
 */
internal object CommitmentUsageStore {
    private const val PREFS_NAME = "focusgate_settings"
    private const val KEY_USAGE_JSON = "commitment_app_usage_ms"

    fun timeLimitedPackages(context: Context): Set<String> {
        val packageManager = context.packageManager

        fun resolve(intent: Intent): String? = try {
            packageManager.resolveActivity(intent, 0)?.activityInfo?.packageName
        } catch (_: Exception) {
            null
        }

        val phonePackage = resolve(Intent(Intent.ACTION_DIAL))
        val messagingIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MESSAGING)
        val messagingPackage = resolve(messagingIntent)
        val smsPackage = resolve(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")))

        val whatsappPackages = listOf("com.whatsapp", "com.whatsapp.w4b")
            .filterTo(linkedSetOf()) { packageName ->
                try {
                    packageManager.getLaunchIntentForPackage(packageName) != null
                } catch (_: Exception) {
                    false
                }
            }

        val essential = EssentialAppPackages.resolve(context) + FocusBlockPolicy.essentialPackages
        return CommitmentUsagePolicy.timeLimitedPackages(
            selectedOptionalApps = CommitmentAppSlots.resolve(context),
            installedWhatsAppPackages = whatsappPackages,
            essentialPackages = essential,
            phonePackage = phonePackage,
            messagingPackage = messagingPackage,
            smsPackage = smsPackage
        )
    }

    @Synchronized
    fun addUsage(context: Context, packageName: String, elapsedMillis: Long) {
        if (elapsedMillis <= 0L) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val usage = readUsage(prefs.getString(KEY_USAGE_JSON, null))
        val current = usage.optLong(packageName, 0L).coerceAtLeast(0L)
        val updated = if (Long.MAX_VALUE - current < elapsedMillis) {
            Long.MAX_VALUE
        } else {
            current + elapsedMillis
        }
        usage.put(packageName, updated)
        prefs.edit().putString(KEY_USAGE_JSON, usage.toString()).apply()
    }

    fun usedMillis(context: Context, packageName: String): Long {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_USAGE_JSON, null)
        return readUsage(raw).optLong(packageName, 0L).coerceAtLeast(0L)
    }

    fun isLimitReached(context: Context, packageName: String): Boolean =
        CommitmentUsagePolicy.isLimitReached(usedMillis(context, packageName))

    fun remainingMillis(context: Context, packageName: String): Long =
        CommitmentUsagePolicy.remainingMillis(usedMillis(context, packageName))

    fun reset(context: Context) {
        val editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
        appendReset(editor)
        editor.apply()
    }

    /** Stages a Commitment quota reset in a caller-owned preferences transaction. */
    internal fun appendReset(editor: SharedPreferences.Editor) {
        editor.remove(KEY_USAGE_JSON)
            .putBoolean(FocusServiceReadiness.KEY_COMMITMENT_ACCESSIBILITY_LOST, false)
    }

    private fun readUsage(raw: String?): JSONObject = try {
        if (raw.isNullOrBlank()) JSONObject() else JSONObject(raw)
    } catch (_: Exception) {
        JSONObject()
    }
}
