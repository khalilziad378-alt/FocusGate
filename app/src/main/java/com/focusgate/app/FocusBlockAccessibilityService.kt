package com.focusgate.app

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import java.util.concurrent.ConcurrentHashMap

/**
 * Watches foreground package changes for active focus sessions and explicitly
 * enabled daily limits. It does not retrieve window content, text, passwords,
 * or screen hierarchy.
 */
class FocusBlockAccessibilityService : AccessibilityService() {
    private var lastBlockedPackage: String? = null
    private var lastBlockedAt = 0L
    @Volatile private var lastForegroundPackage: String? = null
    private val handler = Handler(Looper.getMainLooper())
    private val usageWorker = HandlerThread("FocusGate-UsageStats").apply { start() }
    private val usageWorkerHandler = Handler(usageWorker.looper)
    private val usageChecksPending = ConcurrentHashMap.newKeySet<String>()

    private val usageLimitPoller = object : Runnable {
        override fun run() {
            val target = lastForegroundPackage
            if (!target.isNullOrBlank() && !isSafetyExempt(target)) {
                checkDailyTimeLimitInBackground(target)
            }
            handler.postDelayed(this, USAGE_LIMIT_POLL_MS)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        handler.removeCallbacks(usageLimitPoller)
        handler.postDelayed(usageLimitPoller, USAGE_LIMIT_POLL_MS)
    }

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

        val safetyExempt = isSafetyExempt(foregroundPackage)
        val launchLimitBlocked = !safetyExempt &&
            UsageLimitManager.isDailyLaunchLimitReached(applicationContext, foregroundPackage)
        val selectedPackages: Set<String> =
            sessionPrefs.getStringSet(KEY_ALLOWED, emptySet<String>())?.toSet() ?: emptySet()
        val blockSelectedPackages = sessionPrefs.getString(KEY_APP_LIST_MODE, MODE_ALLOW_LIST) == MODE_BLOCK_LIST
        val sessionBlocked = sessionActive && FocusBlockPolicy.shouldBlockFromSelection(
            foregroundPackage,
            packageName,
            selectedPackages,
            blockSelectedPackages,
            essentialPackages()
        )

        if (sessionBlocked || launchLimitBlocked) {
            blockForegroundPackage(
                foregroundPackage,
                if (launchLimitBlocked) "بلوغ عدد مرات الفتح اليومي" else "جلسة التركيز"
            )
        } else {
            lastBlockedPackage = null
            if (!safetyExempt) checkDailyTimeLimitInBackground(foregroundPackage)
        }
    }

    private fun checkDailyTimeLimitInBackground(target: String) {
        if (!usageChecksPending.add(target)) return
        usageWorkerHandler.post {
            val reached = try {
                UsageLimitManager.isDailyTimeLimitReached(applicationContext, target)
            } catch (_: Exception) {
                false
            }
            usageChecksPending.remove(target)
            if (reached) {
                handler.post {
                    if (lastForegroundPackage == target && !isSafetyExempt(target)) {
                        blockForegroundPackage(target, "بلوغ حد الوقت اليومي")
                    }
                }
            }
        }
    }

    private fun isSafetyExempt(target: String): Boolean =
        !FocusBlockPolicy.shouldBlock(target, packageName, emptySet(), essentialPackages())

    private fun blockForegroundPackage(target: String, reason: String) {
        val now = System.currentTimeMillis()
        if (target == lastBlockedPackage && now - lastBlockedAt < DEBOUNCE_MS) return

        lastBlockedPackage = target
        lastBlockedAt = now
        Toast.makeText(
            applicationContext,
            "تم إيقاف التطبيق بسبب $reason.",
            Toast.LENGTH_SHORT
        ).show()
        // Return to the launcher; do not close apps or interfere with emergency/system screens.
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

    override fun onDestroy() {
        handler.removeCallbacks(usageLimitPoller)
        usageWorkerHandler.removeCallbacksAndMessages(null)
        usageWorker.quitSafely()
        super.onDestroy()
    }

    companion object {
        private const val PREFS_NAME = "focusgate_settings"
        private const val KEY_END_AT = "session_end_at"
        private const val KEY_ALLOWED = "allowed_packages"
        private const val KEY_MODE = "focus_mode"
        private const val KEY_APP_LIST_MODE = "app_list_mode"
        private const val MODE_ALLOW_LIST = "allow"
        private const val MODE_BLOCK_LIST = "block"
        private const val MODE_STUDY = "study"
        private const val DEBOUNCE_MS = 900L
        private const val USAGE_LIMIT_POLL_MS = 15_000L
    }
}
