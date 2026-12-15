package com.focusgate.app

import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build

object FocusProfileVpnController {
    fun consentIntent(context: Context): Intent? = VpnService.prepare(context)

    fun startIfAlreadyAuthorized(context: Context): Boolean {
        if (VpnService.prepare(context) != null) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_CONSENT_NEEDED, true).apply()
            return false
        }

        val intent = Intent(context, VpnDnsBlockService::class.java)
            .setAction(VpnDnsBlockService.ACTION_START)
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
            false
        }
    }

    fun stop(context: Context) {
        val intent = Intent(context, VpnDnsBlockService::class.java)
            .setAction(VpnDnsBlockService.ACTION_STOP)
        try {
            context.startService(intent)
        } catch (_: Exception) {
            context.stopService(Intent(context, VpnDnsBlockService::class.java))
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_CONSENT_NEEDED, false).apply()
    }

    const val PREFS = "focusgate_settings"
    const val KEY_CONSENT_NEEDED = "site_vpn_consent_needed"
}
