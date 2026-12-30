package com.rewardguard.app.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Rect
import android.media.AudioManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.rewardguard.app.RewardGuardApp
import com.rewardguard.app.data.RuntimeState
import com.rewardguard.app.data.UserSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Optional Accessibility Service that:
 * 1. Automatically mutes media volume during known full-screen ad activities and restores it on exit.
 * 2. Safely clicks clearly labeled "Skip" / "Close" buttons once available, while guarding against
 *    accidental ad clicks and protecting active rewarded-ad countdowns so game bonuses complete.
 */
class AdAssistAccessibilityService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var settingsJob: Job? = null

    @Volatile
    private var currentSettings: UserSettings = UserSettings()

    private var savedMusicVolume: Int? = null
    private var inKnownAdWindow: Boolean = false
    private var lastAutoClickMs: Long = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        RuntimeState.setAccessibilityConnected(true)
        val app = application as RewardGuardApp
        settingsJob?.cancel()
        settingsJob = serviceScope.launch {
            app.preferences.settingsFlow.collect { settings ->
                currentSettings = settings
                if (!settings.autoMuteAdsEnabled && savedMusicVolume != null) {
                    restoreVolumeIfMuted()
                }
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString()
        if (pkg == packageName) return // Never inspect our own UI

        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val className = event.className?.toString()
            val isAdActivity = AdSkipHeuristics.isKnownAdWindow(className, pkg)
            handleAdWindowTransition(isAdActivity)
        }

        if (!currentSettings.autoSkipEnabled) return

        val now = System.currentTimeMillis()
        if (now - lastAutoClickMs < CLICK_COOLDOWN_MS) return

        val root = rootInActiveWindow ?: return
        inspectAndSkipIfSafe(root)
    }

    override fun onInterrupt() {
        restoreVolumeIfMuted()
    }

    override fun onDestroy() {
        restoreVolumeIfMuted()
        settingsJob?.cancel()
        serviceScope.cancel()
        RuntimeState.setAccessibilityConnected(false)
        super.onDestroy()
    }

    private fun handleAdWindowTransition(isAdActivity: Boolean) {
        inKnownAdWindow = isAdActivity
        if (!currentSettings.autoMuteAdsEnabled) {
            restoreVolumeIfMuted()
            return
        }

        if (isAdActivity) {
            muteVolumeForAd()
        } else {
            restoreVolumeIfMuted()
        }
    }

    private fun muteVolumeForAd() {
        if (savedMusicVolume != null) return
        val audio = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        runCatching {
            val current = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (current > 0) {
                savedMusicVolume = current
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
                RuntimeState.setAdCurrentlyMuted(true)
                RuntimeState.recordAdMuted()
            }
        }
    }

    private fun restoreVolumeIfMuted() {
        val previous = savedMusicVolume ?: return
        savedMusicVolume = null
        val audio = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        runCatching {
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, previous, 0)
        }
        RuntimeState.setAdCurrentlyMuted(false)
    }

    private fun inspectAndSkipIfSafe(root: AccessibilityNodeInfo) {
        val displayMetrics = resources.displayMetrics
        val screen = AdSkipHeuristics.ScreenBounds(
            width = displayMetrics.widthPixels,
            height = displayMetrics.heightPixels
        )

        val collectedNodes = ArrayList<AccessibilityNodeInfo>(64)
        val visibleTexts = ArrayList<String>(32)
        collectBoundedTree(root, collectedNodes, visibleTexts, depth = 0)

        // Protect rewarded-ad countdowns so we never close before the bonus is granted.
        if (currentSettings.protectRewardCountdown) {
            if (AdSkipHeuristics.hasActiveRewardCountdown(visibleTexts)) {
                return
            }
            // During 60s Reward Mode pause, only auto-close after the ad indicates the reward was granted.
            if (RuntimeState.state.value.isRewardPaused && !AdSkipHeuristics.isRewardGranted(visibleTexts)) {
                return
            }
        }

        val rect = Rect()
        for (node in collectedNodes) {
            val clickableTarget = findSafeClickableTarget(node) ?: continue
            clickableTarget.getBoundsInScreen(rect)

            val candidate = AdSkipHeuristics.AdNodeInfo(
                text = node.text?.toString() ?: clickableTarget.text?.toString(),
                contentDescription = node.contentDescription?.toString()
                    ?: clickableTarget.contentDescription?.toString(),
                viewIdResourceName = node.viewIdResourceName ?: clickableTarget.viewIdResourceName,
                className = clickableTarget.className?.toString(),
                isClickable = clickableTarget.isClickable,
                isEnabled = clickableTarget.isEnabled,
                isVisibleToUser = clickableTarget.isVisibleToUser,
                left = rect.left,
                top = rect.top,
                right = rect.right,
                bottom = rect.bottom
            )

            if (AdSkipHeuristics.isSafeSkipOrCloseCandidate(candidate, screen, inKnownAdWindow)) {
                val clicked = clickableTarget.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                if (clicked) {
                    lastAutoClickMs = System.currentTimeMillis()
                    RuntimeState.recordAdSkipped()
                    return
                }
            }
        }
    }

    private fun findSafeClickableTarget(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isClickable && node.isEnabled && node.isVisibleToUser) return node
        val parent = node.parent ?: return null
        if (parent.isClickable && parent.isEnabled && parent.isVisibleToUser) return parent
        return null
    }

    private fun collectBoundedTree(
        node: AccessibilityNodeInfo,
        outNodes: MutableList<AccessibilityNodeInfo>,
        outTexts: MutableList<String>,
        depth: Int
    ) {
        if (depth > MAX_TREE_DEPTH || outNodes.size >= MAX_NODES_VISITED) return
        outNodes.add(node)

        node.text?.toString()?.takeIf { it.isNotBlank() }?.let { outTexts.add(it) }
        node.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let { outTexts.add(it) }

        val childCount = node.childCount
        for (i in 0 until childCount) {
            if (outNodes.size >= MAX_NODES_VISITED) break
            val child = node.getChild(i) ?: continue
            collectBoundedTree(child, outNodes, outTexts, depth + 1)
        }
    }

    companion object {
        private const val CLICK_COOLDOWN_MS = 1800L
        private const val MAX_TREE_DEPTH = 14
        private const val MAX_NODES_VISITED = 140
    }
}
