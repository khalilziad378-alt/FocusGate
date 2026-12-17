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
        if (dark) 0xFF0B151C.toInt() else 0xFFF4F3EE.toInt()

    fun surface(dark: Boolean) =
        if (dark) 0xFF14232D.toInt() else 0xFFFFFFFF.toInt()

    fun primaryText(dark: Boolean) =
        if (dark) 0xFFF1F6F5.toInt() else 0xFF20272B.toInt()

    fun secondaryText(dark: Boolean) =
        if (dark) 0xFFA8BBB7.toInt() else 0xFF626D68.toInt()

    fun accent(dark: Boolean) =
        if (dark) 0xFF55CFC1.toInt() else 0xFF176F68.toInt()

    fun primaryButton(dark: Boolean) =
        if (dark) 0xFF287F78.toInt() else 0xFF18766F.toInt()

    fun border(dark: Boolean) =
        if (dark) 0xFF29404A.toInt() else 0xFFE4E8E3.toInt()

    fun accentSurface(dark: Boolean) =
        if (dark) 0xFF183B3A.toInt() else 0xFFE3F2EF.toInt()

    fun backgroundGradient(dark: Boolean) = if (dark) {
        intArrayOf(0xFF09131A.toInt(), 0xFF0B151C.toInt(), 0xFF102028.toInt())
    } else {
        intArrayOf(0xFFF4F3EE.toInt(), 0xFFF8F8F4.toInt(), 0xFFEEF4F0.toInt())
    }

    fun cardGradient(dark: Boolean) = if (dark) {
        intArrayOf(0xFF1A2D39.toInt(), 0xFF14232D.toInt())
    } else {
        intArrayOf(0xFFFFFFFF.toInt(), 0xFFF8F8F4.toInt())
    }

    fun secondaryButtonGradient(dark: Boolean) = if (dark) {
        intArrayOf(0xFF1A2D39.toInt(), 0xFF14232D.toInt())
    } else {
        intArrayOf(0xFFFFFFFF.toInt(), 0xFFEEF3EF.toInt())
    }

    fun primaryButtonGradient(dark: Boolean) = if (dark) {
        intArrayOf(0xFF287F78.toInt(), 0xFF216E69.toInt())
    } else {
        intArrayOf(0xFF1B8078.toInt(), 0xFF176F68.toInt())
    }

    fun chartGradient(dark: Boolean) = if (dark) {
        intArrayOf(0xFF253D46.toInt(), 0xFF252B47.toInt())
    } else {
        intArrayOf(0xFFF2EBE5.toInt(), 0xFFE5F1EE.toInt())
    }

    fun success(dark: Boolean) =
        if (dark) 0xFF72D7A8.toInt() else 0xFF246B4E.toInt()

    fun warning(dark: Boolean) =
        if (dark) 0xFFF1BE79.toInt() else 0xFF855016.toInt()

    fun danger(dark: Boolean) =
        if (dark) 0xFFF18491.toInt() else 0xFFA12E49.toInt()

    // Semantic colors used by the timer and lightweight Canvas illustrations.
    fun timerStart(dark: Boolean) =
        if (dark) 0xFF55CFC1.toInt() else 0xFF278F84.toInt()

    fun timerEnd(dark: Boolean) =
        if (dark) 0xFFAA9CF4.toInt() else 0xFFD9826D.toInt()

    fun timerTrack(dark: Boolean) =
        if (dark) 0xFF29404A.toInt() else 0xFFE3E9E4.toInt()

    fun timerFace(dark: Boolean) =
        if (dark) 0xFF10202A.toInt() else 0xFFFFFEFA.toInt()

    fun timerTick(dark: Boolean) =
        if (dark) 0xFF68847F.toInt() else 0xFF9CAAA2.toInt()

    fun heroTeal(dark: Boolean) =
        if (dark) 0xFF55CFC1.toInt() else 0xFF278F84.toInt()

    fun heroPurple(dark: Boolean) =
        if (dark) 0xFFAA9CF4.toInt() else 0xFF7165C8.toInt()

    fun heroCoral(dark: Boolean) =
        if (dark) 0xFFF0A08A.toInt() else 0xFFD9826D.toInt()
}
