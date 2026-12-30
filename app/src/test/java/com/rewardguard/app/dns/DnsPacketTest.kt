package com.rewardguard.app.dns

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream

class DnsPacketTest {

    private fun buildSampleDnsQueryPayload(
        txId: Int,
        domain: String,
        qType: Int = DnsPacket.QTYPE_A
    ): ByteArray {
        val out = ByteArrayOutputStream()
        out.write((txId ushr 8) and 0xFF)
        out.write(txId and 0xFF)
        // Standard query with RD=1 (0x0100)
        out.write(0x01)
        out.write(0x00)
        // QDCOUNT = 1, ANCOUNT = 0, NSCOUNT = 0, ARCOUNT = 0
        out.write(byteArrayOf(0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00))
        for (label in domain.split('.')) {
            out.write(label.length)
            out.write(label.toByteArray(Charsets.US_ASCII))
        }
        out.write(0x00)
        out.write((qType ushr 8) and 0xFF)
        out.write(qType and 0xFF)
        // QCLASS = IN (1)
        out.write(0x00)
        out.write(0x01)
        return out.toByteArray()
    }

    @Test
    fun parsesIpv4UdpDnsQueryAccurately() {
        val dnsPayload = buildSampleDnsQueryPayload(0x1A2B, "pubads.g.doubleclick.net", DnsPacket.QTYPE_A)
        val srcIp = byteArrayOf(10, 111, 222.toByte(), 1)
        val dstIp = byteArrayOf(10, 111, 222.toByte(), 2)
        val rawPacket = DnsPacket.wrapIpv4UdpPacket(
            srcIp = srcIp,
            dstIp = dstIp,
            srcPort = 54321,
            dstPort = 53,
            udpPayload = dnsPayload
        )

        val parsed = DnsPacket.parseIpv4UdpDnsQuery(rawPacket)
        assertNotNull(parsed)
        parsed!!
        assertEquals("pubads.g.doubleclick.net", parsed.domain)
        assertEquals(0x1A2B, parsed.transactionId)
        assertEquals(54321, parsed.srcPort)
        assertEquals(53, parsed.dstPort)
        assertEquals(DnsPacket.QTYPE_A, parsed.qType)
        assertArrayEquals(srcIp, parsed.srcIp)
        assertArrayEquals(dstIp, parsed.dstIp)
    }

    @Test
    fun buildsValidBlockedNullIpResponseWithValidChecksums() {
        val dnsPayload = buildSampleDnsQueryPayload(0xBEEF, "ads.unity3d.com", DnsPacket.QTYPE_A)
        val srcIp = byteArrayOf(10, 111, 222.toByte(), 1)
        val dstIp = byteArrayOf(10, 111, 222.toByte(), 2)
        val queryPacket = DnsPacket.wrapIpv4UdpPacket(srcIp, dstIp, 40000, 53, dnsPayload)
        val query = DnsPacket.parseIpv4UdpDnsQuery(queryPacket)!!

        val blockedPacket = DnsPacket.buildBlockedResponsePacket(query, useNullIp = true)

        // IPv4 checksum over complete header (including checksum field) must equal 0
        assertEquals(0, DnsPacket.computeChecksum(blockedPacket, 0, 20))

        // Verify swapped source/destination IPs and ports
        assertArrayEquals(dstIp, blockedPacket.copyOfRange(12, 16))
        assertArrayEquals(srcIp, blockedPacket.copyOfRange(16, 20))
        val respSrcPort = ((blockedPacket[20].toInt() and 0xFF) shl 8) or (blockedPacket[21].toInt() and 0xFF)
        val respDstPort = ((blockedPacket[22].toInt() and 0xFF) shl 8) or (blockedPacket[23].toInt() and 0xFF)
        assertEquals(53, respSrcPort)
        assertEquals(40000, respDstPort)

        // Verify UDP checksum validates to 0
        val udpLen = ((blockedPacket[24].toInt() and 0xFF) shl 8) or (blockedPacket[25].toInt() and 0xFF)
        assertEquals(
            0,
            DnsPacket.computeUdpChecksum(
                srcIp = dstIp,
                dstIp = srcIp,
                udpSegment = blockedPacket,
                udpOffset = 20,
                udpLength = udpLen
            )
        )

        // DNS response header: QR=1, RCODE=0, ANCOUNT=1, and last 4 bytes are 0.0.0.0
        val dnsStart = 28
        val txId = ((blockedPacket[dnsStart].toInt() and 0xFF) shl 8) or (blockedPacket[dnsStart + 1].toInt() and 0xFF)
        val flags = ((blockedPacket[dnsStart + 2].toInt() and 0xFF) shl 8) or (blockedPacket[dnsStart + 3].toInt() and 0xFF)
        val anCount = ((blockedPacket[dnsStart + 6].toInt() and 0xFF) shl 8) or (blockedPacket[dnsStart + 7].toInt() and 0xFF)
        assertEquals(0xBEEF, txId)
        assertEquals(0x8180, flags)
        assertEquals(1, anCount)
        assertArrayEquals(byteArrayOf(0, 0, 0, 0), blockedPacket.copyOfRange(blockedPacket.size - 4, blockedPacket.size))
    }

    @Test
    fun buildsNxdomainResponseWhenNullIpDisabled() {
        val dnsPayload = buildSampleDnsQueryPayload(0x4444, "d.applovin.com", DnsPacket.QTYPE_A)
        val queryPacket = DnsPacket.wrapIpv4UdpPacket(
            byteArrayOf(10, 111, 222.toByte(), 1),
            byteArrayOf(10, 111, 222.toByte(), 2),
            55555,
            53,
            dnsPayload
        )
        val query = DnsPacket.parseIpv4UdpDnsQuery(queryPacket)!!

        val dnsResp = DnsPacket.buildBlockedDnsPayload(query, useNullIp = false)
        val flags = ((dnsResp[2].toInt() and 0xFF) shl 8) or (dnsResp[3].toInt() and 0xFF)
        val anCount = ((dnsResp[6].toInt() and 0xFF) shl 8) or (dnsResp[7].toInt() and 0xFF)
        assertEquals(3, flags and 0x000F) // RCODE = NXDOMAIN
        assertEquals(0, anCount)
    }

    @Test
    fun ignoresNonIpv4OrTruncatedPackets() {
        assertNull(DnsPacket.parseIpv4UdpDnsQuery(ByteArray(10)))
        val ipv6Stub = ByteArray(60)
        ipv6Stub[0] = 0x60.toByte()
        assertNull(DnsPacket.parseIpv4UdpDnsQuery(ipv6Stub))
    }
}
