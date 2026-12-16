package com.focusgate.app

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

/**
 * Converts the duration control's selected unit into the one canonical value
 * used by the session engine: seconds.
 */
internal object SessionDuration {
    const val MAX_SECONDS = 12 * 60 * 60

    fun parse(value: String, unit: String): Int? {
        val amount = try {
            BigDecimal(value.trim())
        } catch (_: Exception) {
            return null
        }
        if (amount <= BigDecimal.ZERO) return null
        val multiplier = when (unit) {
            "seconds" -> 1
            "hours" -> 60 * 60
            else -> 60
        }
        val seconds = amount.multiply(BigDecimal(multiplier))
            .setScale(0, RoundingMode.HALF_UP)
        if (seconds < BigDecimal.ONE || seconds > BigDecimal(MAX_SECONDS)) return null
        return seconds.toInt()
    }

    /** Keep the exact selected duration when the user changes its display unit. */
    fun convertInput(totalSeconds: Int, unit: String): String {
        val divisor = when (unit) {
            "seconds" -> 1
            "hours" -> 3600
            else -> 60
        }
        return BigDecimal(totalSeconds)
            .divide(BigDecimal(divisor), 8, RoundingMode.HALF_UP)
            .stripTrailingZeros()
            .toPlainString()
    }

    fun formatLabel(totalSeconds: Int): String {
        val safe = totalSeconds.coerceAtLeast(0)
        val hours = safe / 3600
        val minutes = (safe % 3600) / 60
        val seconds = safe % 60
        return buildList {
            if (hours > 0) add("$hours ساعة")
            if (minutes > 0) add("$minutes دقيقة")
            if (seconds > 0 || isEmpty()) add("$seconds ثانية")
        }.joinToString(" و ")
    }

    fun formatCountdown(milliseconds: Long): String {
        val total = (milliseconds.coerceAtLeast(0L) + 999L) / 1000L
        val hours = total / 3600L
        val minutes = (total % 3600L) / 60L
        val seconds = total % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", total / 60L, seconds)
        }
    }
}
