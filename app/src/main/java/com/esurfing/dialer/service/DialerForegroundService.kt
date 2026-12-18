package com.esurfing.dialer.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.esurfing.dialer.ESurfingApp
import com.esurfing.dialer.R
import com.esurfing.dialer.core.engine.DialerPhase
import com.esurfing.dialer.core.engine.DialerSnapshot
import com.esurfing.dialer.core.engine.LogLevel
import com.esurfing.dialer.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class DialerForegroundService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var collectorJob: Job? = null
    private var configJob: Job? = null
    private var wifiLockObserverJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    @Volatile
    private var wifiLockSettingEnabled: Boolean = true

    private val app: ESurfingApp
        get() = application as ESurfingApp

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        app.dialerEngine.heartbeatWakeScheduler = { delayMs ->
            if (delayMs > 0L) {
                KeepAliveWatchdogReceiver.scheduleHeartbeatWake(this, delayMs)
            } else {
                KeepAliveWatchdogReceiver.cancelHeartbeatWake(this)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                KeepAliveWatchdogReceiver.setServiceDesiredRunning(this, false)
                KeepAliveWatchdogReceiver.cancel(this)
                KeepAliveJobService.cancel(this)
                LocalKeepAliveVpnService.stop(this)
                releaseWakeLock()
                releaseWifiLock()
                app.wifiMonitor.setActiveKeepAlive(false)
                app.dialerEngine.stop()
                runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_REAUTH -> {
                app.dialerEngine.triggerReauthNow()
                return START_STICKY
            }
        }

        val initialNotification = buildNotification(app.dialerEngine.snapshot.value)
        val promoted = runCatching {
            startForeground(
                NOTIFICATION_ID,
                initialNotification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
            true
        }.onFailure { err ->
            app.logStore.error("前台服务启动受限: ${err.javaClass.simpleName} ${err.message}")
        }.getOrDefault(false)

        if (!promoted) {
            stopSelf()
            return START_NOT_STICKY
        }

        KeepAliveWatchdogReceiver.setServiceDesiredRunning(this, true)
        app.wifiMonitor.setActiveKeepAlive(true)

        if (configJob == null) {
            configJob = serviceScope.launch {
                app.settingsRepository.settingsFlow.collect { settings ->
                    app.logStore.minLevel = if (settings.debugLogging) LogLevel.DEBUG else LogLevel.INFO
                    updateWakeLock(settings.keepScreenOffWakeLock)
                    wifiLockSettingEnabled = settings.keepAliveWifiLock
                    syncWifiLock(wifiConnected = app.wifiMonitor.snapshot.value.wifiConnected)

                    if (settings.keepAliveWatchdogEnabled) {
                        KeepAliveWatchdogReceiver.scheduleNext(this@DialerForegroundService)
                        KeepAliveJobService.schedule(this@DialerForegroundService)
                    } else {
                        KeepAliveWatchdogReceiver.cancel(this@DialerForegroundService)
                        KeepAliveJobService.cancel(this@DialerForegroundService)
                    }
                    if (settings.keepAliveVpnEnabled) {
                        LocalKeepAliveVpnService.start(this@DialerForegroundService)
                    } else {
                        LocalKeepAliveVpnService.stop(this@DialerForegroundService)
                    }

                    val cfg = settings.toDialerConfig()
                    if (app.dialerEngine.snapshot.value.running) {
                        app.dialerEngine.updateConfig(cfg)
                    } else {
                        app.dialerEngine.start(cfg)
                    }
                }
            }
        }

        if (wifiLockObserverJob == null) {
            wifiLockObserverJob = serviceScope.launch {
                app.wifiMonitor.snapshot
                    .map { it.wifiConnected }
                    .distinctUntilChanged()
                    .collect { connected ->
                        syncWifiLock(wifiConnected = connected)
                    }
            }
        }

        if (collectorJob == null) {
            collectorJob = serviceScope.launch {
                val nm = getSystemService(NotificationManager::class.java)
                var lastTileKey: Pair<Boolean, DialerPhase>? = null
                app.dialerEngine.snapshot
                    .map { snap ->
                        NotificationKey(
                            running = snap.running,
                            phase = snap.phase,
                            algorithmName = snap.session.algorithmName,
                            userIp = snap.session.userIp,
                            dualNetwork = snap.dualNetworkWifiPinned,
                            detail = if (snap.phase == DialerPhase.ONLINE) "" else snap.detailMessage,
                        ) to snap
                    }
                    .distinctUntilChanged { a, b -> a.first == b.first }
                    .collect { (_, snap) ->
                        runCatching { nm.notify(NOTIFICATION_ID, buildNotification(snap)) }
                        val tileKey = snap.running to snap.phase
                        if (tileKey != lastTileKey) {
                            lastTileKey = tileKey
                            DialerTileService.requestListeningState(this@DialerForegroundService)
                        }
                    }
            }
        }

        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        if (KeepAliveWatchdogReceiver.isServiceDesiredRunning(this)) {
            app.logStore.info("应用卡片已从最近任务移除，已预约 2 秒自愈拉起以保持后台认证不断线")
            KeepAliveWatchdogReceiver.scheduleTaskRevive(this)
        }
    }

    override fun onDestroy() {
        app.dialerEngine.heartbeatWakeScheduler = null
        KeepAliveWatchdogReceiver.cancelHeartbeatWake(this)
        releaseWakeLock()
        releaseWifiLock()
        LocalKeepAliveVpnService.stop(this)
        app.wifiMonitor.setActiveKeepAlive(false)
        app.dialerEngine.stop()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    @Synchronized
    private fun updateWakeLock(enabled: Boolean) {
        if (enabled) {
            if (wakeLock?.isHeld == true) return
            val pm = getSystemService(PowerManager::class.java)
            val wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ESurfingDialer:KeepAlive")
            wl.setReferenceCounted(false)
            runCatching { wl.acquire() }
            wakeLock = wl
        } else {
            releaseWakeLock()
        }
    }

    @Synchronized
    private fun releaseWakeLock() {
        wakeLock?.let { wl ->
            runCatching { if (wl.isHeld) wl.release() }
        }
        wakeLock = null
    }

    @Synchronized
    private fun syncWifiLock(wifiConnected: Boolean) {
        if (wifiLockSettingEnabled && wifiConnected) {
            if (wifiLock?.isHeld == true) return
            val wm = applicationContext.getSystemService(WifiManager::class.java)
            @Suppress("DEPRECATION")
            val lock = wm?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "ESurfingDialer:WifiLock")
            lock?.setReferenceCounted(false)
            runCatching { lock?.acquire() }
            wifiLock = lock
        } else {
            releaseWifiLock()
        }
    }

    @Synchronized
    private fun releaseWifiLock() {
        wifiLock?.let { lock ->
            runCatching { if (lock.isHeld) lock.release() }
        }
        wifiLock = null
    }

    private fun createNotificationChannels() {
        val nm = getSystemService(NotificationManager::class.java)
        val statusChannel = NotificationChannel(
            CHANNEL_STATUS,
            getString(R.string.notification_channel_status),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            setShowBadge(false)
        }
        nm.createNotificationChannel(statusChannel)
    }

    private fun buildNotification(snap: DialerSnapshot): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val reauthIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, DialerForegroundService::class.java).setAction(ACTION_REAUTH),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, DialerForegroundService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val title = when (snap.phase) {
            DialerPhase.ONLINE -> "校园网已认证 (${snap.session.algorithmName})"
            DialerPhase.WAITING_SMS -> "需要输入短信验证码"
            else -> snap.phase.displayTitle
        }
        val text = buildString {
            if (snap.phase == DialerPhase.ONLINE) {
                if (snap.session.userIp.isNotEmpty()) append("IP ${snap.session.userIp} · ")
                append("Wi-Fi 低功耗保活中")
                if (snap.dualNetworkWifiPinned) append(" · 蜂窝已隔离")
            } else {
                append(snap.detailMessage)
            }
        }

        return NotificationCompat.Builder(this, CHANNEL_STATUS)
            .setSmallIcon(R.drawable.ic_tile_wifi)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.action_reauth), reauthIntent)
            .addAction(0, getString(R.string.action_safe_offline), stopIntent)
            .build()
    }

    private data class NotificationKey(
        val running: Boolean,
        val phase: DialerPhase,
        val algorithmName: String,
        val userIp: String,
        val dualNetwork: Boolean,
        val detail: String,
    )

    companion object {
        const val CHANNEL_STATUS = "esurfing_status"
        const val NOTIFICATION_ID = 1001
        const val ACTION_START = "com.esurfing.dialer.action.START"
        const val ACTION_STOP = "com.esurfing.dialer.action.STOP"
        const val ACTION_REAUTH = "com.esurfing.dialer.action.REAUTH"

        fun start(context: Context) {
            val intent = Intent(context, DialerForegroundService::class.java).setAction(ACTION_START)
            runCatching { context.startForegroundService(intent) }
        }

        fun stop(context: Context) {
            KeepAliveWatchdogReceiver.setServiceDesiredRunning(context, false)
            KeepAliveWatchdogReceiver.cancel(context)
            KeepAliveJobService.cancel(context)
            LocalKeepAliveVpnService.stop(context)
            val intent = Intent(context, DialerForegroundService::class.java).setAction(ACTION_STOP)
            runCatching { context.stopService(intent) }
        }
    }
}
