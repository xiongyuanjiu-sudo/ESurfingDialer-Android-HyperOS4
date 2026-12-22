package com.esurfing.dialer.core.engine

import android.content.Context
import android.net.Network
import android.os.PowerManager
import com.esurfing.dialer.core.crypto.CipherUtils
import com.esurfing.dialer.core.network.ByodBundleDumper
import com.esurfing.dialer.core.network.ConnectivityClient
import com.esurfing.dialer.core.network.ConnectivityStatus
import com.esurfing.dialer.core.network.DeviceMacResolver
import com.esurfing.dialer.core.network.DialerHttpClient
import com.esurfing.dialer.core.network.DynamicZsmModuleException
import com.esurfing.dialer.core.network.IpRenew
import com.esurfing.dialer.core.network.LinkHealth
import com.esurfing.dialer.core.network.PortalClient
import com.esurfing.dialer.core.network.SmsClient
import com.esurfing.dialer.core.network.WifiLinkSnapshot
import com.esurfing.dialer.core.network.WifiNetworkMonitor
import com.esurfing.dialer.core.protocol.DialerState
import com.esurfing.dialer.core.protocol.ProtocolConstants
import com.esurfing.dialer.core.protocol.SessionManager
import com.esurfing.dialer.core.protocol.XmlPayloadHelper
import com.esurfing.dialer.data.PersistedSession
import com.esurfing.dialer.data.SessionPersistence
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlin.math.min

