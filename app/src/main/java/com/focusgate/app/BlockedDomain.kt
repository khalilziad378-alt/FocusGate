package com.focusgate.app

import android.net.Uri
import java.net.IDN
import java.util.Locale

internal object BlockedDomain {
    fun normalize(input: String): String? {
        val raw = input.trim()
        if (raw.isEmpty() || raw.any { it.isWhitespace() }) return null

        val candidate = if (raw.contains("://")) raw else "https://$raw"
        val host = try {
            Uri.parse(candidate).host
        } catch (_: Exception) {
            null
        } ?: return null

        var ascii = try {
            IDN.toASCII(host.trimEnd('.').lowercase(Locale.ROOT), IDN.USE_STD3_ASCII_RULES)
        } catch (_: Exception) {
            return null
        }

        if (ascii.startsWith("www.")) ascii = ascii.removePrefix("www.")
        if (ascii.length !in 4..253 || !ascii.contains('.')) return null
        if (ascii.contains(':') || ascii.matches(Regex("""\d{1,3}(\.\d{1,3}){3}"""))) return null

        val labels = ascii.split('.')
        if (labels.any { label ->
                label.isEmpty() || label.length > 63 ||
                    !label.matches(Regex("""[a-z0-9](?:[a-z0-9-]*[a-z0-9])?"""))
            }
        ) return null

        return ascii
    }

    fun matches(host: String, blockedDomains: Set<String>): Boolean {
        val normalizedHost = host.trimEnd('.').lowercase(Locale.ROOT)
        return blockedDomains.any { domain ->
            normalizedHost == domain || normalizedHost.endsWith(".$domain")
        }
    }
}
