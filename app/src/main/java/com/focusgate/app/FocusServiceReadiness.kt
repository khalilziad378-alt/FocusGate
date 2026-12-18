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
 * The heartbeat is deliberately process-local: services and activities run in the
 * same app process by default. Process death resets this state automatically, so a
 * persisted "connected" Boolean can never make a dead service look ready. Only
 * lifecycle transitions are persisted; periodic heartbeats do not write to disk.
 */
object FocusServiceReadiness {
    const val HEARTBEAT_INTERVAL_MS = 2_000L
    const val HEARTBEAT_MAX_AGE_MS = 6_000L
    private const val PREFS_NAME = "focusgate_settings"
    private const val KEY_ACCESSIBILITY_CONNECTED = "accessibility_service_connected"
    private const val KEY_VPN_ACTIVE = "site_vpn_active"

    @Volatile private var accessibilityConnectionActive = false
    @Volatile private var accessibilityHeartbeatElapsed = 0L
    @Volatile private var accessibilityBootCount = -1

    @Volatile private var vpnActive = false
    @Volatile private var vpnHeartbeatElapsed = 0L
    @Volatile private var vpnBootCount = -1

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
        accessibilityConnectionActive &&
            isHeartbeatFresh(
                accessibilityHeartbeatElapsed,
                accessibilityBootCount,
                SystemClock.elapsedRealtime(),
                currentBootCount(context)
            )

    fun isAccessibilityReady(context: Context): Boolean =
        isAccessibilityEnabled(context) && isAccessibilityConnected(context)

    fun isVpnReady(context: Context): Boolean =
        VpnService.prepare(context) == null &&
            vpnActive &&
            isHeartbeatFresh(
                vpnHeartbeatElapsed,
                vpnBootCount,
                SystemClock.elapsedRealtime(),
                currentBootCount(context)
            )

    fun isDeviceAdminActive(context: Context): Boolean {
        val manager = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            ?: return false
        return manager.isAdminActive(ComponentName(context, FocusGateAdminReceiver::class.java))
    }

    fun markAccessibilityConnected(context: Context) {
        accessibilityConnectionActive = true
        accessibilityHeartbeatElapsed = SystemClock.elapsedRealtime()
        accessibilityBootCount = currentBootCount(context)
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_ACCESSIBILITY_CONNECTED, true)
            .apply()
    }

    fun refreshAccessibilityHeartbeat(context: Context) {
        if (!accessibilityConnectionActive) return
        accessibilityHeartbeatElapsed = SystemClock.elapsedRealtime()
        accessibilityBootCount = currentBootCount(context)
    }

    fun markAccessibilityDisconnected(context: Context) {
        accessibilityConnectionActive = false
        accessibilityHeartbeatElapsed = 0L
        accessibilityBootCount = -1
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_ACCESSIBILITY_CONNECTED, false)
            .apply()
    }

    fun markVpnStarting(context: Context) {
        vpnActive = false
        vpnHeartbeatElapsed = 0L
        vpnBootCount = -1
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_VPN_ACTIVE, false)
            .apply()
    }

    fun markVpnActive(context: Context) {
        vpnActive = true
        vpnHeartbeatElapsed = SystemClock.elapsedRealtime()
        vpnBootCount = currentBootCount(context)
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_VPN_ACTIVE, true)
            .apply()
    }

    fun refreshVpnHeartbeat(context: Context) {
        if (!vpnActive) return
        vpnHeartbeatElapsed = SystemClock.elapsedRealtime()
        vpnBootCount = currentBootCount(context)
    }

    fun markVpnStopped(context: Context) {
        vpnActive = false
        vpnHeartbeatElapsed = 0L
        vpnBootCount = -1
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_VPN_ACTIVE, false)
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
