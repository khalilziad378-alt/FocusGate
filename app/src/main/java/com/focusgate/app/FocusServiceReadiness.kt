package com.focusgate.app

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.net.VpnService
import android.os.SystemClock
import android.provider.Settings

/**
 * Centralized, fail-closed readiness checks for services required by a session.
 *
 * Android exposes whether an Accessibility service is enabled, but not a reliable
 * public API that proves its callback connection is currently alive. A short-lived
 * elapsed-realtime heartbeat closes the gap left by a persisted Boolean after process
 * death. The boot count prevents a timestamp from a previous boot being reused.
 */
object FocusServiceReadiness {
    const val PREFS_NAME = "focusgate_settings"
    const val HEARTBEAT_INTERVAL_MS = 2_000L
    const val HEARTBEAT_MAX_AGE_MS = 6_000L

    private const val KEY_ACCESSIBILITY_CONNECTED = "accessibility_service_connected"
    private const val KEY_ACCESSIBILITY_HEARTBEAT = "accessibility_service_heartbeat_elapsed"
    private const val KEY_ACCESSIBILITY_BOOT_COUNT = "accessibility_service_heartbeat_boot_count"
    private const val KEY_VPN_ACTIVE = "site_vpn_active"
    private const val KEY_VPN_HEARTBEAT = "site_vpn_heartbeat_elapsed"
    private const val KEY_VPN_BOOT_COUNT = "site_vpn_heartbeat_boot_count"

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

    fun isAccessibilityConnected(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_ACCESSIBILITY_CONNECTED, false) &&
            isHeartbeatFresh(
                prefs.getLong(KEY_ACCESSIBILITY_HEARTBEAT, 0L),
                prefs.getInt(KEY_ACCESSIBILITY_BOOT_COUNT, -1),
                SystemClock.elapsedRealtime(),
                currentBootCount(context)
            )
    }

    fun isAccessibilityReady(context: Context): Boolean =
        isAccessibilityEnabled(context) && isAccessibilityConnected(context)

    fun isVpnReady(context: Context): Boolean {
        if (VpnService.prepare(context) != null) return false
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_VPN_ACTIVE, false) &&
            isHeartbeatFresh(
                prefs.getLong(KEY_VPN_HEARTBEAT, 0L),
                prefs.getInt(KEY_VPN_BOOT_COUNT, -1),
                SystemClock.elapsedRealtime(),
                currentBootCount(context)
            )
    }

    fun isDeviceAdminActive(context: Context): Boolean {
        val manager = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            ?: return false
        return manager.isAdminActive(ComponentName(context, FocusGateAdminReceiver::class.java))
    }

    fun markAccessibilityConnected(context: Context) {
        val app = context.applicationContext
        app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_ACCESSIBILITY_CONNECTED, true)
            .putLong(KEY_ACCESSIBILITY_HEARTBEAT, SystemClock.elapsedRealtime())
            .putInt(KEY_ACCESSIBILITY_BOOT_COUNT, currentBootCount(app))
            .apply()
    }

    fun refreshAccessibilityHeartbeat(context: Context) {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_ACCESSIBILITY_CONNECTED, false)) return
        prefs.edit()
            .putLong(KEY_ACCESSIBILITY_HEARTBEAT, SystemClock.elapsedRealtime())
            .putInt(KEY_ACCESSIBILITY_BOOT_COUNT, currentBootCount(app))
            .apply()
    }

    fun markAccessibilityDisconnected(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_ACCESSIBILITY_CONNECTED, false)
            .remove(KEY_ACCESSIBILITY_HEARTBEAT)
            .remove(KEY_ACCESSIBILITY_BOOT_COUNT)
            .apply()
    }

    fun markVpnStarting(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_VPN_ACTIVE, false)
            .remove(KEY_VPN_HEARTBEAT)
            .remove(KEY_VPN_BOOT_COUNT)
            .apply()
    }

    fun markVpnActive(context: Context) {
        val app = context.applicationContext
        app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_VPN_ACTIVE, true)
            .putLong(KEY_VPN_HEARTBEAT, SystemClock.elapsedRealtime())
            .putInt(KEY_VPN_BOOT_COUNT, currentBootCount(app))
            .apply()
    }

    fun refreshVpnHeartbeat(context: Context) {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_VPN_ACTIVE, false)) return
        prefs.edit()
            .putLong(KEY_VPN_HEARTBEAT, SystemClock.elapsedRealtime())
            .putInt(KEY_VPN_BOOT_COUNT, currentBootCount(app))
            .apply()
    }

    fun markVpnStopped(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_VPN_ACTIVE, false)
            .remove(KEY_VPN_HEARTBEAT)
            .remove(KEY_VPN_BOOT_COUNT)
            .apply()
    }

    internal fun isHeartbeatFresh(
        heartbeatElapsed: Long,
        heartbeatBootCount: Int,
        nowElapsed: Long,
        currentBootCount: Int
    ): Boolean {
        if (heartbeatElapsed <= 0L || nowElapsed < heartbeatElapsed) return false
        if (heartbeatBootCount != currentBootCount) return false
        return nowElapsed - heartbeatElapsed <= HEARTBEAT_MAX_AGE_MS
    }

    private fun currentBootCount(context: Context): Int = try {
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
    } catch (_: Exception) {
        -1
    }
}
