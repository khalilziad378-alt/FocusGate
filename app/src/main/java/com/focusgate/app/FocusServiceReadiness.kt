package com.focusgate.app

import android.app.ActivityManager
import android.app.NotificationManager
import android.app.admin.DevicePolicyManager
import android.os.Build
import android.content.ComponentName
import android.content.Context
import android.net.VpnService
import android.os.SystemClock
import android.provider.Settings

/**
 * Centralized, fail-closed readiness checks for services required by a session.
 *
 * The heartbeat is deliberately process-local: services and activities run in the
 * same app process by default. Its age uses elapsedRealtime so device deep sleep
 * is included; uptimeMillis would make a stale heartbeat look fresh after wake.
 * Process death resets this state automatically, so a persisted "connected" Boolean
 * can never make a dead service look ready. Only
 * lifecycle transitions are persisted; periodic heartbeats do not write to disk.
 */
object FocusServiceReadiness {
    const val HEARTBEAT_INTERVAL_MS = 2_000L
    const val HEARTBEAT_MAX_AGE_MS = 6_000L
    private const val PREFS_NAME = "focusgate_settings"
    private const val KEY_ACCESSIBILITY_CONNECTED = "accessibility_service_connected"
    internal const val KEY_COMMITMENT_ACCESSIBILITY_LOST = "commitment_accessibility_lost_during_session"
    private const val KEY_VPN_ACTIVE = "site_vpn_active"

    @Volatile private var accessibilityConnectionActive = false
    @Volatile private var accessibilityHeartbeatElapsed = 0L

    @Volatile private var vpnActive = false
    @Volatile private var vpnHeartbeatElapsed = 0L

    @Volatile private var notificationListenerActive = false
    @Volatile private var notificationListenerHeartbeatElapsed = 0L

    fun isAccessibilityEnabled(context: Context): Boolean {
        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        val target = ComponentName(context, FocusBlockAccessibilityService::class.java)
        return enabledServices.split(':').any { component ->
            ComponentName.unflattenFromString(component) == target
        }
    }

    fun isAccessibilityConnected(context: Context): Boolean =
        isConnectionHeartbeatReady(
            accessibilityConnectionActive,
            accessibilityHeartbeatElapsed,
            SystemClock.elapsedRealtime()
        )

    fun isAccessibilityReady(context: Context): Boolean =
        FocusRuntimeManager.isEnabled(context) &&
            isAccessibilityEnabled(context) &&
            isAccessibilityConnected(context)

    fun isVpnReady(context: Context): Boolean =
        FocusRuntimeManager.isEnabled(context) &&
            VpnService.prepare(context) == null &&
            vpnActive &&
            isHeartbeatFresh(vpnHeartbeatElapsed, SystemClock.elapsedRealtime())

    fun isNotificationListenerSupported(context: Context): Boolean {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return false
        return FocusModePolicy.notificationListenerPlatformSupported(
            Build.VERSION.SDK_INT,
            activityManager.isLowRamDevice
        )
    }

    fun isNotificationListenerAccessGranted(context: Context): Boolean =
        isNotificationListenerSupported(context) &&
            context.getSystemService(NotificationManager::class.java)
                .isNotificationListenerAccessGranted(
                    ComponentName(context, FocusGateNotificationListenerService::class.java)
                )

    fun isNotificationListenerConnected(): Boolean =
        isConnectionHeartbeatReady(
            notificationListenerActive,
            notificationListenerHeartbeatElapsed,
            SystemClock.elapsedRealtime()
        )

    fun isNotificationListenerReady(context: Context): Boolean =
        FocusRuntimeManager.isEnabled(context) &&
            isNotificationListenerSupported(context) &&
            isNotificationListenerAccessGranted(context) &&
            isNotificationListenerConnected()

    fun markNotificationListenerConnected() {
        notificationListenerActive = true
        notificationListenerHeartbeatElapsed = SystemClock.elapsedRealtime()
    }

    fun refreshNotificationListenerHeartbeat() {
        if (!notificationListenerActive) return
        notificationListenerHeartbeatElapsed = SystemClock.elapsedRealtime()
    }

    fun markNotificationListenerDisconnected() {
        notificationListenerActive = false
        notificationListenerHeartbeatElapsed = 0L
    }

    fun isDeviceAdminActive(context: Context): Boolean {
        val manager = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            ?: return false
        return manager.isAdminActive(ComponentName(context, FocusGateAdminReceiver::class.java))
    }

    fun markAccessibilityConnected(context: Context) {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val wasPreviouslyConnected = prefs.getBoolean(KEY_ACCESSIBILITY_CONNECTED, false)
        val commitmentSessionActive =
            prefs.getString("active_session_mode", null) == FocusModePolicy.MODE_COMMITMENT &&
                SessionClock.isActive(app)

        accessibilityConnectionActive = true
        accessibilityHeartbeatElapsed = SystemClock.elapsedRealtime()
        val editor = prefs.edit().putBoolean(KEY_ACCESSIBILITY_CONNECTED, true)
        // A persisted connected state with a fresh process means the service
        // disappeared without a lifecycle callback. Do not let a reconnect
        // silently resume a Commitment session whose usage was not observed.
        if (wasPreviouslyConnected && commitmentSessionActive) {
            editor.putBoolean(KEY_COMMITMENT_ACCESSIBILITY_LOST, true)
        }
        editor.apply()
    }

    fun refreshAccessibilityHeartbeat(context: Context) {
        if (!accessibilityConnectionActive) return
        accessibilityHeartbeatElapsed = SystemClock.elapsedRealtime()
    }

    fun markAccessibilityDisconnected(context: Context) {
        accessibilityConnectionActive = false
        accessibilityHeartbeatElapsed = 0L
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit().putBoolean(KEY_ACCESSIBILITY_CONNECTED, false)
        if (
            prefs.getString("active_session_mode", null) == FocusModePolicy.MODE_COMMITMENT &&
            SessionClock.isActive(app)
        ) {
            editor.putBoolean(KEY_COMMITMENT_ACCESSIBILITY_LOST, true)
        }
        editor.apply()
    }

    fun markVpnStarting(context: Context) {
        vpnActive = false
        vpnHeartbeatElapsed = 0L
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_VPN_ACTIVE, false)
            .apply()
    }

    fun markVpnActive(context: Context) {
        vpnActive = true
        vpnHeartbeatElapsed = SystemClock.elapsedRealtime()
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_VPN_ACTIVE, true)
            .apply()
    }

    fun refreshVpnHeartbeat(context: Context) {
        if (!vpnActive) return
        vpnHeartbeatElapsed = SystemClock.elapsedRealtime()
    }

    fun markVpnStopped(context: Context) {
        vpnActive = false
        vpnHeartbeatElapsed = 0L
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_VPN_ACTIVE, false)
            .apply()
    }

    internal fun isConnectionHeartbeatReady(
        connectionActive: Boolean,
        heartbeatElapsed: Long,
        nowElapsed: Long
    ): Boolean = connectionActive && isHeartbeatFresh(heartbeatElapsed, nowElapsed)

    internal fun isHeartbeatFresh(heartbeatElapsed: Long, nowElapsed: Long): Boolean {
        if (heartbeatElapsed <= 0L || nowElapsed < heartbeatElapsed) return false
        return nowElapsed - heartbeatElapsed <= HEARTBEAT_MAX_AGE_MS
    }
}
