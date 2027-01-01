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

    /**
     * Keep Commitment restrictions active only when an actual session deadline
     * was persisted but its clock state is temporarily inconsistent. A missing
     * deadline means startup was interrupted before the session became enforceable;
     * never turn that partial state into an indefinite app lockout.
     */
    fun shouldHoldCommitmentDuringInvalidClock(
        sessionMode: String,
        sessionStartedAt: Long,
        hasSessionEndMarker: Boolean,
        sessionRemainingMillis: Long,
        deadlineExpired: Boolean
    ): Boolean = sessionMode == MODE_COMMITMENT &&
        sessionStartedAt > 0L &&
        hasSessionEndMarker &&
        sessionRemainingMillis <= 0L &&
        !deadlineExpired

    fun shouldAbortCommitmentSession(
        sessionMode: String,
        sessionRemainingMillis: Long,
        accessibilityReady: Boolean,
        unavailableDurationMillis: Long,
        gracePeriodMillis: Long
    ): Boolean = sessionMode == MODE_COMMITMENT &&
        sessionRemainingMillis > 0L &&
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
     * Auto-start checks the channel used by the ongoing foreground session.
     * A separate channel check is used when posting a fallback reminder.
     */
    fun canAutoStartScheduledProfile(sessionAlreadyActive: Boolean): Boolean =
        !sessionAlreadyActive

    /**
     * Android 10 and below cannot bind NotificationListenerService on devices
     * that the system explicitly classifies as low-RAM. The app minimum is 29.
     */
    fun notificationListenerPlatformSupported(
        sdkInt: Int,
        lowRamDevice: Boolean
    ): Boolean = sdkInt > 29 || !lowRamDevice

    fun notificationChannelReady(
        permissionGranted: Boolean,
        appNotificationsEnabled: Boolean,
        channelImportance: Int?,
        importanceNone: Int
    ): Boolean = permissionGranted &&
        appNotificationsEnabled &&
        (channelImportance == null || channelImportance != importanceNone)
}
