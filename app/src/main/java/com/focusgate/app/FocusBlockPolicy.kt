package com.focusgate.app

/**
 * Pure package policy shared by the accessibility service and tests.
 * Supports selected-app allowlists and blocklists while keeping essential
 * system destinations and the app itself available in either policy.
 */
internal object FocusBlockPolicy {
    val essentialPackages = setOf(
        "android",
        "com.android.systemui",
        "com.android.settings",
        "com.google.android.settings",
        "com.android.phone",
        "com.android.server.telecom",
        "com.android.incallui",
        "com.android.dialer",
        "com.google.android.dialer",
        "com.android.emergency",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.android.launcher3",
        "com.google.android.apps.nexuslauncher",
        "com.android.inputmethod.latin",
        "com.google.android.inputmethod.latin"
    )

    fun shouldBlockFromSelection(
        packageName: String?,
        ownPackage: String,
        selectedPackages: Set<String>,
        blockSelectedPackages: Boolean,
        essentialPackages: Set<String> = emptySet()
    ): Boolean {
        if (packageName.isNullOrBlank()) return false
        if (packageName == ownPackage) return false
        if (packageName in essentialPackages || packageName in this.essentialPackages) return false
        return if (blockSelectedPackages) {
            packageName in selectedPackages
        } else {
            packageName !in selectedPackages
        }
    }

    fun shouldBlockForMode(
        mode: String,
        packageName: String?,
        ownPackage: String,
        allowedPackages: Set<String>,
        essentialPackages: Set<String> = emptySet()
    ): Boolean {
        if (mode == "study") return false
        return shouldBlock(packageName, ownPackage, allowedPackages, essentialPackages)
    }

    fun shouldBlock(
        packageName: String?,
        ownPackage: String,
        allowedPackages: Set<String>,
        essentialPackages: Set<String> = emptySet()
    ): Boolean {
        if (packageName.isNullOrBlank()) return false
        if (packageName == ownPackage) return false
        if (packageName in allowedPackages) return false
        if (packageName in essentialPackages || packageName in this.essentialPackages) return false
        return true
    }
}
