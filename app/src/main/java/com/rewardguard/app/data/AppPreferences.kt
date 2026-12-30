package com.rewardguard.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "rewardguard_prefs")

data class UserSettings(
    val upstreamDns: String = "1.1.1.1",
    val allowlistedPackages: Set<String> = emptySet(),
    val customBlockedDomains: Set<String> = emptySet(),
    val customAllowedDomains: Set<String> = emptySet(),
    val rewardPauseDurationSec: Int = 60,
    val autoSkipEnabled: Boolean = true,
    val autoMuteAdsEnabled: Boolean = true,
    val protectRewardCountdown: Boolean = true,
    val blockModeNullIp: Boolean = true
)

class AppPreferences(private val context: Context) {

    private object Keys {
        val UPSTREAM_DNS = stringPreferencesKey("upstream_dns")
        val ALLOWLISTED_PACKAGES = stringSetPreferencesKey("allowlisted_packages")
        val CUSTOM_BLOCKED_DOMAINS = stringSetPreferencesKey("custom_blocked_domains")
        val CUSTOM_ALLOWED_DOMAINS = stringSetPreferencesKey("custom_allowed_domains")
        val REWARD_PAUSE_DURATION_SEC = intPreferencesKey("reward_pause_duration_sec")
        val AUTO_SKIP_ENABLED = booleanPreferencesKey("auto_skip_enabled")
        val AUTO_MUTE_ADS_ENABLED = booleanPreferencesKey("auto_mute_ads_enabled")
        val PROTECT_REWARD_COUNTDOWN = booleanPreferencesKey("protect_reward_countdown")
        val BLOCK_MODE_NULL_IP = booleanPreferencesKey("block_mode_null_ip")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        UserSettings(
            upstreamDns = prefs[Keys.UPSTREAM_DNS] ?: "1.1.1.1",
            allowlistedPackages = prefs[Keys.ALLOWLISTED_PACKAGES] ?: emptySet(),
            customBlockedDomains = prefs[Keys.CUSTOM_BLOCKED_DOMAINS] ?: emptySet(),
            customAllowedDomains = prefs[Keys.CUSTOM_ALLOWED_DOMAINS] ?: emptySet(),
            rewardPauseDurationSec = prefs[Keys.REWARD_PAUSE_DURATION_SEC] ?: 60,
            autoSkipEnabled = prefs[Keys.AUTO_SKIP_ENABLED] ?: true,
            autoMuteAdsEnabled = prefs[Keys.AUTO_MUTE_ADS_ENABLED] ?: true,
            protectRewardCountdown = prefs[Keys.PROTECT_REWARD_COUNTDOWN] ?: true,
            blockModeNullIp = prefs[Keys.BLOCK_MODE_NULL_IP] ?: true
        )
    }

    suspend fun setUpstreamDns(ip: String) {
        context.dataStore.edit { it[Keys.UPSTREAM_DNS] = ip }
    }

    suspend fun toggleAllowlistedPackage(packageName: String) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.ALLOWLISTED_PACKAGES]?.toMutableSet() ?: mutableSetOf()
            if (!current.add(packageName)) {
                current.remove(packageName)
            }
            prefs[Keys.ALLOWLISTED_PACKAGES] = current
        }
    }

    suspend fun addCustomAllowedDomain(domain: String) {
        val clean = domain.trim().lowercase().trimEnd('.')
        if (clean.isEmpty()) return
        context.dataStore.edit { prefs ->
            val allowed = prefs[Keys.CUSTOM_ALLOWED_DOMAINS]?.toMutableSet() ?: mutableSetOf()
            allowed.add(clean)
            prefs[Keys.CUSTOM_ALLOWED_DOMAINS] = allowed

            val blocked = prefs[Keys.CUSTOM_BLOCKED_DOMAINS]?.toMutableSet() ?: mutableSetOf()
            if (blocked.remove(clean)) {
                prefs[Keys.CUSTOM_BLOCKED_DOMAINS] = blocked
            }
        }
    }

    suspend fun removeCustomAllowedDomain(domain: String) {
        context.dataStore.edit { prefs ->
            val allowed = prefs[Keys.CUSTOM_ALLOWED_DOMAINS]?.toMutableSet() ?: mutableSetOf()
            allowed.remove(domain)
            prefs[Keys.CUSTOM_ALLOWED_DOMAINS] = allowed
        }
    }

    suspend fun addCustomBlockedDomain(domain: String) {
        val clean = domain.trim().lowercase().trimEnd('.')
        if (clean.isEmpty()) return
        context.dataStore.edit { prefs ->
            val blocked = prefs[Keys.CUSTOM_BLOCKED_DOMAINS]?.toMutableSet() ?: mutableSetOf()
            blocked.add(clean)
            prefs[Keys.CUSTOM_BLOCKED_DOMAINS] = blocked

            val allowed = prefs[Keys.CUSTOM_ALLOWED_DOMAINS]?.toMutableSet() ?: mutableSetOf()
            if (allowed.remove(clean)) {
                prefs[Keys.CUSTOM_ALLOWED_DOMAINS] = allowed
            }
        }
    }

    suspend fun removeCustomBlockedDomain(domain: String) {
        context.dataStore.edit { prefs ->
            val blocked = prefs[Keys.CUSTOM_BLOCKED_DOMAINS]?.toMutableSet() ?: mutableSetOf()
            blocked.remove(domain)
            prefs[Keys.CUSTOM_BLOCKED_DOMAINS] = blocked
        }
    }

    suspend fun setRewardPauseDurationSec(seconds: Int) {
        context.dataStore.edit { it[Keys.REWARD_PAUSE_DURATION_SEC] = seconds.coerceIn(15, 300) }
    }

    suspend fun setAutoSkipEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_SKIP_ENABLED] = enabled }
    }

    suspend fun setAutoMuteAdsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_MUTE_ADS_ENABLED] = enabled }
    }

    suspend fun setProtectRewardCountdown(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PROTECT_REWARD_COUNTDOWN] = enabled }
    }

    suspend fun setBlockModeNullIp(nullIp: Boolean) {
        context.dataStore.edit { it[Keys.BLOCK_MODE_NULL_IP] = nullIp }
    }
}
