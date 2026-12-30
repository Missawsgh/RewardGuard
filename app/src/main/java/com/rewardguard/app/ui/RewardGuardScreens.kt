package com.rewardguard.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rewardguard.app.BuildConfig
import com.rewardguard.app.data.DnsDecision
import com.rewardguard.app.data.DnsLogEntry
import com.rewardguard.app.data.RuntimeSnapshot
import com.rewardguard.app.data.UserSettings
import com.rewardguard.app.ui.theme.AmberContainer
import com.rewardguard.app.ui.theme.AmberReward
import com.rewardguard.app.ui.theme.EmeraldContainer
import com.rewardguard.app.ui.theme.EmeraldPrimary
import com.rewardguard.app.ui.theme.RoseBlocked
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class AppTab(val label: String, val icon: ImageVector) {
    HOME("Protect", Icons.Outlined.Shield),
    APPS("Games", Icons.Outlined.Apps),
    ACTIVITY("Activity", Icons.AutoMirrored.Outlined.ListAlt),
    ASSIST(if (BuildConfig.HAS_ACCESSIBILITY_ASSIST) "Assist" else "Settings", Icons.Outlined.Tune)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RewardGuardRoot(
    viewModel: MainViewModel,
    onToggleVpn: (Boolean) -> Unit,
    onStartRewardPause: (Int) -> Unit,
    onResumeBlockingNow: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit
) {
    val runtime by viewModel.runtimeState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
    val loadingApps by viewModel.loadingApps.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableStateOf(AppTab.HOME) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.Security,
                            contentDescription = null,
                            tint = if (runtime.isRewardPaused) AmberReward else EmeraldPrimary
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "RewardGuard",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = runtime.lastStatusNote,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                AppTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = selectedTab == tab,
                        onClick = { selectedTab = tab },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (selectedTab) {
                AppTab.HOME -> DashboardScreen(
                    runtime = runtime,
                    settings = settings,
                    onToggleVpn = onToggleVpn,
                    onStartRewardPause = onStartRewardPause,
                    onResumeBlockingNow = onResumeBlockingNow,
                    onOpenAccessibilitySettings = onOpenAccessibilitySettings
                )
                AppTab.APPS -> AppsAllowlistScreen(
                    apps = installedApps,
                    loading = loadingApps,
                    allowlistedPackages = settings.allowlistedPackages,
                    onTogglePackage = viewModel::toggleAllowlistPackage,
                    onRefresh = viewModel::refreshInstalledApps
                )
                AppTab.ACTIVITY -> ActivityAndRulesScreen(
                    runtime = runtime,
                    settings = settings,
                    onAllowDomain = viewModel::allowDomain,
                    onBlockDomain = viewModel::blockDomain,
                    onRemoveAllowed = viewModel::removeCustomAllowedDomain,
                    onRemoveBlocked = viewModel::removeCustomBlockedDomain,
                    onClearLogs = viewModel::clearLogs
                )
                AppTab.ASSIST -> AssistAndSettingsScreen(
                    runtime = runtime,
                    settings = settings,
                    onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                    onSetAutoSkip = viewModel::setAutoSkipEnabled,
                    onSetAutoMute = viewModel::setAutoMuteAdsEnabled,
                    onSetProtectReward = viewModel::setProtectRewardCountdown,
                    onSetUpstreamDns = viewModel::setUpstreamDns,
                    onSetRewardDuration = viewModel::setRewardPauseDuration,
                    onSetBlockModeNullIp = viewModel::setBlockModeNullIp
                )
            }
        }
    }
}

