package com.focusgate.app

import android.app.Notification
import android.content.ComponentName
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Optional notification filter for active blocking sessions.
 *
 * It checks the posting package/category and active FocusGate policy.
 * Alarm and call categories are preserved. Notification text, titles, and
 * content are never read or stored.
 */
internal object FocusNotificationPolicy {
    private const val MAX_SNOOZE_RECHECK_MS = 60_000L
    // Stable category value: CATEGORY_MISSED_CALL was added in API 31,
    // while this app supports Android 10 (API 29).

    /**
     * Recheck a snoozed notification at least once per minute. If the user ends
     * the session early, it will be shown again within one minute instead of
     * remaining hidden until the original session deadline.
     */
    fun snoozeDurationMillis(remainingMillis: Long): Long =
        remainingMillis.coerceIn(1L, MAX_SNOOZE_RECHECK_MS)

    fun shouldSuppress(
        packageName: String?,
        ownPackage: String,
        selectedPackages: Set<String>,
        blockSelectedPackages: Boolean,
        essentialPackages: Set<String>,
        enabled: Boolean,
        sessionActive: Boolean,
        notificationCategory: String? = null
    ): Boolean {
        if (!enabled || !sessionActive || packageName.isNullOrBlank()) return false
        if (notificationCategory == Notification.CATEGORY_ALARM ||
            notificationCategory == Notification.CATEGORY_CALL ||
            notificationCategory == "missed_call"
        ) return false
        return FocusBlockPolicy.shouldBlockFromSelection(
            packageName = packageName,
            ownPackage = ownPackage,
            selectedPackages = selectedPackages,
            blockSelectedPackages = blockSelectedPackages,
            essentialPackages = essentialPackages
        )
    }
}

class FocusGateNotificationListenerService : NotificationListenerService() {
    private val prefs by lazy { getSharedPreferences(PREFS_NAME, MODE_PRIVATE) }
    private val essentialPackages by lazy { EssentialAppPackages.resolve(this) }
    private val readinessHandler = Handler(Looper.getMainLooper())
    private var readinessHeartbeatStarted = false

    private val readinessHeartbeat = object : Runnable {
        override fun run() {
            if (!readinessHeartbeatStarted) return
            FocusServiceReadiness.refreshNotificationListenerHeartbeat()
            readinessHandler.postDelayed(this, FocusServiceReadiness.HEARTBEAT_INTERVAL_MS)
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        readinessHeartbeatStarted = true
        FocusServiceReadiness.markNotificationListenerConnected()
        readinessHandler.removeCallbacks(readinessHeartbeat)
        readinessHandler.postDelayed(readinessHeartbeat, FocusServiceReadiness.HEARTBEAT_INTERVAL_MS)
        // Existing notifications are filtered when the listener reconnects.
        activeNotifications?.forEach { suppressIfBlocked(it) }
    }

    override fun onListenerDisconnected() {
        readinessHeartbeatStarted = false
        readinessHandler.removeCallbacks(readinessHeartbeat)
        FocusServiceReadiness.markNotificationListenerDisconnected()
        super.onListenerDisconnected()
        // Android may disconnect a listener temporarily while its permission is
        // still granted. Ask the system to bind it again; readiness remains false
        // until onListenerConnected is actually called.
        try {
            NotificationListenerService.requestRebind(
                ComponentName(this, FocusGateNotificationListenerService::class.java)
            )
        } catch (_: Exception) {
            // A disabled listener or system restriction may reject the rebind.
        }
    }

    override fun onDestroy() {
        readinessHeartbeatStarted = false
        readinessHandler.removeCallbacks(readinessHeartbeat)
        FocusServiceReadiness.markNotificationListenerDisconnected()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        suppressIfBlocked(sbn)
    }

    private fun suppressIfBlocked(sbn: StatusBarNotification) {
        if (!FocusRuntimeManager.isEnabled(this)) return
        val filterEnabled = prefs.getBoolean(
            KEY_SESSION_FILTER_ENABLED,
            prefs.getBoolean(KEY_FILTER_ENABLED, false)
        )
        if (!filterEnabled) return
        val remainingMillis = SessionClock.remainingMillis(this)
        val sessionActive = remainingMillis > 0L
        if (!sessionActive) return

        val sessionMode = prefs.getString(
            KEY_ACTIVE_SESSION_MODE,
            prefs.getString(KEY_MODE, MODE_STUDY)
        ) ?: MODE_STUDY
        val appListMode = prefs.getString(KEY_APP_LIST_MODE, MODE_ALLOW_LIST) ?: MODE_ALLOW_LIST

        // Notification snoozing follows the active app-block policy. A
        // site-only or Pomodoro-only session has no app-blocked set to filter.
        if (sessionMode == MODE_STUDY) return
        if (sessionMode == MODE_BLOCKING &&
            !prefs.getBoolean(KEY_BLOCK_APPS_ENABLED, true)
        ) return

        val selectedPackages = if (sessionMode == MODE_STRICT) {
            CommitmentAllowedPackages.resolve(this)
        } else {
            prefs.getStringSet(KEY_ALLOWED, emptySet<String>())?.toSet() ?: emptySet()
        }
        if (sessionMode == MODE_BLOCKING && selectedPackages.isEmpty() && appListMode == MODE_BLOCK_LIST) return

        val shouldSuppress = FocusNotificationPolicy.shouldSuppress(
            packageName = sbn.packageName,
            ownPackage = packageName,
            selectedPackages = selectedPackages,
            blockSelectedPackages = sessionMode != MODE_STRICT && appListMode == MODE_BLOCK_LIST,
            essentialPackages = essentialPackages,
            enabled = true,
            sessionActive = sessionActive,
            notificationCategory = sbn.notification.category
        )
        if (!shouldSuppress) return

        try {
            // Snooze in short windows and re-evaluate the policy on re-post.
            // This lets notifications return promptly if the user ends the session early.
            snoozeNotification(sbn.key, FocusNotificationPolicy.snoozeDurationMillis(remainingMillis))
        } catch (_: SecurityException) {
            // Android may revoke listener access while the service is connected.
        } catch (_: IllegalArgumentException) {
            // The notification may disappear before snoozing is processed.
        }
    }

    companion object {
        private const val PREFS_NAME = "focusgate_settings"
        private const val KEY_FILTER_ENABLED = "mute_blocked_app_notifications"
        private const val KEY_SESSION_FILTER_ENABLED = "session_mute_blocked_notifications"
        private const val KEY_MODE = "focus_mode"
        private const val KEY_ACTIVE_SESSION_MODE = "active_session_mode"
        private const val KEY_BLOCK_APPS_ENABLED = "block_apps_enabled"
        private const val MODE_BLOCKING = "determined"
        private const val KEY_ALLOWED = "allowed_packages"
        private const val KEY_APP_LIST_MODE = "app_list_mode"
        private const val MODE_STUDY = "study"
        private const val MODE_STRICT = "strict"
        private const val MODE_ALLOW_LIST = "allow"
        private const val MODE_BLOCK_LIST = "block"
    }
}
