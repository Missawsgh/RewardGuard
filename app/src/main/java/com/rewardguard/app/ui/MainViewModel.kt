package com.rewardguard.app.ui

import android.app.Application
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.rewardguard.app.RewardGuardApp
import com.rewardguard.app.data.RuntimeSnapshot
import com.rewardguard.app.data.RuntimeState
import com.rewardguard.app.data.UserSettings
import com.rewardguard.app.vpn.AdBlockVpnService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class InstalledAppItem(
    val packageName: String,
    val label: String,
    val isGame: Boolean,
    val isSystemApp: Boolean
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app: RewardGuardApp = application as RewardGuardApp
    private val preferences = app.preferences

    val runtimeState: StateFlow<RuntimeSnapshot> = RuntimeState.state

    val settings: StateFlow<UserSettings> = preferences.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UserSettings()
        )

    private val _installedApps = MutableStateFlow<List<InstalledAppItem>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppItem>> = _installedApps.asStateFlow()

    private val _loadingApps = MutableStateFlow(false)
    val loadingApps: StateFlow<Boolean> = _loadingApps.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            app.blocklistRepository.rebuildMatcher(emptySet(), emptySet())
        }
        refreshInstalledApps()
    }

    fun refreshInstalledApps() {
        viewModelScope.launch(Dispatchers.IO) {
            _loadingApps.value = true
            val pm = app.packageManager
            val myPkg = app.packageName

            val launchIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(launchIntent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(launchIntent, 0)
            }

            val seen = HashSet<String>()
            val items = resolved.mapNotNull { info ->
                val appInfo = info.activityInfo?.applicationInfo ?: return@mapNotNull null
                val pkg = appInfo.packageName
                if (pkg == myPkg || !seen.add(pkg)) return@mapNotNull null

                val label = info.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
                val isGame = appInfo.category == ApplicationInfo.CATEGORY_GAME
                val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0

                InstalledAppItem(
                    packageName = pkg,
                    label = label,
                    isGame = isGame,
                    isSystemApp = isSystem
                )
            }.sortedWith(
                compareByDescending<InstalledAppItem> { it.isGame }
                    .thenBy { it.label.lowercase() }
            )

            _installedApps.value = items
            _loadingApps.value = false
        }
    }

    fun toggleAllowlistPackage(packageName: String) {
        viewModelScope.launch {
            preferences.toggleAllowlistedPackage(packageName)
            AdBlockVpnService.reloadConfig(app)
        }
    }

    fun allowDomain(domain: String) {
        viewModelScope.launch {
            preferences.addCustomAllowedDomain(domain)
        }
    }

    fun blockDomain(domain: String) {
        viewModelScope.launch {
            preferences.addCustomBlockedDomain(domain)
        }
    }

    fun removeCustomAllowedDomain(domain: String) {
        viewModelScope.launch {
            preferences.removeCustomAllowedDomain(domain)
        }
    }

    fun removeCustomBlockedDomain(domain: String) {
        viewModelScope.launch {
            preferences.removeCustomBlockedDomain(domain)
        }
    }

    fun setUpstreamDns(ip: String) {
        viewModelScope.launch {
            preferences.setUpstreamDns(ip)
        }
    }

    fun setRewardPauseDuration(seconds: Int) {
        viewModelScope.launch {
            preferences.setRewardPauseDurationSec(seconds)
        }
    }

    fun setAutoSkipEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setAutoSkipEnabled(enabled)
        }
    }

    fun setAutoMuteAdsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setAutoMuteAdsEnabled(enabled)
        }
    }

    fun setProtectRewardCountdown(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setProtectRewardCountdown(enabled)
        }
    }

    fun setBlockModeNullIp(nullIp: Boolean) {
        viewModelScope.launch {
            preferences.setBlockModeNullIp(nullIp)
        }
    }

    fun clearLogs() {
        RuntimeState.clearLogs()
    }
}