class DialerEngine(
    private val wifiMonitor: WifiNetworkMonitor,
    val logStore: LogStore,
    private val appContext: Context? = null,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val opMutex = Mutex()

    private val state = DialerState()
    private val session = SessionManager(state)

    private val _snapshot = MutableStateFlow(DialerSnapshot())
    val snapshot: StateFlow<DialerSnapshot> = _snapshot.asStateFlow()

    @Volatile
    private var activeConfig: DialerConfig = DialerConfig()

    @Volatile
    private var keepUrl: String = ""

    @Volatile
    private var termUrl: String = ""

    @Volatile
    private var keepRetrySec: Int = 0

    @Volatile
    private var lastKeepAtMs: Long = 0L

    @Volatile
    private var connectedSinceMs: Long = 0L

    @Volatile
    private var keepSuccessCount: Int = 0

    @Volatile
    private var retryCount: Int = 0

    @Volatile
    private var portalLogged: Boolean = false

    /** Wall-clock ms of the last standalone-portal success (0 when not logged). */
    @Volatile
    private var portalLoggedAtMs: Long = 0L

    /** Consecutive link-unreachable probe cycles (drives backoff). */
    @Volatile
    private var linkUnreachableCount: Int = 0

    @Volatile
    private var byodBundleCaptured: Boolean = false

    @Volatile
    private var portalAttempted: Boolean = false

    @Volatile
    private var standalonePortalProbed: Boolean = false

    private val sessionPersistence: SessionPersistence? = appContext?.let { SessionPersistence(it) }
    private val heartbeatLock = Any()
    private val heartbeatRecords = ArrayList<HeartbeatRecord>()

    @Volatile
    private var nextKeepTrigger: String = "自动"

    @Volatile
    private var externalOnlineCheckedForNetwork: Network? = null

    @Volatile
    private var lastExternalRecheckMs: Long = 0L

    @Volatile
    private var lastWifiValidated: Boolean = false

    @Volatile
    private var forceKickVerify: Boolean = false

    @Volatile
    private var lastKickProbeAtMs: Long = 0L

    @Volatile
    private var boundNetwork: Network? = null

    @Volatile
    private var boundIpv4: String? = null

    @Volatile
    private var boundHttpClient: DialerHttpClient? = null

    @Volatile
    private var pendingSmsDeferred: CompletableDeferred<String>? = null

    @Volatile
    var heartbeatWakeScheduler: ((delayMs: Long) -> Unit)? = null

    @Volatile
    private var uiVisible: Boolean = false

    private val wakeSignal = Channel<Unit>(Channel.CONFLATED)

    private var loopJob: Job? = null

    init {
        preloadPersistedHistory()
        scope.launch {
            wifiMonitor.snapshot.collect { wifi ->
                handleWifiUpdate(wifi)
            }
        }
    }

    fun start(config: DialerConfig) {
        activeConfig = config
        if (loopJob?.isActive == true) {
            logStore.info("已更新运行配置，账号=${config.accountLabel.ifBlank { maskUser(config.user) }}")
            updateSnapshot { it.copy(activeAccountLabel = config.accountLabel.ifBlank { maskUser(config.user) }) }
            return
        }

        wifiMonitor.start()
        clearPortalLatch()
        portalAttempted = false
        byodBundleCaptured = false
        standalonePortalProbed = false
        externalOnlineCheckedForNetwork = null
        lastExternalRecheckMs = 0L
        retryCount = 0
        linkUnreachableCount = 0

        val restored = tryRestorePersistedSession(wifiMonitor.snapshot.value, config)
        if (!restored) {
            state.initRandomIdentity(config.userAgent)
            syncPreferredMac(wifiMonitor.snapshot.value.macAddress, config.portalMac)
            keepSuccessCount = 0
        }

        updateSnapshot {
            it.copy(
                running = true,
                phase = if (restored) DialerPhase.ONLINE else DialerPhase.WAITING_WIFI,
                detailMessage = if (restored) "正在恢复上次保活会话并验证心跳" else "正在监听 Wi-Fi 状态",
                activeAccountLabel = config.accountLabel.ifBlank { maskUser(config.user) },
                keepIntervalSec = if (restored) keepRetrySec else 0,
                nextKeepRemainingSec = 0,
                keepSuccessCount = keepSuccessCount,
                lastKeepAtMs = lastKeepAtMs,
                connectedSinceMs = if (restored) connectedSinceMs else 0L,
                session = buildSessionMetadata(),
                heartbeatHistory = currentHeartbeatHistory(),
            )
        }
        logStore.info(
            if (restored) "认证引擎已启动并无缝恢复上次 CCTP 会话（将立即发送 KEEP 心跳验证）"
            else "认证引擎已启动（严格三层 Wi-Fi 绑定，蜂窝网络完全隔离）",
        )

        loopJob = scope.launch {
            runLoop()
        }
    }

    fun setUiVisible(visible: Boolean) {
        val changed = uiVisible != visible
        uiVisible = visible
        if (visible) {
            val wifi = wifiMonitor.snapshot.value
            if (!wifi.wifiConnected || wifi.wifiNetwork == null || wifi.ipv4Address.isNullOrBlank()) {
                retryCount = 0
                if (_snapshot.value.phase == DialerPhase.ERROR_BACKOFF) {
                    wakeLoop()
                }
            }
            if (changed) {
                wakeLoop()
            }
        }
    }

    fun wakeLoop() {
        wakeSignal.trySend(Unit)
    }

    fun updateConfig(config: DialerConfig) {
        activeConfig = config
        syncPreferredMac(wifiMonitor.snapshot.value.macAddress, config.portalMac)
        updateSnapshot {
            it.copy(activeAccountLabel = config.accountLabel.ifBlank { maskUser(config.user) })
        }
        wakeLoop()
    }

    fun stop() {
        val prevLoop = loopJob
        loopJob = null
        heartbeatWakeScheduler?.invoke(0L)

        pendingSmsDeferred?.complete("")
        pendingSmsDeferred = null

        scope.launch {
            prevLoop?.cancel()
            opMutex.withLock {
                if (session.isInitialized && termUrl.isNotEmpty()) {
                    withContext(NonCancellable) {
                        withTimeoutOrNull(ProtocolConstants.SHUTDOWN_TERM_TIMEOUT_MS) {
                            runCatching { sendTerm() }
                                .onFailure { logStore.warn("下线 TERM 超时或失败: ${it.message}") }
                        }
                    }
                }
                resetAuthorizationSession()
                sessionPersistence?.clearActiveSession(keepHistory = true)
                state.logged = false
                releaseHttpClient()
                wifiMonitor.bindProcessToWifi(null)
            }
            updateSnapshot {
                it.copy(
                    running = false,
                    phase = DialerPhase.STOPPED,
                    detailMessage = "服务已停止",
                    keepIntervalSec = 0,
                    nextKeepRemainingSec = 0,
                    connectedSinceMs = 0L,
                    pendingSmsVerification = false,
                    session = buildSessionMetadata(),
                )
            }
            logStore.info("认证引擎已停止")
        }
    }

    fun submitSmsCode(code: String) {
        pendingSmsDeferred?.complete(code.trim())
        pendingSmsDeferred = null
        updateSnapshot { it.copy(pendingSmsVerification = false) }
    }

    fun triggerReauthNow() {
        scope.launch {
            opMutex.withLock {
                externalOnlineCheckedForNetwork = null
                standalonePortalProbed = false
                portalAttempted = false
                clearPortalLatch()
                byodBundleCaptured = false
                state.logged = false
                retryCount = 0
                linkUnreachableCount = 0
                logStore.info("手动触发重新探测与认证")
            }
            wakeLoop()
        }
    }

    /**
     * Release + re-acquire the Wi-Fi DHCP lease by asking the system to
     * disconnect/reconnect Wi-Fi (or, when the platform suppresses that, by
     * prompting the user to toggle Wi-Fi in system settings). Mirrors the
     * `change-ip` action on OpenWrt/Windows. Runs with a 30s cooldown and
     * updates `snapshot.ipRenew*` so the UI can show progress/result.
     */
    fun changeIpNow() {
        scope.launch {
            val nowMs = System.currentTimeMillis()
            val lastMs = _snapshot.value.ipRenewAtMs
            val remaining = IpRenew.cooldownRemainingSec(lastMs, nowMs)
            if (remaining > 0L) {
                val msg = "更换 IP 过于频繁：请 ${remaining}s 后再试（冷却 30s，避免校园网判定异常）"
                logStore.warn(msg)
                updateSnapshot { it.copy(ipRenewMessage = msg) }
                return@launch
            }
            if (_snapshot.value.ipRenewRunning) return@launch

            val wifi = wifiMonitor.snapshot.value
            if (!wifi.wifiConnected || wifi.wifiNetwork == null) {
                val msg = "当前未连接 Wi-Fi，无法更换 IP"
                logStore.warn(msg)
                updateSnapshot {
                    it.copy(
                        ipRenewMessage = msg,
                        ipRenewAtMs = nowMs,
                        ipRenewNeedsManualAction = false,
                    )
                }
                return@launch
            }
            val oldIp = wifi.ipv4Address ?: state.userIp
            updateSnapshot {
                it.copy(
                    ipRenewRunning = true,
                    ipRenewMessage = "正在请求系统重新连接 Wi-Fi 以重新获取 IP...",
                    ipRenewAtMs = nowMs,
                    ipRenewNeedsManualAction = false,
                )
            }
            logStore.info("开始更换公网 IP：请求系统断开并重连 Wi-Fi（旧 IP=${oldIp.ifBlank { "-" }}）")

            val accepted = withContext(Dispatchers.IO) { wifiMonitor.requestWifiReconnect() }
            if (!accepted) {
                val msg = "系统不允许应用直接重连 Wi-Fi：请手动关闭再打开 Wi-Fi（或用通知栏 Wi-Fi 开关）重新获取 IP"
                logStore.warn(msg)
                updateSnapshot {
                    it.copy(
                        ipRenewRunning = false,
                        ipRenewMessage = msg,
                        ipRenewNeedsManualAction = true,
                    )
                }
                return@launch
            }

            // Wait up to 15s for the Wi-Fi to drop and come back with a (possibly new) IPv4.
            val deadline = System.currentTimeMillis() + 15_000L
            var newIp = ""
            while (System.currentTimeMillis() < deadline) {
                kotlinx.coroutines.delay(500L)
                val cur = wifiMonitor.snapshot.value
                if (cur.wifiConnected && !cur.ipv4Address.isNullOrBlank()) {
                    newIp = cur.ipv4Address
                    break
                }
            }
            if (newIp.isEmpty()) {
                val msg = "已请求 Wi-Fi 重连，但 15s 内未重新获得 IPv4，请稍后重试"
                logStore.warn(msg)
                updateSnapshot {
                    it.copy(ipRenewRunning = false, ipRenewMessage = msg)
                }
                return@launch
            }
            val outcome = IpRenew.classify(oldIp, newIp)
            val msg = outcome.message()
            if (outcome.isChanged) {
                logStore.info(msg)
            } else {
                logStore.warn(msg)
            }
            updateSnapshot {
                it.copy(ipRenewRunning = false, ipRenewMessage = msg)
            }
            wakeLoop()
        }
    }

    fun probeNow() {
        scope.launch {
            val wifi = wifiMonitor.snapshot.value
            val net = wifi.wifiNetwork
            if (net == null) {
                logStore.warn("诊断探测跳过：当前未连接 Wi-Fi")
                updateSnapshot {
                    it.copy(
                        diagnosticProbe = DiagnosticProbeResult(
                            running = false,
                            timestampMs = System.currentTimeMillis(),
                            captiveStatusLabel = "未连接 Wi-Fi",
                            summary = "请先连接校园 Wi-Fi 后再执行体检",
                        ),
                    )
                }
                return@launch
            }
            updateSnapshot {
                it.copy(
                    diagnosticProbe = it.diagnosticProbe.copy(
                        running = true,
                        summary = "正在仅通过 Wi-Fi 测量 DNS、网关与公网 204 延迟...",
                    ),
                )
            }
            opMutex.withLock {
                val client = ensureHttpClient(net, wifi.ipv4Address)
                val conn = ConnectivityClient(state, client, activeConfig.captiveUrl)

                // 1. DNS lookup latency via bound Wi-Fi network
                val dnsMs = runCatching {
                    val host = activeConfig.captiveUrl.toHttpUrlOrNull()?.host ?: "connect.rom.miui.com"
                    val t0 = System.currentTimeMillis()
                    net.getAllByName(host)
                    (System.currentTimeMillis() - t0).coerceAtLeast(1L)
                }.getOrNull()

                // 2. Gateway / Portal TCP RTT via bound Wi-Fi network
                val gwHost = state.acIp.ifBlank { wifi.phy.gatewayIp }.ifBlank {
                    activeConfig.portalUrl.toHttpUrlOrNull()?.host.orEmpty()
                }
                val gwPort = if (gwHost == activeConfig.portalUrl.toHttpUrlOrNull()?.host) {
                    activeConfig.portalUrl.toHttpUrlOrNull()?.port ?: 80
                } else {
                    80
                }
                val gwMs = if (gwHost.isNotBlank()) {
                    runCatching {
                        val t0 = System.currentTimeMillis()
                        net.socketFactory.createSocket().use { sock ->
                            sock.connect(java.net.InetSocketAddress(gwHost, gwPort), 2_000)
                        }
                        (System.currentTimeMillis() - t0).coerceAtLeast(1L)
                    }.getOrNull()
                } else {
                    null
                }

                // 3. 3x 204 connectivity probe for average RTT & jitter
                val rtts = mutableListOf<Long>()
                var lastStatus = ConnectivityStatus.REQUEST_ERROR
                repeat(3) {
                    val t0 = System.currentTimeMillis()
                    val status = runCatching { conn.detectConnectivity() }
                        .onFailure { logStore.debug("诊断 204 探测异常: ${it.message}") }
                        .getOrDefault(ConnectivityStatus.REQUEST_ERROR)
                    val dt = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
                    lastStatus = status
                    if (status != ConnectivityStatus.REQUEST_ERROR) {
                        rtts.add(dt)
                    }
                }

                val avgRtt = if (rtts.isNotEmpty()) rtts.average().toLong() else null
                val jitter = if (rtts.size >= 2) (rtts.max() - rtts.min()) else null
                val statusLabel = when (lastStatus) {
                    ConnectivityStatus.SUCCESS -> "公网直连正常"
                    ConnectivityStatus.REQUIRE_AUTHORIZATION -> "待天翼 CCTP 认证"
                    ConnectivityStatus.REQUIRE_PORTAL_LOGIN -> "待 H3C 网页认证"
                    ConnectivityStatus.REQUEST_ERROR -> "探测超时/受限"
                }
                val summaryText = buildString {
                    append(statusLabel)
                    if (avgRtt != null) append(" · 公网 ${avgRtt}ms")
                    if (jitter != null) append(" (抖动 ${jitter}ms)")
                    if (dnsMs != null) append(" · DNS ${dnsMs}ms")
                    if (gwMs != null) append(" · 网关 ${gwMs}ms")
                }

                logStore.info(
                    "Wi-Fi 网络体检完成: $summaryText (wifiIP=${wifi.ipv4Address ?: "-"}, ${wifi.phy.bandLabel.ifEmpty { "Wi-Fi" }} ${wifi.phy.linkSpeedMbps}Mbps)",
                )
                updateSnapshot {
                    it.copy(
                        session = buildSessionMetadata(),
                        diagnosticProbe = DiagnosticProbeResult(
                            running = false,
                            timestampMs = System.currentTimeMillis(),
                            dnsLatencyMs = dnsMs,
                            gatewayLatencyMs = gwMs,
                            publicRttAvgMs = avgRtt,
                            publicRttJitterMs = jitter,
                            captiveStatusLabel = statusLabel,
                            summary = summaryText,
                        ),
                    )
                }
            }
        }
    }

    fun dumpByodBundleNow() {
        val ctx = appContext
        if (ctx == null) {
            logStore.warn("抓取 BYOD 包失败：缺少系统上下文")
            return
        }
        scope.launch {
            val wifi = wifiMonitor.snapshot.value
            val net = wifi.wifiNetwork
            if (net == null) {
                logStore.warn("抓取 BYOD 包跳过：当前未连接 Wi-Fi")
                return@launch
            }
            opMutex.withLock {
                val client = ensureHttpClient(net, wifi.ipv4Address)
                logStore.info("开始抓取 BYOD 全套网页与脚本并打包到 Download...")
                runCatching {
                    ByodBundleDumper.captureAndSaveToDownloads(
                        context = ctx,
                        http = client,
                        logStore = logStore,
                        captiveUrl = activeConfig.captiveUrl,
                        portalUrl = activeConfig.portalUrl,
                        cachedByodUrl = state.lastCaptiveRedirectUrl,
                    )
                }.onSuccess { saved ->
                    byodBundleCaptured = true
                    logStore.info("已导出 BYOD 现场包至 $saved")
                }.onFailure { err ->
                    logStore.error("导出 BYOD 现场包失败: ${err.message}")
                }
            }
        }
    }

    fun sendKeepNow() {
        scope.launch {
            opMutex.withLock {
                if (!session.isInitialized || keepUrl.isEmpty()) {
                    logStore.warn("手动 KEEP 跳过：当前没有活跃认证会话")
                    return@launch
                }
                val t0 = System.currentTimeMillis()
                runCatching {
                    sendHeartbeat()
                    val now = System.currentTimeMillis()
                    val latency = (now - t0).coerceAtLeast(0L)
                    lastKeepAtMs = now
                    keepSuccessCount++
                    recordHeartbeat(
                        seq = keepSuccessCount,
                        timestampMs = now,
                        success = true,
                        latencyMs = latency,
                        nextIntervalSec = keepRetrySec,
                        trigger = "手动",
                        detail = state.userIp.ifBlank { "Wi-Fi" },
                    )
                    persistActiveSession()
                    logStore.info("手动 KEEP 成功 (${latency}ms)，下次间隔=${keepRetrySec}s")
                }.onFailure { err ->
                    val now = System.currentTimeMillis()
                    val latency = (now - t0).coerceAtLeast(0L)
                    recordHeartbeat(
                        seq = keepSuccessCount,
                        timestampMs = now,
                        success = false,
                        latencyMs = latency,
                        nextIntervalSec = 0,
                        trigger = "手动",
                        detail = err.message.orEmpty().take(60),
                    )
                    logStore.error("手动 KEEP 失败: ${err.message}")
                    state.logged = false
                    sessionPersistence?.clearActiveSession(keepHistory = true)
                }
                updateSnapshot {
                    it.copy(
                        keepIntervalSec = keepRetrySec,
                        nextKeepRemainingSec = if (state.logged) keepRetrySec else 0,
                        keepSuccessCount = keepSuccessCount,
                        lastKeepAtMs = lastKeepAtMs,
                        heartbeatHistory = currentHeartbeatHistory(),
                    )
                }
            }
        }
    }

    fun forceTermNow() {
        scope.launch {
            opMutex.withLock {
                if (!session.isInitialized || termUrl.isEmpty()) {
                    logStore.warn("手动 TERM 跳过：当前无 TERM 地址")
                    return@launch
                }
                withTimeoutOrNull(ProtocolConstants.SHUTDOWN_TERM_TIMEOUT_MS) {
                    runCatching {
                        sendTerm()
                        logStore.info("手动 TERM 下线请求已发送")
                    }.onFailure {
                        logStore.warn("手动 TERM 异常: ${it.message}")
                    }
                }
                resetAuthorizationSession()
                sessionPersistence?.clearActiveSession(keepHistory = true)
                state.logged = false
                externalOnlineCheckedForNetwork = null
                standalonePortalProbed = false
                clearPortalLatch()
                linkUnreachableCount = 0
                updateSnapshot {
                    it.copy(
                        phase = DialerPhase.PROBING,
                        detailMessage = "已手动下线",
                        keepIntervalSec = 0,
                        nextKeepRemainingSec = 0,
                        session = buildSessionMetadata(),
                    )
                }
            }
            wakeLoop()
        }
    }

    private fun handleWifiUpdate(wifi: WifiLinkSnapshot) {
        val prevIp = state.userIp
        val ipChanged = activeConfig.reauthOnIpChange &&
            state.logged &&
            prevIp.isNotEmpty() &&
            !wifi.ipv4Address.isNullOrEmpty() &&
            wifi.ipv4Address != prevIp

        if (wifi.wifiConnected && !wifi.macAddress.isNullOrBlank()) {
            syncPreferredMac(wifi.macAddress, activeConfig.portalMac)
        }
        if (!wifi.wifiConnected || wifi.wifiNetwork == null) {
            if (state.logged || boundNetwork != null) {
                logStore.info("Wi-Fi 已断开，暂停认证并解除进程 Wi-Fi 绑定（移动网络不会触发认证）")
            }
            state.logged = false
            retryCount = 0
            forceKickVerify = false
            externalOnlineCheckedForNetwork = null
            standalonePortalProbed = false
            portalAttempted = false
            clearPortalLatch()
            byodBundleCaptured = false
            linkUnreachableCount = 0
            heartbeatWakeScheduler?.invoke(0L)
            releaseHttpClient()
            wifiMonitor.bindProcessToWifi(null)
        } else if (ipChanged) {
            logStore.warn("检测到 Wi-Fi IPv4 变更 ($prevIp -> ${wifi.ipv4Address})，重置登录态以重新认证")
            state.logged = false
            externalOnlineCheckedForNetwork = null
            standalonePortalProbed = false
            linkUnreachableCount = 0
            releaseHttpClient()
        } else if (boundIpv4 != null && boundIpv4 != wifi.ipv4Address) {
            // DHCP renewed while not logged: drop any client still bound to the
            // previous source IPv4 so probes never run on a stale address.
            linkUnreachableCount = 0
            releaseHttpClient()
        } else if (boundNetwork != null && boundNetwork != wifi.wifiNetwork) {
            logStore.info("检测到 Wi-Fi 网络实例切换，重新绑定底层通道")
            state.logged = false
            externalOnlineCheckedForNetwork = null
            standalonePortalProbed = false
            portalAttempted = false
            clearPortalLatch()
            byodBundleCaptured = false
            linkUnreachableCount = 0
            releaseHttpClient()
        } else if (state.logged && (wifi.captivePortal || (lastWifiValidated && !wifi.validated))) {
            logStore.warn("检测到 Wi-Fi 连通性失效（可能被其他设备踢下线），立即核验会话并准备重连")
            forceKickVerify = true
        }
        lastWifiValidated = wifi.wifiConnected && wifi.validated

        updateSnapshot {
            val disconnectedNow = !wifi.wifiConnected || wifi.wifiNetwork == null
            val awaitingIpv4Now = !disconnectedNow && wifi.ipv4Address.isNullOrBlank() && !state.logged
            val nextPhase = when {
                !it.running -> it.phase
                disconnectedNow -> DialerPhase.WAITING_WIFI
                awaitingIpv4Now -> DialerPhase.WAITING_WIFI
                else -> it.phase
            }
            val nextDetail = when {
                !it.running -> when {
                    wifi.wifiConnected && wifi.cellularConnected -> "双网共存（Wi-Fi + 蜂窝），启动后认证仅走 Wi-Fi"
                    wifi.wifiConnected -> "已连接 Wi-Fi，点击下方按钮即可自动认证"
                    wifi.cellularConnected -> "当前仅连接移动网络，接入校园 Wi-Fi 后自动认证"
                    else -> "未连接 Wi-Fi，接入校园网后可自动认证"
                }
                disconnectedNow -> if (wifi.cellularConnected) {
                    "当前仅连接移动网络，已自动深度待机"
                } else {
                    "未连接 Wi-Fi，已自动深度待机等待接入"
                }
                awaitingIpv4Now -> "正在等待 Wi-Fi 分配 IPv4 地址"
                else -> it.detailMessage
            }
            it.copy(
                phase = nextPhase,
                wifiConnected = wifi.wifiConnected,
                cellularConnected = wifi.cellularConnected,
                wifiSsid = wifi.ssid,
                wifiIpv4 = wifi.ipv4Address,
                wifiMac = wifi.macAddress,
                wifiValidated = wifi.validated,
                wifiPhy = wifi.phy,
                nextKeepRemainingSec = if (disconnectedNow || awaitingIpv4Now) 0 else it.nextKeepRemainingSec,
                retryCount = if (disconnectedNow) 0 else it.retryCount,
                detailMessage = nextDetail,
            )
        }
        wakeLoop()
    }

    private suspend fun awaitWakeOrTimeout(timeoutMs: Long) {
        if (timeoutMs <= 0L) return
        if (timeoutMs == Long.MAX_VALUE) {
            wakeSignal.receive()
        } else {
            withTimeoutOrNull(timeoutMs) { wakeSignal.receive() }
        }
    }

    private inline fun <T> withTransientWakeLock(tag: String, timeoutMs: Long = 10_000L, block: () -> T): T {
        val pm = appContext?.getSystemService(PowerManager::class.java)
        val wl = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ESurfingDialer:$tag")?.apply {
            setReferenceCounted(false)
            runCatching { acquire(timeoutMs) }
        }
        return try {
            block()
        } finally {
            wl?.let { lock -> runCatching { if (lock.isHeld) lock.release() } }
        }
    }

    private suspend fun runLoop() {
        while (scope.isActive && loopJob?.isActive == true) {
            val wifi = wifiMonitor.snapshot.value
            val wifiNet = wifi.wifiNetwork

            // 1. Strictly Wi-Fi only: never touch cellular network.
            // Pure event-driven suspension: zero CPU wakeups while Wi-Fi is disconnected.
            if (!wifi.wifiConnected || wifiNet == null) {
                retryCount = 0
                heartbeatWakeScheduler?.invoke(0L)
                wifiMonitor.bindProcessToWifi(null)
                updateSnapshot {
                    it.copy(
                        phase = DialerPhase.WAITING_WIFI,
                        detailMessage = if (wifi.cellularConnected) {
                            "当前仅连接移动网络，已自动深度待机"
                        } else {
                            "未连接 Wi-Fi，已自动深度待机等待接入"
                        },
                        nextKeepRemainingSec = 0,
                        retryCount = 0,
                    )
                }
                awaitWakeOrTimeout(Long.MAX_VALUE)
                continue
            }

            if (wifi.ipv4Address.isNullOrBlank() && !state.logged) {
                retryCount = 0
                heartbeatWakeScheduler?.invoke(0L)
                updateSnapshot {
                    it.copy(
                        phase = DialerPhase.WAITING_WIFI,
                        detailMessage = "正在等待 Wi-Fi 分配 IPv4 地址",
                        nextKeepRemainingSec = 0,
                        retryCount = 0,
                    )
                }
                awaitWakeOrTimeout(Long.MAX_VALUE)
                continue
            }

            // 2. Optional SSID whitelist filter (pure event-driven wait until Wi-Fi or whitelist changes).
            val cfg = activeConfig
            if (cfg.ssidFilterEnabled && cfg.allowedSsids.isNotEmpty()) {
                val currentSsid = wifi.ssid
                if (currentSsid != null && currentSsid !in cfg.allowedSsids) {
                    heartbeatWakeScheduler?.invoke(0L)
                    updateSnapshot {
                        it.copy(
                            phase = DialerPhase.SSID_SKIPPED,
                            detailMessage = "当前 Wi-Fi ($currentSsid) 不在白名单中",
                        )
                    }
                    awaitWakeOrTimeout(Long.MAX_VALUE)
                    continue
                }
            }

            // 3. KEEP is the authoritative liveness signal once logged in, PLUS active kick-off detection
            // so if another device kicks this phone offline during a long KEEP interval (e.g. 480s),
            // we detect it immediately (on OS captive/unvalidated signal) or within 25s (fg) / 90s (bg).
            val kickIntervalMs = if (uiVisible) 25_000L else 90_000L
            val keepSleepMs = opMutex.withLock {
                if (state.logged && session.isInitialized) {
                    val client = ensureHttpClient(wifiNet, wifi.ipv4Address)
                    val now = System.currentTimeMillis()
                    val needKickProbe = forceKickVerify ||
                        (keepRetrySec > 45 && (now - lastKickProbeAtMs) >= kickIntervalMs)
                    if (needKickProbe) {
                        val wasOsTriggered = forceKickVerify
                        forceKickVerify = false
                        lastKickProbeAtMs = now
                        val kicked = checkKickedOffline(client, cfg, wasOsTriggered)
                        if (kicked) {
                            0L
                        } else {
                            maybeHeartbeat()
                        }
                    } else {
                        maybeHeartbeat()
                    }
                } else {
                    -1L
                }
            }
            if (keepSleepMs >= 0L) {
                if (keepSleepMs == 0L) {
                    continue
                }
                if (uiVisible) {
                    awaitWakeOrTimeout(min(keepSleepMs, 1_000L))
                } else {
                    val nextKickInMs = if (keepRetrySec > 45) {
                        (kickIntervalMs - (System.currentTimeMillis() - lastKickProbeAtMs)).coerceAtLeast(5_000L)
                    } else {
                        keepSleepMs
                    }
                    val sleepMs = min(keepSleepMs, nextKickInMs)
                    heartbeatWakeScheduler?.invoke(sleepMs)
                    awaitWakeOrTimeout(sleepMs)
                }
                continue
            }

            // 4. If Wi-Fi was verified online without a local CCTP session, adaptively re-check
            // (every 20s when UI is visible, every 60s in a single sleep when backgrounded).
            if (externalOnlineCheckedForNetwork == wifiNet && !session.isInitialized) {
                val intervalMs = if (uiVisible) 20_000L else 60_000L
                val sinceCheckMs = System.currentTimeMillis() - lastExternalRecheckMs
                if (sinceCheckMs < intervalMs) {
                    val remainingMs = (intervalMs - sinceCheckMs).coerceAtLeast(1_000L)
                    if (uiVisible) {
                        val nextRecheckSec = (remainingMs / 1000L).coerceAtLeast(1L)
                        val msg = LinkHealth.externalOnlineMessage(portalLogged, nextRecheckSec.toInt())
                        updateSnapshot {
                            it.copy(
                                phase = DialerPhase.EXTERNAL_WIFI_ONLINE,
                                detailMessage = msg,
                            )
                        }
                        awaitWakeOrTimeout(min(remainingMs, 2_000L))
                    } else {
                        val msg = LinkHealth.externalOnlineMessage(portalLogged, null) + "（后台低功耗巡检中）"
                        updateSnapshot {
                            it.copy(
                                phase = DialerPhase.EXTERNAL_WIFI_ONLINE,
                                detailMessage = msg,
                            )
                        }
                        awaitWakeOrTimeout(remainingMs)
                    }
                    continue
                }
                lastExternalRecheckMs = System.currentTimeMillis()
                externalOnlineCheckedForNetwork = null
            }

            // 4b. Safety latch: a successful standalone-portal login followed by
            // neither CCTP progress nor direct internet must not loop forever.
            if (portalLogged && !session.isInitialized) {
                val loggedAt = portalLoggedAtMs
                if (loggedAt > 0L && System.currentTimeMillis() - loggedAt >= LinkHealth.PORTAL_LOGGED_RETRY_MS) {
                    logStore.warn("网页 Portal 登录已超过 ${LinkHealth.PORTAL_LOGGED_RETRY_MS / 1000}s 仍未进入 CCTP 认证或直连公网，重置 Portal 登录状态并重试")
                    opMutex.withLock {
                        clearPortalLatch()
                        standalonePortalProbed = false
                    }
                }
            }

            // 5. Optional standalone H3C portal probe (e.g. Wuyi University 172.17.18.2:9092/portal/).
            if (!standalonePortalProbed && cfg.portalAutoLogin && cfg.portalUrl.isNotBlank()) {
                standalonePortalProbed = true
                val portalRequired = opMutex.withLock {
                    val client = ensureHttpClient(wifiNet, wifi.ipv4Address)
                    val conn = ConnectivityClient(state, client, cfg.captiveUrl)
                    runCatching { conn.detectStandalonePortal(cfg.portalUrl) }
                        .onFailure { logStore.debug("独立 Portal 预探测跳过: ${it.message}") }
                        .getOrDefault(false)
                }
                if (portalRequired) {
                    opMutex.withLock { handleStandalonePortal(wifiNet, wifi.ipv4Address, cfg) }
                    awaitWakeOrTimeout(1_000L)
                    continue
                }
            }

            // 6. Captive 204 probe strictly over Wi-Fi (process-bound + socket-bound + local-IPv4-bound).
            updateSnapshot {
                it.copy(
                    phase = DialerPhase.PROBING,
                    detailMessage = if (wifi.cellularConnected) {
                        "双网隔离 · 正在仅通过 Wi-Fi (${wifi.ipv4Address ?: "wlan0"}) 探测校园网"
                    } else {
                        "正在通过 Wi-Fi 探测校园网"
                    },
                )
            }

            var probeError: String? = null
            val probeStatus = opMutex.withLock {
                val client = ensureHttpClient(wifiNet, wifi.ipv4Address)
                val conn = ConnectivityClient(state, client, cfg.captiveUrl)
                val primary = runCatching { conn.detectConnectivity() }
                    .onFailure {
                        logStore.error("Wi-Fi 连通性探测失败: ${it.message}")
                        probeError = it.message
                    }
                    .getOrDefault(ConnectivityStatus.REQUEST_ERROR)

                // If primary 204 failed or returned SUCCESS while Android still marks Wi-Fi unvalidated/captive,
                // probe alternative non-MIUI captive endpoints (never trusting HTTP 200 as online).
                if (primary == ConnectivityStatus.REQUEST_ERROR ||
                    (primary == ConnectivityStatus.SUCCESS && (!wifi.validated || wifi.captivePortal))
                ) {
                    if (primary == ConnectivityStatus.SUCCESS) {
                        logStore.info("主 204 返回直连但系统标记 Wi-Fi 未验证/需认证，使用多路备用地址核验")
                    }
                    val secondaryTargets = listOf(
                        "http://connectivitycheck.platform.hicloud.com/generate_204",
                        "http://189.cn",
                    )
                    var resolvedStatus = if (primary == ConnectivityStatus.SUCCESS && (!wifi.validated || wifi.captivePortal)) {
                        ConnectivityStatus.REQUEST_ERROR
                    } else {
                        primary
                    }
                    for (altUrl in secondaryTargets) {
                        val alt = runCatching { conn.probePortalDiscovery(altUrl) }
                            .onFailure { logStore.debug("备用探测 $altUrl: ${it.message}") }
                            .getOrNull()
                        if (alt == ConnectivityStatus.REQUIRE_AUTHORIZATION ||
                            alt == ConnectivityStatus.REQUIRE_PORTAL_LOGIN
                        ) {
                            resolvedStatus = alt
                            break
                        }
                        if (alt == ConnectivityStatus.SUCCESS && ConnectivityClient.is204ProbeUrl(altUrl) && wifi.validated && !wifi.captivePortal) {
                            resolvedStatus = ConnectivityStatus.SUCCESS
                            break
                        }
                    }
                    resolvedStatus
                } else {
                    primary
                }
            }

            when (probeStatus) {
                ConnectivityStatus.SUCCESS -> {
                    opMutex.withLock {
                        linkUnreachableCount = 0
                        if (portalLogged && portalLoggedAtMs > 0L) {
                            // Direct internet proves the post-portal upstream is open
                            // right now; keep the latch alive without re-logging in.
                            portalLoggedAtMs = System.currentTimeMillis()
                        }
                        if (!session.isInitialized) {
                            externalOnlineCheckedForNetwork = wifiNet
                            lastExternalRecheckMs = System.currentTimeMillis()
                            logStore.info("Wi-Fi (${wifi.ipv4Address ?: "wlan0"}) 204 探测已连通公网，每 20 秒持续巡检")
                            val msg = LinkHealth.externalOnlineMessage(portalLogged, null)
                            updateSnapshot {
                                it.copy(
                                    phase = DialerPhase.EXTERNAL_WIFI_ONLINE,
                                    detailMessage = msg,
                                )
                            }
                        } else if (shouldReauthorize()) {
                            beginAuthorization(wifiNet, wifi.ipv4Address, cfg)
                        }
                    }
                    awaitWakeOrTimeout(1_000L)
                }

                ConnectivityStatus.REQUIRE_AUTHORIZATION -> {
                    externalOnlineCheckedForNetwork = null
                    linkUnreachableCount = 0
                    if (!cfg.hasCredentials) {
                        updateSnapshot {
                            it.copy(
                                phase = DialerPhase.ERROR_BACKOFF,
                                detailMessage = "检测到天翼校园网，请先在账号页填写账号和密码",
                            )
                        }
                        awaitWakeOrTimeout(3_000L)
                        continue
                    }
                    opMutex.withLock {
                        beginAuthorization(wifiNet, wifi.ipv4Address, cfg)
                    }
                    val latestWifi = wifiMonitor.snapshot.value
                    if (!latestWifi.wifiConnected || latestWifi.wifiNetwork == null || latestWifi.ipv4Address.isNullOrBlank()) {
                        retryCount = 0
                        continue
                    }
                    val backoffMs = authRetryDelayMs(retryCount)
                    if (!state.logged) {
                        updateSnapshot {
                            it.copy(
                                phase = DialerPhase.ERROR_BACKOFF,
                                detailMessage = "认证未完成，${backoffMs / 1000} 秒后自动重试（第 $retryCount 次）",
                                retryCount = retryCount,
                            )
                        }
                    }
                    awaitWakeOrTimeout(backoffMs)
                }

                ConnectivityStatus.REQUIRE_PORTAL_LOGIN -> {
                    externalOnlineCheckedForNetwork = null
                    linkUnreachableCount = 0
                    opMutex.withLock {
                        state.logged = false
                        clearPortalLatch()
                        handleStandalonePortal(wifiNet, wifi.ipv4Address, cfg)
                    }
                    awaitWakeOrTimeout(if (cfg.portalAutoLogin) 2_000L else 10_000L)
                }

                ConnectivityStatus.REQUEST_ERROR -> {
                    // Link-level unreachability (stale DHCP lease / gateway gone) is not
                    // an authentication problem: report it and back off instead of
                    // retrying the portal every few seconds.
                    if (LinkHealth.isLinkUnreachableError(probeError)) {
                        val count = ++linkUnreachableCount
                        val backoffMs = LinkHealth.linkUnreachableBackoffMs(count)
                        val msg = LinkHealth.linkUnreachableMessage(wifi.ipv4Address)
                        updateSnapshot {
                            it.copy(
                                phase = DialerPhase.LINK_UNREACHABLE,
                                detailMessage = "$msg（${backoffMs / 1000}s 后重试）",
                            )
                        }
                        awaitWakeOrTimeout(backoffMs)
                        continue
                    }
                    linkUnreachableCount = 0
                    if (cfg.portalAutoLogin && cfg.portalUrl.isNotBlank() && !portalLogged) {
                        logStore.info("204 探测遇到校园网跳转，尝试直接通过网页 Portal (${cfg.portalUrl}) 登录")
                        opMutex.withLock {
                            handleStandalonePortal(wifiNet, wifi.ipv4Address, cfg)
                        }
                        awaitWakeOrTimeout(3_000L)
                    } else {
                        val latestWifi = wifiMonitor.snapshot.value
                        if (!latestWifi.wifiConnected || latestWifi.wifiNetwork == null || latestWifi.ipv4Address.isNullOrBlank()) {
                            retryCount = 0
                            continue
                        }
                        val msg = if (portalLogged) {
                            "网页 Portal 已登录但上游尚未放行，稍后重试"
                        } else {
                            "校园网探测暂未返回认证配置，5 秒后自动重试"
                        }
                        updateSnapshot {
                            it.copy(
                                phase = DialerPhase.ERROR_BACKOFF,
                                detailMessage = msg,
                            )
                        }
                        awaitWakeOrTimeout(5_000L)
                    }
                }
            }
        }
    }

    private fun shouldReauthorize(): Boolean =
        session.isInitialized && !state.logged && (keepUrl.isNotEmpty() || termUrl.isNotEmpty())

    private suspend fun beginAuthorization(wifiNet: Network, wifiIpv4: String?, cfg: DialerConfig) {
        updateSnapshot {
            it.copy(
                phase = DialerPhase.AUTHENTICATING,
                detailMessage = "正在初始化会话并认证",
            )
        }

        // 2026-09-19 Fix #1: best-effort TERM old session before resetting and rotating Client-ID.
        if (state.logged || keepUrl.isNotEmpty() || termUrl.isNotEmpty()) {
            if (session.isInitialized && termUrl.isNotEmpty()) {
                withContext(NonCancellable) {
                    withTimeoutOrNull(ProtocolConstants.SHUTDOWN_TERM_TIMEOUT_MS) {
                        runCatching { sendTerm() }
                            .onFailure { logStore.warn("重认证前 TERM 失败: ${it.message}") }
                    }
                }
            }
        }
        resetAuthorizationSession()
        state.logged = false
        state.rotateClientId()
        clearPortalLatch()
        logStore.info("已轮换新 Client-ID，开始 CCTP 完整认证")

        authorize(wifiNet, wifiIpv4, cfg)
    }

    private suspend fun authorize(wifiNet: Network, wifiIpv4: String?, cfg: DialerConfig) {
        syncPreferredMac(wifiMonitor.snapshot.value.macAddress, cfg.portalMac)
        val client = ensureHttpClient(wifiNet, wifiIpv4)

        // Step 1: SMS verification check if no preset code.
        var smsCode = cfg.smsCode.trim()
        if (smsCode.isEmpty()) {
            val smsClient = SmsClient(state, client)
            if (smsClient.checkVerifyCodeStatus(cfg.user) && smsClient.getVerifyCode(cfg.user)) {
                logStore.info("本次登录需要短信验证码，已请求下发，等待用户输入")
                val deferred = CompletableDeferred<String>()
                pendingSmsDeferred = deferred
                updateSnapshot {
                    it.copy(
                        phase = DialerPhase.WAITING_SMS,
                        detailMessage = "请输入手机收到的短信验证码",
                        pendingSmsVerification = true,
                    )
                }
                smsCode = withTimeoutOrNull(180_000L) { deferred.await() }.orEmpty()
                pendingSmsDeferred = null
                updateSnapshot { it.copy(pendingSmsVerification = false) }
                if (smsCode.isEmpty()) {
                    logStore.warn("短信验证码输入超时或取消")
                    retryCount++
                    return
                }
            }
        }

        // Step 2: Session init (fixed ZSM or dynamic ZSM v2 + legacy UA fallback).
        try {
            initSession(client, cfg)
        } catch (e: Exception) {
            logStore.error("会话初始化失败: ${e.message}")
            retryCount++
            return
        }

        logStore.info(
            "会话协商成功: algo=${session.algorithmName} (${if (session.isDynamic) "动态ZSM v2" else "固定ZSM"}), userIP=${state.userIp}, acIP=${state.acIp}",
        )

        // Step 3: Get Ticket.
        val ticket = try {
            getTicket(client)
        } catch (e: Exception) {
            logStore.error("获取 Ticket 失败: ${e.message}")
            retryCount++
            return
        }
        if (ticket.isBlank()) {
            logStore.error("获取 Ticket 失败：响应中缺少 <ticket>")
            retryCount++
            return
        }
        state.ticket = ticket

        // Step 4: Login with strict keep-url validation (2026-09-19 Fix #2).
        try {
            login(client, cfg.user, cfg.password, smsCode)
        } catch (e: Exception) {
            logStore.error("登录失败: ${e.message}")
            retryCount++
            return
        }

        retryCount = 0
        lastKeepAtMs = System.currentTimeMillis()
        lastKickProbeAtMs = lastKeepAtMs
        forceKickVerify = false
        connectedSinceMs = lastKeepAtMs
        state.logged = true
        nextKeepTrigger = "自动"
        persistActiveSession()

        // Nudge Android NetworkMonitor to re-validate Wi-Fi immediately so other apps switch from cellular.
        wifiMonitor.reportWifiConnectivity(wifiNet)

        logStore.info("认证成功！keep-retry=${keepRetrySec}s，已持久化会话并通知系统刷新 Wi-Fi 连通性")
        updateSnapshot {
            it.copy(
                phase = DialerPhase.ONLINE,
                detailMessage = "已认证 · 按 ${keepRetrySec}s 周期保活",
                keepIntervalSec = keepRetrySec,
                nextKeepRemainingSec = keepRetrySec,
                lastKeepAtMs = lastKeepAtMs,
                connectedSinceMs = connectedSinceMs,
                retryCount = 0,
                session = buildSessionMetadata(),
                heartbeatHistory = currentHeartbeatHistory(),
            )
        }
    }

    private fun initSession(client: DialerHttpClient, cfg: DialerConfig) {
        val payload = state.algoId
        try {
            val resp = client.postCctp(state.ticketUrl, payload)
            try {
                session.initialize(resp.body)
                return
            } catch (primaryErr: Exception) {
                if (cfg.legacyUserAgent.isBlank() || cfg.legacyUserAgent == state.userAgent) {
                    throw primaryErr
                }
                val currentUa = state.userAgent
                logStore.warn("当前 UA ($currentUa) 解析 ZSM 失败，尝试回退旧版 UA (${cfg.legacyUserAgent})")
                state.userAgent = cfg.legacyUserAgent
                try {
                    val legacyResp = client.postCctp(state.ticketUrl, payload)
                    session.initialize(legacyResp.body)
                    logStore.info("已通过回退 UA (${cfg.legacyUserAgent}) 完成会话初始化")
                } catch (dyn: DynamicZsmModuleException) {
                    try {
                        session.initializeDynamicModule(dyn.response.body)
                        logStore.info("已通过回退 UA 完成动态 ZSM v2 初始化")
                    } catch (e: Exception) {
                        state.userAgent = currentUa
                        throw e
                    }
                } catch (e: Exception) {
                    state.userAgent = currentUa
                    throw e
                }
            }
        } catch (dyn: DynamicZsmModuleException) {
            session.initializeDynamicModule(dyn.response.body)
        }
    }

    private fun getTicket(client: DialerHttpClient): String {
        val xml = XmlPayloadHelper.buildTicketPayload(state)
        val enc = session.encrypt(xml)
        val resp = client.postCctp(state.ticketUrl, enc)
        val dec = session.decrypt(String(resp.body, Charsets.UTF_8))
        return XmlPayloadHelper.extractTag(dec, "ticket")
    }

    private fun login(client: DialerHttpClient, user: String, password: String, smsCode: String) {
        val xml = XmlPayloadHelper.buildLoginPayload(state, user, password, smsCode)
        val enc = session.encrypt(xml)
        val resp = client.postCctp(state.authUrl, enc)
        val dec = session.decrypt(String(resp.body, Charsets.UTF_8))

        val parsedKeep = XmlPayloadHelper.extractTag(dec, "keep-url")
        val parsedTerm = XmlPayloadHelper.extractTag(dec, "term-url")
        val parsedRetry = XmlPayloadHelper.extractTag(dec, "keep-retry")

        if (parsedKeep.isEmpty()) {
            keepUrl = ""
            termUrl = ""
            keepRetrySec = 0
            throw IllegalStateException(XmlPayloadHelper.summarizeLoginFailure(dec))
        }

        keepUrl = parsedKeep
        termUrl = parsedTerm
        keepRetrySec = parsedRetry.trim().toIntOrNull()?.coerceAtLeast(1) ?: 60
    }

    private fun checkKickedOffline(
        client: DialerHttpClient,
        cfg: DialerConfig,
        osTriggered: Boolean,
    ): Boolean {
        val status = withTransientWakeLock("KickCheck", timeoutMs = 6_000L) {
            val conn = ConnectivityClient(state, client, cfg.captiveUrl)
            runCatching { conn.detectConnectivity() }.getOrDefault(ConnectivityStatus.REQUEST_ERROR)
        }
        return when (status) {
            ConnectivityStatus.REQUIRE_AUTHORIZATION,
            ConnectivityStatus.REQUIRE_PORTAL_LOGIN -> {
                logStore.warn("检测到当前设备已被其他设备踢下线（网关要求重新认证），立即自动重连")
                state.logged = false
                clearPortalLatch()
                portalAttempted = false
                standalonePortalProbed = false
                externalOnlineCheckedForNetwork = null
                linkUnreachableCount = 0
                heartbeatWakeScheduler?.invoke(0L)
                sessionPersistence?.clearActiveSession(keepHistory = true)
                updateSnapshot {
                    it.copy(
                        phase = DialerPhase.PROBING,
                        detailMessage = "检测到被踢下线，正在自动重新认证",
                        nextKeepRemainingSec = 0,
                    )
                }
                true
            }

            ConnectivityStatus.REQUEST_ERROR -> {
                if (osTriggered) {
                    logStore.info("系统报告 Wi-Fi 连通性异常，立即提前发送 KEEP 心跳核验在线状态")
                    lastKeepAtMs = 0L
                    nextKeepTrigger = "掉线核验"
                }
                false
            }

            ConnectivityStatus.SUCCESS -> false
        }
    }

    private fun maybeHeartbeat(): Long {
        if (keepUrl.isEmpty() || keepRetrySec <= 0) {
            state.logged = false
            return 0L
        }
        val nowMs = System.currentTimeMillis()
        val elapsedMs = (nowMs - lastKeepAtMs).coerceAtLeast(0L)
        val intervalMs = keepRetrySec * 1000L
        val remainingMs = (intervalMs - elapsedMs).coerceAtLeast(0L)
        if (remainingMs > 0L) {
            val remainingSec = ((remainingMs + 999L) / 1000L).toInt().coerceAtLeast(1)
            updateSnapshot {
                it.copy(
                    phase = DialerPhase.ONLINE,
                    keepIntervalSec = keepRetrySec,
                    nextKeepRemainingSec = remainingSec,
                    keepSuccessCount = keepSuccessCount,
                    connectedSinceMs = connectedSinceMs,
                    session = buildSessionMetadata(),
                )
            }
            return remainingMs
        }

        val trigger = nextKeepTrigger
        nextKeepTrigger = "自动"
        val t0 = System.currentTimeMillis()
        try {
            withTransientWakeLock("Heartbeat", timeoutMs = 10_000L) {
                sendHeartbeat()
            }
            val now = System.currentTimeMillis()
            val latency = (now - t0).coerceAtLeast(0L)
            lastKeepAtMs = now
            keepSuccessCount++
            recordHeartbeat(
                seq = keepSuccessCount,
                timestampMs = now,
                success = true,
                latencyMs = latency,
                nextIntervalSec = keepRetrySec,
                trigger = trigger,
                detail = state.userIp.ifBlank { "Wi-Fi" },
            )
            persistActiveSession()
            logStore.info("KEEP 保活成功 (#$keepSuccessCount, ${trigger}, ${latency}ms)，下次间隔=${keepRetrySec}s")
            updateSnapshot {
                it.copy(
                    phase = DialerPhase.ONLINE,
                    detailMessage = "已认证 · 按 ${keepRetrySec}s 周期保活",
                    keepIntervalSec = keepRetrySec,
                    nextKeepRemainingSec = keepRetrySec,
                    keepSuccessCount = keepSuccessCount,
                    lastKeepAtMs = lastKeepAtMs,
                    connectedSinceMs = connectedSinceMs,
                    session = buildSessionMetadata(),
                    heartbeatHistory = currentHeartbeatHistory(),
                )
            }
            return keepRetrySec * 1000L
        } catch (e: Exception) {
            val now = System.currentTimeMillis()
            val latency = (now - t0).coerceAtLeast(0L)
            recordHeartbeat(
                seq = keepSuccessCount,
                timestampMs = now,
                success = false,
                latencyMs = latency,
                nextIntervalSec = 0,
                trigger = trigger,
                detail = e.message.orEmpty().take(60),
            )
            logStore.error("KEEP 保活失败 (${trigger})，清除登录态并恢复重连: ${e.message}")
            state.logged = false
            heartbeatWakeScheduler?.invoke(0L)
            sessionPersistence?.clearActiveSession(keepHistory = true)
            updateSnapshot {
                it.copy(
                    phase = DialerPhase.PROBING,
                    detailMessage = "心跳失败，正在重新认证",
                    nextKeepRemainingSec = 0,
                    heartbeatHistory = currentHeartbeatHistory(),
                )
            }
            return 0L
        }
    }

    private fun sendHeartbeat() {
        val client = boundHttpClient ?: throw IllegalStateException("Wi-Fi HTTP client unavailable")
        val xml = XmlPayloadHelper.buildHeartbeatPayload(state)
        val enc = session.encrypt(xml)
        val resp = client.postCctp(keepUrl, enc)
        val dec = session.decrypt(String(resp.body, Charsets.UTF_8))
        val interval = XmlPayloadHelper.extractTag(dec, "interval").trim().toIntOrNull()
        if (interval != null && interval > 0) {
            keepRetrySec = interval
        }
    }

    private fun sendTerm() {
        val client = boundHttpClient ?: return
        if (termUrl.isEmpty() || !session.isInitialized) return
        val xml = XmlPayloadHelper.buildTermPayload(state)
        val enc = session.encrypt(xml)
        client.postCctp(termUrl, enc)
    }

    private fun handleStandalonePortal(wifiNet: Network, wifiIpv4: String?, cfg: DialerConfig) {
        if (!cfg.portalAutoLogin) {
            logStore.warn("检测到独立 H3C Portal，当前账号为纯天翼模式（未开启网页自动登录）")
            updateSnapshot {
                it.copy(
                    phase = DialerPhase.ERROR_BACKOFF,
                    detailMessage = "检测到网页 Portal 认证页，当前未开启网页自动登录",
                )
            }
            return
        }
        if (portalLogged) return
        portalAttempted = true
        updateSnapshot {
            it.copy(
                phase = DialerPhase.AUTHENTICATING,
                detailMessage = "正在通过网页 Portal 自动登录",
            )
        }
        val client = ensureHttpClient(wifiNet, wifiIpv4)
        val portal = PortalClient(client, cfg.captiveUrl) { msg -> logStore.info(msg) }
        val detectedMac = wifiMonitor.snapshot.value.macAddress.orEmpty()
        runCatching {
            val resolvedMac = withTransientWakeLock("PortalLogin", timeoutMs = 15_000L) {
                portal.portalLogin(
                rawPortalUrl = cfg.portalUrl,
                user = cfg.effectivePortalUser,
                password = cfg.effectivePortalPassword,
                userIp = state.userIp.ifBlank { wifiIpv4.orEmpty() },
                mac = cfg.portalMac,
                detectedDeviceMac = detectedMac,
                cachedByodUrl = state.lastCaptiveRedirectUrl,
                )
            }
            if (resolvedMac.isNotEmpty()) {
                state.mac = resolvedMac
                logStore.info("独立 H3C Portal 登录成功（使用 MAC: $resolvedMac），等待跳转 CCTP")
            } else {
                logStore.info("独立 H3C Portal 登录成功，等待跳转 CCTP")
            }
            markPortalLogged()
        }.onFailure {
            logStore.error("独立 H3C Portal 登录失败: ${it.message}")
            val ctx = appContext
            if (ctx != null && !byodBundleCaptured && state.lastCaptiveRedirectUrl.isNotBlank()) {
                byodBundleCaptured = true
                runCatching {
                    ByodBundleDumper.captureAndSaveToDownloads(
                        context = ctx,
                        http = client,
                        logStore = logStore,
                        captiveUrl = cfg.captiveUrl,
                        portalUrl = cfg.portalUrl,
                        cachedByodUrl = state.lastCaptiveRedirectUrl,
                    )
                }.onSuccess { saved ->
                    logStore.info("已自动将 BYOD 全套网页与脚本打包至: $saved")
                }.onFailure { dumpErr ->
                    logStore.warn("自动导出 BYOD 现场包失败: ${dumpErr.message}")
                }
            }
            val latestWifi = wifiMonitor.snapshot.value
            if (latestWifi.wifiConnected && latestWifi.wifiNetwork != null && !latestWifi.ipv4Address.isNullOrBlank()) {
                val errMsg = it.message
                if (LinkHealth.isLinkUnreachableError(errMsg)) {
                    updateSnapshot { snap ->
                        snap.copy(
                            phase = DialerPhase.LINK_UNREACHABLE,
                            detailMessage = LinkHealth.linkUnreachableMessage(latestWifi.ipv4Address),
                        )
                    }
                } else {
                    updateSnapshot { snap ->
                        snap.copy(
                            phase = DialerPhase.ERROR_BACKOFF,
                            detailMessage = "网页 Portal 登录未成功，稍后自动重试",
                        )
                    }
                }
            }
        }
    }

    /** Record a successful standalone-portal login with a fresh timestamp. */
    private fun markPortalLogged() {
        portalLogged = true
        portalLoggedAtMs = System.currentTimeMillis()
    }

    /** Forget the standalone-portal latch and its timestamp. */
    private fun clearPortalLatch() {
        portalLogged = false
        portalLoggedAtMs = 0L
    }

    private fun resetAuthorizationSession() {
        session.reset()
        state.algoId = ProtocolConstants.INITIAL_ALGO_ID
        state.ticket = ""
        if (activeConfig.userAgent.isNotBlank()) {
            state.userAgent = activeConfig.userAgent
        }
        keepUrl = ""
        termUrl = ""
        keepRetrySec = 0
        lastKeepAtMs = 0L
        connectedSinceMs = 0L
    }

    private fun ensureHttpClient(network: Network, wifiIpv4: String?): DialerHttpClient {
        wifiMonitor.bindProcessToWifi(network)
        val existing = boundHttpClient
        if (existing != null && boundNetwork == network && boundIpv4 == wifiIpv4) {
            return existing
        }
        releaseHttpClient()
        val created = DialerHttpClient(state, network, logStore, wifiIpv4)
        boundNetwork = network
        boundIpv4 = wifiIpv4
        boundHttpClient = created
        return created
    }

    private fun releaseHttpClient() {
        boundHttpClient?.close()
        boundHttpClient = null
        boundNetwork = null
        boundIpv4 = null
    }

    private fun buildSessionMetadata(): SessionMetadata {
        val clientHash = if (state.clientId.isNotEmpty()) {
            CipherUtils.sha256HexLower(state.clientId.toByteArray(Charsets.UTF_8)).take(12)
        } else {
            ""
        }
        return SessionMetadata(
            clientIdHash = clientHash,
            algoId = state.algoId,
            algorithmName = session.algorithmName,
            dynamicZsm = session.isDynamic,
            userIp = state.userIp,
            acIp = state.acIp,
            activeMac = state.mac,
            keepHost = keepUrl.toHttpUrlOrNull()?.host.orEmpty(),
            termHost = termUrl.toHttpUrlOrNull()?.host.orEmpty(),
            schoolId = state.schoolId,
            domain = state.domain,
            area = state.area,
        )
    }

    private fun syncPreferredMac(detectedWifiMac: String?, configuredMac: String?) {
        val explicit = DeviceMacResolver.normalizeMac(configuredMac)
        val detected = DeviceMacResolver.normalizeMac(detectedWifiMac)
        val chosen = explicit ?: detected ?: return
        if (!state.mac.equals(chosen, ignoreCase = true)) {
            state.mac = chosen
            val source = if (explicit != null) "手动配置" else "本机 Wi-Fi 自动读取"
            logStore.info("已更新认证 MAC ($source): $chosen")
        }
    }

    private fun updateSnapshot(transform: (DialerSnapshot) -> DialerSnapshot) {
        _snapshot.update(transform)
    }

    fun clearHeartbeatHistory() {
        synchronized(heartbeatLock) {
            heartbeatRecords.clear()
        }
        sessionPersistence?.clearHistory()
        updateSnapshot { it.copy(heartbeatHistory = emptyList()) }
    }

    private fun preloadPersistedHistory() {
        val persisted = sessionPersistence?.load() ?: return
        if (persisted.heartbeatHistory.isNotEmpty()) {
            synchronized(heartbeatLock) {
                heartbeatRecords.clear()
                heartbeatRecords.addAll(persisted.heartbeatHistory.takeLast(SessionPersistence.MAX_HISTORY))
            }
            val latestSuccess = persisted.heartbeatHistory.lastOrNull { it.success }
            updateSnapshot {
                it.copy(
                    lastKeepAtMs = latestSuccess?.timestampMs ?: persisted.lastKeepAtMs,
                    heartbeatHistory = currentHeartbeatHistory(),
                )
            }
        }
    }

    private fun tryRestorePersistedSession(wifi: WifiLinkSnapshot, config: DialerConfig): Boolean {
        val persisted = sessionPersistence?.load() ?: return false
        if (!persisted.active || persisted.keepUrl.isBlank() || persisted.algoId.isBlank()) {
            return false
        }
        val ageMs = System.currentTimeMillis() - persisted.savedAtMs
        if (ageMs < 0L || ageMs > SessionPersistence.MAX_SESSION_AGE_MS) {
            sessionPersistence.clearActiveSession(keepHistory = true)
            return false
        }
        val currentIp = wifi.ipv4Address.orEmpty()
        val ipMatches = currentIp.isNotEmpty() && currentIp == persisted.userIp
        val ssidMatches = !wifi.ssid.isNullOrBlank() && wifi.ssid == persisted.wifiSsid
        if (!ipMatches && !ssidMatches && currentIp.isNotEmpty()) {
            return false
        }

        return runCatching {
            state.clientId = persisted.clientId
            state.algoId = persisted.algoId
            state.mac = persisted.mac
            state.hostName = persisted.hostName
            state.userAgent = persisted.userAgent.ifBlank { config.userAgent }
            state.ticket = persisted.ticket
            state.userIp = persisted.userIp
            state.acIp = persisted.acIp
            state.schoolId = persisted.schoolId
            state.domain = persisted.domain
            state.area = persisted.area
            session.restore(persisted.algoId, persisted.isDynamic)
            keepUrl = persisted.keepUrl
            termUrl = persisted.termUrl
            keepRetrySec = persisted.keepRetrySec.coerceAtLeast(1)
            connectedSinceMs = persisted.connectedSinceMs.takeIf { it > 0L } ?: System.currentTimeMillis()
            keepSuccessCount = persisted.keepSuccessCount
            // Force immediate KEEP verification upon resume so we confirm gateway liveness right away.
            lastKeepAtMs = 0L
            nextKeepTrigger = "恢复"
            state.logged = true
            true
        }.getOrElse {
            resetAuthorizationSession()
            sessionPersistence.clearActiveSession(keepHistory = true)
            false
        }
    }

    private fun persistActiveSession() {
        val store = sessionPersistence ?: return
        if (!state.logged || !session.isInitialized || keepUrl.isEmpty()) return
        store.save(
            PersistedSession(
                active = true,
                clientId = state.clientId,
                algoId = state.algoId,
                isDynamic = session.isDynamic,
                mac = state.mac,
                hostName = state.hostName,
                userAgent = state.userAgent,
                ticket = state.ticket,
                userIp = state.userIp,
                acIp = state.acIp,
                schoolId = state.schoolId,
                domain = state.domain,
                area = state.area,
                keepUrl = keepUrl,
                termUrl = termUrl,
                keepRetrySec = keepRetrySec,
                lastKeepAtMs = lastKeepAtMs,
                connectedSinceMs = connectedSinceMs,
                keepSuccessCount = keepSuccessCount,
                wifiSsid = wifiMonitor.snapshot.value.ssid.orEmpty(),
                savedAtMs = System.currentTimeMillis(),
                heartbeatHistory = currentHeartbeatHistory(),
            ),
        )
    }

    private fun recordHeartbeat(
        seq: Int,
        timestampMs: Long,
        success: Boolean,
        latencyMs: Long,
        nextIntervalSec: Int,
        trigger: String,
        detail: String,
    ) {
        synchronized(heartbeatLock) {
            heartbeatRecords.add(
                HeartbeatRecord(
                    seq = seq,
                    timestampMs = timestampMs,
                    success = success,
                    latencyMs = latencyMs,
                    nextIntervalSec = nextIntervalSec,
                    trigger = trigger,
                    detail = detail,
                ),
            )
            if (heartbeatRecords.size > SessionPersistence.MAX_HISTORY) {
                val excess = heartbeatRecords.size - SessionPersistence.MAX_HISTORY
                heartbeatRecords.subList(0, excess).clear()
            }
        }
    }

    private fun currentHeartbeatHistory(): List<HeartbeatRecord> =
        synchronized(heartbeatLock) { heartbeatRecords.toList() }

    companion object {
        fun authRetryDelayMs(retryCount: Int): Long {
            val clamped = retryCount.coerceAtLeast(1)
            val exp = 1L shl min(clamped - 1, 5)
            return min(5_000L * exp, 60_000L)
        }

        private fun maskUser(user: String): String {
            if (user.length <= 4) return user
            return user.take(3) + "****" + user.takeLast(2)
        }
    }
}
