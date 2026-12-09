package com.esurfing.dialer.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.esurfing.dialer.core.engine.DialerPhase
import com.esurfing.dialer.core.engine.DialerSnapshot
import com.esurfing.dialer.data.AppSettings
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Battery
import top.yukonga.miuix.kmp.icon.symbol.MobileNetwork
import top.yukonga.miuix.kmp.icon.symbol.Profile
import top.yukonga.miuix.kmp.icon.symbol.Wlan
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun HomeScreen(
    snapshot: DialerSnapshot,
    settings: AppSettings,
    romShortName: String,
    contentPadding: PaddingValues,
    onToggleDialer: () -> Unit,
    onReauth: () -> Unit,
    onOpenAccounts: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenHeartbeatHistory: () -> Unit,
    onAddAccount: () -> Unit,
    onOpenBatteryOpt: () -> Unit,
    isBatteryOptimized: Boolean,
) {
    val haptic = LocalHapticFeedback.current
    val hasAccount = settings.activeAccount != null
    val phy = snapshot.wifiPhy

    val heroGradient = when (snapshot.phase) {
        DialerPhase.ONLINE -> listOf(Color(0xFF0D84FF), Color(0xFF00B578))
        DialerPhase.AUTHENTICATING, DialerPhase.PROBING -> listOf(Color(0xFF0D84FF), Color(0xFF5A67FF))
        DialerPhase.ERROR_BACKOFF, DialerPhase.WAITING_SMS -> listOf(Color(0xFFE86A33), Color(0xFFD94A4A))
        DialerPhase.EXTERNAL_WIFI_ONLINE -> listOf(Color(0xFF00A870), Color(0xFF2CB5E8))
        else -> listOf(Color(0xFF3A4352), Color(0xFF232830))
    }

    val isPulsing = snapshot.phase == DialerPhase.ONLINE ||
        snapshot.phase == DialerPhase.AUTHENTICATING ||
        snapshot.phase == DialerPhase.PROBING

    val dotAlpha = if (isPulsing) {
        val transition = rememberInfiniteTransition(label = "hero_pulse")
        val alpha by transition.animateFloat(
            initialValue = 0.45f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "dot_alpha",
        )
        alpha
    } else {
        0.85f
    }

    val avgHeartbeatMs = remember(snapshot.heartbeatHistory) {
        val ok = snapshot.heartbeatHistory.takeLast(10).filter { it.success && it.latencyMs > 0L }
        if (ok.isNotEmpty()) ok.map { it.latencyMs }.average().toLong() else null
    }

    val uptimeText = if (snapshot.phase == DialerPhase.ONLINE && snapshot.connectedSinceMs > 0L) {
        formatSessionUptime(System.currentTimeMillis() - snapshot.connectedSinceMs)
    } else {
        null
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 28.dp,
            start = 16.dp,
            end = 16.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. HyperOS 4 Hero Status Card
        item(key = "hero_card") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(Brush.linearGradient(heroGradient))
                    .padding(20.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = dotAlpha)),
                            )
                            Text(
                                text = snapshot.phase.displayTitle,
                                color = Color.White,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }

                        val badgeText = when {
                            uptimeText != null -> "在线 $uptimeText"
                            snapshot.dualNetworkWifiPinned -> "双网 · Wi-Fi 专属"
                            else -> null
                        }
                        if (badgeText != null) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.White.copy(alpha = 0.22f))
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = badgeText,
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                    }

                    Text(
                        text = snapshot.detailMessage,
                        color = Color.White.copy(alpha = 0.88f),
                        fontSize = 14.sp,
                    )

                    // Compact frosted telemetry strip when Wi-Fi is connected
                    if (snapshot.wifiConnected && (phy.hasValidTelemetry || avgHeartbeatMs != null || snapshot.dualNetworkWifiPinned)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (phy.bandLabel.isNotEmpty() || phy.linkSpeedMbps > 0) {
                                val text = buildString {
                                    if (phy.bandLabel.isNotEmpty()) append(phy.bandLabel)
                                    if (phy.linkSpeedMbps > 0) {
                                        if (isNotEmpty()) append(" · ")
                                        append("${phy.linkSpeedMbps}M")
                                    }
                                }
                                HeroMiniPill(text = text)
                            }
                            if (phy.rssiDbm > -120) {
                                HeroMiniPill(text = "${phy.rssiDbm}dBm ${phy.signalQualityLabel}")
                            }
                            if (avgHeartbeatMs != null) {
                                HeroMiniPill(text = "均延迟 ${avgHeartbeatMs}ms")
                            } else if (snapshot.dualNetworkWifiPinned) {
                                HeroMiniPill(text = "蜂窝已隔离")
                            }
                        }
                    }

                    if (snapshot.phase == DialerPhase.ONLINE && snapshot.keepIntervalSec > 0) {
                        val totalMs = snapshot.keepIntervalSec * 1000L
                        val progressAnim = remember { Animatable(0f) }
                        LaunchedEffect(snapshot.phase, snapshot.lastKeepAtMs, snapshot.keepIntervalSec) {
                            val now = System.currentTimeMillis()
                            val cycleStartMs = if (snapshot.lastKeepAtMs > 0L) {
                                snapshot.lastKeepAtMs
                            } else {
                                now - ((snapshot.keepIntervalSec - snapshot.nextKeepRemainingSec).coerceAtLeast(0) * 1000L)
                            }
                            val elapsedMs = (now - cycleStartMs).coerceIn(0L, totalMs)
                            val startFraction = (elapsedMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
                            val remainingMs = (totalMs - elapsedMs).coerceAtLeast(0L).toInt()
                            progressAnim.snapTo(startFraction)
                            if (remainingMs > 0) {
                                progressAnim.animateTo(
                                    targetValue = 1f,
                                    animationSpec = tween(
                                        durationMillis = remainingMs,
                                        easing = LinearEasing,
                                    ),
                                )
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "算法 ${snapshot.session.algorithmName}${if (snapshot.session.dynamicZsm) " · 动态ZSM" else ""}",
                                    color = Color.White.copy(alpha = 0.85f),
                                    fontSize = 12.sp,
                                )
                                Text(
                                    text = "下次 KEEP ${snapshot.nextKeepRemainingSec}s",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.White.copy(alpha = 0.24f)),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(progressAnim.value.coerceIn(0.02f, 1f))
                                        .clip(RoundedCornerShape(50))
                                        .background(
                                            Brush.horizontalGradient(
                                                listOf(
                                                    Color.White.copy(alpha = 0.78f),
                                                    Color.White,
                                                ),
                                            ),
                                        ),
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TextButton(
                            text = if (snapshot.running) "断开并下线" else if (hasAccount) "启动自动认证" else "先添加账号",
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                if (!hasAccount && !snapshot.running) {
                                    onAddAccount()
                                } else {
                                    onToggleDialer()
                                }
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.textButtonColors(
                                color = Color.White,
                                textColor = Color(0xFF10141A),
                            ),
                        )

                        if (snapshot.running) {
                            TextButton(
                                text = "重新认证",
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onReauth()
                                },
                                colors = ButtonDefaults.textButtonColors(
                                    color = Color.White.copy(alpha = 0.22f),
                                    textColor = Color.White,
                                ),
                            )
                        }
                    }
                }
            }
        }

        // 2. Network & Account Metric Grid (2x2, all interactive)
        item(key = "metric_row_1") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val wifiSub = when {
                    !snapshot.wifiConnected -> "等待接入校园网"
                    !snapshot.wifiIpv4.isNullOrBlank() && phy.wifiStandardLabel.isNotEmpty() ->
                        "${phy.wifiStandardLabel} · ${snapshot.wifiIpv4}"
                    !snapshot.wifiIpv4.isNullOrBlank() -> snapshot.wifiIpv4
                    else -> "等待分配 IPv4"
                }
                MetricTile(
                    modifier = Modifier.weight(1f),
                    title = "Wi-Fi 通道",
                    value = when {
                        !snapshot.wifiConnected -> "未连接"
                        !snapshot.wifiSsid.isNullOrBlank() -> snapshot.wifiSsid
                        else -> "已连接 Wi-Fi"
                    },
                    subtitle = wifiSub,
                    onClick = onOpenDiagnostics,
                    icon = {
                        Symbol(
                            symbol = MiuixIcons.Symbol.Wlan,
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                )

                val linkValue = when {
                    snapshot.wifiConnected && phy.linkSpeedMbps > 0 -> "${phy.linkSpeedMbps} Mbps"
                    snapshot.cellularConnected -> "蜂窝已隔离"
                    else -> "未连接"
                }
                val linkSub = when {
                    snapshot.wifiConnected && phy.bandLabel.isNotEmpty() ->
                        "${phy.bandLabel} · ${if (snapshot.dualNetworkWifiPinned) "蜂窝已隔离" else phy.signalQualityLabel}"
                    snapshot.dualNetworkWifiPinned -> "认证仅走 Wi-Fi"
                    else -> "无蜂窝干扰"
                }
                MetricTile(
                    modifier = Modifier.weight(1f),
                    title = if (snapshot.wifiConnected && phy.linkSpeedMbps > 0) "物理链路" else "蜂窝隔离",
                    value = linkValue,
                    subtitle = linkSub,
                    onClick = onOpenDiagnostics,
                    icon = {
                        Symbol(
                            symbol = MiuixIcons.Symbol.MobileNetwork,
                            contentDescription = null,
                            tint = if (phy.is24Ghz) Color(0xFFE08A1E) else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                )
            }
        }

        item(key = "metric_row_2") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MetricTile(
                    modifier = Modifier.weight(1f),
                    title = "当前账号",
                    value = settings.activeAccount?.let { it.label.ifBlank { maskAccount(it.user) } } ?: "未配置",
                    subtitle = if (settings.accounts.size > 1) "共 ${settings.accounts.size} 个账号 · 切换" else "点击管理账号",
                    onClick = onOpenAccounts,
                    icon = {
                        Symbol(
                            symbol = MiuixIcons.Symbol.Profile,
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                )
                MetricTile(
                    modifier = Modifier.weight(1f),
                    title = "KEEP 心跳",
                    value = "${snapshot.keepSuccessCount} 次",
                    subtitle = when {
                        snapshot.lastKeepAtMs > 0L && avgHeartbeatMs != null ->
                            "${formatHeartbeatShortTime(snapshot.lastKeepAtMs)} · ${avgHeartbeatMs}ms"
                        snapshot.lastKeepAtMs > 0L -> "上次 ${formatHeartbeatShortTime(snapshot.lastKeepAtMs)} · 查看"
                        snapshot.session.userIp.isNotEmpty() -> "IP ${snapshot.session.userIp} · 查看"
                        else -> "点击查看记录"
                    },
                    onClick = onOpenHeartbeatHistory,
                    icon = {
                        Symbol(
                            symbol = MiuixIcons.Symbol.Battery,
                            contentDescription = null,
                            tint = Color(0xFF00B578),
                            modifier = Modifier.size(20.dp),
                        )
                    },
                )
            }
        }

        // 4. System Keepalive Optimization Reminder
        if (isBatteryOptimized) {
            item(key = "battery_opt_hint") {
                SmallTitle(text = "后台保活建议")
                Card(modifier = Modifier.fillMaxWidth()) {
                    ArrowPreference(
                        title = "忽略电池优化（推荐）",
                        summary = "防止 $romShortName 息屏冻结中断 KEEP 心跳导致校园网掉线",
                        onClick = onOpenBatteryOpt,
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroMiniPill(text: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.18f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = text,
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun MetricTile(
    title: String,
    value: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    icon: @Composable () -> Unit,
) {
    Card(
        modifier = modifier,
        onClick = onClick,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                icon()
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = title,
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            Text(
                text = value,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
            )
        }
    }
}

private fun formatSessionUptime(durationMs: Long): String {
    val totalSec = (durationMs / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) "%02d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

private fun maskAccount(user: String): String {
    if (user.length <= 4) return user
    return user.take(3) + "****" + user.takeLast(2)
}
