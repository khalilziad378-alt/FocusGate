package com.focusgate.app

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.AlarmClock
import android.provider.Settings
import android.view.inputmethod.InputMethodManager

object EssentialAppPackages {
    fun resolve(context: Context): Set<String> {
        val packages = FocusBlockPolicy.essentialPackages.toMutableSet()

        fun addResolvedPackage(intent: Intent) {
            try {
                context.packageManager.resolveActivity(intent, 0)
                    ?.activityInfo?.packageName?.let(packages::add)
            } catch (_: Exception) {
                // Keep the built-in essential package list if a role is unavailable.
            }
        }

        fun addResolvedPackages(intent: Intent) {
            try {
                context.packageManager.queryIntentActivities(
                    intent,
                    PackageManager.MATCH_DEFAULT_ONLY
                ).forEach { resolved ->
                    resolved.activityInfo?.packageName?.let(packages::add)
                }
            } catch (_: Exception) {
                // Keep other essential destinations if alarm discovery is unavailable.
            }
        }

        addResolvedPackage(Intent(Settings.ACTION_SETTINGS))
        addResolvedPackages(Intent(AlarmClock.ACTION_SHOW_ALARMS))
        addResolvedPackages(Intent(AlarmClock.ACTION_SET_ALARM))
        addResolvedPackage(Intent(Intent.ACTION_DIAL))
        addResolvedPackage(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))

        try {
            val inputManager = context.getSystemService(InputMethodManager::class.java)
            inputManager?.enabledInputMethodList?.forEach { method ->
                packages.add(method.packageName)
            }
        } catch (_: Exception) {
            val defaultIme = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.DEFAULT_INPUT_METHOD
            )?.substringBefore('/')
            if (!defaultIme.isNullOrBlank()) packages.add(defaultIme)
        }

        return packages
    }
}
