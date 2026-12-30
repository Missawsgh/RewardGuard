package com.rewardguard.app.accessibility

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdSkipHeuristicsTest {

    private val screen = AdSkipHeuristics.ScreenBounds(width = 1080, height = 2400)

    private fun node(
        text: String? = null,
        desc: String? = null,
        viewId: String? = null,
        clickable: Boolean = true,
        enabled: Boolean = true,
        visible: Boolean = true,
        left: Int = 940,
        top: Int = 80,
        right: Int = 1040,
        bottom: Int = 180
    ) = AdSkipHeuristics.AdNodeInfo(
        text = text,
        contentDescription = desc,
        viewIdResourceName = viewId,
        className = "android.widget.Button",
        isClickable = clickable,
        isEnabled = enabled,
        isVisibleToUser = visible,
        left = left,
        top = top,
        right = right,
        bottom = bottom
    )

    @Test
    fun acceptsExplicitSkipAdButton() {
        val skipBtn = node(text = "Skip Ad", left = 800, top = 120, right = 1040, bottom = 210)
        assertTrue(AdSkipHeuristics.isSafeSkipOrCloseCandidate(skipBtn, screen, insideKnownAdWindow = true))
    }

    @Test
    fun rejectsInstallDownloadAndFullScreenOverlays() {
        val installBtn = node(text = "Install Now", left = 800, top = 120, right = 1040, bottom = 210)
        val downloadBtn = node(desc = "Download Game", left = 800, top = 120, right = 1040, bottom = 210)
        val fullScreenAd = node(text = "Skip Ad", left = 0, top = 0, right = 1080, bottom = 1800)
        val countdownSkip = node(text = "Skip in 5", left = 800, top = 120, right = 1040, bottom = 210)

        assertFalse(AdSkipHeuristics.isSafeSkipOrCloseCandidate(installBtn, screen, insideKnownAdWindow = true))
        assertFalse(AdSkipHeuristics.isSafeSkipOrCloseCandidate(downloadBtn, screen, insideKnownAdWindow = true))
        assertFalse(AdSkipHeuristics.isSafeSkipOrCloseCandidate(fullScreenAd, screen, insideKnownAdWindow = true))
        assertFalse(AdSkipHeuristics.isSafeSkipOrCloseCandidate(countdownSkip, screen, insideKnownAdWindow = true))
    }

    @Test
    fun requiresKnownAdWindowAndTopCornerForGenericCloseIcon() {
        val topRightX = node(desc = "Close", left = 960, top = 90, right = 1050, bottom = 180)
        val centerClose = node(desc = "Close", left = 450, top = 1100, right = 630, bottom = 1200)

        assertTrue(AdSkipHeuristics.isSafeSkipOrCloseCandidate(topRightX, screen, insideKnownAdWindow = true))
        assertFalse(AdSkipHeuristics.isSafeSkipOrCloseCandidate(topRightX, screen, insideKnownAdWindow = false))
        assertFalse(AdSkipHeuristics.isSafeSkipOrCloseCandidate(centerClose, screen, insideKnownAdWindow = true))
    }

    @Test
    fun detectsActiveRewardCountdownsAndRewardGranted() {
        assertTrue(AdSkipHeuristics.hasActiveRewardCountdown(listOf("Reward in 12 seconds")))
        assertTrue(AdSkipHeuristics.hasActiveRewardCountdown(listOf("15s remaining")))
        assertTrue(AdSkipHeuristics.hasActiveRewardCountdown(listOf("Close in 4")))

        assertFalse(AdSkipHeuristics.hasActiveRewardCountdown(listOf("Reward granted", "Close")))
        assertTrue(AdSkipHeuristics.isRewardGranted(listOf("Reward granted")))
    }

    @Test
    fun recognizesKnownAdSdkActivities() {
        assertTrue(AdSkipHeuristics.isKnownAdWindow("com.google.android.gms.ads.AdActivity"))
        assertTrue(AdSkipHeuristics.isKnownAdWindow("com.applovin.adview.AppLovinFullscreenActivity"))
        assertTrue(AdSkipHeuristics.isKnownAdWindow("com.unity3d.services.ads.adunit.AdUnitActivity"))
        assertFalse(AdSkipHeuristics.isKnownAdWindow("com.example.game.MainActivity"))
    }
}
