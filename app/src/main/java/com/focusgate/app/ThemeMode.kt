package com.focusgate.app

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.view.View
import android.view.WindowInsets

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
        view.layoutDirection = View.LAYOUT_DIRECTION_RTL
        view.textDirection = View.TEXT_DIRECTION_FIRST_STRONG
        var flags = view.systemUiVisibility
        val lightFlags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
            (if (android.os.Build.VERSION.SDK_INT >= 26) View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0)
        flags = if (dark) flags and lightFlags.inv() else flags or lightFlags
        view.systemUiVisibility = flags
    }

    fun applySystemBarInsets(root: View) {
        if (Build.VERSION.SDK_INT < 35) return
        val left = root.paddingLeft
        val top = root.paddingTop
        val right = root.paddingRight
        val bottom = root.paddingBottom
        root.setOnApplyWindowInsetsListener { view, insets ->
            val bars = insets.getInsets(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            )
            view.setPadding(
                left + bars.left,
                top + bars.top,
                right + bars.right,
                bottom + bars.bottom
            )
            insets
        }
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

    fun elevatedSurface(dark: Boolean) =
        if (dark) 0xFF1A2D39.toInt() else 0xFFF8F8F4.toInt()

    fun primaryText(dark: Boolean) =
        if (dark) 0xFFF1F6F5.toInt() else 0xFF20272B.toInt()

    fun secondaryText(dark: Boolean) =
        if (dark) 0xFFA8BBB7.toInt() else 0xFF63706A.toInt()

    fun accent(dark: Boolean) =
        if (dark) 0xFF55CFC1.toInt() else 0xFF238F86.toInt()

    fun accentText(dark: Boolean) =
        if (dark) 0xFF55CFC1.toInt() else 0xFF1B746D.toInt()

    fun primaryButton(dark: Boolean) =
        if (dark) 0xFF55CFC1.toInt() else 0xFF1B746D.toInt()

    fun primaryButtonText(dark: Boolean) =
        if (dark) 0xFF0B151C.toInt() else 0xFFFFFFFF.toInt()

    fun border(dark: Boolean) =
        if (dark) 0xFF29404A.toInt() else 0xFFE4E8E3.toInt()

    fun accentSurface(dark: Boolean) =
        if (dark) 0xFF183B3A.toInt() else 0xFFE3F2EF.toInt()

    fun purple(dark: Boolean) =
        if (dark) 0xFFA99CF7.toInt() else 0xFF7165C8.toInt()

    fun coral(dark: Boolean) =
        if (dark) 0xFFF0A08A.toInt() else 0xFFD9826D.toInt()

    fun softCoral(dark: Boolean) =
        if (dark) 0xFF432B2B.toInt() else 0xFFF8EAE5.toInt()

    fun backgroundGradient(dark: Boolean) =
        intArrayOf(background(dark), background(dark), background(dark))

    fun cardGradient(dark: Boolean) =
        intArrayOf(surface(dark), surface(dark))

    fun secondaryButtonGradient(dark: Boolean) =
        intArrayOf(elevatedSurface(dark), elevatedSurface(dark))

    fun primaryButtonGradient(dark: Boolean) =
        intArrayOf(primaryButton(dark), primaryButton(dark))

    fun chartGradient(dark: Boolean) =
        intArrayOf(accentSurface(dark), accentSurface(dark))

    fun success(dark: Boolean) =
        if (dark) 0xFF72D7A8.toInt() else 0xFF267A59.toInt()

    fun warning(dark: Boolean) =
        if (dark) 0xFFF1BE79.toInt() else 0xFFA56628.toInt()

    fun danger(dark: Boolean) =
        if (dark) 0xFFF18491.toInt() else 0xFFB6424E.toInt()

    // Semantic colors used by the timer and lightweight Canvas illustrations.
    fun timerStart(dark: Boolean) =
        accent(dark)

    fun timerEnd(dark: Boolean) =
        accent(dark)

    fun timerTrack(dark: Boolean) =
        border(dark)

    fun timerFace(dark: Boolean) =
        elevatedSurface(dark)

    fun timerTick(dark: Boolean) =
        secondaryText(dark)

    fun heroTeal(dark: Boolean) =
        accent(dark)

    fun heroPurple(dark: Boolean) =
        purple(dark)

    fun heroCoral(dark: Boolean) =
        coral(dark)
}
