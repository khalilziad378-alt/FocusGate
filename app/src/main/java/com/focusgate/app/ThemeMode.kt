package com.focusgate.app

import android.content.Context
import android.content.res.Configuration

/** Uses the device-wide Android appearance instead of a separate app theme setting. */
internal object ThemeMode {
    fun isDark(context: Context): Boolean =
        (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
}
