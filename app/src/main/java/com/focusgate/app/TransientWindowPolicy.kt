package com.focusgate.app

/**
 * Packages whose windows sit above the real foreground app and should not
 * change the app session being counted or blocked.
 */
internal object TransientWindowPolicy {
    private val systemPackages = setOf(
        "android",
        "com.android.systemui",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller"
    )

    fun isTransient(
        packageName: String,
        homePackage: String?,
        inputMethodPackage: String?
    ): Boolean = packageName in systemPackages ||
        (packageName != homePackage && packageName == inputMethodPackage)

    /** True when this window means the user entered a different app. */
    fun isNewEntry(previousPackage: String?, packageName: String, transient: Boolean): Boolean =
        !transient && packageName != previousPackage
}
