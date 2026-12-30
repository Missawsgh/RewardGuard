package com.rewardguard.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import com.rewardguard.app.ui.MainViewModel
import com.rewardguard.app.ui.RewardGuardRoot
import com.rewardguard.app.ui.theme.RewardGuardTheme
import com.rewardguard.app.vpn.AdBlockVpnService

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            AdBlockVpnService.start(this)
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        // Proceed with VPN start whether or not notification permission was granted.
        requestVpnStart()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            RewardGuardTheme {
                RewardGuardRoot(
                    viewModel = viewModel,
                    onToggleVpn = { shouldStart ->
                        if (shouldStart) {
                            ensureNotificationAndStartVpn()
                        } else {
                            AdBlockVpnService.stop(this)
                        }
                    },
                    onStartRewardPause = { durationSec ->
                        AdBlockVpnService.pauseForReward(this, durationSec)
                    },
                    onResumeBlockingNow = {
                        AdBlockVpnService.resumeNow(this)
                    },
                    onOpenAccessibilitySettings = {
                        if (BuildConfig.HAS_ACCESSIBILITY_ASSIST) {
                            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        }
                    }
                )
            }
        }
    }

    private fun ensureNotificationAndStartVpn() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        requestVpnStart()
    }

    private fun requestVpnStart() {
        val prepareIntent = VpnService.prepare(this)
        if (prepareIntent != null) {
            vpnPermissionLauncher.launch(prepareIntent)
        } else {
            AdBlockVpnService.start(this)
        }
    }
}
