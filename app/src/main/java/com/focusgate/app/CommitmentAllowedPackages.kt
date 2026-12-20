package com.focusgate.app

import android.content.Context
import android.content.Intent

/**
 * Apps available during Commitment mode. System essentials remain available;
 * the communication and navigation roles are resolved on the device instead
 * of assuming that every phone uses the same package names.
 */
internal object CommitmentAllowedPackages {
    fun resolve(context: Context): Set<String> {
        val allowed = EssentialAppPackages.resolve(context).toMutableSet()

        fun addResolved(intent: Intent) {
            try {
                context.packageManager.resolveActivity(intent, 0)
                    ?.activityInfo?.packageName?.let(allowed::add)
            } catch (_: Exception) {
                // Keep the other available roles if this one is not installed.
            }
        }

        addResolved(Intent(Intent.ACTION_DIAL))
        addResolved(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MESSAGING))
        addResolved(Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("smsto:")))

        listOf("com.whatsapp", "com.whatsapp.w4b").forEach { packageName ->
            try {
                if (context.packageManager.getLaunchIntentForPackage(packageName) != null) {
                    allowed.add(packageName)
                }
            } catch (_: Exception) {
                // WhatsApp is optional; do not fail Commitment mode if absent.
            }
        }
        // Add only the three optional apps selected by the owner before the session.
        allowed.addAll(CommitmentAppSlots.resolve(context))
        return allowed
    }
}
