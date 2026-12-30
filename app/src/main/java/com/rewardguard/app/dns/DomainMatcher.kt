package com.rewardguard.app.dns

/**
 * Fast, immutable domain matcher supporting exact + subdomain matching with allowlist precedence.
 *
 * For example, blocking `doubleclick.net` blocks both `doubleclick.net` and
 * `pubads.g.doubleclick.net`, while NOT matching `notdoubleclick.net`.
 */
class DomainMatcher(
    blockedDomains: Set<String>,
    allowedDomains: Set<String> = emptySet()
) {
    private val blocked: Set<String> = blockedDomains.mapNotNull(::normalizeDomain).toHashSet()
    private val allowed: Set<String> = allowedDomains.mapNotNull(::normalizeDomain).toHashSet()

    val blockedCount: Int get() = blocked.size
    val allowedCount: Int get() = allowed.size

    fun isBlocked(rawDomain: String): Boolean {
        val domain = normalizeDomain(rawDomain) ?: return false
        if (matchesAnySuffix(domain, allowed)) return false
        return matchesAnySuffix(domain, blocked)
    }

    private fun matchesAnySuffix(domain: String, ruleSet: Set<String>): Boolean {
        if (ruleSet.isEmpty()) return false
        var candidate = domain
        while (true) {
            if (candidate in ruleSet) return true
            val dotIndex = candidate.indexOf('.')
            if (dotIndex < 0 || dotIndex + 1 >= candidate.length) return false
            candidate = candidate.substring(dotIndex + 1)
        }
    }

    companion object {
        private val VALID_DOMAIN_REGEX = Regex("^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+$")

        fun normalizeDomain(input: String): String? {
            val cleaned = input.trim().lowercase().trimEnd('.')
            if (cleaned.isEmpty() || cleaned.length > 253) return null
            if (!VALID_DOMAIN_REGEX.matches(cleaned)) return null
            return cleaned
        }

        /**
         * Parses plain domain lines, hosts-file lines (`0.0.0.0 ad.example.com`),
         * and Adblock-style domain rules (`||ad.example.com^`).
         */
        fun parseBlocklistLines(lines: Sequence<String>): Set<String> {
            val result = HashSet<String>()
            for (rawLine in lines) {
                val line = rawLine.substringBefore('#').trim()
                if (line.isEmpty() || line.startsWith("!") || line.startsWith("@@")) continue

                val candidate = when {
                    line.startsWith("||") -> {
                        line.removePrefix("||")
                            .substringBefore('^')
                            .substringBefore('/')
                            .substringBefore('$')
                    }
                    line.startsWith("0.0.0.0") || line.startsWith("127.0.0.1") || line.startsWith("::1") -> {
                        val parts = line.split(Regex("\\s+"))
                        if (parts.size >= 2) parts[1] else ""
                    }
                    else -> line.split(Regex("\\s+")).firstOrNull().orEmpty()
                }

                if (candidate == "localhost" || candidate == "localhost.localdomain") continue
                normalizeDomain(candidate)?.let { result.add(it) }
            }
            return result
        }
    }
}
