package com.focusgate.app

import android.net.Uri
import java.net.IDN
import java.util.Locale

internal object BlockedDomain {
    fun normalize(input: String): String? {
        val raw = input.trim()
        if (raw.isEmpty() || raw.any { it.isWhitespace() }) return null

        // Parse the authority independently of URL scheme casing. Android Uri
        // may preserve an uppercase scheme in a way that makes host extraction
        // inconsistent across platform versions.
        val authorityAndPath = raw.substringAfter("://", raw)
        val authority = authorityAndPath
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
        if (authority.isBlank() || authority.contains('@')) return null

        val host = if (authority.startsWith("[")) {
            val closeBracket = authority.indexOf(']')
            if (closeBracket <= 1) return null
            authority.substring(1, closeBracket)
        } else {
            val firstColon = authority.indexOf(':')
            val lastColon = authority.lastIndexOf(':')
            if (firstColon >= 0 && firstColon == lastColon) {
                authority.substring(0, lastColon)
            } else {
                authority
            }
        }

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
