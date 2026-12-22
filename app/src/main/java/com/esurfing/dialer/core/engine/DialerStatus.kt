package com.esurfing.dialer.core.engine

import kotlinx.serialization.Serializable

enum class DialerPhase(val displayTitle: String) {
    STOPPED("已停止"),
    WAITING_WIFI("等待连接 Wi-Fi"),
    SSID_SKIPPED("非白名单 Wi-Fi"),
    PROBING("正在探测校园网"),
    EXTERNAL_WIFI_ONLINE("Wi-Fi 已联网（持续巡检）"),
    AUTHENTICATING("正在认证"),
    WAITING_SMS("等待输入短信验证码"),
    ONLINE("已认证 · 保活运行中"),
    ERROR_BACKOFF("认证失败 · 退避重试中"),
    LINK_UNREACHABLE("接口不可达 · 等待网络恢复"),
}

@Serializable
data class HeartbeatRecord(
    val seq: Int,
    val timestampMs: Long,
    val success: Boolean,
    val latencyMs: Long,
    val nextIntervalSec: Int,
    val trigger: String, // "自动" | "手动" | "恢复"
    val detail: String = "",
)

data class WifiPhyTelemetry(
    val frequencyMhz: Int = 0,
    val linkSpeedMbps: Int = 0,
    val rxLinkSpeedMbps: Int = 0,
    val rssiDbm: Int = -127,
    val wifiStandardLabel: String = "",
    val gatewayIp: String = "",
    val dnsServers: List<String> = emptyList(),
) {
    val bandLabel: String
        get() = when {
            frequencyMhz in 2400..2500 -> "2.4 GHz"
            frequencyMhz in 4900..5900 -> "5 GHz"
            frequencyMhz >= 5925 -> "6 GHz"
            else -> ""
        }

    val is24Ghz: Boolean
        get() = frequencyMhz in 2400..2500

    val signalQualityLabel: String
        get() = when {
            rssiDbm <= -120 -> "未知"
            rssiDbm >= -55 -> "极佳"
            rssiDbm >= -67 -> "良好"
            rssiDbm >= -78 -> "一般"
            else -> "较弱"
        }

    val hasValidTelemetry: Boolean
        get() = frequencyMhz > 0 || linkSpeedMbps > 0 || rssiDbm > -120
}

data class DiagnosticProbeResult(
    val running: Boolean = false,
    val timestampMs: Long = 0L,
    val dnsLatencyMs: Long? = null,
    val gatewayLatencyMs: Long? = null,
    val publicRttAvgMs: Long? = null,
    val publicRttJitterMs: Long? = null,
    val captiveStatusLabel: String = "",
    val summary: String = "",
)

data class SessionMetadata(
    val clientIdHash: String = "",
    val algoId: String = "",
    val algorithmName: String = "未协商",
    val dynamicZsm: Boolean = false,
    val userIp: String = "",
    val acIp: String = "",
    val activeMac: String = "",
    val keepHost: String = "",
    val termHost: String = "",
    val schoolId: String = "",
    val domain: String = "",
    val area: String = "",
)

data class DialerSnapshot(
    val running: Boolean = false,
    val phase: DialerPhase = DialerPhase.STOPPED,
    val detailMessage: String = "服务未启动",
    val wifiConnected: Boolean = false,
    val cellularConnected: Boolean = false,
    val wifiSsid: String? = null,
    val wifiIpv4: String? = null,
    val wifiMac: String? = null,
    val wifiValidated: Boolean = false,
    val wifiPhy: WifiPhyTelemetry = WifiPhyTelemetry(),
    val diagnosticProbe: DiagnosticProbeResult = DiagnosticProbeResult(),
    val keepIntervalSec: Int = 0,
    val nextKeepRemainingSec: Int = 0,
    val keepSuccessCount: Int = 0,
    val lastKeepAtMs: Long = 0L,
    val connectedSinceMs: Long = 0L,
    val retryCount: Int = 0,
    val activeAccountLabel: String = "",
    val session: SessionMetadata = SessionMetadata(),
    val pendingSmsVerification: Boolean = false,
    val heartbeatHistory: List<HeartbeatRecord> = emptyList(),
    val ipRenewRunning: Boolean = false,
    val ipRenewMessage: String = "",
    val ipRenewAtMs: Long = 0L,
    val ipRenewNeedsManualAction: Boolean = false,
) {
    val dualNetworkWifiPinned: Boolean
        get() = wifiConnected && cellularConnected
}
