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
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.esurfing.dialer.R
import com.esurfing.dialer.core.engine.DialerSnapshot
import com.esurfing.dialer.core.engine.HeartbeatRecord
import com.esurfing.dialer.core.engine.LogEntry
import com.esurfing.dialer.core.engine.LogLevel
import kotlinx.coroutines.delay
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
    val appColors = LocalAppColors.current
    val layoutDirection = LocalLayoutDirection.current

    var selectedFilterOrdinal by rememberSaveable { mutableIntStateOf(-1) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var copiedHint by rememberSaveable { mutableStateOf(false) }
    var showAdvancedMeta by rememberSaveable { mutableStateOf(false) }
    var confirmClearLogs by remember { mutableStateOf(false) }

    val filters: List<Pair<String, LogLevel?>> = listOf(
        stringResource(R.string.diag_log_filter_all) to null,
        stringResource(R.string.diag_log_filter_info) to LogLevel.INFO,
        stringResource(R.string.diag_log_filter_warn) to LogLevel.WARN,
        stringResource(R.string.diag_log_filter_error) to LogLevel.ERROR,
        stringResource(R.string.diag_log_filter_debug) to LogLevel.DEBUG,
    )
    val selectedFilter: LogLevel? = filters.getOrNull(selectedFilterOrdinal)?.second

    LaunchedEffect(copiedHint) {
        if (copiedHint) {
            delay(1800)
            copiedHint = false
        }
    }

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
            start = contentPadding.calculateStartPadding(layoutDirection) + 16.dp,
            end = contentPadding.calculateEndPadding(layoutDirection) + 16.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        // 1. Wi-Fi Physical Link & Speed Health Card
        item(key = "wifi_phy_card") {
            SmallTitle(text = stringResource(R.string.diag_phy_section_title))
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
                            label = stringResource(R.string.diag_phy_band_label),
                            value = phy.bandLabel.ifEmpty {
                                if (snapshot.wifiConnected) {
                                    stringResource(R.string.diag_phy_connected_short)
                                } else {
                                    "--"
                                }
                            },
                            sub = phy.wifiStandardLabel.ifEmpty {
                                if (phy.frequencyMhz > 0) {
                                    stringResource(R.string.diag_phy_freq_mhz, phy.frequencyMhz)
                                } else {
                                    stringResource(R.string.diag_phy_not_detected)
                                }
                            },
                            accent = if (phy.is24Ghz) appColors.warning else MiuixTheme.colorScheme.onSurface,
                        )
                        PhyKpiBox(
                            modifier = Modifier.weight(1f),
                            label = stringResource(R.string.diag_phy_speed_label),
                            value = if (phy.linkSpeedMbps > 0) {
                                stringResource(R.string.diag_phy_speed_value, phy.linkSpeedMbps)
                            } else {
                                "--"
                            },
                            sub = if (phy.rxLinkSpeedMbps > 0) {
                                stringResource(R.string.diag_phy_speed_rx, phy.rxLinkSpeedMbps)
                            } else {
                                stringResource(R.string.diag_phy_speed_physical)
                            },
                            accent = MiuixTheme.colorScheme.onSurface,
                        )
                        val rssiColor = when {
                            phy.rssiDbm <= -120 -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                            phy.rssiDbm >= -67 -> appColors.success
                            phy.rssiDbm >= -78 -> appColors.warning
                            else -> appColors.danger
                        }
                        PhyKpiBox(
                            modifier = Modifier.weight(1f),
                            label = stringResource(R.string.diag_phy_rssi_label),
                            value = if (phy.rssiDbm > -120) {
                                stringResource(R.string.diag_phy_rssi_value, phy.rssiDbm)
                            } else {
                                "--"
                            },
                            sub = phy.signalQualityLabel,
                            accent = rssiColor,
                        )
                    }

                    HorizontalDivider(thickness = 0.5.dp)

                    val s = snapshot.session
                    val wifiState = snapshot.wifiSsid ?: if (snapshot.wifiConnected) {
                        stringResource(R.string.diag_info_wifi_connected)
                    } else {
                        stringResource(R.string.common_not_connected)
                    }
                    AppInfoRow(
                        label = stringResource(R.string.diag_info_wifi_ipv4_label),
                        value = stringResource(R.string.diag_info_value_pair, wifiState, snapshot.wifiIpv4 ?: "-"),
                    )
                    AppInfoRow(
                        label = stringResource(R.string.diag_info_gateway_label),
                        value = stringResource(R.string.diag_info_gateway_value, phy.gatewayIp.ifEmpty { "-" }, s.acIp.ifEmpty { "-" }),
                    )
                    AppInfoRow(
                        label = stringResource(R.string.diag_info_dns_label),
                        value = phy.dnsServers.takeIf { it.isNotEmpty() }?.joinToString(", ") ?: "-",
                    )
                    AppInfoRow(
                        label = stringResource(R.string.diag_info_mac_label),
                        value = snapshot.wifiMac ?: s.activeMac.ifEmpty { stringResource(R.string.diag_info_mac_waiting) },
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }

        // 2. One-Tap Wi-Fi Latency & Protocol Diagnostics Card
        item(key = "diag_actions") {
            SmallTitle(text = stringResource(R.string.diag_actions_section_title))
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TextButton(
                        text = if (probe.running) {
                            stringResource(R.string.diag_probe_running)
                        } else {
                            stringResource(R.string.diag_probe_idle)
                        },
                        onClick = onProbeNow,
                        enabled = !probe.running,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )

                    if (probe.timestampMs > 0L) {
                        val publicRtt = probe.publicRttAvgMs
                        val publicAccent = if (
                            probe.captiveStatusLabel == "公网直连正常" && (publicRtt == null || publicRtt <= 200L)
                        ) {
                            appColors.success
                        } else {
                            appColors.warning
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            PhyKpiBox(
                                modifier = Modifier.weight(1f),
                                label = stringResource(R.string.diag_probe_dns_label),
                                value = probe.dnsLatencyMs?.let { stringResource(R.string.diag_probe_ms, it) } ?: "--",
                                sub = stringResource(R.string.diag_probe_dns_sub),
                                accent = MiuixTheme.colorScheme.onSurface,
                            )
                            PhyKpiBox(
                                modifier = Modifier.weight(1f),
                                label = stringResource(R.string.diag_probe_gateway_label),
                                value = probe.gatewayLatencyMs?.let { stringResource(R.string.diag_probe_ms, it) } ?: "--",
                                sub = stringResource(R.string.diag_probe_gateway_sub),
                                accent = MiuixTheme.colorScheme.onSurface,
                            )
                            PhyKpiBox(
                                modifier = Modifier.weight(1f),
                                label = stringResource(R.string.diag_probe_public_label),
                                value = publicRtt?.let { stringResource(R.string.diag_probe_ms, it) } ?: "--",
                                sub = probe.publicRttJitterMs?.let {
                                    stringResource(R.string.diag_probe_public_jitter, it)
                                } ?: probe.captiveStatusLabel,
                                accent = publicAccent,
                            )
                        }
                        if (probe.summary.isNotBlank()) {
                            Text(
                                text = stringResource(
                                    R.string.diag_probe_summary,
                                    formatHeartbeatShortTime(probe.timestampMs),
                                    probe.summary,
                                ),
                                fontSize = AppType.Caption,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TextButton(
                            text = stringResource(R.string.action_keep_now),
                            onClick = onKeepNow,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            text = stringResource(R.string.action_reauth),
                            onClick = onReauthNow,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            text = stringResource(R.string.action_safe_offline),
                            onClick = onTermNow,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.textButtonColors(textColor = appColors.danger),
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
                SmallTitle(text = stringResource(R.string.diag_spark_section_title))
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
                                    stringResource(
                                        R.string.diag_spark_stats,
                                        okLatencies.average().toLong(),
                                        okLatencies.min(),
                                        okLatencies.max(),
                                    )
                                } else {
                                    stringResource(R.string.diag_spark_recent, recent.size)
                                },
                                fontSize = AppType.Caption,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            Text(
                                text = stringResource(R.string.diag_spark_success_rate, successRate),
                                fontSize = AppType.Caption,
                                fontWeight = FontWeight.SemiBold,
                                color = if (successRate >= 90) appColors.success else appColors.warning,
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

        // 4. Session Summary & Collapsible Protocol / Debug Tools
        item(key = "conn_summary") {
            SmallTitle(text = stringResource(R.string.diag_session_section_title))
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val s = snapshot.session
                    AppInfoRow(
                        label = stringResource(R.string.diag_session_phase_label),
                        value = snapshot.phase.displayTitle,
                    )
                    AppInfoRow(
                        label = stringResource(R.string.diag_session_algo_label),
                        value = when {
                            s.algorithmName == "未协商" -> stringResource(R.string.diag_session_algo_pending)
                            s.dynamicZsm -> stringResource(R.string.diag_session_algo_dynamic, s.algorithmName)
                            else -> stringResource(R.string.diag_session_algo_standard, s.algorithmName)
                        },
                    )
                    AppInfoRow(
                        label = stringResource(R.string.diag_session_keep_total_label),
                        value = stringResource(R.string.diag_session_keep_total_value, snapshot.keepSuccessCount),
                    )
                    AppInfoRow(
                        label = stringResource(R.string.diag_session_cellular_label),
                        value = if (snapshot.cellularConnected) {
                            stringResource(R.string.diag_session_cellular_connected)
                        } else {
                            stringResource(R.string.common_not_connected)
                        },
                    )

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                    TextButton(
                        text = if (showAdvancedMeta) {
                            stringResource(R.string.diag_advanced_collapse)
                        } else {
                            stringResource(R.string.diag_advanced_expand)
                        },
                        onClick = { showAdvancedMeta = !showAdvancedMeta },
                        modifier = Modifier.fillMaxWidth(),
                    )

                    if (showAdvancedMeta) {
                        Column(
                            modifier = Modifier.padding(top = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            AppInfoRow(
                                label = stringResource(R.string.diag_meta_client_id),
                                value = s.clientIdHash.ifEmpty { "-" },
                            )
                            AppInfoRow(
                                label = stringResource(R.string.diag_meta_algo_id),
                                value = s.algoId.ifEmpty { "-" },
                            )
                            AppInfoRow(
                                label = stringResource(R.string.diag_meta_user_ip),
                                value = s.userIp.ifEmpty { "-" },
                            )
                            AppInfoRow(
                                label = stringResource(R.string.diag_meta_keep_host),
                                value = s.keepHost.ifEmpty { "-" },
                            )
                            AppInfoRow(
                                label = stringResource(R.string.diag_meta_term_host),
                                value = s.termHost.ifEmpty { "-" },
                            )
                            AppInfoRow(
                                label = stringResource(R.string.diag_meta_school_area),
                                value = stringResource(R.string.diag_info_gateway_value, s.schoolId.ifEmpty { "-" }, s.area.ifEmpty { "-" }),
                            )
                            TextButton(
                                text = stringResource(R.string.diag_byod_dump),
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

        // 5. Unified Log Toolbar (search + filter chips + action chips)
        item(key = "log_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.diag_log_title, filteredLogs.size, logs.size),
                    fontSize = AppType.Footnote,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    CompactActionChip(
                        text = if (copiedHint) {
                            stringResource(R.string.diag_log_copied)
                        } else {
                            stringResource(R.string.diag_log_copy)
                        },
                        onClick = { copiedHint = onCopyLogs() },
                    )
                    CompactActionChip(
                        text = stringResource(R.string.diag_log_share),
                        onClick = onShareLogs,
                    )
                    CompactActionChip(
                        text = stringResource(R.string.diag_log_clear),
                        onClick = { confirmClearLogs = true },
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AppShapes.card)
                    .background(MiuixTheme.colorScheme.surface)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                TextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = stringResource(R.string.diag_log_search_hint),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(filters, key = { it.first }) { (label, level) ->
                        val count = levelCounts[level] ?: 0
                        val selected = selectedFilter == level
                        val text = if (count > 0) "$label $count" else label
                        Box(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(AppShapes.pill)
                                .clickable(role = Role.Button) {
                                    selectedFilterOrdinal = filters.indexOfFirst { it.second == level }
                                }
                                .padding(horizontal = 1.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .height(34.dp)
                                    .clip(AppShapes.pill)
                                    .background(
                                        if (selected) MiuixTheme.colorScheme.primary
                                        else MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                    )
                                    .padding(horizontal = 14.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = text,
                                    fontSize = AppType.Caption,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) {
                                        MiuixTheme.colorScheme.onPrimary
                                    } else {
                                        MiuixTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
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
                        .clip(AppShapes.card)
                        .background(MiuixTheme.colorScheme.surface)
                        .padding(16.dp),
                ) {
                    Text(
                        text = if (searchQuery.isNotBlank()) {
                            stringResource(R.string.diag_log_empty_search, searchQuery)
                        } else {
                            stringResource(R.string.diag_log_empty)
                        },
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        fontSize = AppType.Footnote,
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
                    total == 1 -> RoundedCornerShape(16.dp)
                    idx == 0 -> RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
                    idx == total - 1 -> RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp)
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

    if (confirmClearLogs) {
        AppConfirmDialog(
            title = stringResource(R.string.diag_log_clear_title),
            message = stringResource(R.string.diag_log_clear_message),
            confirmText = stringResource(R.string.action_clear),
            destructive = true,
            onConfirm = {
                copiedHint = false
                searchQuery = ""
                selectedFilterOrdinal = -1
                onClearLogs()
                confirmClearLogs = false
            },
            onDismiss = { confirmClearLogs = false },
        )
    }
}

@Composable
private fun CompactActionChip(
    text: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(AppShapes.pill)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .height(32.dp)
                .clip(AppShapes.pill)
                .background(MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f))
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                fontSize = AppType.Caption,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun GroupedLogEntryRow(
    entry: LogEntry,
    shape: RoundedCornerShape,
    showBottomDivider: Boolean,
) {
    val appColors = LocalAppColors.current
    val (dotColor, tagText, tagColor) = when (entry.level) {
        LogLevel.ERROR -> Triple(appColors.danger, "ERR", appColors.danger)
        LogLevel.WARN -> Triple(appColors.warning, "WARN", appColors.warning)
        LogLevel.INFO -> Triple(MiuixTheme.colorScheme.primary, "INFO", MiuixTheme.colorScheme.onSurface)
        LogLevel.DEBUG -> Triple(
            MiuixTheme.colorScheme.onSurfaceVariantSummary,
            "DBG",
            MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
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
                    fontSize = AppType.Micro,
                    fontFamily = FontFamily.Monospace,
                )
                Box(
                    modifier = Modifier
                        .clip(AppShapes.badge)
                        .background(dotColor.copy(alpha = 0.14f))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                ) {
                    Text(
                        text = tagText,
                        color = tagColor,
                        fontSize = AppType.Micro,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
            Text(
                text = entry.message,
                fontSize = AppType.Footnote,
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
            .clip(AppShapes.tile)
            .background(MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            fontSize = AppType.Caption,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            fontSize = AppType.Title,
            fontWeight = FontWeight.SemiBold,
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = sub,
            fontSize = AppType.Caption,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun HeartbeatSparkline(
    records: List<HeartbeatRecord>,
    modifier: Modifier = Modifier,
) {
    val appColors = LocalAppColors.current
    val okColor = appColors.success
    val failColor = appColors.danger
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
