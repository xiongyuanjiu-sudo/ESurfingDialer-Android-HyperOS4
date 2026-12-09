package com.esurfing.dialer

import android.app.Application
import com.esurfing.dialer.core.engine.DialerEngine
import com.esurfing.dialer.core.engine.LogStore
import com.esurfing.dialer.core.network.WifiNetworkMonitor
import com.esurfing.dialer.data.SettingsRepository

class ESurfingApp : Application() {
    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var logStore: LogStore
        private set
    lateinit var wifiMonitor: WifiNetworkMonitor
        private set
    lateinit var dialerEngine: DialerEngine
        private set

    override fun onCreate() {
        super.onCreate()
        settingsRepository = SettingsRepository(this)
        logStore = LogStore(maxEntries = 600)
        wifiMonitor = WifiNetworkMonitor(this)
        dialerEngine = DialerEngine(wifiMonitor, logStore, appContext = this)
    }
}
