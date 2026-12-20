package com.focusgate.app

internal data class ParsedDnsQuestions(
    val hostnames: List<String>,
    val questionSectionEnd: Int
)

/**
 * Reads every QNAME in a DNS request before the filter decides whether to
 * forward it. A malformed or unsupported question is rejected rather than
 * forwarded without inspection.
 */
internal object DnsQuestionParser {
    private const val HEADER_SIZE = 12
    private const val MAX_QUESTIONS = 8
    private const val MAX_NAME_LENGTH = 253

    fun parse(packet: ByteArray): ParsedDnsQuestions? {
        if (packet.size < HEADER_SIZE || (packet[2].toInt() and 0x80) != 0) return null
        val questionCount = readU16(packet, 4)
        if (questionCount !in 1..MAX_QUESTIONS) return null

        var offset = HEADER_SIZE
        val names = ArrayList<String>(questionCount)
        repeat(questionCount) {
            val labels = ArrayList<String>()
            var nameLength = 0
            var terminated = false
            while (offset < packet.size) {
                val labelLength = packet[offset].toInt() and 0xFF
                offset++
                if (labelLength == 0) {
                    terminated = true
                    break
                }
                // QNAME compression pointers are unusual in client queries.
                // Reject them safely instead of forwarding an uninspected name.
                if ((labelLength and 0xC0) != 0 || labelLength > 63 ||
                    offset + labelLength > packet.size
                ) return null
                val labelBytes = packet.copyOfRange(offset, offset + labelLength)
                if (labelBytes.any { (it.toInt() and 0xFF) !in 0x21..0x7E }) return null
                val label = labelBytes.toString(Charsets.US_ASCII)
                nameLength += labelLength + if (labels.isEmpty()) 0 else 1
                if (nameLength > MAX_NAME_LENGTH) return null
                labels.add(label)
                offset += labelLength
            }
            if (!terminated || labels.isEmpty() || offset + 4 > packet.size) return null
            names.add(labels.joinToString("."))
            offset += 4 // QTYPE and QCLASS
        }
        return ParsedDnsQuestions(names, offset)
    }

    private fun readU16(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)
}
