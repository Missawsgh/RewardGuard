package com.rewardguard.app.accessibility

/**
 * Pure-Kotlin heuristics for identifying ad windows, protecting active rewarded-ad countdowns,
 * and verifying that a Skip/Close button is safe to click without triggering accidental ad clicks.
 */
object AdSkipHeuristics {

    data class ScreenBounds(val width: Int, val height: Int)

    data class AdNodeInfo(
        val text: String?,
        val contentDescription: String?,
        val viewIdResourceName: String?,
        val className: String?,
        val isClickable: Boolean,
        val isEnabled: Boolean,
        val isVisibleToUser: Boolean,
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int
    ) {
        val width: Int get() = (right - left).coerceAtLeast(0)
        val height: Int get() = (bottom - top).coerceAtLeast(0)
    }

    private val KNOWN_AD_ACTIVITY_TOKENS = listOf(
        "com.google.android.gms.ads.adactivity",
        "com.unity3d.services.ads.adunit",
        "com.unity3d.ads.adunit",
        "com.applovin.adview.applovinfullscreenactivity",
        "com.applovin.adview.applovininterstitialactivity",
        "com.ironsource.sdk.controller.controlleractivity",
        "com.ironsource.sdk.controller.openurlactivity",
        "com.vungle.ads.internal.ui.vungleactivity",
        "com.vungle.warren.ui.vungleactivity",
        "com.chartboost.sdk.view.cbimpressionactivity",
        "com.mbridge.msdk.reward.player.mbrewardvideoactivity",
        "com.mbridge.msdk.activity.mbcommonactivity",
        "com.bytedance.sdk.openadsdk.activity.ttrewardvideoactivity",
        "com.bytedance.sdk.openadsdk.activity.ttfullscreenvideoactivity",
        "com.inmobi.ads.rendering.inmobiadactivity",
        "com.facebook.ads.audiencenetworkactivity",
        "com.fyber.inneractive.sdk.activities.inneractivefullscreenadactivity",
        "com.adcolony.sdk.adcolonyinterstitialactivity",
        "com.tapjoy.tjadunitactivity",
        "com.smaato.sdk.interstitial.view.interstitialadactivity",
        "com.moloco.sdk.xenoss.sdkdevkit.android.adrenderer"
    )

    private val DANGEROUS_CTA_TOKENS = listOf(
        "install",
        "download",
        "play now",
        "open app",
        "get app",
        "shop",
        "buy",
        "learn more",
        "visit",
        "sign up",
        "try now",
        "google play",
        "app store",
        "sponsored",
        "ad choices",
        "adchoices",
        "why this ad",
        "privacy",
        "feedback",
        "report ad",
        "mute",
        "unmute",
        "sound",
        "volume",
        "pause",
        "replay"
    )

    private val EXPLICIT_SKIP_LABELS = setOf(
        "skip",
        "skip ad",
        "skip ads",
        "skip video",
        "skip preview",
        "no thanks",
        "continue to app",
        "continue to game",
        "close ad",
        "dismiss ad"
    )

    private val CORNER_CLOSE_LABELS = setOf(
        "close",
        "dismiss",
        "x",
        "×",
        "✕",
        "✖",
        "close button",
        "close interstitial",
        "close video"
    )

    private val SAFE_AD_SDK_VIEW_IDS = listOf(
        "skip_ad",
        "ad_skip",
        "skip_button",
        "btn_skip",
        "close_button",
        "ad_close",
        "btn_close",
        "al_close_button",
        "mbridge_windvane_close",
        "mbridge_iv_close",
        "mbridge_tv_close",
        "tt_video_ad_close",
        "tt_top_dislike",
        "ia_tv_close_button",
        "ia_iv_close_button",
        "vungle_close",
        "interstitial_close"
    )

    private val REWARD_COUNTDOWN_PATTERNS = listOf(
        Regex("\\breward\\b.{0,24}\\b\\d+\\s*(s|sec|second|seconds)?\\b", RegexOption.IGNORE_CASE),
        Regex("\\b\\d+\\s*(s|sec|seconds?)\\s*(left|remaining|until\\s+reward)\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(get|earn|receive|claim)\\s+(your\\s+)?reward\\s+in\\b", RegexOption.IGNORE_CASE),
        Regex("\\bwatch\\b.{0,20}\\breward\\b", RegexOption.IGNORE_CASE),
        Regex("\\bclose\\s+in\\s+\\d+", RegexOption.IGNORE_CASE),
        Regex("\\bskip\\s+in\\s+\\d+", RegexOption.IGNORE_CASE)
    )

    private val REWARD_GRANTED_PATTERNS = listOf(
        Regex("\\breward\\s+(granted|earned|received|unlocked|ready)\\b", RegexOption.IGNORE_CASE),
        Regex("\\byou('ve|\\s+have)?\\s+(earned|received)\\s+(a\\s+|your\\s+)?reward\\b", RegexOption.IGNORE_CASE)
    )

