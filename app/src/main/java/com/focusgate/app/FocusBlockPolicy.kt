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
        // Wireless emergency alerts may be surfaced by a separate receiver
        // package rather than the default SMS or phone application.
        "com.android.cellbroadcastreceiver",
        "com.google.android.cellbroadcastreceiver",
        "com.android.cellbroadcastservice",
        "com.google.android.cellbroadcastservice",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.android.launcher3",
        "com.google.android.apps.nexuslauncher",
        "com.android.inputmethod.latin",
        "com.google.android.inputmethod.latin"
    )

    fun isEssentialPackage(
        packageName: String?,
        ownPackage: String,
        additionalEssentialPackages: Set<String> = emptySet()
    ): Boolean {
        if (packageName.isNullOrBlank()) return false
        return packageName == ownPackage ||
            packageName in essentialPackages ||
            packageName in additionalEssentialPackages
    }

    /**
     * Essential destinations must never be blocked by daily usage limits.
     * Keep this policy shared with the accessibility service and unit tests.
     */
    fun isSafetyExemptPackage(
        packageName: String?,
        ownPackage: String,
        additionalEssentialPackages: Set<String> = emptySet()
    ): Boolean = isEssentialPackage(packageName, ownPackage, additionalEssentialPackages)

    fun shouldBlockFromSelection(
        packageName: String?,
        ownPackage: String,
        selectedPackages: Set<String>,
        blockSelectedPackages: Boolean,
        essentialPackages: Set<String> = emptySet(),
        restrictSystemManagementInCommitment: Boolean = false
    ): Boolean {
        if (packageName.isNullOrBlank()) return false
        if (restrictSystemManagementInCommitment && isSystemManagementPackage(packageName)) return true
        if (isEssentialPackage(packageName, ownPackage, essentialPackages)) return false
        return if (blockSelectedPackages) {
            packageName in selectedPackages
        } else {
            packageName !in selectedPackages
        }
    }


    /**
     * In Commitment mode, block ordinary entry points for changing focus policy
     * or uninstalling the app. Emergency calling and core system UI remain available.
     */
    private fun isSystemManagementPackage(packageName: String): Boolean = packageName in setOf(
        "com.android.settings",
        "com.google.android.settings",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller"
    )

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
        if (isEssentialPackage(packageName, ownPackage, essentialPackages)) return false
        if (packageName in allowedPackages) return false
        return true
    }
}
