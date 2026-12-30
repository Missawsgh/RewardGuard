package com.rewardguard.app.dns

import java.io.ByteArrayOutputStream

/**
 * Pure-Kotlin IPv4 + UDP + RFC 1035 DNS packet parser and synthetic response builder.
 *
 * Keeps all packet framing logic independent of Android APIs so it can be thoroughly unit-tested
 * on the JVM.
 */
object DnsPacket {

    const val PROTOCOL_UDP = 17
    const val DNS_PORT = 53
    const val QTYPE_A = 1
    const val QTYPE_AAAA = 28

    data class ParsedIpv4UdpDnsQuery(
        val srcIp: ByteArray,
        val dstIp: ByteArray,
        val srcPort: Int,
        val dstPort: Int,
        val dnsPayload: ByteArray,
        val transactionId: Int,
        val domain: String,
        val qType: Int,
        val qClass: Int,
        val questionEndOffset: Int
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is ParsedIpv4UdpDnsQuery) return false
            return srcIp.contentEquals(other.srcIp) &&
                dstIp.contentEquals(other.dstIp) &&
                srcPort == other.srcPort &&
                dstPort == other.dstPort &&
                dnsPayload.contentEquals(other.dnsPayload) &&
                transactionId == other.transactionId &&
                domain == other.domain &&
                qType == other.qType &&
                qClass == other.qClass &&
                questionEndOffset == other.questionEndOffset
        }

        override fun hashCode(): Int {
            var result = srcIp.contentHashCode()
            result = 31 * result + dstIp.contentHashCode()
            result = 31 * result + srcPort
            result = 31 * result + dstPort
            result = 31 * result + transactionId
            result = 31 * result + domain.hashCode()
            result = 31 * result + qType
            result = 31 * result + qClass
            return result
        }
    }

    /**
     * Parses a raw IPv4 packet read from a TUN interface.
     * Returns null if the packet is not an IPv4 UDP DNS query (e.g. IPv6, TCP, ICMP, malformed).
     */
    fun parseIpv4UdpDnsQuery(packet: ByteArray, length: Int = packet.size): ParsedIpv4UdpDnsQuery? {
        if (length < 20 + 8 + 12) return null

        val version = (packet[0].toInt() ushr 4) and 0x0F
        if (version != 4) return null

        val ihlBytes = (packet[0].toInt() and 0x0F) * 4
        if (ihlBytes < 20 || length < ihlBytes + 8 + 12) return null

        val totalLength = readUInt16(packet, 2)
        val effectiveLen = minOf(length, totalLength)
        if (effectiveLen < ihlBytes + 8 + 12) return null

        val protocol = packet[9].toInt() and 0xFF
        if (protocol != PROTOCOL_UDP) return null

        val srcIp = packet.copyOfRange(12, 16)
        val dstIp = packet.copyOfRange(16, 20)

        val udpOffset = ihlBytes
        val srcPort = readUInt16(packet, udpOffset)
        val dstPort = readUInt16(packet, udpOffset + 2)
        val udpLength = readUInt16(packet, udpOffset + 4)

        if (udpLength < 8 + 12 || udpOffset + udpLength > effectiveLen) return null

        val dnsOffset = udpOffset + 8
        val dnsLength = udpLength - 8
        val dnsPayload = packet.copyOfRange(dnsOffset, dnsOffset + dnsLength)

        // Check QR bit (must be 0 for query) and QDCOUNT >= 1
        val flags = readUInt16(dnsPayload, 2)
        val isResponse = (flags and 0x8000) != 0
        if (isResponse) return null

        val qdCount = readUInt16(dnsPayload, 4)
        if (qdCount < 1) return null

        val parsedQuestion = parseQuestion(dnsPayload) ?: return null
        val transactionId = readUInt16(dnsPayload, 0)

        return ParsedIpv4UdpDnsQuery(
            srcIp = srcIp,
            dstIp = dstIp,
            srcPort = srcPort,
            dstPort = dstPort,
            dnsPayload = dnsPayload,
            transactionId = transactionId,
            domain = parsedQuestion.domain,
            qType = parsedQuestion.qType,
            qClass = parsedQuestion.qClass,
            questionEndOffset = parsedQuestion.questionEndOffset
        )
    }

    private data class ParsedQuestion(
        val domain: String,
        val qType: Int,
        val qClass: Int,
        val questionEndOffset: Int
    )

    private fun parseQuestion(dns: ByteArray): ParsedQuestion? {
        if (dns.size < 12) return null
        val labels = mutableListOf<String>()
        var offset = 12
        var jumped = false
        var endAfterName = -1
        var guard = 0

        while (offset < dns.size && guard++ < 128) {
            val len = dns[offset].toInt() and 0xFF
            when {
                len == 0 -> {
                    if (!jumped) {
                        endAfterName = offset + 1
                    }
                    break
                }
                (len and 0xC0) == 0xC0 -> {
                    if (offset + 1 >= dns.size) return null
                    val ptr = ((len and 0x3F) shl 8) or (dns[offset + 1].toInt() and 0xFF)
                    if (ptr >= dns.size) return null
                    if (!jumped) {
                        endAfterName = offset + 2
                        jumped = true
                    }
                    offset = ptr
                }
                (len and 0xC0) != 0 -> return null
                else -> {
                    val labelStart = offset + 1
                    val labelEnd = labelStart + len
                    if (labelEnd > dns.size) return null
                    labels.add(String(dns, labelStart, len, Charsets.US_ASCII))
                    offset = labelEnd
                }
            }
        }

        if (endAfterName < 0 || endAfterName + 4 > dns.size) return null

        val qType = readUInt16(dns, endAfterName)
        val qClass = readUInt16(dns, endAfterName + 2)
        val domain = labels.joinToString(".").lowercase().trimEnd('.')
        if (domain.isEmpty()) return null

        return ParsedQuestion(
            domain = domain,
            qType = qType,
            qClass = qClass,
            questionEndOffset = endAfterName + 4
        )
    }

    /**
     * Builds a synthetic blocked DNS response wrapped in an IPv4/UDP packet ready to write to TUN.
     *
     * When [useNullIp] is true:
     *  - A (IPv4) queries receive 0.0.0.0 (TTL 60s)
     *  - AAAA (IPv6) queries receive :: (TTL 60s)
     *  - Other types (e.g., HTTPS/65, SVCB/64) receive NXDOMAIN (RCODE=3)
     * When [useNullIp] is false:
     *  - All queries receive NXDOMAIN (RCODE=3)
     */
    fun buildBlockedResponsePacket(
        query: ParsedIpv4UdpDnsQuery,
        useNullIp: Boolean = true
    ): ByteArray {
        val dnsResponse = buildBlockedDnsPayload(query, useNullIp)
        return wrapIpv4UdpPacket(
            srcIp = query.dstIp,
            dstIp = query.srcIp,
            srcPort = query.dstPort,
            dstPort = query.srcPort,
            udpPayload = dnsResponse
        )
    }

    fun buildBlockedDnsPayload(
        query: ParsedIpv4UdpDnsQuery,
        useNullIp: Boolean = true
    ): ByteArray {
        val questionSection = query.dnsPayload.copyOfRange(12, query.questionEndOffset)
        val rdBit = readUInt16(query.dnsPayload, 2) and 0x0100
        val out = ByteArrayOutputStream(query.questionEndOffset + 32)

        val returnNullAnswer = useNullIp && (query.qType == QTYPE_A || query.qType == QTYPE_AAAA)

        // Header: ID (2), Flags (2), QDCOUNT (2), ANCOUNT (2), NSCOUNT (2), ARCOUNT (2)
        writeUInt16(out, query.transactionId)
        val rcode = if (returnNullAnswer) 0 else 3 // NOERROR vs NXDOMAIN
        val responseFlags = 0x8000 or rdBit or 0x0080 or rcode // QR=1, RD=copied, RA=1
        writeUInt16(out, responseFlags)
        writeUInt16(out, 1) // QDCOUNT
        writeUInt16(out, if (returnNullAnswer) 1 else 0) // ANCOUNT
        writeUInt16(out, 0) // NSCOUNT
        writeUInt16(out, 0) // ARCOUNT

        // Echo exact Question section
        out.write(questionSection)

        if (returnNullAnswer) {
            // Name pointer to offset 12 (0xC00C)
            writeUInt16(out, 0xC00C)
            writeUInt16(out, query.qType)
            writeUInt16(out, query.qClass)
            // TTL = 60 seconds
            writeUInt32(out, 60)
            if (query.qType == QTYPE_A) {
                writeUInt16(out, 4)
                out.write(ByteArray(4)) // 0.0.0.0
            } else {
                writeUInt16(out, 16)
                out.write(ByteArray(16)) // ::
            }
        }

        return out.toByteArray()
    }

    /**
     * Wraps an upstream DNS response payload in an IPv4/UDP packet addressed back to the original
     * client socket that sent [query].
     */
    fun buildForwardedResponsePacket(
        query: ParsedIpv4UdpDnsQuery,
        upstreamDnsResponse: ByteArray
    ): ByteArray {
        return wrapIpv4UdpPacket(
            srcIp = query.dstIp,
            dstIp = query.srcIp,
            srcPort = query.dstPort,
            dstPort = query.srcPort,
            udpPayload = upstreamDnsResponse
        )
    }

    /**
     * Constructs a complete IPv4 + UDP packet with valid IPv4 header checksum and UDP checksum.
     */
    fun wrapIpv4UdpPacket(
        srcIp: ByteArray,
        dstIp: ByteArray,
        srcPort: Int,
        dstPort: Int,
        udpPayload: ByteArray
    ): ByteArray {
        require(srcIp.size == 4 && dstIp.size == 4) { "IPv4 addresses must be 4 bytes" }

        val ipHeaderLen = 20
        val udpLen = 8 + udpPayload.size
        val totalLen = ipHeaderLen + udpLen
        val packet = ByteArray(totalLen)

        // IPv4 Header
        packet[0] = 0x45.toByte() // Version 4, IHL 5 (20 bytes)
        packet[1] = 0x00 // DSCP / ECN
        putUInt16(packet, 2, totalLen)
        putUInt16(packet, 4, (System.nanoTime() and 0xFFFF).toInt()) // Identification
        putUInt16(packet, 6, 0x4000) // Flags: Don't Fragment
        packet[8] = 64.toByte() // TTL
        packet[9] = PROTOCOL_UDP.toByte()
        // Checksum bytes 10..11 left 0 before computing
        System.arraycopy(srcIp, 0, packet, 12, 4)
        System.arraycopy(dstIp, 0, packet, 16, 4)

        val ipChecksum = computeChecksum(packet, 0, ipHeaderLen)
        putUInt16(packet, 10, ipChecksum)

        // UDP Header
        putUInt16(packet, 20, srcPort)
        putUInt16(packet, 22, dstPort)
        putUInt16(packet, 24, udpLen)
        // UDP checksum bytes 26..27 left 0 before computing
        System.arraycopy(udpPayload, 0, packet, 28, udpPayload.size)

        val udpChecksum = computeUdpChecksum(srcIp, dstIp, packet, 20, udpLen)
        putUInt16(packet, 26, if (udpChecksum == 0) 0xFFFF else udpChecksum)

        return packet
    }

    fun computeChecksum(data: ByteArray, offset: Int, length: Int): Int {
        var sum = 0L
        var i = offset
        val end = offset + length
        while (i + 1 < end) {
            sum += ((data[i].toInt() and 0xFF) shl 8) or (data[i + 1].toInt() and 0xFF)
            i += 2
        }
        if (i < end) {
            sum += (data[i].toInt() and 0xFF) shl 8
        }
        while ((sum ushr 16) != 0L) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        return (sum.inv() and 0xFFFF).toInt()
    }

    fun computeUdpChecksum(
        srcIp: ByteArray,
        dstIp: ByteArray,
        udpSegment: ByteArray,
        udpOffset: Int,
        udpLength: Int
    ): Int {
        var sum = 0L
        // Pseudo-header: srcIp (4), dstIp (4), zero+proto (2), udpLength (2)
        sum += ((srcIp[0].toInt() and 0xFF) shl 8) or (srcIp[1].toInt() and 0xFF)
        sum += ((srcIp[2].toInt() and 0xFF) shl 8) or (srcIp[3].toInt() and 0xFF)
        sum += ((dstIp[0].toInt() and 0xFF) shl 8) or (dstIp[1].toInt() and 0xFF)
        sum += ((dstIp[2].toInt() and 0xFF) shl 8) or (dstIp[3].toInt() and 0xFF)
        sum += PROTOCOL_UDP
        sum += udpLength

        var i = udpOffset
        val end = udpOffset + udpLength
        while (i + 1 < end) {
            sum += ((udpSegment[i].toInt() and 0xFF) shl 8) or (udpSegment[i + 1].toInt() and 0xFF)
            i += 2
        }
        if (i < end) {
            sum += (udpSegment[i].toInt() and 0xFF) shl 8
        }
        while ((sum ushr 16) != 0L) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        return (sum.inv() and 0xFFFF).toInt()
    }

    private fun readUInt16(buf: ByteArray, offset: Int): Int {
        return ((buf[offset].toInt() and 0xFF) shl 8) or (buf[offset + 1].toInt() and 0xFF)
    }

    private fun putUInt16(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = ((value ushr 8) and 0xFF).toByte()
        buf[offset + 1] = (value and 0xFF).toByte()
    }

    private fun writeUInt16(out: ByteArrayOutputStream, value: Int) {
        out.write((value ushr 8) and 0xFF)
        out.write(value and 0xFF)
    }

    private fun writeUInt32(out: ByteArrayOutputStream, value: Int) {
        out.write((value ushr 24) and 0xFF)
        out.write((value ushr 16) and 0xFF)
        out.write((value ushr 8) and 0xFF)
        out.write(value and 0xFF)
    }
}
