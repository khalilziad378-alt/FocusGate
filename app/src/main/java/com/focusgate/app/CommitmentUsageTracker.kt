package com.focusgate.app

/**
 * Tracks only the foreground time of one selected Commitment app at a time.
 * Time is measured with elapsedRealtime by the service, so wall-clock changes
 * cannot make an app's quota jump forward or backward.
 */
internal data class CommitmentUsageDelta(
    val packageName: String,
    val elapsedMillis: Long
)

internal class CommitmentUsageTracker {
    private var activePackage: String? = null
    private var lastCheckpointElapsedMs: Long = 0L

    fun switchTo(packageName: String?, nowElapsedMs: Long): CommitmentUsageDelta? {
        val delta = checkpoint(nowElapsedMs)
        activePackage = packageName
        lastCheckpointElapsedMs = if (packageName == null) 0L else nowElapsedMs
        return delta
    }

    fun checkpoint(nowElapsedMs: Long): CommitmentUsageDelta? {
        val packageName = activePackage ?: return null
        val elapsed = (nowElapsedMs - lastCheckpointElapsedMs).coerceAtLeast(0L)
        lastCheckpointElapsedMs = nowElapsedMs
        return if (elapsed > 0L) CommitmentUsageDelta(packageName, elapsed) else null
    }

    fun stop(nowElapsedMs: Long): CommitmentUsageDelta? = switchTo(null, nowElapsedMs)

    fun activePackage(): String? = activePackage

    fun reset() {
        activePackage = null
        lastCheckpointElapsedMs = 0L
    }
}

internal object CommitmentUsagePolicy {
    const val DEFAULT_LIMIT_MILLIS = 60L * 60L * 1000L

    fun isLimitReached(usedMillis: Long, limitMillis: Long = DEFAULT_LIMIT_MILLIS): Boolean =
        limitMillis > 0L && usedMillis >= limitMillis

    fun remainingMillis(usedMillis: Long, limitMillis: Long = DEFAULT_LIMIT_MILLIS): Long =
        (limitMillis - usedMillis).coerceAtLeast(0L)

    /**
     * Only WhatsApp and the user-selected optional apps receive a session quota.
     * Phone, SMS, emergency and Android system packages are deliberately excluded.
     */
    fun timeLimitedPackages(
        selectedOptionalApps: Set<String>,
        installedWhatsAppPackages: Set<String>,
        essentialPackages: Set<String>,
        phonePackage: String?,
        messagingPackage: String?,
        smsPackage: String?
    ): Set<String> = (selectedOptionalApps + installedWhatsAppPackages)
        .filterTo(linkedSetOf()) { packageName ->
            packageName !in essentialPackages &&
                packageName != phonePackage &&
                packageName != messagingPackage &&
                packageName != smsPackage
        }
}
