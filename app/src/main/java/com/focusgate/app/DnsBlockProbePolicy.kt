package com.focusgate.app

/**
 * A DNS NXDOMAIN response alone is not proof that the local filter blocked
 * the request; the upstream resolver can independently return NXDOMAIN.
 */
internal object DnsBlockProbePolicy {
    private const val RCODE_NXDOMAIN = 3

    fun confirmsLocalBlock(
        responseCode: Int,
        blockedCountBefore: Int,
        blockedCountAfter: Int
    ): Boolean = responseCode == RCODE_NXDOMAIN &&
        blockedCountBefore >= 0 &&
        blockedCountAfter > blockedCountBefore
}
