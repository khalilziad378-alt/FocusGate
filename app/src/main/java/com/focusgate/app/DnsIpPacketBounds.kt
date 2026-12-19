package com.focusgate.app

/**
 * Strict bounds checks for the basic IP + UDP packets accepted by the local DNS
 * tunnel. This intentionally rejects IPv6 extension headers and jumbograms.
 */
internal object DnsIpPacketBounds {
    fun isValidIpv4(
        totalLength: Int,
        headerLength: Int,
        udpLength: Int,
        packetLength: Int
    ): Boolean =
        headerLength in 20..60 &&
            totalLength == packetLength &&
            totalLength >= headerLength + 20 &&
            udpLength >= 20 &&
            udpLength == totalLength - headerLength

    fun isValidIpv6(
        payloadLength: Int,
        udpLength: Int,
        packetLength: Int
    ): Boolean =
        payloadLength >= 20 &&
            packetLength == 40 + payloadLength &&
            udpLength >= 20 &&
            udpLength == payloadLength
}
