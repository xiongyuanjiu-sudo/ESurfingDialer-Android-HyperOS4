package com.esurfing.dialer.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.esurfing.dialer.core.protocol.ProtocolConstants
import com.esurfing.dialer.core.rom.RomProfile
import com.esurfing.dialer.data.AccountProfile
import com.esurfing.dialer.data.AppSettings
import com.esurfing.dialer.data.NavBarStyle
import com.esurfing.dialer.data.ThemeModeOption
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun AccountsScreen(
    settings: AppSettings,
    romProfile: RomProfile,
    currentWifiSsid: String?,
    vpnKeepAliveActive: Boolean,
    hasNotificationPermission: Boolean,
    hasLocationPermission: Boolean,
    isIgnoringBatteryOpt: Boolean,
    contentPadding: PaddingValues,
    onSelectAccount: (String) -> Unit,
    onAddWuyiAccount: () -> Unit,
    onAddAccount: () -> Unit,
    onEditAccount: (AccountProfile) -> Unit,
    onDeleteAccount: (String) -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onToggleVpnKeepAlive: (Boolean) -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onRequestLocationPermission: () -> Unit,
    onOpenBatteryOpt: () -> Unit,
    onOpenRomAutoStart: () -> Unit,
    onOpenRomBatterySaver: () -> Unit,
    onOpenAppDetails: () -> Unit,
) {
    var ssidText by remember(settings.allowedSsidsCsv) { mutableStateOf(settings.allowedSsidsCsv) }
    var captiveUrlText by remember(settings.captiveUrl) { mutableStateOf(settings.captiveUrl) }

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
        // 1. Multi-Account Management with Wuyi University Quick-Add
        item(key = "accounts_card") {
            SmallTitle(text = "校园网账号（硬件级加密存储）")
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (settings.accounts.isEmpty()) {
                        Text(
                            text = "尚未添加校园网账号。默认支持纯天翼客户端自动认证；五邑大学用户可选带网页认证的一键预设。",
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp),
                        )
                    } else {
                        settings.accounts.forEach { acc ->
                            val isActive = acc.id == settings.activeAccount?.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = (acc.label.ifBlank { acc.user }) + if (isActive) " · 当前" else "",
                                        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (isActive) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                                        fontSize = 15.sp,
                                    )
                                    val tag = when {
                                        acc.portalAutoLogin && acc.portalUrl.contains("172.17.18.2") -> " · 五邑网页认证"
                                        acc.portalAutoLogin -> " · 含网页 Portal"
                                        else -> " · 纯天翼认证"
                                    }
                                    Text(
                                        text = maskUser(acc.user) + tag,
                                        fontSize = 12.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (!isActive) {
                                        TextButton(
                                            text = "切换",
                                            onClick = { onSelectAccount(acc.id) },
                                        )
                                    }
                                    TextButton(
                                        text = "编辑",
                                        onClick = { onEditAccount(acc) },
                                    )
                                    TextButton(
                                        text = "删除",
                                        onClick = { onDeleteAccount(acc.id) },
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TextButton(
                            text = "+ 纯天翼账号",
                            onClick = onAddAccount,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                        )
                        TextButton(
                            text = "+ 五邑大学预设",
                            onClick = onAddWuyiAccount,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // 2. Combinable Multi-Layer Keepalive Matrix
        item(key = "keepalive_matrix_card") {
            SmallTitle(text = "多维保活策略（可自由组合）")
            Card(modifier = Modifier.fillMaxWidth()) {
                SwitchPreference(
                    title = "本地虚拟 VPN 通道保活（强力防杀）",
                    summary = when {
                        vpnKeepAliveActive -> "运行中 · 零流量独立占位通道，不影响网速与 Wi-Fi 认证"
                        settings.keepAliveVpnEnabled -> "已启用 · 启动认证服务后自动建立零流量保活通道（若与其他 VPN 冲突可关闭）"
                        else -> "通过零流量本地 TUN 提升澎湃后台优先级，重度杀后台时推荐叠加开启"
                    },
                    checked = settings.keepAliveVpnEnabled,
                    onCheckedChange = onToggleVpnKeepAlive,
                )
                SwitchPreference(
                    title = "Wi-Fi 按需防休眠锁（低功耗）",
                    summary = "仅连 Wi-Fi 时按需持有，断开即释放",
                    checked = settings.keepAliveWifiLock,
                    onCheckedChange = { enabled ->
                        onUpdateSettings { it.copy(keepAliveWifiLock = enabled) }
                    },
                )
                SwitchPreference(
                    title = "双引擎自愈守护（Alarm + JobScheduler）",
                    summary = "Alarm + JobScheduler 双通道巡检与划卡快拉",
                    checked = settings.keepAliveWatchdogEnabled,
                    onCheckedChange = { enabled ->
                        onUpdateSettings { it.copy(keepAliveWatchdogEnabled = enabled) }
                    },
                )
                SwitchPreference(
                    title = "息屏常驻 CPU 唤醒锁（默认无需开启）",
                    summary = "默认已用瞬时锁，仅极端断网机型开启",
                    checked = settings.keepScreenOffWakeLock,
                    onCheckedChange = { enabled ->
                        onUpdateSettings { it.copy(keepScreenOffWakeLock = enabled) }
                    },
                )
                SwitchPreference(
                    title = "开机自启保活服务",
                    summary = "重启后自动恢复后台 Wi-Fi 监听",
                    checked = settings.autoStartOnBoot,
                    onCheckedChange = { enabled ->
                        onUpdateSettings { it.copy(autoStartOnBoot = enabled) }
                    },
                )
            }
        }

        // 3. Real System Permission & HyperOS Keepalive Health Check
        item(key = "permissions_card") {
            SmallTitle(text = "系统权限与保活体检")
            Card(modifier = Modifier.fillMaxWidth()) {
                ArrowPreference(
                    title = "通知栏保活权限",
                    summary = if (hasNotificationPermission) "已授权 · 前台服务常驻状态栏显示实时心跳" else "未授权 · 点击开启以防前台服务被系统回收",
                    onClick = onRequestNotificationPermission,
                )
                ArrowPreference(
                    title = "读取 Wi-Fi 名称（精确定位）",
                    summary = if (hasLocationPermission) {
                        "已授权" + (currentWifiSsid?.let { " · 当前 Wi-Fi：$it" } ?: " · 当前未连 Wi-Fi")
                    } else {
                        "未授权 · 仅在需要显示 Wi-Fi 名称或启用 SSID 白名单时才需开启"
                    },
                    onClick = onRequestLocationPermission,
                )
                ArrowPreference(
                    title = "忽略电池优化白名单",
                    summary = if (isIgnoringBatteryOpt) "已开启 · 息屏后可按时发送心跳" else "未开启 · 点击加入白名单防止息屏断网",
                    onClick = onOpenBatteryOpt,
                )
                ArrowPreference(
                    title = "${romProfile.family.shortName} 自启动管理",
                    summary = "直达本机「${romProfile.fullTitle}」自启动白名单页面",
                    onClick = onOpenRomAutoStart,
                )
                ArrowPreference(
                    title = "${romProfile.family.shortName} 省电策略（设为无限制）",
                    summary = "关闭后台冻结与墓碑限制，防止息屏后心跳被系统延迟",
                    onClick = onOpenRomBatterySaver,
                )
                ArrowPreference(
                    title = "系统应用详情页",
                    summary = "可检查权限、关闭「暂停未使用的应用活动」或手动管理通知",
                    onClick = onOpenAppDetails,
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "本机保活清单 · ${romProfile.fullTitle}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.primary,
                    )
                    romProfile.guideSteps.forEach { step ->
                        Text(
                            text = step,
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }

        // 4. Wi-Fi Auto-Detection Policies
        item(key = "policy_card") {
            SmallTitle(text = "Wi-Fi 自动感知与隔离策略")
            Card(modifier = Modifier.fillMaxWidth()) {
                SwitchPreference(
                    title = "切换 AP / IP 变更时自动重认证",
                    summary = "漫游切换 AP 导致内网 IP 变化时自动重连",
                    checked = settings.reauthOnIpChange,
                    onCheckedChange = { enabled ->
                        onUpdateSettings { it.copy(reauthOnIpChange = enabled) }
                    },
                )
                SwitchPreference(
                    title = "开启 Wi-Fi 名称（SSID）白名单",
                    summary = if (!hasLocationPermission && settings.ssidFilterEnabled) {
                        "提示：尚未授予定位权限，无法读取 SSID，请先在上方点击授权"
                    } else {
                        "默认通过 204 探测自动识别校园网；开启后仅对指定 Wi-Fi 触发认证"
                    },
                    checked = settings.ssidFilterEnabled,
                    onCheckedChange = { enabled ->
                        onUpdateSettings { it.copy(ssidFilterEnabled = enabled) }
                    },
                )
                if (settings.ssidFilterEnabled) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TextField(
                            value = ssidText,
                            onValueChange = { ssidText = it },
                            label = "允许的 Wi-Fi 名称（英文逗号分隔）",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TextButton(
                                text = "保存白名单",
                                onClick = {
                                    onUpdateSettings { it.copy(allowedSsidsCsv = ssidText.trim()) }
                                },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                            )
                            TextButton(
                                text = if (!currentWifiSsid.isNullOrBlank()) "填入当前 Wi-Fi" else "授权读取 Wi-Fi",
                                onClick = {
                                    if (!currentWifiSsid.isNullOrBlank()) {
                                        val existing = ssidText.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toMutableSet()
                                        existing.add(currentWifiSsid)
                                        val merged = existing.joinToString(",")
                                        ssidText = merged
                                        onUpdateSettings { it.copy(allowedSsidsCsv = merged) }
                                    } else {
                                        onRequestLocationPermission()
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }

        // 5. Protocol & Appearance Settings
        item(key = "protocol_appearance_card") {
            SmallTitle(text = "协议与外观设置")
            Card(modifier = Modifier.fillMaxWidth()) {
                val uaValues = remember {
                    listOf(
                        ProtocolConstants.DEFAULT_USER_AGENT,
                        ProtocolConstants.DEFAULT_LEGACY_USER_AGENT,
                    )
                }
                val uaLabels = remember {
                    listOf(
                        "2093 · 新版动态 ZSM v2（默认）",
                        "2089 · 旧版固定 ZSM（兼容老网关）",
                    )
                }
                val uaSelected = uaValues.indexOf(settings.userAgent).coerceAtLeast(0)
                OverlayDropdownPreference(
                    title = "客户端 User-Agent",
                    summary = if (uaSelected == 0) {
                        "CCTP/android64_vpn/2093 · 适配新网关与动态算法"
                    } else {
                        "CCTP/android64_vpn/2089 · 适配未升级旧网关"
                    },
                    items = uaLabels,
                    selectedIndex = uaSelected,
                    onSelectedIndexChange = { idx ->
                        onUpdateSettings { it.copy(userAgent = uaValues[idx]) }
                    },
                )
                val themeItems = remember { ThemeModeOption.entries.map { it.label } }
                OverlayDropdownPreference(
                    title = "主题色彩模式",
                    items = themeItems,
                    selectedIndex = ThemeModeOption.entries.indexOf(settings.themeMode),
                    onSelectedIndexChange = { idx ->
                        onUpdateSettings { it.copy(themeMode = ThemeModeOption.entries[idx]) }
                    },
                )
                val navItems = remember { NavBarStyle.entries.map { it.label } }
                OverlayDropdownPreference(
                    title = "导航栏风格",
                    items = navItems,
                    selectedIndex = NavBarStyle.entries.indexOf(settings.navBarStyle),
                    onSelectedIndexChange = { idx ->
                        onUpdateSettings { it.copy(navBarStyle = NavBarStyle.entries[idx]) }
                    },
                )
                if (settings.navBarStyle == NavBarStyle.GLASS) {
                    SwitchPreference(
                        title = "液态玻璃实时背景模糊",
                        summary = "控制底部胶囊的实时模糊效果",
                        checked = settings.enableBlur,
                        onCheckedChange = { enabled ->
                            onUpdateSettings { it.copy(enableBlur = enabled) }
                        },
                    )
                }
                SwitchPreference(
                    title = "记录详细调试日志",
                    summary = "输出请求路径与校验摘要（已脱敏）",
                    checked = settings.debugLogging,
                    onCheckedChange = { enabled ->
                        onUpdateSettings { it.copy(debugLogging = enabled) }
                    },
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextField(
                        value = captiveUrlText,
                        onValueChange = { captiveUrlText = it },
                        label = "连通性探测地址（204）",
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TextButton(
                            text = "保存地址",
                            onClick = {
                                onUpdateSettings {
                                    it.copy(captiveUrl = captiveUrlText.trim().ifEmpty { ProtocolConstants.DEFAULT_CAPTIVE_URL })
                                }
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                        )
                        TextButton(
                            text = "恢复默认",
                            onClick = {
                                captiveUrlText = ProtocolConstants.DEFAULT_CAPTIVE_URL
                                onUpdateSettings { it.copy(captiveUrl = ProtocolConstants.DEFAULT_CAPTIVE_URL) }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

private fun maskUser(user: String): String {
    if (user.length <= 4) return user
    return user.take(3) + "****" + user.takeLast(2)
}
