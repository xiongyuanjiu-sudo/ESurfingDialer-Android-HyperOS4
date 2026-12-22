package com.esurfing.dialer.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import android.content.Intent
import android.provider.Settings
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.esurfing.dialer.R
import com.esurfing.dialer.core.engine.DialerPhase
import com.esurfing.dialer.core.engine.DialerSnapshot
import com.esurfing.dialer.data.AppSettings
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Activity
import top.yukonga.miuix.kmp.icon.symbol.MobileNetwork
import top.yukonga.miuix.kmp.icon.symbol.Profile
import top.yukonga.miuix.kmp.icon.symbol.Wlan
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.theme.MiuixTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    snapshot: DialerSnapshot,
    settings: AppSettings,
    romShortName: String,
    contentPadding: PaddingValues,
    onToggleDialer: () -> Unit,
    onReauth: () -> Unit,
    onChangeIp: () -> Unit,
    onOpenAccounts: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenHeartbeatHistory: () -> Unit,
    onAddAccount: () -> Unit,
    onOpenBatteryOpt: () -> Unit,
    isBatteryOptimized: Boolean,
) {
    val haptic = LocalHapticFeedback.current
    val appColors = LocalAppColors.current
    val hasAccount = settings.activeAccount != null
    val phy = snapshot.wifiPhy

    val heroGradient = heroGradientFor(snapshot.phase)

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

    val batteryOptSummary = stringResource(R.string.home_battery_opt_summary, romShortName)
    var showChangeIpConfirm by remember { mutableStateOf(false) }
    val context = LocalContext.current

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
                    .clip(AppShapes.hero)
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
                                fontSize = AppType.HeroTitle,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }

                        val badgeText = when {
                            uptimeText != null -> stringResource(R.string.home_badge_online, uptimeText)
                            snapshot.dualNetworkWifiPinned -> stringResource(R.string.home_badge_dual)
                            else -> null
                        }
                        if (badgeText != null) {
                            Box(
                                modifier = Modifier
                                    .clip(AppShapes.pill)
                                    .background(Color.Black.copy(alpha = 0.22f))
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = badgeText,
                                    color = Color.White,
                                    fontSize = AppType.Caption,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    Text(
                        text = snapshot.detailMessage,
                        color = Color.White.copy(alpha = 0.95f),
                        fontSize = AppType.Body,
                    )

                    // Compact frosted telemetry strip when Wi-Fi is connected
                    if (snapshot.wifiConnected && (phy.hasValidTelemetry || avgHeartbeatMs != null || snapshot.dualNetworkWifiPinned)) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (phy.bandLabel.isNotEmpty() || phy.linkSpeedMbps > 0) {
                                val text = when {
                                    phy.bandLabel.isNotEmpty() && phy.linkSpeedMbps > 0 ->
                                        stringResource(R.string.home_pill_band_speed, phy.bandLabel, phy.linkSpeedMbps)
                                    phy.bandLabel.isNotEmpty() -> phy.bandLabel
                                    else -> stringResource(R.string.home_pill_speed_only, phy.linkSpeedMbps)
                                }
                                HeroMiniPill(text = text)
                            }
                            if (phy.rssiDbm > -120) {
                                HeroMiniPill(
                                    text = stringResource(R.string.home_pill_rssi, phy.rssiDbm, phy.signalQualityLabel),
                                )
                            }
                            if (avgHeartbeatMs != null) {
                                HeroMiniPill(
                                    text = stringResource(R.string.home_pill_avg_latency, avgHeartbeatMs),
                                )
                            } else if (snapshot.dualNetworkWifiPinned) {
                                HeroMiniPill(text = stringResource(R.string.home_pill_cellular_isolated))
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
                        val algoText = if (snapshot.session.dynamicZsm) {
                            stringResource(R.string.home_hero_algo_dynamic, snapshot.session.algorithmName)
                        } else {
                            stringResource(R.string.home_hero_algo, snapshot.session.algorithmName)
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = algoText,
                                    color = Color.White.copy(alpha = 0.95f),
                                    fontSize = AppType.Caption,
                                )
                                Text(
                                    text = stringResource(R.string.home_hero_next_keep, snapshot.nextKeepRemainingSec),
                                    color = Color.White,
                                    fontSize = AppType.Caption,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(AppShapes.pill)
                                    .background(Color.White.copy(alpha = 0.24f)),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(progressAnim.value.coerceIn(0.02f, 1f))
                                        .clip(AppShapes.pill)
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

                    // Primary action is non-destructive: re-auth while running, start/connect otherwise.
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (snapshot.running) {
                            TextButton(
                                text = stringResource(R.string.action_reauth),
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onReauth()
                                },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.textButtonColors(
                                    color = Color.White,
                                    textColor = Color(0xFF10141A),
                                ),
                            )
                            TextButton(
                                text = if (snapshot.ipRenewRunning) {
                                    stringResource(R.string.change_ip_running)
                                } else {
                                    stringResource(R.string.action_change_ip)
                                },
                                enabled = !snapshot.ipRenewRunning,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    showChangeIpConfirm = true
                                },
                                colors = ButtonDefaults.textButtonColors(
                                    color = Color.White.copy(alpha = 0.22f),
                                    textColor = Color.White,
                                ),
                            )
                            TextButton(
                                text = stringResource(R.string.action_safe_offline),
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onToggleDialer()
                                },
                                colors = ButtonDefaults.textButtonColors(
                                    color = Color.White.copy(alpha = 0.22f),
                                    textColor = Color.White,
                                ),
                            )
                        } else {
                            TextButton(
                                text = if (hasAccount) {
                                    stringResource(R.string.home_action_start)
                                } else {
                                    stringResource(R.string.home_action_add_account)
                                },
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    if (!hasAccount) onAddAccount() else onToggleDialer()
                                },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.textButtonColors(
                                    color = Color.White,
                                    textColor = Color(0xFF10141A),
                                ),
                            )
                        }
                    }
                    if (snapshot.ipRenewMessage.isNotBlank()) {
                        Text(
                            text = snapshot.ipRenewMessage,
                            color = Color.White.copy(alpha = 0.92f),
                            fontSize = AppType.Caption,
                        )
                    }
                    if (snapshot.ipRenewNeedsManualAction) {
                        TextButton(
                            text = stringResource(R.string.change_ip_open_wifi_panel),
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(Settings.Panel.ACTION_WIFI).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                }.onFailure {
                                    runCatching {
                                        context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.textButtonColors(
                                color = Color.White,
                                textColor = Color(0xFF10141A),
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
                    !snapshot.wifiConnected -> stringResource(R.string.home_wifi_waiting_campus)
                    !snapshot.wifiIpv4.isNullOrBlank() && phy.wifiStandardLabel.isNotEmpty() ->
                        stringResource(R.string.home_wifi_sub_standard_ip, phy.wifiStandardLabel, snapshot.wifiIpv4)
                    !snapshot.wifiIpv4.isNullOrBlank() -> snapshot.wifiIpv4
                    else -> stringResource(R.string.home_wifi_waiting_ipv4)
                }
                MetricTile(
                    modifier = Modifier.weight(1f),
                    title = stringResource(R.string.home_tile_wifi_title),
                    value = when {
                        !snapshot.wifiConnected -> stringResource(R.string.common_not_connected)
                        !snapshot.wifiSsid.isNullOrBlank() -> snapshot.wifiSsid
                        else -> stringResource(R.string.home_wifi_connected_generic)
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
                    snapshot.wifiConnected && phy.linkSpeedMbps > 0 ->
                        stringResource(R.string.home_link_value_speed, phy.linkSpeedMbps)
                    snapshot.cellularConnected -> stringResource(R.string.home_pill_cellular_isolated)
                    else -> stringResource(R.string.common_not_connected)
                }
                val linkSub = when {
                    snapshot.wifiConnected && phy.bandLabel.isNotEmpty() -> {
                        val quality = if (snapshot.dualNetworkWifiPinned) {
                            stringResource(R.string.home_pill_cellular_isolated)
                        } else {
                            phy.signalQualityLabel
                        }
                        stringResource(R.string.home_link_sub_band_quality, phy.bandLabel, quality)
                    }
                    snapshot.dualNetworkWifiPinned -> stringResource(R.string.home_link_sub_wifi_only)
                    else -> stringResource(R.string.home_link_sub_no_cellular)
                }
                MetricTile(
                    modifier = Modifier.weight(1f),
                    title = if (snapshot.wifiConnected && phy.linkSpeedMbps > 0) {
                        stringResource(R.string.home_tile_link_title)
                    } else {
                        stringResource(R.string.home_tile_cellular_title)
                    },
                    value = linkValue,
                    subtitle = linkSub,
                    onClick = onOpenDiagnostics,
                    icon = {
                        Symbol(
                            symbol = MiuixIcons.Symbol.MobileNetwork,
                            contentDescription = null,
                            tint = if (phy.is24Ghz) appColors.warning else MiuixTheme.colorScheme.onSurfaceVariantSummary,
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
                    title = stringResource(R.string.home_tile_account_title),
                    value = settings.activeAccount?.let {
                        it.label.ifBlank { maskAccountId(it.user) }
                    } ?: stringResource(R.string.home_account_unset),
                    subtitle = if (settings.accounts.size > 1) {
                        stringResource(R.string.home_account_sub_multi, settings.accounts.size)
                    } else {
                        stringResource(R.string.home_account_sub_manage)
                    },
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
                    title = stringResource(R.string.home_tile_keep_title),
                    value = stringResource(R.string.home_keep_count, snapshot.keepSuccessCount),
                    subtitle = when {
                        snapshot.lastKeepAtMs > 0L && avgHeartbeatMs != null ->
                            stringResource(
                                R.string.home_keep_sub_last_avg,
                                formatHeartbeatShortTime(snapshot.lastKeepAtMs),
                                avgHeartbeatMs,
                            )
                        snapshot.lastKeepAtMs > 0L ->
                            stringResource(R.string.home_keep_sub_last, formatHeartbeatShortTime(snapshot.lastKeepAtMs))
                        snapshot.session.userIp.isNotEmpty() ->
                            stringResource(R.string.home_keep_sub_ip, snapshot.session.userIp)
                        else -> stringResource(R.string.home_keep_sub_empty)
                    },
                    onClick = onOpenHeartbeatHistory,
                    icon = {
                        Symbol(
                            symbol = MiuixIcons.Symbol.Activity,
                            contentDescription = null,
                            tint = appColors.success,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                )
            }
        }

        // 3. System Keepalive Optimization Reminder
        if (isBatteryOptimized) {
            item(key = "battery_opt_hint") {
                SmallTitle(text = stringResource(R.string.home_keepalive_tip_title))
                Card(modifier = Modifier.fillMaxWidth()) {
                    ArrowPreference(
                        title = stringResource(R.string.home_battery_opt_title),
                        summary = batteryOptSummary,
                        onClick = onOpenBatteryOpt,
                    )
                }
            }
        }
    }

    if (showChangeIpConfirm) {
        AppConfirmDialog(
            title = stringResource(R.string.change_ip_confirm_title),
            message = stringResource(R.string.change_ip_confirm_message),
            confirmText = stringResource(R.string.change_ip_confirm_ok),
            onConfirm = {
                showChangeIpConfirm = false
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onChangeIp()
            },
            onDismiss = { showChangeIpConfirm = false },
        )
    }
}

@Composable
private fun HeroMiniPill(text: String) {
    Box(
        modifier = Modifier
            .clip(AppShapes.pill)
            .background(Color.Black.copy(alpha = 0.22f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = text,
            color = Color.White,
            fontSize = AppType.Caption,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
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
                    fontSize = AppType.Caption,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = value,
                fontSize = AppType.Title,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                fontSize = AppType.Caption,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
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
