package com.rewardguard.app.dns

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainMatcherTest {

    @Test
    fun matchesExactAndSubdomainsWithoutFalseSuffixMatches() {
        val matcher = DomainMatcher(
            blockedDomains = setOf("doubleclick.net", "unityads.unity3d.com")
        )

        assertTrue(matcher.isBlocked("doubleclick.net"))
        assertTrue(matcher.isBlocked("pubads.g.doubleclick.net"))
        assertTrue(matcher.isBlocked("PUBADS.G.DOUBLECLICK.NET."))
        assertTrue(matcher.isBlocked("auction.unityads.unity3d.com"))

        assertFalse(matcher.isBlocked("notdoubleclick.net"))
        assertFalse(matcher.isBlocked("unity3d.com"))
        assertFalse(matcher.isBlocked("play.googleapis.com"))
    }

    @Test
    fun allowlistOverridesBlocklistForExactOrSubdomain() {
        val matcher = DomainMatcher(
            blockedDomains = setOf("applovin.com", "doubleclick.net"),
            allowedDomains = setOf("rt.applovin.com", "doubleclick.net")
        )

        assertFalse(matcher.isBlocked("rt.applovin.com"))
        assertFalse(matcher.isBlocked("sub.rt.applovin.com"))
        assertTrue(matcher.isBlocked("d.applovin.com"))
        assertFalse(matcher.isBlocked("pubads.g.doubleclick.net"))
    }

    @Test
    fun parsesHostsPlainAndAdblockListFormats() {
        val rawLines = sequenceOf(
            "# comment line",
            "! adblock comment",
            "0.0.0.0 ads.example.com",
            "127.0.0.1 tracker.example.net # inline comment",
            "||banner.gameads.io^",
            "plain.adnetwork.org",
            "0.0.0.0 localhost",
            "@@||exception.example.com^"
        )

        val parsed = DomainMatcher.parseBlocklistLines(rawLines)
        assertEquals(
            setOf(
                "ads.example.com",
                "tracker.example.net",
                "banner.gameads.io",
                "plain.adnetwork.org"
            ),
            parsed
        )
    }
}
