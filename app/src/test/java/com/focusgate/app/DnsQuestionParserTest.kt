package com.focusgate.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

class DnsQuestionParserTest {
    @Test
    fun parsesEveryQuestionInMultiQuestionRequest() {
        val parsed = DnsQuestionParser.parse(
            dnsQuery("example.com", "blocked.example")
        )
        assertEquals(listOf("example.com", "blocked.example"), parsed?.hostnames)
        assertTrue(
            parsed!!.hostnames.any { BlockedDomain.matches(it, setOf("blocked.example")) }
        )
        assertEquals(dnsQuery("example.com", "blocked.example").size, parsed.questionSectionEnd + 0)
    }

    @Test
    fun oneQuestionAndSubdomainsAreParsed() {
        val parsed = DnsQuestionParser.parse(dnsQuery("news.example.com"))
        assertEquals(listOf("news.example.com"), parsed?.hostnames)
        assertTrue(BlockedDomain.matches(parsed!!.hostnames.single(), setOf("example.com")))
        assertFalse(BlockedDomain.matches("notexample.com", setOf("example.com")))
    }

    @Test
    fun malformedOrExcessiveQuestionCountsAreRejected() {
        val zeroQuestions = dnsQuery("example.com").also {
            it[4] = 0
            it[5] = 0
        }
        val excessiveQuestions = dnsQuery("example.com").also {
            it[4] = 0
            it[5] = 9
        }
        assertNull(DnsQuestionParser.parse(zeroQuestions))
        assertNull(DnsQuestionParser.parse(excessiveQuestions))
    }

    @Test
    fun rejectsCompressedQuestionNames() {
        val query = dnsQuery("example.com")
        query[12] = 0xC0.toByte()
        query[13] = 0x0C
        assertNull(DnsQuestionParser.parse(query))
    }

    @Test
    fun rejectsTruncatedLabelsAndMissingQuestionFields() {
        val query = dnsQuery("example.com")
        assertNull(DnsQuestionParser.parse(query.copyOf(15)))
        assertNull(DnsQuestionParser.parse(query.copyOf(query.size - 2)))
    }

    @Test
    fun rejectsNonPrintableHostnameBytes() {
        val query = dnsQuery("example.com")
        query[13] = 0x20
        assertNull(DnsQuestionParser.parse(query))
    }

    private fun dnsQuery(vararg hostnames: String): ByteArray {
        val output = ByteArrayOutputStream()
        val data = DataOutputStream(output)
        data.writeShort(0x1234)
        data.writeShort(0x0100)
        data.writeShort(hostnames.size)
        data.writeShort(0)
        data.writeShort(0)
        data.writeShort(0)
        hostnames.forEach { hostname ->
            hostname.split('.').forEach { label ->
                val bytes = label.toByteArray(Charsets.US_ASCII)
                data.writeByte(bytes.size)
                data.write(bytes)
            }
            data.writeByte(0)
            data.writeShort(1)
            data.writeShort(1)
        }
        return output.toByteArray()
    }
}
