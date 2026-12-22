package com.esurfing.dialer.ui

import android.Manifest
import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.esurfing.dialer.ESurfingApp
import com.esurfing.dialer.R
import com.esurfing.dialer.core.engine.DialerSnapshot
import com.esurfing.dialer.core.engine.LogEntry
import com.esurfing.dialer.core.engine.LogLevel
import com.esurfing.dialer.core.rom.RomKeepAliveHelper
import com.esurfing.dialer.core.rom.RomProfile
import com.esurfing.dialer.data.AccountProfile
import com.esurfing.dialer.data.AppSettings
import com.esurfing.dialer.data.NavBarStyle
import com.esurfing.dialer.data.ThemeModeOption
import com.esurfing.dialer.service.DialerForegroundService
import com.esurfing.dialer.service.KeepAliveWatchdogReceiver
import com.esurfing.dialer.service.LocalKeepAliveVpnService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app: ESurfingApp = application as ESurfingApp

    val dialerSnapshot: StateFlow<DialerSnapshot> = app.dialerEngine.snapshot
    val logs: StateFlow<List<LogEntry>> = app.logStore.entries
    val vpnKeepAliveActive: StateFlow<Boolean> = LocalKeepAliveVpnService.isActive
    val romProfile: RomProfile = RomKeepAliveHelper.detectRom()

    val settings: StateFlow<AppSettings> = app.settingsRepository.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AppSettings(),
    )

    init {
        viewModelScope.launch(Dispatchers.IO) {
            app.wifiMonitor.start()
            if (!app.dialerEngine.snapshot.value.running &&
                KeepAliveWatchdogReceiver.isServiceDesiredRunning(app)
            ) {
                DialerForegroundService.start(app)
            }
        }
    }

    fun refreshWifiNow() {
        viewModelScope.launch(Dispatchers.IO) {
            app.wifiMonitor.refreshNow()
        }
    }

    fun toggleDialer() {
        if (dialerSnapshot.value.running) {
            DialerForegroundService.stop(app)
        } else {
            DialerForegroundService.start(app)
        }
    }

    fun setUiVisible(visible: Boolean) = app.dialerEngine.setUiVisible(visible)
    fun triggerReauth() = app.dialerEngine.triggerReauthNow()
    fun changeIp() = app.dialerEngine.changeIpNow()
    fun probeNow() = app.dialerEngine.probeNow()
    fun dumpByodBundleNow() = app.dialerEngine.dumpByodBundleNow()
    fun sendKeepNow() = app.dialerEngine.sendKeepNow()
    fun clearHeartbeatHistory() = app.dialerEngine.clearHeartbeatHistory()
    fun forceTermNow() = app.dialerEngine.forceTermNow()
    fun submitSmsCode(code: String) = app.dialerEngine.submitSmsCode(code)
    fun clearLogs() = app.logStore.clear()

    fun copyLogsToClipboard(): Boolean {
        val text = app.logStore.exportText()
        if (text.isEmpty()) return false
        val cm = app.getSystemService(ClipboardManager::class.java)
        cm.setPrimaryClip(ClipData.newPlainText("ESurfingDialer Logs", text))
        return true
    }

    fun buildShareLogsIntent(): Intent? {
        val text = app.logStore.exportText()
        if (text.isEmpty()) return null
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, app.getString(R.string.share_logs_subject))
            putExtra(Intent.EXTRA_TEXT, text)
        }
        return Intent.createChooser(sendIntent, app.getString(R.string.share_logs_chooser))
    }

    fun upsertAccount(profile: AccountProfile, setAsActive: Boolean = true) {
        viewModelScope.launch(Dispatchers.IO) {
            app.settingsRepository.upsertAccount(profile, setAsActive)
        }
    }

    fun deleteAccount(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            app.settingsRepository.deleteAccount(id)
        }
    }

    fun selectAccount(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            app.settingsRepository.selectAccount(id)
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch(Dispatchers.IO) {
            app.settingsRepository.update { current ->
                val next = transform(current)
                app.logStore.minLevel = if (next.debugLogging) LogLevel.DEBUG else LogLevel.INFO
                next
            }
        }
    }

    fun setThemeMode(mode: ThemeModeOption) = updateSettings { it.copy(themeMode = mode) }
    fun setNavBarStyle(style: NavBarStyle) = updateSettings { it.copy(navBarStyle = style) }

    fun hasNotificationPermission(): Boolean =
        ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun isIgnoringBatteryOptimizations(): Boolean {
        val pm = app.getSystemService(PowerManager::class.java)
        return runCatching { pm.isIgnoringBatteryOptimizations(app.packageName) }.getOrDefault(false)
    }

    fun buildBatteryOptimizationIntent(): Intent =
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${app.packageName}")
        }

    fun buildAppDetailsIntent(): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${app.packageName}")
        }

    fun openRomAutoStart() {
        RomKeepAliveHelper.openAutoStartSettings(app)
    }

    fun openRomBatterySaver() {
        RomKeepAliveHelper.openBatterySaverSettings(app)
    }
}
