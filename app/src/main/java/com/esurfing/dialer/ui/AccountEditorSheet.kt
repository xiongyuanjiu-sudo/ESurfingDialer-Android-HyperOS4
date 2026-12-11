package com.esurfing.dialer.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.esurfing.dialer.data.AccountProfile
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun AccountEditorSheet(
    show: Boolean,
    initial: AccountProfile,
    detectedWifiMac: String?,
    backdrop: Backdrop?,
    onDismiss: () -> Unit,
    onSave: (AccountProfile) -> Unit,
) {
    var label by remember(initial.id, show) { mutableStateOf(initial.label) }
    var user by remember(initial.id, show) { mutableStateOf(initial.user) }
    var password by remember(initial.id, show) { mutableStateOf(initial.password) }
    var smsCode by remember(initial.id, show) { mutableStateOf(initial.smsCode) }
    var portalAutoLogin by remember(initial.id, show) { mutableStateOf(initial.portalAutoLogin) }
    var portalUrl by remember(initial.id, show) { mutableStateOf(initial.portalUrl) }
    var portalUser by remember(initial.id, show) { mutableStateOf(initial.portalUser) }
    var portalPassword by remember(initial.id, show) { mutableStateOf(initial.portalPassword) }
    var portalMac by remember(initial.id, show, detectedWifiMac) {
        mutableStateOf(
            if (initial.portalMac.isNotBlank()) initial.portalMac
            else if (initial.user.isBlank() && !detectedWifiMac.isNullOrBlank()) detectedWifiMac
            else "",
        )
    }
    var showAdvancedPortal by remember(initial.id, show) {
        mutableStateOf(
            initial.portalAutoLogin ||
                initial.portalUser.isNotBlank() ||
                initial.portalPassword.isNotBlank() ||
                initial.portalMac.isNotBlank(),
        )
    }

    val isWuyiPreset = portalAutoLogin && portalUrl.contains("172.17.18.2")

    GlassBottomSheet(
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = if (initial.user.isEmpty()) "添加校园网账号" else "编辑校园网账号",
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "一键校园预设",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(
                    text = "纯天翼（无网页）",
                    onClick = {
                        portalAutoLogin = false
                        portalUrl = ""
                        showAdvancedPortal = false
                        if (label.isBlank() || label == "五邑大学校园网") {
                            label = "天翼校园网"
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = if (!portalAutoLogin) {
                        ButtonDefaults.textButtonColorsPrimary()
                    } else {
                        ButtonDefaults.textButtonColors()
                    },
                )
                TextButton(
                    text = "五邑大学（含网页）",
                    onClick = {
                        portalAutoLogin = true
                        portalUrl = AccountProfile.WUYI_PORTAL_URL
                        showAdvancedPortal = true
                        if (portalMac.isBlank() && !detectedWifiMac.isNullOrBlank()) {
                            portalMac = detectedWifiMac
                        }
                        if (label.isBlank() || label == "天翼校园网") {
                            label = "五邑大学校园网"
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = if (isWuyiPreset) {
                        ButtonDefaults.textButtonColorsPrimary()
                    } else {
                        ButtonDefaults.textButtonColors()
                    },
                )
            }

            Text(
                text = "一、天翼校园网客户端账密（CCTP 认证）",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 4.dp),
            )
            TextField(
                value = label,
                onValueChange = { label = it },
                label = "备注名称（如 五邑大学校园网）",
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            TextField(
                value = user,
                onValueChange = { user = it },
                label = "天翼客户端账号（宽带账号 / 手机号）",
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            TextField(
                value = password,
                onValueChange = { password = it },
                label = "天翼客户端登录密码",
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            TextField(
                value = smsCode,
                onValueChange = { smsCode = it },
                label = "预设短信验证码（一般留空，需要时自动弹窗）",
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            SwitchPreference(
                title = "启用网页 Portal 认证（H3C）",
                summary = if (portalAutoLogin) {
                    "已开启 · 先自动通过网页 Portal 登录，再自动完成天翼客户端认证（仅五邑大学已完整适配）"
                } else {
                    "默认关闭（仅进行天翼客户端认证）。网页自动登录目前仅针对五邑大学适配，其他高校请按需填写本校 Portal 地址测试"
                },
                checked = portalAutoLogin,
                onCheckedChange = { enabled ->
                    portalAutoLogin = enabled
                    if (enabled) {
                        if (portalUrl.isBlank()) {
                            portalUrl = AccountProfile.WUYI_PORTAL_URL
                        }
                        if (portalMac.isBlank() && !detectedWifiMac.isNullOrBlank()) {
                            portalMac = detectedWifiMac
                        }
                        showAdvancedPortal = true
                    }
                },
            )

            if (portalAutoLogin) {
                Text(
                    text = "二、网页认证登录账密（H3C Portal）",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 2.dp),
                )
                Text(
                    text = "以下为五邑大学等校园网「网页认证」的独立登录账号与密码。若网页认证账密与上方天翼客户端账密不同，请务必在此填写；若完全相同则留空自动复用。",
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                TextField(
                    value = portalUrl,
                    onValueChange = { portalUrl = it },
                    label = "网页认证 Portal 地址（五邑大学已默认填入）",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (showAdvancedPortal) {
                    TextField(
                        value = portalUser,
                        onValueChange = { portalUser = it },
                        label = "网页认证账号（如校园网学号；留空同上方）",
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextField(
                        value = portalPassword,
                        onValueChange = { portalPassword = it },
                        label = "网页认证密码（留空则复用上方密码）",
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextField(
                        value = portalMac,
                        onValueChange = { portalMac = it },
                        label = if (!detectedWifiMac.isNullOrBlank()) {
                            "设备 Wi-Fi MAC（已自动识别 $detectedWifiMac）"
                        } else {
                            "设备 Wi-Fi MAC（留空自动获取本机或网关回传 MAC）"
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (!detectedWifiMac.isNullOrBlank() && !portalMac.equals(detectedWifiMac, ignoreCase = true)) {
                        TextButton(
                            text = "一键填入本机 Wi-Fi MAC ($detectedWifiMac)",
                            onClick = { portalMac = detectedWifiMac },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else if (detectedWifiMac.isNullOrBlank()) {
                        Text(
                            text = "说明：认证时会自动优先读取本机 Wi-Fi MAC 及校园网网关跳转参数中的真实 MAC；若 Android 14+ 隐私策略限制本地读取且网关未下发，也可从「系统设置 → WLAN 详情 → 设备 MAC」复制填入。",
                            fontSize = 11.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
                TextButton(
                    text = if (showAdvancedPortal) "收起网页认证独立账密" else "展开网页认证独立账密",
                    onClick = { showAdvancedPortal = !showAdvancedPortal },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TextButton(
                    text = "取消",
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = "保存账号",
                    enabled = user.isNotBlank() && password.isNotBlank(),
                    onClick = {
                        onSave(
                            initial.copy(
                                label = label.trim(),
                                user = user.trim(),
                                password = password,
                                smsCode = smsCode.trim(),
                                portalAutoLogin = portalAutoLogin,
                                portalUrl = portalUrl.trim(),
                                portalUser = portalUser.trim(),
                                portalPassword = portalPassword,
                                portalMac = portalMac.trim(),
                            ),
                        )
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }
}
