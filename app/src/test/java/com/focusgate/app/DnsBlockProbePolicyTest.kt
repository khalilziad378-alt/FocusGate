package com.focusgate.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DnsBlockProbePolicyTest {
    @Test
    fun upstreamNxDomainWithoutLocalCounterIncreaseIsNotSuccess() {
        assertFalse(DnsBlockProbePolicy.confirmsLocalBlock(3, 4, 4))
    }

    @Test
    fun localCounterIncreaseConfirmsBlockedNxDomainResponse() {
        assertTrue(DnsBlockProbePolicy.confirmsLocalBlock(3, 4, 5))
    }

    @Test
    fun counterIncreaseWithoutNxDomainDoesNotConfirmBlock() {
        assertFalse(DnsBlockProbePolicy.confirmsLocalBlock(0, 4, 5))
    }

    @Test
    fun negativeBaselineCannotConfirmLocalBlock() {
        assertFalse(DnsBlockProbePolicy.confirmsLocalBlock(3, -1, 1))
    }
}
