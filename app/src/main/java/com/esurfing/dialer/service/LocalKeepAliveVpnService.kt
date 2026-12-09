package com.esurfing.dialer.service

import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import com.esurfing.dialer.ESurfingApp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Zero-traffic local dummy VpnService for high-priority process keep-alive on HyperOS / Android 14+.
 *
 * Design:
 * - Only routes an isolated RFC1918 /30 dummy subnet (10.255.254.0/30) and NEVER adds a 0.0.0.0/0
 *   default route, so 0% of real Wi-Fi / campus / internet traffic enters the TUN interface.
 * - Explicitly excludes this app's own package via addDisallowedApplication so dialer sockets
 *   always bind directly to the physical Wi-Fi network without interference.
 * - Because Android & HyperOS treat an active VpnService process as system-bound, this dramatically
 *   reduces background freezing and memory-killer termination during long screen-off periods.
 */
class LocalKeepAliveVpnService : VpnService() {
    private var tunInterface: ParcelFileDescriptor? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopTunnel()
            stopSelf()
            return START_NOT_STICKY
        }

        if (tunInterface == null) {
            startTunnel()
        }
        return START_STICKY
    }

    override fun onRevoke() {
        stopTunnel()
        (application as? ESurfingApp)?.logStore?.warn("本地虚拟 VPN 保活通道已被系统或其它 VPN 接管")
        stopSelf()
    }

    override fun onDestroy() {
        stopTunnel()
        super.onDestroy()
    }

    @Synchronized
    private fun startTunnel() {
        val app = application as? ESurfingApp
        runCatching {
            val builder = Builder()
                .setSession("天翼校园网保活通道")
                .setMtu(1500)
                .addAddress("10.255.254.2", 30)
                .addRoute("10.255.254.0", 30)
                .setBlocking(false)
            runCatching { builder.addDisallowedApplication(packageName) }

            val pfd = builder.establish()
            if (pfd != null) {
                tunInterface = pfd
                _isActive.value = true
                app?.logStore?.info("本地虚拟 VPN 保活通道已建立（零流量分流，不影响真实网速与 Wi-Fi 认证）")
            } else {
                _isActive.value = false
                app?.logStore?.warn("本地虚拟 VPN 保活未获系统授权，请重新开启开关授权")
                stopSelf()
            }
        }.onFailure { err ->
            _isActive.value = false
            app?.logStore?.error("本地虚拟 VPN 保活启动失败: ${err.message}")
            stopSelf()
        }
    }

    @Synchronized
    private fun stopTunnel() {
        val hadTun = tunInterface != null
        runCatching { tunInterface?.close() }
        tunInterface = null
        _isActive.value = false
        if (hadTun) {
            (application as? ESurfingApp)?.logStore?.info("本地虚拟 VPN 保活通道已关闭")
        }
    }

    companion object {
        const val ACTION_START = "com.esurfing.dialer.vpn.START"
        const val ACTION_STOP = "com.esurfing.dialer.vpn.STOP"

        private val _isActive = MutableStateFlow(false)
        val isActive: StateFlow<Boolean> = _isActive.asStateFlow()

        fun hasPermission(context: Context): Boolean = prepare(context) == null

        fun start(context: Context) {
            if (!hasPermission(context)) return
            val intent = Intent(context, LocalKeepAliveVpnService::class.java).setAction(ACTION_START)
            runCatching { context.startService(intent) }
        }

        fun stop(context: Context) {
            val intent = Intent(context, LocalKeepAliveVpnService::class.java).setAction(ACTION_STOP)
            runCatching { context.startService(intent) }
        }
    }
}
