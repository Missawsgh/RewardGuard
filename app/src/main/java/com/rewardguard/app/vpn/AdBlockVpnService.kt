package com.rewardguard.app.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.service.quicksettings.TileService
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.rewardguard.app.MainActivity
import com.rewardguard.app.R
import com.rewardguard.app.RewardGuardApp
import com.rewardguard.app.data.DnsDecision
import com.rewardguard.app.data.RuntimeState
import com.rewardguard.app.data.UserSettings
import com.rewardguard.app.dns.DnsPacket
import com.rewardguard.app.tile.RewardPauseTileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.ceil

/**
 * Local DNS-only VPN service.
 *
 * Routes ONLY the virtual DNS server IP (`10.111.222.2/32`) into the TUN interface so regular
 * game traffic bypasses the VPN completely (minimal battery impact and native network latency).
 *
 * Supports:
 * - Curated + custom DNS ad blocking (`0.0.0.0`/`::` or `NXDOMAIN`)
 * - Per-app VPN bypass via `addDisallowedApplication`
 * - Zero-reconnect 60-second Reward Mode pause (forwards all DNS upstream while active)
 */
class AdBlockVpnService : VpnService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val tunWriteLock = Any()
    private val forwardConcurrency = Semaphore(64)

    @Volatile
    private var vpnInterface: ParcelFileDescriptor? = null

    @Volatile
    private var currentSettings: UserSettings = UserSettings()

    @Volatile
    private var activeAllowlist: Set<String> = emptySet()

    private val rewardPauseUntilMs = AtomicLong(0L)

    private var packetLoopJob: Job? = null
    private var settingsObserverJob: Job? = null
    private var pauseTickerJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopVpnAndSelf()
                return START_NOT_STICKY
            }
            ACTION_PAUSE_REWARD -> {
                val duration = intent.getIntExtra(
                    EXTRA_PAUSE_DURATION_SEC,
                    currentSettings.rewardPauseDurationSec
                )
                if (vpnInterface == null) {
                    startVpn()
                }
                startRewardPause(duration)
                return START_STICKY
            }
            ACTION_RESUME_NOW -> {
                cancelRewardPause()
                return START_STICKY
            }
            ACTION_RELOAD_CONFIG -> {
                if (vpnInterface != null) {
                    serviceScope.launch {
                        val latest = app().preferences.settingsFlow.first()
                        applySettings(latest, forceTunnelRebuild = true)
                    }
                }
                return START_STICKY
            }
            else -> {
                startVpn()
                return START_STICKY
            }
        }
    }

    override fun onRevoke() {
        stopVpnAndSelf()
        super.onRevoke()
    }

    override fun onDestroy() {
        teardownTunnel()
        pauseTickerJob?.cancel()
        settingsObserverJob?.cancel()
        serviceScope.cancel()
        RuntimeState.setVpnRunning(false, "Protection stopped")
        requestTileUpdate()
        super.onDestroy()
    }

    private fun app(): RewardGuardApp = application as RewardGuardApp

    private fun startVpn() {
        enterForeground(buildNotification())
        serviceScope.launch {
            val initial = app().preferences.settingsFlow.first()
            applySettings(initial, forceTunnelRebuild = true)
            startObservingSettings()
        }
    }

    private fun startObservingSettings() {
        if (settingsObserverJob?.isActive == true) return
        settingsObserverJob = serviceScope.launch {
            app().preferences.settingsFlow.collect { updated ->
                val allowlistChanged = updated.allowlistedPackages != activeAllowlist
                applySettings(updated, forceTunnelRebuild = allowlistChanged)
            }
        }
    }

    private fun applySettings(settings: UserSettings, forceTunnelRebuild: Boolean) {
        currentSettings = settings
        app().blocklistRepository.rebuildMatcher(
            customBlocked = settings.customBlockedDomains,
            customAllowed = settings.customAllowedDomains
        )
        if (forceTunnelRebuild || vpnInterface == null) {
            establishTunnel(settings.allowlistedPackages)
        }
    }

    @Synchronized
    private fun establishTunnel(allowlistedPackages: Set<String>) {
        teardownTunnel()

        val builder = Builder()
            .setSession("RewardGuard DNS")
            .setMtu(1500)
            .addAddress(VPN_ADDRESS, 32)
            .addDnsServer(VPN_DNS_ADDRESS)
            .addRoute(VPN_DNS_ADDRESS, 32)
            .setBlocking(true)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setMetered(false)
        }

        // Always bypass our own app so upstream DNS queries never loop back into the TUN.
        runCatching { builder.addDisallowedApplication(packageName) }

        // Per-game / per-app allowlist bypasses the VPN completely.
        for (pkg in allowlistedPackages) {
            if (pkg.isNotBlank() && pkg != packageName) {
                runCatching { builder.addDisallowedApplication(pkg) }
            }
        }

        val pfd = runCatching { builder.establish() }.getOrNull()
        if (pfd == null) {
            Log.e(TAG, "Failed to establish VPN interface; permission may be revoked")
            RuntimeState.setVpnRunning(false, "VPN permission required")
            requestTileUpdate()
            stopSelf()
            return
        }

        vpnInterface = pfd
        activeAllowlist = allowlistedPackages
        RuntimeState.setVpnRunning(true, "DNS protection active")
        refreshNotification()
        requestTileUpdate()

        packetLoopJob = serviceScope.launch {
            runPacketLoop(pfd)
        }
    }

    private fun teardownTunnel() {
        packetLoopJob?.cancel()
        packetLoopJob = null
        val pfd = vpnInterface
        vpnInterface = null
        runCatching { pfd?.close() }
    }

    private fun stopVpnAndSelf() {
        rewardPauseUntilMs.set(0L)
        pauseTickerJob?.cancel()
        teardownTunnel()
        RuntimeState.setVpnRunning(false, "Protection stopped")
        requestTileUpdate()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun startRewardPause(durationSec: Int) {
        val safeDuration = durationSec.coerceIn(15, 300)
        val until = System.currentTimeMillis() + safeDuration * 1000L
        rewardPauseUntilMs.set(until)
        RuntimeState.setRewardPauseRemaining(safeDuration)
        refreshNotification()
        requestTileUpdate()

        pauseTickerJob?.cancel()
        pauseTickerJob = serviceScope.launch {
            while (isActive) {
                val remainingMs = rewardPauseUntilMs.get() - System.currentTimeMillis()
                if (remainingMs <= 0L) {
                    rewardPauseUntilMs.set(0L)
                    RuntimeState.setRewardPauseRemaining(0)
                    refreshNotification()
                    requestTileUpdate()
                    break
                }
                val remainingSec = ceil(remainingMs / 1000.0).toInt()
                RuntimeState.setRewardPauseRemaining(remainingSec)
                refreshNotification()
                requestTileUpdate()
                delay(1000L)
            }
        }
    }

    private fun cancelRewardPause() {
        rewardPauseUntilMs.set(0L)
        pauseTickerJob?.cancel()
        RuntimeState.setRewardPauseRemaining(0)
        refreshNotification()
        requestTileUpdate()
    }

    private suspend fun runPacketLoop(pfd: ParcelFileDescriptor) {
        val input = FileInputStream(pfd.fileDescriptor)
        val output = FileOutputStream(pfd.fileDescriptor)
        val buffer = ByteArray(4096)

        try {
            while (serviceScope.isActive && vpnInterface === pfd) {
                val readBytes = input.read(buffer)
                if (readBytes <= 0) {
                    if (readBytes < 0) break
                    continue
                }

                val query = DnsPacket.parseIpv4UdpDnsQuery(buffer, readBytes) ?: continue
                if (query.dstPort != DnsPacket.DNS_PORT) continue

                val isRewardPaused = rewardPauseUntilMs.get() > System.currentTimeMillis()
                val shouldBlock = !isRewardPaused && app().blocklistRepository.matcher.isBlocked(query.domain)

                if (shouldBlock) {
                    val blockedPacket = DnsPacket.buildBlockedResponsePacket(
                        query = query,
                        useNullIp = currentSettings.blockModeNullIp
                    )
                    writeToTun(output, blockedPacket)
                    RuntimeState.recordDnsEvent(query.domain, DnsDecision.BLOCKED)
                } else {
                    val decision = if (isRewardPaused) DnsDecision.REWARD_PAUSED else DnsDecision.ALLOWED
                    RuntimeState.recordDnsEvent(query.domain, decision)
                    serviceScope.launch {
                        forwardConcurrency.withPermit {
                            val responsePayload = forwardToUpstream(query.dnsPayload) ?: return@withPermit
                            val responsePacket = DnsPacket.buildForwardedResponsePacket(query, responsePayload)
                            writeToTun(output, responsePacket)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            if (vpnInterface === pfd) {
                Log.w(TAG, "Packet loop ended: ${e.message}")
            }
        }
    }

    private fun writeToTun(output: FileOutputStream, packet: ByteArray) {
        synchronized(tunWriteLock) {
            runCatching {
                output.write(packet)
            }
        }
    }

    private fun forwardToUpstream(dnsQueryPayload: ByteArray): ByteArray? {
        val primary = currentSettings.upstreamDns.ifBlank { DEFAULT_UPSTREAM_DNS }
        val fallback = if (primary == FALLBACK_UPSTREAM_DNS) DEFAULT_UPSTREAM_DNS else FALLBACK_UPSTREAM_DNS
        return queryUpstreamServer(primary, dnsQueryPayload)
            ?: queryUpstreamServer(fallback, dnsQueryPayload)
    }

    private fun queryUpstreamServer(serverIp: String, dnsQueryPayload: ByteArray): ByteArray? {
        var socket: DatagramSocket? = null
        return try {
            socket = DatagramSocket()
            if (!protect(socket)) {
                Log.w(TAG, "Failed to protect upstream DNS socket")
                return null
            }
            socket.soTimeout = UPSTREAM_TIMEOUT_MS
            val address = InetAddress.getByName(serverIp)
            val request = DatagramPacket(dnsQueryPayload, dnsQueryPayload.size, address, DnsPacket.DNS_PORT)
            socket.send(request)

            val responseBuffer = ByteArray(2048)
            val response = DatagramPacket(responseBuffer, responseBuffer.size)
            socket.receive(response)
            responseBuffer.copyOf(response.length)
        } catch (e: Exception) {
            null
        } finally {
            runCatching { socket?.close() }
        }
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notification_channel_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun enterForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun refreshNotification() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun buildNotification(): Notification {
        val snapshot = RuntimeState.state.value
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, AdBlockVpnService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title: String
        val text: String
        val rewardActionTitle: String
        val rewardActionIntent: PendingIntent

        if (snapshot.isRewardPaused) {
            title = "Reward Mode Active (${snapshot.rewardPauseRemainingSec}s)"
            text = "All ads temporarily allowed so your game bonus completes."
            rewardActionTitle = "Resume Blocking"
            rewardActionIntent = PendingIntent.getService(
                this,
                2,
                Intent(this, AdBlockVpnService::class.java).setAction(ACTION_RESUME_NOW),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        } else {
            val duration = currentSettings.rewardPauseDurationSec
            title = "RewardGuard Active • ${snapshot.blockedQueriesCount} blocked"
            text = "Tap below before a rewarded ad to guarantee your bonus."
            rewardActionTitle = "${duration}s Reward Pause"
            rewardActionIntent = PendingIntent.getService(
                this,
                3,
                Intent(this, AdBlockVpnService::class.java)
                    .setAction(ACTION_PAUSE_REWARD)
                    .putExtra(EXTRA_PAUSE_DURATION_SEC, duration),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile_reward)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent)
            .addAction(0, rewardActionTitle, rewardActionIntent)
            .addAction(0, "Stop", stopIntent)
            .build()
    }

    private fun requestTileUpdate() {
        runCatching {
            TileService.requestListeningState(
                this,
                ComponentName(this, RewardPauseTileService::class.java)
            )
        }
    }

    companion object {
        private const val TAG = "AdBlockVpnService"
        private const val CHANNEL_ID = "rewardguard_vpn"
        private const val NOTIFICATION_ID = 1001

        private const val VPN_ADDRESS = "10.111.222.1"
        private const val VPN_DNS_ADDRESS = "10.111.222.2"
        private const val DEFAULT_UPSTREAM_DNS = "1.1.1.1"
        private const val FALLBACK_UPSTREAM_DNS = "8.8.8.8"
        private const val UPSTREAM_TIMEOUT_MS = 2500

        const val ACTION_START = "com.rewardguard.app.action.START_VPN"
        const val ACTION_STOP = "com.rewardguard.app.action.STOP_VPN"
        const val ACTION_PAUSE_REWARD = "com.rewardguard.app.action.PAUSE_REWARD"
        const val ACTION_RESUME_NOW = "com.rewardguard.app.action.RESUME_NOW"
        const val ACTION_RELOAD_CONFIG = "com.rewardguard.app.action.RELOAD_CONFIG"
        const val EXTRA_PAUSE_DURATION_SEC = "extra_pause_duration_sec"

        fun start(context: Context) {
            val intent = Intent(context, AdBlockVpnService::class.java).setAction(ACTION_START)
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, AdBlockVpnService::class.java).setAction(ACTION_STOP)
            context.startService(intent)
        }

        fun pauseForReward(context: Context, durationSec: Int? = null) {
            val intent = Intent(context, AdBlockVpnService::class.java)
                .setAction(ACTION_PAUSE_REWARD)
            if (durationSec != null) {
                intent.putExtra(EXTRA_PAUSE_DURATION_SEC, durationSec)
            }
            context.startForegroundService(intent)
        }

        fun resumeNow(context: Context) {
            val intent = Intent(context, AdBlockVpnService::class.java).setAction(ACTION_RESUME_NOW)
            context.startService(intent)
        }

        fun reloadConfig(context: Context) {
            if (!RuntimeState.state.value.vpnRunning) return
            val intent = Intent(context, AdBlockVpnService::class.java).setAction(ACTION_RELOAD_CONFIG)
            context.startService(intent)
        }
    }
}
