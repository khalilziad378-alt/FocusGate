package com.focusgate.app

import android.annotation.SuppressLint
import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.provider.Settings
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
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
    private var homePackage: String? = null
    private var inputMethodPackage: String? = null
    private var transientPackagesReadAt = -1L
    private val handler = Handler(Looper.getMainLooper())
    private var readinessHeartbeatStarted = false
    private val readinessHeartbeat = object : Runnable {
        override fun run() {
            if (!readinessHeartbeatStarted) return
            FocusServiceReadiness.refreshAccessibilityHeartbeat(this@FocusBlockAccessibilityService)
            handler.postDelayed(this, FocusServiceReadiness.HEARTBEAT_INTERVAL_MS)
        }
    }
    private val essentialPackages by lazy { EssentialAppPackages.resolve(this) }
    private val usageWorkerThreadLazy = lazy { HandlerThread("FocusGate-UsageStats").apply { start() } }
    private val usageWorkerHandler by lazy { Handler(usageWorkerThreadLazy.value.looper) }
    private val usageChecksPending = ConcurrentHashMap.newKeySet<String>()
    private val commitmentUsageTracker = CommitmentUsageTracker()
    private var commitmentLimitPackages: Set<String>? = null
    private var trackedCommitmentSessionStartedAt = 0L

    private val commitmentUsageTicker = object : Runnable {
        override fun run() {
            val sessionPrefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
            val activeMode = sessionPrefs.getString(KEY_ACTIVE_SESSION_MODE, MODE_STUDY) ?: MODE_STUDY
            if (activeMode != MODE_STRICT || SessionClock.remainingMillis(this@FocusBlockAccessibilityService) <= 0L) {
                persistCommitmentUsage(commitmentUsageTracker.stop(SystemClock.elapsedRealtime()))
                commitmentLimitPackages = null
                return
            }

            val currentSessionStartedAt = sessionPrefs.getLong(KEY_SESSION_STARTED_AT, 0L)
            if (currentSessionStartedAt != trackedCommitmentSessionStartedAt) {
                // A new session may begin before the previous ticker callback
                // runs. Never charge the old app interval to the new session.
                commitmentUsageTracker.reset()
                commitmentLimitPackages = null
                trackedCommitmentSessionStartedAt = currentSessionStartedAt
                lastForegroundPackage?.let(::handleCommitmentAppUsage)
                return
            }

            persistCommitmentUsage(commitmentUsageTracker.checkpoint(SystemClock.elapsedRealtime()))
            val currentPackage = commitmentUsageTracker.activePackage()
            if (currentPackage != null &&
                CommitmentUsageStore.isLimitReached(this@FocusBlockAccessibilityService, currentPackage)
            ) {
                commitmentUsageTracker.stop(SystemClock.elapsedRealtime())
                blockForegroundPackage(currentPackage, "استهلاك ساعة الاستخدام المسموحة خلال جلسة الالتزام")
                return
            }
            if (currentPackage != null) {
                handler.postDelayed(this, COMMITMENT_USAGE_TICK_MS)
            }
        }
    }

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                persistCommitmentUsage(commitmentUsageTracker.stop(SystemClock.elapsedRealtime()))
                handler.removeCallbacks(commitmentUsageTicker)
            }
        }
    }
    private var screenOffReceiverRegistered = false

    private val usageLimitPoller = object : Runnable {
        override fun run() {
            if (!shouldRunUsageLimitPoller()) return
            val target = lastForegroundPackage
            if (!target.isNullOrBlank() && !isSafetyExempt(target)) {
                checkDailyTimeLimitInBackground(target)
            }
            if (shouldRunUsageLimitPoller()) {
                handler.postDelayed(this, USAGE_LIMIT_POLL_MS)
            }
        }
    }

    private val usageSettingsReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshUsageLimitPoller()
        }
    }
    private var usageSettingsReceiverRegistered = false

    private fun shouldRunUsageLimitPoller(): Boolean =
        FocusRuntimeManager.isEnabled(this) &&
            getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .getBoolean("usage_limits_enabled", false)

    private fun refreshUsageLimitPoller() {
        handler.removeCallbacks(usageLimitPoller)
        if (shouldRunUsageLimitPoller()) {
            handler.postDelayed(usageLimitPoller, USAGE_LIMIT_POLL_MS)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        readinessHeartbeatStarted = true
        FocusServiceReadiness.markAccessibilityConnected(this)
        handler.removeCallbacks(readinessHeartbeat)
        handler.postDelayed(readinessHeartbeat, FocusServiceReadiness.HEARTBEAT_INTERVAL_MS)
        persistCommitmentUsage(commitmentUsageTracker.stop(SystemClock.elapsedRealtime()))
        commitmentUsageTracker.reset()
        handler.removeCallbacks(commitmentUsageTicker)
        commitmentLimitPackages = null
        refreshUsageLimitPoller()
    }

    override fun onCreate() {
        super.onCreate()
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(screenOffReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(screenOffReceiver, filter)
        }
        screenOffReceiverRegistered = true

        val usageFilter = IntentFilter(ACTION_REFRESH_USAGE_LIMITS)
        registerUsageSettingsReceiver(usageFilter)
        usageSettingsReceiverRegistered = true
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    @Suppress("DEPRECATION")
    private fun registerUsageSettingsReceiver(filter: IntentFilter) {
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(usageSettingsReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            // Legacy Android has no export flag; the signature permission restricts senders.
            registerReceiver(usageSettingsReceiver, filter, PERMISSION_INTERNAL_BROADCAST, null)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!FocusRuntimeManager.isEnabled(this)) return
        val eventType = event?.eventType ?: return
        // TYPE_WINDOWS_CHANGED describes system window-management changes;
        // its packageName is not a reliable foreground-application transition.
        if (eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return

        val sessionPrefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val sessionRemaining = SessionClock.remainingMillis(this)
        val dailyLimitsEnabled = sessionPrefs.getBoolean("usage_limits_enabled", false)
        val mode = sessionPrefs.getString(KEY_MODE, MODE_STUDY) ?: MODE_STUDY
        val sessionMode = sessionPrefs.getString(KEY_ACTIVE_SESSION_MODE, mode) ?: mode
        val invalidCommitmentClock = FocusModePolicy.shouldHoldCommitmentDuringInvalidClock(
            sessionMode = sessionMode,
            sessionStartedAt = sessionPrefs.getLong(KEY_SESSION_STARTED_AT, 0L),
            hasSessionEndMarker = sessionPrefs.getLong("session_end_at", 0L) > 0L,
            sessionRemainingMillis = sessionRemaining,
            deadlineExpired = SessionClock.isExpired(this)
        )
        if (sessionRemaining <= 0L && !dailyLimitsEnabled && !invalidCommitmentClock) return
        val nowWallClock = System.currentTimeMillis()
        val sessionActive = invalidCommitmentClock || FocusModePolicy.shouldBlockApps(
            sessionMode = sessionMode,
            sessionEndAt = nowWallClock + sessionRemaining,
            now = nowWallClock,
            blockAppsEnabled = sessionPrefs.getBoolean(KEY_BLOCK_APPS_ENABLED, true)
        )

        val foregroundPackage = event.packageName?.toString() ?: return
        // Keyboards, panels and popups cover an app without leaving it.
        val transientWindow = isTransientWindow(foregroundPackage)
        if (TransientWindowPolicy.isNewEntry(
                lastForegroundPackage, foregroundPackage, transientWindow
            )
        ) {
            lastForegroundPackage = foregroundPackage
            UsageLimitManager.recordLaunch(applicationContext, foregroundPackage)
        }

        val safetyExempt = isSafetyExempt(foregroundPackage)
        val commitmentTimeLimitBlocked = if (transientWindow) {
            false // Keep counting the app underneath, for example while typing in it.
        } else if (
            sessionActive && sessionMode == MODE_STRICT && !invalidCommitmentClock
        ) {
            handleCommitmentAppUsage(foregroundPackage)
        } else {
            // Preserve any last checkpoint, but do not accrue time while the
            // session clock is inconsistent and the foreground service is closing it.
            persistCommitmentUsage(commitmentUsageTracker.stop(SystemClock.elapsedRealtime()))
            handler.removeCallbacks(commitmentUsageTicker)
            commitmentLimitPackages = null
            false
        }
        val launchLimitBlocked = !transientWindow && !safetyExempt &&
            UsageLimitManager.isDailyLaunchLimitReached(applicationContext, foregroundPackage)
        val selectedPackages: Set<String> = if (sessionMode == MODE_STRICT) {
            CommitmentAllowedPackages.resolve(this)
        } else {
            sessionPrefs.getStringSet(KEY_ALLOWED, emptySet<String>())?.toSet() ?: emptySet()
        }
        // Commitment mode uses its basic communication roles plus the three
        // optional owner-selected slots. It never inherits the ordinary blocklist.
        val blockSelectedPackages = if (sessionMode == MODE_STRICT) false
            else sessionPrefs.getString(KEY_APP_LIST_MODE, MODE_ALLOW_LIST) == MODE_BLOCK_LIST
        val sessionBlocked = !transientWindow && sessionActive && FocusBlockPolicy.shouldBlockFromSelection(
            foregroundPackage,
            packageName,
            selectedPackages,
            blockSelectedPackages,
            essentialPackages
        )

        if (sessionBlocked || launchLimitBlocked || commitmentTimeLimitBlocked) {
            blockForegroundPackage(
                foregroundPackage,
                when {
                    commitmentTimeLimitBlocked -> "استهلاك ساعة الاستخدام المسموحة خلال جلسة الالتزام"
                    launchLimitBlocked -> "بلوغ عدد مرات الفتح اليومي"
                    else -> "جلسة التركيز"
                }
            )
        } else {
            lastBlockedPackage = null
            if (!transientWindow && !safetyExempt) checkDailyTimeLimitInBackground(foregroundPackage)
        }
    }

    private fun isTransientWindow(packageName: String): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (transientPackagesReadAt < 0L || now - transientPackagesReadAt > HOME_REFRESH_MS) {
            transientPackagesReadAt = now
            homePackage = resolveHomePackage()
            inputMethodPackage = resolveInputMethodPackage()
        }
        return TransientWindowPolicy.isTransient(packageName, homePackage, inputMethodPackage)
    }

    @Suppress("DEPRECATION")
    private fun resolveHomePackage(): String? = packageManager.resolveActivity(
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
        PackageManager.MATCH_DEFAULT_ONLY
    )?.activityInfo?.packageName

    private fun resolveInputMethodPackage(): String? {
        val component = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.DEFAULT_INPUT_METHOD
        ) ?: return null
        return component.substringBefore('/').takeIf { it.isNotBlank() }
    }

    private fun handleCommitmentAppUsage(foregroundPackage: String): Boolean {
        val now = SystemClock.elapsedRealtime()
        val sessionStartedAt = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
            .getLong(KEY_SESSION_STARTED_AT, 0L)
        if (sessionStartedAt != trackedCommitmentSessionStartedAt) {
            commitmentUsageTracker.reset()
            handler.removeCallbacks(commitmentUsageTicker)
            commitmentLimitPackages = null
            trackedCommitmentSessionStartedAt = sessionStartedAt
        }
        val limitedPackages = commitmentLimitPackages
            ?: CommitmentUsageStore.timeLimitedPackages(this).also { commitmentLimitPackages = it }

        if (foregroundPackage !in limitedPackages) {
            persistCommitmentUsage(commitmentUsageTracker.stop(now))
            handler.removeCallbacks(commitmentUsageTicker)
            return false
        }

        persistCommitmentUsage(commitmentUsageTracker.switchTo(foregroundPackage, now))
        if (CommitmentUsageStore.isLimitReached(this, foregroundPackage)) {
            commitmentUsageTracker.stop(now)
            handler.removeCallbacks(commitmentUsageTicker)
            return true
        }

        handler.removeCallbacks(commitmentUsageTicker)
        handler.postDelayed(commitmentUsageTicker, COMMITMENT_USAGE_TICK_MS)
        return false
    }

    private fun persistCommitmentUsage(delta: CommitmentUsageDelta?) {
        if (delta != null) {
            CommitmentUsageStore.addUsage(this, delta.packageName, delta.elapsedMillis)
        }
    }

    private fun checkDailyTimeLimitInBackground(target: String) {
        if (!FocusRuntimeManager.isEnabled(this) ||
            !getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getBoolean("usage_limits_enabled", false) ||
            !usageChecksPending.add(target)
        ) return
        usageWorkerHandler.post {
            val reached = try {
                UsageLimitManager.isDailyTimeLimitReached(applicationContext, target)
            } catch (_: Exception) {
                false
            }
            usageChecksPending.remove(target)
            if (reached) {
                handler.post {
                    if (FocusRuntimeManager.isEnabled(this@FocusBlockAccessibilityService) &&
                        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getBoolean("usage_limits_enabled", false) &&
                        lastForegroundPackage == target && !isSafetyExempt(target)
                    ) {
                        blockForegroundPackage(target, "بلوغ حد الوقت اليومي")
                    }
                }
            }
        }
    }

    private fun isSafetyExempt(target: String): Boolean =
        FocusBlockPolicy.isSafetyExemptPackage(target, packageName, essentialPackages)

    private fun blockForegroundPackage(target: String, reason: String) {
        val now = System.currentTimeMillis()
        val shouldShowMessage = target != lastBlockedPackage || now - lastBlockedAt >= DEBOUNCE_MS
        if (shouldShowMessage) {
            lastBlockedPackage = target
            lastBlockedAt = now
            Toast.makeText(
                applicationContext,
                "تم إيقاف التطبيق بسبب $reason.",
                Toast.LENGTH_SHORT
            ).show()
        }
        // Commitment blocks return to FocusGate's Commitment surface, so the
        // user sees the countdown and available essentials again. Android's
        // settings, emergency and recovery controls remain outside this policy.
        val sessionMode = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
            .getString(KEY_ACTIVE_SESSION_MODE, MODE_STUDY) ?: MODE_STUDY
        if (sessionMode == MODE_STRICT) {
            try {
                startActivity(
                    Intent(this, CommitmentHomeActivity::class.java).addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP
                    )
                )
                return
            } catch (_: Exception) {
                // Fall through to Android Home if the Commitment surface cannot be shown.
            }
        }

        // For ordinary blocking sessions, prefer the accessibility global action.
        // Fall back to Android's Home intent on vendors where it is not accepted.
        val movedHome = performGlobalAction(GLOBAL_ACTION_HOME)
        if (!movedHome) {
            try {
                startActivity(
                    Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_HOME)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Exception) {
                Toast.makeText(applicationContext, "تعذر إرجاع التطبيق إلى الشاشة الرئيسية.", Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onInterrupt() {
        // Android interrupts Accessibility feedback here; this does not mean
        // the service has disconnected. Keep foreground-time accounting alive.
        // A real disconnect is handled by onDestroy().
    }

    override fun onDestroy() {
        persistCommitmentUsage(commitmentUsageTracker.stop(SystemClock.elapsedRealtime()))
        handler.removeCallbacks(commitmentUsageTicker)
        if (screenOffReceiverRegistered) {
            try {
                unregisterReceiver(screenOffReceiver)
            } catch (_: Exception) {
                // The receiver may already have been unregistered by Android.
            }
            screenOffReceiverRegistered = false
        }
        readinessHeartbeatStarted = false
        handler.removeCallbacks(readinessHeartbeat)
        FocusServiceReadiness.markAccessibilityDisconnected(this)
        handler.removeCallbacks(usageLimitPoller)
        if (usageSettingsReceiverRegistered) {
            try {
                unregisterReceiver(usageSettingsReceiver)
            } catch (_: Exception) {
                // The receiver may already have been unregistered by Android.
            }
            usageSettingsReceiverRegistered = false
        }
        if (usageWorkerThreadLazy.isInitialized()) {
            usageWorkerHandler.removeCallbacksAndMessages(null)
            usageWorkerThreadLazy.value.quitSafely()
        }
        super.onDestroy()
    }

    companion object {
        private const val PREFS_NAME = "focusgate_settings"
        private const val KEY_SESSION_STARTED_AT = "session_start_at"
        private const val KEY_ALLOWED = "allowed_packages"
        private const val KEY_MODE = "focus_mode"
        private const val KEY_ACTIVE_SESSION_MODE = "active_session_mode"
        private const val KEY_BLOCK_APPS_ENABLED = "block_apps_enabled"
        private const val MODE_STRICT = "strict"
        private const val KEY_APP_LIST_MODE = "app_list_mode"
        private const val MODE_ALLOW_LIST = "allow"
        private const val MODE_BLOCK_LIST = "block"
        private const val MODE_STUDY = "study"
        private const val DEBOUNCE_MS = 900L
        const val ACTION_REFRESH_USAGE_LIMITS = "com.focusgate.app.REFRESH_USAGE_LIMITS"
        private const val PERMISSION_INTERNAL_BROADCAST = "com.focusgate.app.permission.INTERNAL_BROADCAST"
        private const val USAGE_LIMIT_POLL_MS = 15_000L
        private const val HOME_REFRESH_MS = 60_000L
        private const val COMMITMENT_USAGE_TICK_MS = 5_000L
    }
}
