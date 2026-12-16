package com.focusgate.app

import android.content.Context
import android.content.res.Configuration

/** Uses the device-wide Android appearance instead of a separate app theme setting. */
internal object ThemeMode {
    fun isDark(context: Context): Boolean =
        (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
}

/**
 * Shared, low-glare palette used by every FocusGate screen.
 * Semantic colors remain consistent in light and dark appearances.
 */
internal object FocusPalette {
    fun background(dark: Boolean) =
        if (dark) 0xFF101518.toInt() else 0xFFF6F7F5.toInt()

    fun surface(dark: Boolean) =
        if (dark) 0xFF182024.toInt() else 0xFFFFFFFF.toInt()

    fun primaryText(dark: Boolean) =
        if (dark) 0xFFEAF0F2.toInt() else 0xFF182226.toInt()

    fun secondaryText(dark: Boolean) =
        if (dark) 0xFF96A6AD.toInt() else 0xFF5A686E.toInt()

    /** Accent for labels, icons, and secondary actions. */
    fun accent(dark: Boolean) =
        if (dark) 0xFF8FCBC4.toInt() else 0xFF1E6F68.toInt()

    /** Filled action surface; white labels keep AA contrast in both themes. */
    fun primaryButton(dark: Boolean) =
        if (dark) 0xFF267E76.toInt() else 0xFF1E6F68.toInt()

    fun border(dark: Boolean) =
        if (dark) 0xFF28343B.toInt() else 0xFFDCE2DF.toInt()

    fun accentSurface(dark: Boolean) =
        if (dark) 0xFF20332F.toInt() else 0xFFEAF2EF.toInt()

    fun chartGradient(dark: Boolean) = if (dark) {
        intArrayOf(0xFF203B38.toInt(), 0xFF182A28.toInt())
    } else {
        intArrayOf(0xFFE2EFEC.toInt(), 0xFFF6FAF8.toInt())
    }

    fun success(dark: Boolean) =
        if (dark) 0xFF6FCF9A.toInt() else 0xFF247A4C.toInt()

    fun warning(dark: Boolean) =
        if (dark) 0xFFE6B46B.toInt() else 0xFF9A560B.toInt()

    fun danger(dark: Boolean) =
        if (dark) 0xFFF08F93.toInt() else 0xFFA8383B.toInt()
}
