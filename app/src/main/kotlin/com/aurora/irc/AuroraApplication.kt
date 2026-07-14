package com.aurora.irc

import android.app.Application
import com.aurora.irc.data.PrefsRepository
import com.aurora.irc.net.IrcRepository

class AuroraApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        PrefsRepository.initialize(this)
        IrcRepository.initialize(this)
    }
}
