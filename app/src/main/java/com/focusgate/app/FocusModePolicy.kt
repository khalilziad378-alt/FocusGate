package com.focusgate.app

/**
 * Session policy helpers shared by the UI, accessibility service and tests.
 * The persisted mode identifiers are deliberately kept stable for old profiles.
 */
internal object FocusModePolicy {
    const val MODE_POMODORO = "study"
    const val MODE_BLOCKING = "determined"
    const val MODE_COMMITMENT = "strict"

    fun shouldBlockApps(
        sessionMode: String,
        sessionEndAt: Long,
        now: Long,
        blockAppsEnabled: Boolean
    ): Boolean {
        if (sessionEndAt <= now) return false
        return when (sessionMode) {
            MODE_COMMITMENT -> true
            MODE_BLOCKING -> blockAppsEnabled
            else -> false
        }
    }

    fun shouldAbortCommitmentSession(
        sessionMode: String,
        accessibilityReady: Boolean,
        unavailableDurationMillis: Long,
        gracePeriodMillis: Long
    ): Boolean = sessionMode == MODE_COMMITMENT &&
        !accessibilityReady &&
        gracePeriodMillis >= 0L &&
        unavailableDurationMillis >= gracePeriodMillis

    fun shouldUsePomodoro(
        sessionMode: String,
        pomodoroEnabled: Boolean,
        blockModePomodoroEnabled: Boolean
    ): Boolean = when (sessionMode) {
        MODE_POMODORO -> pomodoroEnabled
        MODE_BLOCKING -> blockModePomodoroEnabled
        else -> false
    }

    fun websitesReady(
        websitesEnabled: Boolean,
        configuredDomains: Int,
        vpnActive: Boolean
    ): Boolean = !websitesEnabled || (configuredDomains > 0 && vpnActive)

    fun notificationsReady(
        notificationsEnabled: Boolean,
        listenerAccessGranted: Boolean
    ): Boolean = !notificationsEnabled || listenerAccessGranted

    /**
     * Scheduled starts require both the reminder channel and the ongoing
     * foreground-session channel to remain visible to the user. A null channel
     * means Android has not created it yet, which is valid before first use.
     */
    fun canAutoStartScheduledProfile(sessionAlreadyActive: Boolean): Boolean =
        !sessionAlreadyActive

    fun notificationSurfacesReady(
        permissionGranted: Boolean,
        appNotificationsEnabled: Boolean,
        reminderChannelImportance: Int?,
        sessionChannelImportance: Int?,
        importanceNone: Int
    ): Boolean = permissionGranted &&
        appNotificationsEnabled &&
        (reminderChannelImportance == null || reminderChannelImportance != importanceNone) &&
        (sessionChannelImportance == null || sessionChannelImportance != importanceNone)
}
