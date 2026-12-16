package com.focusgate.app

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.view.View

/** App appearance can follow Android or be overridden only inside FocusGate. */
internal object ThemeMode {
    const val KEY_APPEARANCE_MODE = "appearance_mode"
    const val SYSTEM = "system"
    const val LIGHT = "light"
    const val DARK = "dark"

    fun selectedMode(context: Context): String =
        context.getSharedPreferences("focusgate_settings", Context.MODE_PRIVATE)
            .getString(KEY_APPEARANCE_MODE, SYSTEM)
            ?.takeIf { it in setOf(SYSTEM, LIGHT, DARK) } ?: SYSTEM

    fun isDark(context: Context): Boolean = when (selectedMode(context)) {
        DARK -> true
        LIGHT -> false
        else -> (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
    }

    /** Call before Activity.onCreate so native Android widgets use the same appearance. */
    fun themeResourceId(dark: Boolean): Int =
        if (dark) R.style.AppTheme_Dark else R.style.AppTheme_Light

    /** Keep system bars in sync when a user override differs from Android's setting. */
    fun applyWindow(activity: Activity, dark: Boolean) {
        activity.window.statusBarColor = FocusPalette.background(dark)
        activity.window.navigationBarColor = FocusPalette.background(dark)
        val view = activity.window.decorView
        var flags = view.systemUiVisibility
        val lightFlags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
            (if (android.os.Build.VERSION.SDK_INT >= 26) View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0)
        flags = if (dark) flags and lightFlags.inv() else flags or lightFlags
        view.systemUiVisibility = flags
    }
}

/**
 * Shared palette for every FocusGate screen. Semantic colors remain consistent
 * in light and dark appearances.
 */
internal object FocusPalette {
    fun background(dark: Boolean) =
        if (dark) 0xFF0D1226.toInt() else 0xFFF4F5FC.toInt()

    fun surface(dark: Boolean) =
        if (dark) 0xFF171F38.toInt() else 0xFFFFFFFF.toInt()

    fun primaryText(dark: Boolean) =
        if (dark) 0xFFF3F2FF.toInt() else 0xFF1D2342.toInt()

    fun secondaryText(dark: Boolean) =
        if (dark) 0xFFB0B9D4.toInt() else 0xFF656D8A.toInt()

    fun accent(dark: Boolean) =
        if (dark) 0xFFC6BCFF.toInt() else 0xFF594AC8.toInt()

    fun primaryButton(dark: Boolean) =
        if (dark) 0xFF6757D8.toInt() else 0xFF5546C6.toInt()

    fun border(dark: Boolean) =
        if (dark) 0xFF303B5B.toInt() else 0xFFE1E4F1.toInt()

    fun accentSurface(dark: Boolean) =
        if (dark) 0xFF292747.toInt() else 0xFFF0EEFF.toInt()

    fun backgroundGradient(dark: Boolean) = if (dark) {
        intArrayOf(0xFF0B1021.toInt(), 0xFF111A31.toInt(), 0xFF10182B.toInt())
    } else {
        intArrayOf(0xFFF3F4FC.toInt(), 0xFFF8F8FE.toInt(), 0xFFEDF5F5.toInt())
    }

    fun cardGradient(dark: Boolean) = if (dark) {
        intArrayOf(0xFF202A48.toInt(), 0xFF171F38.toInt())
    } else {
        intArrayOf(0xFFFFFFFF.toInt(), 0xFFF7F7FD.toInt())
    }

    fun secondaryButtonGradient(dark: Boolean) = if (dark) {
        intArrayOf(0xFF293452.toInt(), 0xFF1A2440.toInt())
    } else {
        intArrayOf(0xFFFFFFFF.toInt(), 0xFFF0F0FC.toInt())
    }

    fun primaryButtonGradient(dark: Boolean) = if (dark) {
        intArrayOf(0xFF796CEB.toInt(), 0xFF5143C4.toInt())
    } else {
        intArrayOf(0xFF6D60E4.toInt(), 0xFF5143C4.toInt())
    }

    fun chartGradient(dark: Boolean) = if (dark) {
        intArrayOf(0xFF29264F.toInt(), 0xFF1B2942.toInt())
    } else {
        intArrayOf(0xFFE9E6FF.toInt(), 0xFFE8F5F1.toInt())
    }

    fun success(dark: Boolean) =
        if (dark) 0xFF7DE2B6.toInt() else 0xFF216B4B.toInt()

    fun warning(dark: Boolean) =
        if (dark) 0xFFFFD28E.toInt() else 0xFF87500D.toInt()

    fun danger(dark: Boolean) =
        if (dark) 0xFFFFAEB9.toInt() else 0xFFA12E4A.toInt()
}
