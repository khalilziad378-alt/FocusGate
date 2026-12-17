package com.focusgate.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BlockedDomainTest {
    @Test
    fun normalizeRemovesSchemeWwwPathAndTrailingDot() {
        assertEquals(
            "example.com",
            BlockedDomain.normalize("HTTPS://WWW.Example.COM./article?id=4")
        )
        assertEquals("example.com", BlockedDomain.normalize("example.com."))
    }

    @Test
    fun normalizeRejectsIpAddressesAndInvalidHosts() {
        assertNull(BlockedDomain.normalize("127.0.0.1"))
        assertNull(BlockedDomain.normalize("https://-bad.example.com"))
        assertNull(BlockedDomain.normalize("not a domain"))
    }

    @Test
    fun matchesExactDomainAndSubdomainsButNotLookalikeSuffixes() {
        val blocked = setOf("example.com")
        assertTrue(BlockedDomain.matches("example.com", blocked))
        assertTrue(BlockedDomain.matches("news.example.com", blocked))
        assertTrue(BlockedDomain.matches("NEWS.EXAMPLE.COM.", blocked))
        assertFalse(BlockedDomain.matches("notexample.com", blocked))
        assertFalse(BlockedDomain.matches("example.net", blocked))
    }
}
