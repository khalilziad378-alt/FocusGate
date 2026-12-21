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
 * Shared semantic palette for every FocusGate screen.
 * Values follow the warm light / deep teal-navy dark visual reference.
 */
internal object FocusPalette {
    fun background(dark: Boolean) =
        if (dark) 0xFF070D20.toInt() else 0xFFF3F7FF.toInt()

    fun surface(dark: Boolean) =
        if (dark) 0xFF111B36.toInt() else 0xFFFFFFFF.toInt()

    fun primaryText(dark: Boolean) =
        if (dark) 0xFFF5F7FF.toInt() else 0xFF101B3A.toInt()

    fun secondaryText(dark: Boolean) =
        if (dark) 0xFFB8C4E8.toInt() else 0xFF586687.toInt()

    fun accent(dark: Boolean) =
        if (dark) 0xFF38E5F5.toInt() else 0xFF087FAF.toInt()

    fun primaryButton(dark: Boolean) =
        if (dark) 0xFF7D4FFF.toInt() else 0xFF4C35D9.toInt()

    fun border(dark: Boolean) =
        if (dark) 0xFF29365B.toInt() else 0xFFDCE5FA.toInt()

    fun accentSurface(dark: Boolean) =
        if (dark) 0xFF1B2B52.toInt() else 0xFFE5F2FF.toInt()

    fun backgroundGradient(dark: Boolean) = if (dark) {
        intArrayOf(0xFF050B1B.toInt(), 0xFF0A1230.toInt(), 0xFF101B3B.toInt())
    } else {
        intArrayOf(0xFFF0F5FF.toInt(), 0xFFFFFFFF.toInt(), 0xFFEAF1FF.toInt())
    }

    fun cardGradient(dark: Boolean) = if (dark) {
        intArrayOf(0xFF1A2850.toInt(), 0xFF111B36.toInt())
    } else {
        intArrayOf(0xFFFFFFFF.toInt(), 0xFFF1F6FF.toInt())
    }

    fun secondaryButtonGradient(dark: Boolean) = if (dark) {
        intArrayOf(0xFF1C2C55.toInt(), 0xFF111B36.toInt())
    } else {
        intArrayOf(0xFFFFFFFF.toInt(), 0xFFEAF2FF.toInt())
    }

    fun primaryButtonGradient(dark: Boolean) = if (dark) {
        // Keep white button labels above WCAG AA contrast across the gradient.
        intArrayOf(0xFF087D8D.toInt(), 0xFF6638C5.toInt())
    } else {
        intArrayOf(0xFF06769D.toInt(), 0xFF5B36E8.toInt())
    }

    fun chartGradient(dark: Boolean) = if (dark) {
        intArrayOf(0xFF233B79.toInt(), 0xFF442A7C.toInt())
    } else {
        intArrayOf(0xFFE5F0FF.toInt(), 0xFFF0E8FF.toInt())
    }

    fun success(dark: Boolean) =
        if (dark) 0xFF53E6B0.toInt() else 0xFF147B5A.toInt()

    fun warning(dark: Boolean) =
        if (dark) 0xFFFFD166.toInt() else 0xFF8A5B00.toInt()

    fun danger(dark: Boolean) =
        if (dark) 0xFFFF7B9C.toInt() else 0xFFB42352.toInt()

    // Semantic colors used by the timer and lightweight Canvas illustrations.
    fun timerStart(dark: Boolean) =
        if (dark) 0xFF38E5F5.toInt() else 0xFF087FAF.toInt()

    fun timerEnd(dark: Boolean) =
        if (dark) 0xFFB56CFF.toInt() else 0xFF6C46E8.toInt()

    fun timerTrack(dark: Boolean) =
        if (dark) 0xFF29365B.toInt() else 0xFFDCE5FA.toInt()

    fun timerFace(dark: Boolean) =
        if (dark) 0xFF0C1530.toInt() else 0xFFFFFFFF.toInt()

    fun timerTick(dark: Boolean) =
        if (dark) 0xFF7385B8.toInt() else 0xFF8293B7.toInt()

    fun heroTeal(dark: Boolean) =
        if (dark) 0xFF38E5F5.toInt() else 0xFF087FAF.toInt()

    fun heroPurple(dark: Boolean) =
        if (dark) 0xFFB56CFF.toInt() else 0xFF6C46E8.toInt()

    fun heroCoral(dark: Boolean) =
        if (dark) 0xFFFFD166.toInt() else 0xFFB98717.toInt()
}
