package com.focusgate.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DnsIpPacketBoundsTest {
    @Test
    fun acceptsWellFormedIpv4DnsPacketLengths() {
        assertTrue(
            DnsIpPacketBounds.isValidIpv4(
                totalLength = 20 + 8 + 12,
                headerLength = 20,
                udpLength = 8 + 12,
                packetLength = 40
            )
        )
    }

    @Test
    fun rejectsIpv4LengthMismatchAndTruncatedDnsPayload() {
        assertFalse(DnsIpPacketBounds.isValidIpv4(40, 20, 20, 41))
        assertFalse(DnsIpPacketBounds.isValidIpv4(39, 20, 19, 39))
        assertFalse(DnsIpPacketBounds.isValidIpv4(40, 20, 19, 40))
        assertFalse(DnsIpPacketBounds.isValidIpv4(40, 24, 20, 40))
    }

    @Test
    fun acceptsWellFormedIpv6DnsPacketLengths() {
        assertTrue(
            DnsIpPacketBounds.isValidIpv6(
                payloadLength = 8 + 12,
                udpLength = 8 + 12,
                packetLength = 40 + 8 + 12
            )
        )
    }

    @Test
    fun rejectsIpv6PayloadAndUdpLengthMismatches() {
        assertFalse(DnsIpPacketBounds.isValidIpv6(20, 20, 61))
        assertFalse(DnsIpPacketBounds.isValidIpv6(20, 19, 60))
        assertFalse(DnsIpPacketBounds.isValidIpv6(19, 19, 59))
    }
}
