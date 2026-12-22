package com.focusgate.app

import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build

object FocusProfileVpnController {
    fun consentIntent(context: Context): Intent? = VpnService.prepare(context)

    /**
     * Returns true when Android accepts the service-start request.
     * This does not prove that the TUN was established; callers must use
     * FocusServiceReadiness.isVpnReady() before claiming website filtering is active.
     */
    fun startIfAlreadyAuthorized(context: Context): Boolean {
        // A stale scheduled reminder or activity must not restart VPN after the
        // user has explicitly paused all FocusGate services.
        if (!FocusRuntimeManager.isEnabled(context)) {
            FocusServiceReadiness.markVpnStopped(context)
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_CONSENT_NEEDED, false).apply()
            return false
        }
        if (VpnService.prepare(context) != null) {
            FocusServiceReadiness.markVpnStopped(context)
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_CONSENT_NEEDED, true).apply()
            return false
        }

        val intent = Intent(context, VpnDnsBlockService::class.java)
            .setAction(VpnDnsBlockService.ACTION_START)
        FocusServiceReadiness.markVpnStarting(context)
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_CONSENT_NEEDED, false).apply()
            true
        } catch (_: Exception) {
            FocusServiceReadiness.markVpnStopped(context)
            false
        }
    }

    fun stop(context: Context) {
        context.stopService(Intent(context, VpnDnsBlockService::class.java))
        FocusServiceReadiness.markVpnStopped(context)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_CONSENT_NEEDED, false)
            .apply()
    }

    const val PREFS = "focusgate_settings"
    const val KEY_CONSENT_NEEDED = "site_vpn_consent_needed"
}
