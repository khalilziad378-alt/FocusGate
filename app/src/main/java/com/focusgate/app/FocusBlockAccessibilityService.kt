package com.focusgate.app

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import android.view.inputmethod.InputMethodManager

/**
 * Watches foreground package changes for active focus sessions and explicitly
 * enabled daily limits. It does not retrieve window content, text, passwords,
 * or screen hierarchy.
 */
class FocusBlockAccessibilityService : AccessibilityService() {
    private var lastBlockedPackage: String? = null
    private var lastBlockedAt = 0L
    private var lastForegroundPackage: String? = null

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return

        val sessionPrefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val endAt = sessionPrefs.getLong(KEY_END_AT, 0L)
        val mode = sessionPrefs.getString(KEY_MODE, MODE_STUDY) ?: MODE_STUDY
        val sessionActive = mode != MODE_STUDY && endAt > System.currentTimeMillis()

        val foregroundPackage = event.packageName?.toString() ?: return
        if (foregroundPackage != lastForegroundPackage) {
            lastForegroundPackage = foregroundPackage
            UsageLimitManager.recordLaunch(applicationContext, foregroundPackage)
        }

        val safetyExempt = !FocusBlockPolicy.shouldBlock(
            foregroundPackage,
            packageName,
            emptySet(),
            essentialPackages()
        )
        val usageLimitBlocked = !safetyExempt &&
            UsageLimitManager.isLimitReached(applicationContext, foregroundPackage)
        val sessionBlocked = sessionActive && FocusBlockPolicy.shouldBlock(
            foregroundPackage,
            packageName,
            sessionPrefs.getStringSet(KEY_ALLOWED, emptySet()) ?: emptySet(),
            essentialPackages()
        )

        if (!sessionBlocked && !usageLimitBlocked) {
            lastBlockedPackage = null
            return
        }

        val now = System.currentTimeMillis()
        if (foregroundPackage == lastBlockedPackage && now - lastBlockedAt < DEBOUNCE_MS) {
            return
        }

        lastBlockedPackage = foregroundPackage
        lastBlockedAt = now

        Toast.makeText(
            applicationContext,
            "هذا التطبيق محظور حاليًا بسبب جلسة التركيز أو بلوغ الحد اليومي.",
            Toast.LENGTH_SHORT
        ).show()
        // Return to the launcher instead of closing or taking control of the other app.
        performGlobalAction(GLOBAL_ACTION_HOME)
    }

    private fun essentialPackages(): Set<String> {
        val packages = FocusBlockPolicy.essentialPackages.toMutableSet()

        fun addResolvedPackage(intent: Intent) {
            try {
                packageManager.resolveActivity(intent, 0)?.activityInfo?.packageName?.let(packages::add)
            } catch (_: Exception) {
                // Keep the static essential package list if a role is unavailable.
            }
        }

        addResolvedPackage(Intent(Settings.ACTION_SETTINGS))
        addResolvedPackage(Intent(Intent.ACTION_DIAL))
        addResolvedPackage(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))

        // Keep every enabled input method available so the user can always type.
        try {
            val inputManager = getSystemService(InputMethodManager::class.java)
            inputManager?.enabledInputMethodList?.forEach { method ->
                packages.add(method.packageName)
            }
        } catch (_: Exception) {
            val defaultIme = Settings.Secure.getString(
                contentResolver,
                Settings.Secure.DEFAULT_INPUT_METHOD
            )?.substringBefore('/')
            if (!defaultIme.isNullOrBlank()) packages.add(defaultIme)
        }

        return packages
    }

    override fun onInterrupt() {
        // No spoken or audible feedback is produced by this service.
    }

    companion object {
        private const val PREFS_NAME = "focusgate_settings"
        private const val KEY_END_AT = "session_end_at"
        private const val KEY_ALLOWED = "allowed_packages"
        private const val KEY_MODE = "focus_mode"
        private const val MODE_STUDY = "study"
        private const val DEBOUNCE_MS = 900L
    }
}