@Composable
private fun DashboardScreen(
    runtime: RuntimeSnapshot,
    settings: UserSettings,
    onToggleVpn: (Boolean) -> Unit,
    onStartRewardPause: (Int) -> Unit,
    onResumeBlockingNow: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Main VPN Protection Hero Card
        val heroAccent = when {
            runtime.isRewardPaused -> AmberReward
            runtime.vpnRunning -> EmeraldPrimary
            else -> MaterialTheme.colorScheme.outline
        }
        val heroContainer = when {
            runtime.isRewardPaused -> AmberContainer
            runtime.vpnRunning -> EmeraldContainer
            else -> MaterialTheme.colorScheme.surface
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = heroContainer),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(heroAccent.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (runtime.isRewardPaused) Icons.Outlined.Timer else Icons.Outlined.Shield,
                        contentDescription = null,
                        tint = heroAccent,
                        modifier = Modifier.size(34.dp)
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = when {
                        runtime.isRewardPaused -> "Reward Mode (${runtime.rewardPauseRemainingSec}s)"
                        runtime.vpnRunning -> "Local DNS Protection Active"
                        else -> "Protection Off"
                    },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = when {
                        runtime.isRewardPaused -> "All ad domains are temporarily unblocked so your rewarded video completes cleanly."
                        runtime.vpnRunning -> "Blocking ${runtime.blocklistRuleCount} ad-SDK domains locally with zero root."
                        else -> "Enable local DNS VPN to block banners & interstitials across apps."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = { onToggleVpn(!runtime.vpnRunning) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (runtime.vpnRunning) MaterialTheme.colorScheme.surfaceVariant else EmeraldPrimary,
                        contentColor = if (runtime.vpnRunning) MaterialTheme.colorScheme.onSurface else Color(0xFF022C22)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = if (runtime.vpnRunning) Icons.Outlined.PauseCircle else Icons.Outlined.PlayArrow,
                        contentDescription = null
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (runtime.vpnRunning) "Stop DNS VPN" else "Start DNS VPN",
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // 2. One-Tap Reward Mode Card
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.SportsEsports,
                            contentDescription = null,
                            tint = AmberReward
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Guaranteed Bonus Mode",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(
                        text = "${settings.rewardPauseDurationSec}s window",
                        style = MaterialTheme.typography.labelMedium,
                        color = AmberReward
                    )
                }
                Text(
                    text = "Games verify rewarded ads on completion. Tap before watching a rewarded ad — or use the notification button or Quick Settings tile mid-game.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (runtime.isRewardPaused) {
                    val progress = (runtime.rewardPauseRemainingSec.toFloat() /
                        settings.rewardPauseDurationSec.coerceAtLeast(1)).coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { progress },
                        color = AmberReward,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                    OutlinedButton(
                        onClick = onResumeBlockingNow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Resume Blocking Now (${runtime.rewardPauseRemainingSec}s left)")
                    }
                } else {
                    Button(
                        onClick = { onStartRewardPause(settings.rewardPauseDurationSec) },
                        enabled = runtime.vpnRunning,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AmberReward,
                            contentColor = Color(0xFF2B1600)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.Timer, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (runtime.vpnRunning) {
                                "Pause Blocking for ${settings.rewardPauseDurationSec}s"
                            } else {
                                "Start VPN first to use Reward Mode"
                            },
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // 3. Stats Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StatCard(
                label = "DNS Blocked",
                value = runtime.blockedQueriesCount.toString(),
                accent = RoseBlocked,
                modifier = Modifier.weight(1f)
            )
            if (BuildConfig.HAS_ACCESSIBILITY_ASSIST) {
                StatCard(
                    label = "Ads Skipped",
                    value = runtime.adsSkippedCount.toString(),
                    accent = EmeraldPrimary,
                    modifier = Modifier.weight(1f)
                )
                StatCard(
                    label = "Ads Muted",
                    value = runtime.adsMutedCount.toString(),
                    accent = AmberReward,
                    modifier = Modifier.weight(1f)
                )
            } else {
                StatCard(
                    label = "DNS Allowed",
                    value = runtime.allowedQueriesCount.toString(),
                    accent = EmeraldPrimary,
                    modifier = Modifier.weight(1f)
                )
                StatCard(
                    label = "Block Rules",
                    value = runtime.blocklistRuleCount.toString(),
                    accent = AmberReward,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // 4. Accessibility Assist Quick Card (Full edition only)
        if (BuildConfig.HAS_ACCESSIBILITY_ASSIST) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = if (runtime.adCurrentlyMuted) Icons.AutoMirrored.Outlined.VolumeOff else Icons.Outlined.AccessibilityNew,
                            contentDescription = null,
                            tint = if (runtime.accessibilityConnected) EmeraldPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                text = if (runtime.accessibilityConnected) "Ad Assist Connected" else "Ad Assist Not Enabled",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (runtime.accessibilityConnected) {
                                    "Auto-muting ads & safely tapping Skip/Close once ready."
                                } else {
                                    "Optional: enables auto-muting ads and tapping Skip/Close."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    TextButton(onClick = onOpenAccessibilitySettings) {
                        Text(if (runtime.accessibilityConnected) "Manage" else "Enable")
                    }
                }
            }
        }

        // 5. Quick Settings Tile Hint
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = "Tip: Add the Quick Settings Tile",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Swipe down twice from the top of your screen, tap Edit, and drag \"Reward Pause 60s\" into your Quick Settings for instant one-tap unblocking inside any game.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun StatCard(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 14.dp, horizontal = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = accent
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AppsAllowlistScreen(
    apps: List<InstalledAppItem>,
    loading: Boolean,
    allowlistedPackages: Set<String>,
    onTogglePackage: (String) -> Unit,
    onRefresh: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var filterMode by remember { mutableIntStateOf(0) } // 0=All, 1=Games, 2=Bypassed

    val filtered = remember(apps, query, filterMode, allowlistedPackages) {
        apps.filter { item ->
            val matchesQuery = query.isBlank() ||
                item.label.contains(query, ignoreCase = true) ||
                item.packageName.contains(query, ignoreCase = true)
            val matchesFilter = when (filterMode) {
                1 -> item.isGame
                2 -> item.packageName in allowlistedPackages
                else -> true
            }
            matchesQuery && matchesFilter
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Per-Game VPN Allowlist",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Toggle ON to let a game bypass DNS blocking permanently (guarantees rewarded ads).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onRefresh) {
                Icon(Icons.Outlined.Refresh, contentDescription = "Refresh installed apps")
            }
        }

        Spacer(Modifier.height(10.dp))

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search games or apps...") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(8.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = filterMode == 0,
                onClick = { filterMode = 0 },
                label = { Text("All (${apps.size})") }
            )
            FilterChip(
                selected = filterMode == 1,
                onClick = { filterMode = 1 },
                label = { Text("Games") }
            )
            FilterChip(
                selected = filterMode == 2,
                onClick = { filterMode = 2 },
                label = { Text("Bypassed (${allowlistedPackages.size})") }
            )
        }

        Spacer(Modifier.height(8.dp))

        if (loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (filtered.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "No matching apps found.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                items(filtered, key = { it.packageName }) { item ->
                    val bypassed = item.packageName in allowlistedPackages
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = item.label,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (item.isGame) {
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "GAME",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = AmberReward,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(AmberContainer)
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = item.packageName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Switch(
                                checked = bypassed,
                                onCheckedChange = { onTogglePackage(item.packageName) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivityAndRulesScreen(
    runtime: RuntimeSnapshot,
    settings: UserSettings,
    onAllowDomain: (String) -> Unit,
    onBlockDomain: (String) -> Unit,
    onRemoveAllowed: (String) -> Unit,
    onRemoveBlocked: (String) -> Unit,
    onClearLogs: () -> Unit
) {
    var subTab by remember { mutableIntStateOf(0) } // 0 = Live Log, 1 = Custom Rules
    var customDomainInput by remember { mutableStateOf("") }
    val timeFormatter = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = subTab == 0,
                    onClick = { subTab = 0 },
                    label = { Text("Live DNS Log") }
                )
                FilterChip(
                    selected = subTab == 1,
                    onClick = { subTab = 1 },
                    label = { Text("Custom Rules (${settings.customAllowedDomains.size + settings.customBlockedDomains.size})") }
                )
            }
            if (subTab == 0 && runtime.recentLogs.isNotEmpty()) {
                TextButton(onClick = onClearLogs) {
                    Text("Clear")
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        if (subTab == 0) {
            if (runtime.recentLogs.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "No DNS queries captured yet.\nStart the DNS VPN and open a game or app.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    items(runtime.recentLogs, key = { it.id }) { entry ->
                        DnsLogRow(
                            entry = entry,
                            formattedTime = timeFormatter.format(Date(entry.timestampMs)),
                            onAllow = { onAllowDomain(entry.domain) },
                            onBlock = { onBlockDomain(entry.domain) }
                        )
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Bundled mobile ad-SDK rules: ${runtime.blocklistRuleCount} domains",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = customDomainInput,
                    onValueChange = { customDomainInput = it },
                    placeholder = { Text("example.com") },
                    label = { Text("Add domain rule") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(
                        onClick = {
                            if (customDomainInput.isNotBlank()) {
                                onAllowDomain(customDomainInput)
                                customDomainInput = ""
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Allow Domain")
                    }
                    OutlinedButton(
                        onClick = {
                            if (customDomainInput.isNotBlank()) {
                                onBlockDomain(customDomainInput)
                                customDomainInput = ""
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Block Domain")
                    }
                }

                RuleListSection(
                    title = "Custom Allowlist (Overrides Blocklist)",
                    domains = settings.customAllowedDomains.sorted(),
                    badgeColor = EmeraldPrimary,
                    onRemove = onRemoveAllowed
                )

                RuleListSection(
                    title = "Custom Blocklist",
                    domains = settings.customBlockedDomains.sorted(),
                    badgeColor = RoseBlocked,
                    onRemove = onRemoveBlocked
                )
            }
        }
    }
}

@Composable
private fun DnsLogRow(
    entry: DnsLogEntry,
    formattedTime: String,
    onAllow: () -> Unit,
    onBlock: () -> Unit
) {
    val (badgeLabel, badgeColor) = when (entry.decision) {
        DnsDecision.BLOCKED -> "BLOCKED" to RoseBlocked
        DnsDecision.REWARD_PAUSED -> "REWARD" to AmberReward
        DnsDecision.ALLOWED -> "ALLOWED" to EmeraldPrimary
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.domain,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = badgeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = badgeColor
                    )
                    Text(
                        text = formattedTime,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (entry.decision == DnsDecision.BLOCKED) {
                TextButton(onClick = onAllow) {
                    Text("Allow", color = EmeraldPrimary)
                }
            } else {
                TextButton(onClick = onBlock) {
                    Text("Block", color = RoseBlocked)
                }
            }
        }
    }
}

@Composable
private fun RuleListSection(
    title: String,
    domains: List<String>,
    badgeColor: Color,
    onRemove: (String) -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = badgeColor
            )
            Spacer(Modifier.height(6.dp))
            if (domains.isEmpty()) {
                Text(
                    text = "None configured.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                domains.forEach { domain ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = domain,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { onRemove(domain) }) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove $domain")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AssistAndSettingsScreen(
    runtime: RuntimeSnapshot,
    settings: UserSettings,
    onOpenAccessibilitySettings: () -> Unit,
    onSetAutoSkip: (Boolean) -> Unit,
    onSetAutoMute: (Boolean) -> Unit,
    onSetProtectReward: (Boolean) -> Unit,
    onSetUpstreamDns: (String) -> Unit,
    onSetRewardDuration: (Int) -> Unit,
    onSetBlockModeNullIp: (Boolean) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Accessibility Section (Full edition) or Edition Info (Standard edition)
        if (BuildConfig.HAS_ACCESSIBILITY_ASSIST) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Accessibility Ad Assist",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (runtime.accessibilityConnected) "ENABLED" else "OFF",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (runtime.accessibilityConnected) EmeraldPrimary else RoseBlocked
                        )
                    }

                    OutlinedButton(
                        onClick = onOpenAccessibilitySettings,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.AccessibilityNew, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Open Android Accessibility Settings")
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

                    SettingToggleRow(
                        title = "Auto-skip safe Skip / Close buttons",
                        subtitle = "Strictly ignores Install/Download buttons and full-screen overlays.",
                        checked = settings.autoSkipEnabled,
                        onCheckedChange = onSetAutoSkip
                    )

                    SettingToggleRow(
                        title = "Auto-mute full-screen ads",
                        subtitle = "Mutes media audio during known ad windows and restores volume on exit.",
                        checked = settings.autoMuteAdsEnabled,
                        onCheckedChange = onSetAutoMute
                    )

                    SettingToggleRow(
                        title = "Protect rewarded-ad countdowns",
                        subtitle = "Refuses to close an ad while a reward timer is active or during Reward Mode until granted.",
                        checked = settings.protectRewardCountdown,
                        onCheckedChange = onSetProtectReward
                    )
                }
            }
        } else {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = BuildConfig.EDITION_NAME,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = EmeraldPrimary
                    )
                    Text(
                        text = "This build intentionally omits AccessibilityService and QUERY_ALL_PACKAGES so it complies with Google Play Protect's sideloading checks while providing full local DNS ad blocking, Per-Game Allowlist, and 1-tap 60s Reward Mode.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // VPN & DNS Settings
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "DNS & Reward Mode Settings",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    text = "Upstream DNS Server",
                    style = MaterialTheme.typography.labelLarge
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "1.1.1.1" to "Cloudflare",
                        "8.8.8.8" to "Google",
                        "9.9.9.9" to "Quad9"
                    ).forEach { (ip, name) ->
                        FilterChip(
                            selected = settings.upstreamDns == ip,
                            onClick = { onSetUpstreamDns(ip) },
                            label = { Text("$name ($ip)") }
                        )
                    }
                }

                Text(
                    text = "Reward Pause Duration",
                    style = MaterialTheme.typography.labelLarge
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(30, 60, 90, 120).forEach { sec ->
                        FilterChip(
                            selected = settings.rewardPauseDurationSec == sec,
                            onClick = { onSetRewardDuration(sec) },
                            label = { Text("${sec}s") }
                        )
                    }
                }

                SettingToggleRow(
                    title = "Respond with 0.0.0.0 / :: (Null IP)",
                    subtitle = "When off, responds with NXDOMAIN instead.",
                    checked = settings.blockModeNullIp,
                    onCheckedChange = onSetBlockModeNullIp
                )
            }
        }

        // Limitations & Transparency Card
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Important Notes & Limitations",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "• Rewarded ads require completion to grant game bonuses — use Reward Mode or Per-Game Allowlist instead of blocking them.\n" +
                        "• Local DNS filtering cannot block ads served from the same domain as the app itself (e.g., YouTube).\n" +
                        "• Accessibility auto-tapping is optional; some games' Terms of Service disallow UI automation.\n" +
                        "• Designed for personal sideloading outside Google Play.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(10.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