    fun isKnownAdWindow(className: String?, packageName: String? = null): Boolean {
        val cls = className?.lowercase().orEmpty()
        if (cls.isNotEmpty() && KNOWN_AD_ACTIVITY_TOKENS.any { cls.contains(it) }) {
            return true
        }
        val pkg = packageName?.lowercase().orEmpty()
        return pkg.contains(".ads.") || cls.endsWith("adactivity") || cls.contains("interstitialactivity")
    }

    /**
     * Returns true if visible text on the screen indicates a rewarded ad is still counting down
     * and has NOT yet granted the reward.
     */
    fun hasActiveRewardCountdown(windowTexts: List<String>): Boolean {
        if (windowTexts.isEmpty()) return false
        val joined = windowTexts.joinToString(" | ")
        if (REWARD_GRANTED_PATTERNS.any { it.containsMatchIn(joined) }) {
            return false
        }
        return REWARD_COUNTDOWN_PATTERNS.any { it.containsMatchIn(joined) }
    }

    fun isRewardGranted(windowTexts: List<String>): Boolean {
        if (windowTexts.isEmpty()) return false
        val joined = windowTexts.joinToString(" | ")
        return REWARD_GRANTED_PATTERNS.any { it.containsMatchIn(joined) }
    }

    /**
     * Strict safety check before performing any Accessibility click.
     * Ensures we never click an ad banner, CTA button, or full-screen overlay.
     */
    fun isSafeSkipOrCloseCandidate(
        node: AdNodeInfo,
        screen: ScreenBounds,
        insideKnownAdWindow: Boolean
    ): Boolean {
        if (!node.isVisibleToUser || !node.isEnabled || !node.isClickable) return false
        if (screen.width <= 0 || screen.height <= 0) return false
        if (node.width <= 0 || node.height <= 0) return false

        // Reject oversized views so we never click a full-screen ad container or banner.
        val widthRatio = node.width.toFloat() / screen.width.toFloat()
        val heightRatio = node.height.toFloat() / screen.height.toFloat()
        if (widthRatio > 0.35f || heightRatio > 0.16f) return false

        val normalizedText = normalizeLabel(node.text)
        val normalizedDesc = normalizeLabel(node.contentDescription)
        val combinedLabels = listOf(normalizedText, normalizedDesc).filter { it.isNotEmpty() }
        val viewId = node.viewIdResourceName?.lowercase().orEmpty()

        // Hard reject if any dangerous CTA or non-skip control word appears.
        val allTextForGuard = (combinedLabels + viewId).joinToString(" ")
        if (DANGEROUS_CTA_TOKENS.any { token -> containsWholePhrase(allTextForGuard, token) }) {
            return false
        }

        // Reject countdown labels like "Skip in 5" or "5s" that aren't ready yet.
        if (combinedLabels.any { it.contains(" in ") && it.any(Char::isDigit) }) {
            return false
        }

        // 1. Explicit "Skip Ad" / "Skip Video" / "Close Ad" labels
        if (combinedLabels.any { it in EXPLICIT_SKIP_LABELS }) {
            return true
        }

        // 2. Corner Close / "X" controls — require known ad window AND top-corner position
        val isTopCorner = isInTopCorner(node, screen)
        if (insideKnownAdWindow && isTopCorner && combinedLabels.any { it in CORNER_CLOSE_LABELS }) {
            return true
        }

        // 3. Known ad SDK skip/close resource IDs — require known ad window AND compact/corner bounds
        if (insideKnownAdWindow && viewId.isNotEmpty()) {
            val resourceEntry = viewId.substringAfterLast('/')
            if (SAFE_AD_SDK_VIEW_IDS.any { resourceEntry == it || resourceEntry.endsWith(it) }) {
                return isTopCorner || (widthRatio <= 0.25f && heightRatio <= 0.12f)
            }
        }

        return false
    }

    private fun isInTopCorner(node: AdNodeInfo, screen: ScreenBounds): Boolean {
        val centerX = (node.left + node.right) / 2f
        val centerY = (node.top + node.bottom) / 2f
        val inTopBand = centerY <= screen.height * 0.22f
        val inLeftOrRightCorner = centerX <= screen.width * 0.28f || centerX >= screen.width * 0.72f
        return inTopBand && inLeftOrRightCorner
    }

    private fun normalizeLabel(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return raw.trim()
            .lowercase()
            .replace(Regex("\\s+"), " ")
    }

    private fun containsWholePhrase(haystack: String, phrase: String): Boolean {
        if (haystack.isEmpty()) return false
        val pattern = Regex("(^|[^a-z0-9])${Regex.escape(phrase)}([^a-z0-9]|$)")
        return pattern.containsMatchIn(haystack)
    }
}
