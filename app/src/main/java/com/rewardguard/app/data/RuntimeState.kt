package com.rewardguard.app.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicLong

enum class DnsDecision {
    BLOCKED,
    ALLOWED,
    REWARD_PAUSED
}

data class DnsLogEntry(
    val id: Long,
    val domain: String,
    val decision: DnsDecision,
    val timestampMs: Long = System.currentTimeMillis()
)

data class RuntimeSnapshot(
    val vpnRunning: Boolean = false,
    val rewardPauseRemainingSec: Int = 0,
    val blockedQueriesCount: Long = 0,
    val allowedQueriesCount: Long = 0,
    val adsSkippedCount: Long = 0,
    val adsMutedCount: Long = 0,
    val blocklistRuleCount: Int = 0,
    val accessibilityConnected: Boolean = false,
    val adCurrentlyMuted: Boolean = false,
    val lastStatusNote: String = "Ready",
    val recentLogs: List<DnsLogEntry> = emptyList()
) {
    val isRewardPaused: Boolean get() = rewardPauseRemainingSec > 0
}

/**
 * Process-wide reactive state shared between the VPN service, Accessibility service,
 * Quick Settings Tile, and Compose UI.
 */
object RuntimeState {
    private const val MAX_LOG_ENTRIES = 120
    private val nextLogId = AtomicLong(1L)

    private val _state = MutableStateFlow(RuntimeSnapshot())
    val state: StateFlow<RuntimeSnapshot> = _state.asStateFlow()

    fun setVpnRunning(running: Boolean, note: String = if (running) "DNS protection active" else "Protection paused") {
        _state.update {
            it.copy(
                vpnRunning = running,
                rewardPauseRemainingSec = if (running) it.rewardPauseRemainingSec else 0,
                lastStatusNote = note
            )
        }
    }

    fun setRewardPauseRemaining(seconds: Int) {
        val clamped = seconds.coerceAtLeast(0)
        _state.update {
            it.copy(
                rewardPauseRemainingSec = clamped,
                lastStatusNote = if (clamped > 0) {
                    "Reward Mode: all ads allowed (${clamped}s)"
                } else if (it.vpnRunning) {
                    "DNS protection active"
                } else {
                    "Ready"
                }
            )
        }
    }

    fun setBlocklistRuleCount(count: Int) {
        _state.update { it.copy(blocklistRuleCount = count) }
    }

    fun setAccessibilityConnected(connected: Boolean) {
        _state.update { it.copy(accessibilityConnected = connected) }
    }

    fun setAdCurrentlyMuted(muted: Boolean) {
        _state.update { it.copy(adCurrentlyMuted = muted) }
    }

    fun recordDnsEvent(domain: String, decision: DnsDecision) {
        val entry = DnsLogEntry(
            id = nextLogId.getAndIncrement(),
            domain = domain,
            decision = decision
        )
        _state.update { current ->
            val updatedLogs = ArrayList<DnsLogEntry>(minOf(current.recentLogs.size + 1, MAX_LOG_ENTRIES))
            updatedLogs.add(entry)
            val copyCount = minOf(current.recentLogs.size, MAX_LOG_ENTRIES - 1)
            for (i in 0 until copyCount) {
                updatedLogs.add(current.recentLogs[i])
            }
            current.copy(
                blockedQueriesCount = if (decision == DnsDecision.BLOCKED) {
                    current.blockedQueriesCount + 1
                } else {
                    current.blockedQueriesCount
                },
                allowedQueriesCount = if (decision != DnsDecision.BLOCKED) {
                    current.allowedQueriesCount + 1
                } else {
                    current.allowedQueriesCount
                },
                recentLogs = updatedLogs
            )
        }
    }

    fun recordAdSkipped() {
        _state.update { it.copy(adsSkippedCount = it.adsSkippedCount + 1) }
    }

    fun recordAdMuted() {
        _state.update { it.copy(adsMutedCount = it.adsMutedCount + 1) }
    }

    fun clearLogs() {
        _state.update { it.copy(recentLogs = emptyList()) }
    }
}
