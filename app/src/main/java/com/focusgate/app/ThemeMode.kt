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
 * Values follow the user's midnight-blue, cyan, and limited-purple references.
 */
internal object FocusPalette {
    fun background(dark: Boolean) =
        if (dark) 0xFF071225.toInt() else 0xFFF1F5FD.toInt()

    fun surface(dark: Boolean) =
        if (dark) 0xFF0D1C37.toInt() else 0xFFFFFFFF.toInt()

    fun elevatedSurface(dark: Boolean) =
        if (dark) 0xFF14274A.toInt() else 0xFFF3F6FF.toInt()

    fun primaryText(dark: Boolean) =
        if (dark) 0xFFF3F7FF.toInt() else 0xFF14213A.toInt()

    fun secondaryText(dark: Boolean) =
        if (dark) 0xFFAABAD5.toInt() else 0xFF5A6783.toInt()

    fun accent(dark: Boolean) =
        if (dark) 0xFF36D9F5.toInt() else 0xFF14A7D0.toInt()

    fun accentText(dark: Boolean) =
        if (dark) 0xFF5FE2F7.toInt() else 0xFF006E9C.toInt()

    fun primaryButton(dark: Boolean) =
        if (dark) 0xFF3868E8.toInt() else 0xFF2056D7.toInt()

    fun primaryButtonText(dark: Boolean) =
        0xFFFFFFFF.toInt()

    fun border(dark: Boolean) =
        if (dark) 0xFF24406A.toInt() else 0xFFDCE5F2.toInt()

    fun accentSurface(dark: Boolean) =
        if (dark) 0xFF0B2D4B.toInt() else 0xFFE1F5FC.toInt()

    fun purple(dark: Boolean) =
        if (dark) 0xFFB29CFF.toInt() else 0xFF6748C8.toInt()

    fun blockingMode(dark: Boolean) = purple(dark)

    fun blockingModeSurface(dark: Boolean) =
        if (dark) 0xFF241D45.toInt() else 0xFFF0EDFF.toInt()

    fun commitmentMode(dark: Boolean) =
        if (dark) 0xFF70E4AC.toInt() else 0xFF1C7D5A.toInt()

    fun commitmentModeSurface(dark: Boolean) =
        if (dark) 0xFF103A36.toInt() else 0xFFE8F8F1.toInt()

    fun coral(dark: Boolean) =
        if (dark) 0xFFF0A08A.toInt() else 0xFFD9826D.toInt()

    fun softCoral(dark: Boolean) =
        if (dark) 0xFF432B2B.toInt() else 0xFFF8EAE5.toInt()

    fun backgroundGradient(dark: Boolean) =
        if (dark) {
            intArrayOf(background(dark), 0xFF091831.toInt(), background(dark))
        } else {
            intArrayOf(0xFFF1F5FD.toInt(), 0xFFEBF4FF.toInt(), 0xFFFAF8FF.toInt())
        }

    fun cardGradient(dark: Boolean) =
        if (dark) intArrayOf(surface(dark), 0xFF10223F.toInt())
        else intArrayOf(surface(dark), 0xFFFAFCFF.toInt())

    fun secondaryButtonGradient(dark: Boolean) =
        if (dark) intArrayOf(elevatedSurface(dark), 0xFF192D52.toInt())
        else intArrayOf(elevatedSurface(dark), 0xFFECF3FF.toInt())

    fun primaryButtonGradient(dark: Boolean) =
        if (dark) intArrayOf(primaryButton(dark), 0xFF176CB7.toInt())
        else intArrayOf(primaryButton(dark), 0xFF1459B5.toInt())

    fun chartGradient(dark: Boolean) =
        if (dark) intArrayOf(accentSurface(dark), 0xFF1B2146.toInt())
        else intArrayOf(accentSurface(dark), 0xFFF0EDFF.toInt())

    fun success(dark: Boolean) =
        if (dark) 0xFF70E4AC.toInt() else 0xFF1C7D5A.toInt()

    fun warning(dark: Boolean) =
        if (dark) 0xFFFFD07A.toInt() else 0xFF8A5319.toInt()

    fun danger(dark: Boolean) =
        if (dark) 0xFFFF819B.toInt() else 0xFFB33952.toInt()

    // Semantic colors used by the timer and lightweight Canvas illustrations.
    fun timerStart(dark: Boolean) =
        accent(dark)

    fun timerEnd(dark: Boolean) =
        purple(dark)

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
