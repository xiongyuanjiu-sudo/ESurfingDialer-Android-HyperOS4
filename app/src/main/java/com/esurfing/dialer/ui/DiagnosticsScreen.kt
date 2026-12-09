package com.esurfing.dialer.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.esurfing.dialer.core.engine.DialerSnapshot
import com.esurfing.dialer.core.engine.HeartbeatRecord
import com.esurfing.dialer.core.engine.LogEntry
import com.esurfing.dialer.core.engine.LogLevel
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun DiagnosticsScreen(
    snapshot: DialerSnapshot,
    logs: List<LogEntry>,
    vpnKeepAliveActive: Boolean,
    contentPadding: PaddingValues,
    onProbeNow: () -> Unit,
    onDumpByodNow: () -> Unit,
    onKeepNow: () -> Unit,
    onTermNow: () -> Unit,
    onReauthNow: () -> Unit,
    onOpenHeartbeatHistory: () -> Unit,
    onClearLogs: () -> Unit,
    onCopyLogs: () -> Boolean,
    onShareLogs: () -> Unit,
) {
    var selectedFilter by remember { mutableStateOf<LogLevel?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var copiedHint by remember { mutableStateOf(false) }
    var showAdvancedMeta by remember { mutableStateOf(false) }

    val levelCounts = remember(logs) {
        mapOf(
            null to logs.size,
            LogLevel.INFO to logs.count { it.level == LogLevel.INFO },
            LogLevel.WARN to logs.count { it.level == LogLevel.WARN },
            LogLevel.ERROR to logs.count { it.level == LogLevel.ERROR },
            LogLevel.DEBUG to logs.count { it.level == LogLevel.DEBUG },
        )
    }

    val filteredLogs = remember(logs, selectedFilter, searchQuery) {
        val q = searchQuery.trim()
        logs.asSequence()
            .filter { selectedFilter == null || it.level == selectedFilter }
            .filter { q.isEmpty() || it.message.contains(q, ignoreCase = true) || it.time.contains(q) }
            .toList()
            .asReversed()
            .take(250)
    }

    val phy = snapshot.wifiPhy
    val probe = snapshot.diagnosticProbe

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 28.dp,
            start = 16.dp,
            end = 16.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        // 1. Wi-Fi Physical Link & Speed Health Card
        item(key = "wifi_phy_card") {
            SmallTitle(text = "Wi-Fi 物理链路与速度体检")
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PhyKpiBox(
                            modifier = Modifier.weight(1f),
                            label = "频段 / 制式",
                            value = phy.bandLabel.ifEmpty { if (snapshot.wifiConnected) "已连" else "--" },
                            sub = phy.wifiStandardLabel.ifEmpty { if (phy.frequencyMhz > 0) "${phy.frequencyMhz}MHz" else "未检测" },
                            accent = if (phy.is24Ghz) Color(0xFFE08A1E) else MiuixTheme.colorScheme.primary,
                        )
                        PhyKpiBox(
                            modifier = Modifier.weight(1f),
                            label = "协商速率",
                            value = if (phy.linkSpeedMbps > 0) "${phy.linkSpeedMbps}M" else "--",
                            sub = if (phy.rxLinkSpeedMbps > 0) "下行 ${phy.rxLinkSpeedMbps}M" else "物理速率",
                            accent = MiuixTheme.colorScheme.onSurface,
                        )
                        val rssiColor = when {
                            phy.rssiDbm <= -120 -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                            phy.rssiDbm >= -55 -> Color(0xFF00B578)
                            phy.rssiDbm >= -67 -> MiuixTheme.colorScheme.primary
                            phy.rssiDbm >= -78 -> Color(0xFFE08A1E)
                            else -> Color(0xFFD94A4A)
                        }
                        PhyKpiBox(
                            modifier = Modifier.weight(1f),
                            label = "信号强度",
                            value = if (phy.rssiDbm > -120) "${phy.rssiDbm}dBm" else "--",
                            sub = phy.signalQualityLabel,
                            accent = rssiColor,
                        )
                    }

                    HorizontalDivider(thickness = 0.5.dp)

                    val s = snapshot.session
                    InfoRow("Wi-Fi / IPv4", "${snapshot.wifiSsid ?: if (snapshot.wifiConnected) "已连接" else "未连接"} · ${snapshot.wifiIpv4 ?: "-"}")
                    InfoRow("默认网关 / AC", "${phy.gatewayIp.ifEmpty { "-" }} / ${s.acIp.ifEmpty { "-" }}")
                    InfoRow("DNS 服务器", phy.dnsServers.takeIf { it.isNotEmpty() }?.joinToString(", ") ?: "-")
                    InfoRow("认证 MAC", snapshot.wifiMac ?: s.activeMac.ifEmpty { "等待读取" })

                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }

        // 2. One-Tap Wi-Fi Latency & Protocol Diagnostics Card
        item(key = "diag_actions") {
            SmallTitle(text = "一键网络体检与协议控制")
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TextButton(
                        text = if (probe.running) "正在测量 DNS / 网关 / 204 延迟..." else "一键 Wi-Fi 网络体检（零移动流量）",
                        onClick = onProbeNow,
                        enabled = !probe.running,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )

                    if (probe.timestampMs > 0L) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            PhyKpiBox(
                                modifier = Modifier.weight(1f),
                                label = "DNS 解析",
                                value = probe.dnsLatencyMs?.let { "${it}ms" } ?: "--",
                                sub = "Wi-Fi DNS",
                                accent = MiuixTheme.colorScheme.onSurface,
                            )
                            PhyKpiBox(
                                modifier = Modifier.weight(1f),
                                label = "网关 RTT",
                                value = probe.gatewayLatencyMs?.let { "${it}ms" } ?: "--",
                                sub = "校内网关",
                                accent = MiuixTheme.colorScheme.onSurface,
                            )
                            PhyKpiBox(
                                modifier = Modifier.weight(1f),
                                label = "公网 204",
                                value = probe.publicRttAvgMs?.let { "${it}ms" } ?: "--",
                                sub = probe.publicRttJitterMs?.let { "抖动 ${it}ms" } ?: probe.captiveStatusLabel,
                                accent = if (probe.captiveStatusLabel == "公网直连正常") Color(0xFF00B578) else Color(0xFFE08A1E),
                            )
                        }
                        if (probe.summary.isNotBlank()) {
                            Text(
                                text = "${formatHeartbeatShortTime(probe.timestampMs)} · ${probe.summary}",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TextButton(
                            text = "立即心跳",
                            onClick = onKeepNow,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            text = "重新认证",
                            onClick = onReauthNow,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            text = "安全下线",
                            onClick = onTermNow,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }

        // 3. Heartbeat Latency Trend Sparkline (Canvas)
        if (snapshot.heartbeatHistory.isNotEmpty()) {
            item(key = "heartbeat_sparkline") {
                val recent = remember(snapshot.heartbeatHistory) { snapshot.heartbeatHistory.takeLast(20) }
                val okLatencies = remember(recent) { recent.filter { it.success && it.latencyMs > 0L }.map { it.latencyMs } }
                val successRate = remember(recent) {
                    if (recent.isEmpty()) 100 else (recent.count { it.success } * 100 / recent.size)
                }
                SmallTitle(text = "近期 KEEP 心跳延迟趋势（点击查看完整时间线）")
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onOpenHeartbeatHistory,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (okLatencies.isNotEmpty()) {
                                    "均 ${okLatencies.average().toLong()}ms · 最低 ${okLatencies.min()}ms · 最高 ${okLatencies.max()}ms"
                                } else {
                                    "最近 ${recent.size} 次心跳"
                                },
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            Text(
                                text = "成功率 $successRate%",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (successRate >= 90) Color(0xFF00B578) else Color(0xFFE08A1E),
                            )
                        }
                        HeartbeatSparkline(
                            records = recent,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }

        // 4. Collapsible Protocol & Developer Tools Card
        item(key = "conn_summary") {
            SmallTitle(text = "认证会话与开发者工具")
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val s = snapshot.session
                    InfoRow("运行阶段", snapshot.phase.displayTitle)
                    InfoRow(
                        "加密方式",
                        if (s.algorithmName == "未协商") "等待认证协商"
                        else "${s.algorithmName} · ${if (s.dynamicZsm) "动态ZSM v2" else "标准模式"}",
                    )
                    InfoRow("累计保活", "${snapshot.keepSuccessCount} 次")
                    InfoRow("蜂窝网络", if (snapshot.cellularConnected) "已连接（认证已严格隔离）" else "未连接")

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                    TextButton(
                        text = if (showAdvancedMeta) "收起高级协议详情与抓包工具" else "展开高级协议详情与 BYOD 抓包",
                        onClick = { showAdvancedMeta = !showAdvancedMeta },
                        modifier = Modifier.fillMaxWidth(),
                    )

                    if (showAdvancedMeta) {
                        Column(
                            modifier = Modifier.padding(top = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            InfoRow("客户端摘要", s.clientIdHash.ifEmpty { "-" })
                            InfoRow("Algo-ID", s.algoId.ifEmpty { "-" })
                            InfoRow("本机认证 IP", s.userIp.ifEmpty { "-" })
                            InfoRow("心跳服务器", s.keepHost.ifEmpty { "-" })
                            InfoRow("下线服务器", s.termHost.ifEmpty { "-" })
                            InfoRow("学校 / 区域", "${s.schoolId.ifEmpty { "-" }} / ${s.area.ifEmpty { "-" }}")
                            TextButton(
                                text = "抓取 BYOD 全套网页与脚本到 Download",
                                onClick = onDumpByodNow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }

        // 5. Sleek Unified Log Toolbar (Compact Search + Single-Line Filter Chips + Slim Action Row)
        item(key = "log_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "运行日志 · ${filteredLogs.size}/${logs.size}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CompactActionChip(
                        text = if (copiedHint) "已复制" else "复制",
                        onClick = { copiedHint = onCopyLogs() },
                    )
                    CompactActionChip(
                        text = "分享",
                        onClick = onShareLogs,
                    )
                    CompactActionChip(
                        text = "清空",
                        onClick = {
                            copiedHint = false
                            searchQuery = ""
                            onClearLogs()
                        },
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(MiuixTheme.colorScheme.surface)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = "搜索日志关键词",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                val filters: List<Pair<String, LogLevel?>> = remember {
                    listOf(
                        "全部" to null,
                        "正常" to LogLevel.INFO,
                        "警告" to LogLevel.WARN,
                        "错误" to LogLevel.ERROR,
                        "调试" to LogLevel.DEBUG,
                    )
                }
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(filters, key = { it.first }) { (label, level) ->
                        val count = levelCounts[level] ?: 0
                        val selected = selectedFilter == level
                        val text = if (count > 0) "$label $count" else label
                        Box(
                            modifier = Modifier
                                .height(30.dp)
                                .clip(RoundedCornerShape(50))
                                .background(
                                    if (selected) MiuixTheme.colorScheme.primary
                                    else MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                )
                                .clickable { selectedFilter = level }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = text,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) Color.White else MiuixTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }

        // 6. Seamless Grouped Virtualized Terminal Log Stream (looks like 1 unified HyperOS card!)
        if (filteredLogs.isEmpty()) {
            item(key = "log_empty") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(MiuixTheme.colorScheme.surface)
                        .padding(16.dp),
                ) {
                    Text(
                        text = if (searchQuery.isNotBlank()) {
                            "未找到包含「$searchQuery」的日志记录。"
                        } else {
                            "暂无运行日志。点击上方「一键 Wi-Fi 网络体检」或启动认证后会在此记录过程。"
                        },
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        fontSize = 13.sp,
                    )
                }
            }
        } else {
            val total = filteredLogs.size
            itemsIndexed(
                items = filteredLogs,
                key = { idx, entry -> "${entry.time}_${entry.level}_$idx" },
            ) { idx, entry ->
                val shape = when {
                    total == 1 -> RoundedCornerShape(18.dp)
                    idx == 0 -> RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)
                    idx == total - 1 -> RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp)
                    else -> RoundedCornerShape(0.dp)
                }
                GroupedLogEntryRow(
                    entry = entry,
                    shape = shape,
                    showBottomDivider = idx < total - 1,
                )
            }
        }
    }
}

@Composable
private fun CompactActionChip(
    text: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .height(26.dp)
            .clip(RoundedCornerShape(50))
            .background(MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun GroupedLogEntryRow(
    entry: LogEntry,
    shape: RoundedCornerShape,
    showBottomDivider: Boolean,
) {
    val (dotColor, tagText) = when (entry.level) {
        LogLevel.ERROR -> Color(0xFFD94A4A) to "ERR"
        LogLevel.WARN -> Color(0xFFE08A1E) to "WARN"
        LogLevel.INFO -> MiuixTheme.colorScheme.primary to "INFO"
        LogLevel.DEBUG -> MiuixTheme.colorScheme.onSurfaceVariantSummary to "DBG"
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MiuixTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
                Text(
                    text = entry.time,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(dotColor.copy(alpha = 0.14f))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                ) {
                    Text(
                        text = tagText,
                        color = dotColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
            Text(
                text = entry.message,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                color = MiuixTheme.colorScheme.onSurface,
            )
        }
        if (showBottomDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 14.dp),
                thickness = 0.5.dp,
            )
        }
    }
}

@Composable
private fun PhyKpiBox(
    label: String,
    value: String,
    sub: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
        )
        Text(
            text = value,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = accent,
            maxLines = 1,
        )
        Text(
            text = sub,
            fontSize = 11.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
        )
    }
}

@Composable
private fun HintBanner(text: String, tint: Color) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(tint.copy(alpha = 0.10f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            color = tint,
        )
    }
}

@Composable
private fun HeartbeatSparkline(
    records: List<HeartbeatRecord>,
    modifier: Modifier = Modifier,
) {
    val okColor = Color(0xFF00B578)
    val failColor = Color(0xFFD94A4A)
    val trackColor = MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
    Canvas(modifier = modifier) {
        val count = records.size.coerceAtLeast(1)
        val maxLatency = records.maxOfOrNull { it.latencyMs.coerceAtLeast(10L) }?.coerceAtLeast(50L) ?: 100L
        val gap = 4.dp.toPx()
        val barWidth = ((size.width - gap * (count - 1)) / count).coerceAtLeast(4.dp.toPx())
        val radius = CornerRadius(4.dp.toPx(), 4.dp.toPx())

        records.forEachIndexed { i, rec ->
            val left = i * (barWidth + gap)
            drawRoundRect(
                color = trackColor,
                topLeft = Offset(left, 0f),
                size = Size(barWidth, size.height),
                cornerRadius = radius,
            )
            val fraction = if (rec.success) {
                (rec.latencyMs.toFloat() / maxLatency.toFloat()).coerceIn(0.18f, 1f)
            } else {
                1f
            }
            val barH = size.height * fraction
            drawRoundRect(
                color = if (rec.success) okColor else failColor,
                topLeft = Offset(left, size.height - barH),
                size = Size(barWidth, barH),
                cornerRadius = radius,
            )
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        Text(
            text = value,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}
