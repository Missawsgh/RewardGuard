package com.rewardguard.app.dns

import android.content.Context
import com.rewardguard.app.data.RuntimeState
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.atomic.AtomicReference

/**
 * Loads the bundled mobile ad-SDK blocklist from assets and merges user custom allow/block rules.
 */
class BlocklistRepository(private val context: Context) {

    private val defaultBlockedDomains: Set<String> by lazy { loadBundledBlocklist() }
    private val matcherRef = AtomicReference(DomainMatcher(emptySet(), emptySet()))

    val matcher: DomainMatcher
        get() = matcherRef.get()

    fun rebuildMatcher(
        customBlocked: Set<String>,
        customAllowed: Set<String>
    ): DomainMatcher {
        val mergedBlocked = HashSet<String>(defaultBlockedDomains.size + customBlocked.size)
        mergedBlocked.addAll(defaultBlockedDomains)
        mergedBlocked.addAll(customBlocked)

        val updated = DomainMatcher(
            blockedDomains = mergedBlocked,
            allowedDomains = customAllowed
        )
        matcherRef.set(updated)
        RuntimeState.setBlocklistRuleCount(updated.blockedCount)
        return updated
    }

    private fun loadBundledBlocklist(): Set<String> {
        return runCatching {
            context.assets.open("default_blocklist.txt").use { input ->
                BufferedReader(InputStreamReader(input, Charsets.UTF_8)).useLines { lines ->
                    DomainMatcher.parseBlocklistLines(lines)
                }
            }
        }.getOrDefault(emptySet())
    }
}
