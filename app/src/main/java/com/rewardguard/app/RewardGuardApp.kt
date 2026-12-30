package com.rewardguard.app

import android.app.Application
import com.rewardguard.app.data.AppPreferences
import com.rewardguard.app.dns.BlocklistRepository

class RewardGuardApp : Application() {

    lateinit var preferences: AppPreferences
        private set

    lateinit var blocklistRepository: BlocklistRepository
        private set

    override fun onCreate() {
        super.onCreate()
        preferences = AppPreferences(this)
        blocklistRepository = BlocklistRepository(this)
    }
}
