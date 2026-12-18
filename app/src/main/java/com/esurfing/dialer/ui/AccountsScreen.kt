package com.esurfing.dialer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.esurfing.dialer.R
import com.esurfing.dialer.core.protocol.ProtocolConstants
import com.esurfing.dialer.core.rom.RomProfile
import com.esurfing.dialer.data.AccountProfile
import com.esurfing.dialer.data.AppSettings
import com.esurfing.dialer.data.NavBarStyle
import com.esurfing.dialer.data.ThemeModeOption
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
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
    val appColors = LocalAppColors.current
    val layoutDirection = LocalLayoutDirection.current

    var ssidText by rememberSaveable(settings.allowedSsidsCsv) { mutableStateOf(settings.allowedSsidsCsv) }
    var captiveUrlText by rememberSaveable(settings.captiveUrl) { mutableStateOf(settings.captiveUrl) }
    var ssidSaved by rememberSaveable { mutableStateOf(false) }
    var captiveSaved by rememberSaveable { mutableStateOf(false) }
    var showAdvancedProtocol by rememberSaveable { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<AccountProfile?>(null) }

    LaunchedEffect(ssidSaved) {
        if (ssidSaved) {
            delay(1800)
            ssidSaved = false
        }
    }
    LaunchedEffect(captiveSaved) {
        if (captiveSaved) {
            delay(1800)
            captiveSaved = false
        }
    }

    val ssidDirty = ssidText.trim() != settings.allowedSsidsCsv
    val captiveNormalized = captiveUrlText.trim().ifEmpty { ProtocolConstants.DEFAULT_CAPTIVE_URL }
    val captiveDirty = captiveNormalized != settings.captiveUrl

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 28.dp,
            start = contentPadding.calculateStartPadding(layoutDirection) + 16.dp,
            end = contentPadding.calculateEndPadding(layoutDirection) + 16.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. Multi-Account Management with Wuyi University Quick-Add
        item(key = "accounts_card") {
            SmallTitle(text = stringResource(R.string.accounts_section_title))
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (settings.accounts.isEmpty()) {
                        Text(
                            text = stringResource(R.string.accounts_empty_hint),
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            fontSize = AppType.Footnote,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp),
                        )
                    } else {
                        settings.accounts.forEachIndexed { index, acc ->
                            val isActive = acc.id == settings.activeAccount?.id
                            if (index > 0) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    thickness = 0.5.dp,
                                )
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = acc.label.ifBlank { maskAccountId(acc.user) },
                                        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (isActive) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                                        fontSize = AppType.BodyStrong,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    if (isActive) {
                                        Box(
                                            modifier = Modifier
                                                .clip(AppShapes.pill)
                                                .background(MiuixTheme.colorScheme.primaryContainer)
                                                .padding(horizontal = 8.dp, vertical = 2.dp),
                                        ) {
                                            Text(
                                                text = stringResource(R.string.accounts_badge_current),
                                                fontSize = AppType.Micro,
                                                fontWeight = FontWeight.Medium,
                                                color = MiuixTheme.colorScheme.onPrimaryContainer,
                                            )
                                        }
                                    }
                                }
                                val tag = when {
                                    acc.portalAutoLogin && acc.portalUrl.contains("172.17.18.2") ->
                                        stringResource(R.string.accounts_tag_wuyi_portal)
                                    acc.portalAutoLogin -> stringResource(R.string.accounts_tag_portal)
                                    else -> stringResource(R.string.accounts_tag_cctp_only)
                                }
                                Text(
                                    text = "${maskAccountId(acc.user)} $tag",
                                    fontSize = AppType.Caption,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(
                                    modifier = Modifier.padding(top = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (!isActive) {
                                        TextButton(
                                            text = stringResource(R.string.action_switch),
                                            onClick = { onSelectAccount(acc.id) },
                                        )
                                    }
                                    TextButton(
                                        text = stringResource(R.string.action_edit),
                                        onClick = { onEditAccount(acc) },
                                    )
                                    TextButton(
                                        text = stringResource(R.string.action_delete),
                                        onClick = { pendingDelete = acc },
                                        colors = ButtonDefaults.textButtonColors(textColor = appColors.danger),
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
                            text = stringResource(R.string.accounts_add_cctp),
                            onClick = onAddAccount,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                        )
                        TextButton(
                            text = stringResource(R.string.accounts_add_wuyi),
                            onClick = onAddWuyiAccount,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // 2. Combinable Multi-Layer Keepalive Matrix
        item(key = "keepalive_matrix_card") {
            SmallTitle(text = stringResource(R.string.keepalive_section_title))
            Card(modifier = Modifier.fillMaxWidth()) {
                SwitchPreference(
                    title = stringResource(R.string.keepalive_vpn_title),
                    summary = when {
                        vpnKeepAliveActive -> stringResource(R.string.keepalive_vpn_summary_running)
                        settings.keepAliveVpnEnabled -> stringResource(R.string.keepalive_vpn_summary_enabled)
                        else -> stringResource(R.string.keepalive_vpn_summary_off)
                    },
                    checked = settings.keepAliveVpnEnabled,
                    onCheckedChange = onToggleVpnKeepAlive,
                )
                SwitchPreference(
                    title = stringResource(R.string.keepalive_wifilock_title),
                    summary = stringResource(R.string.keepalive_wifilock_summary),
                    checked = settings.keepAliveWifiLock,
                    onCheckedChange = { enabled ->
                        onUpdateSettings { it.copy(keepAliveWifiLock = enabled) }
                    },
                )
                SwitchPreference(
                    title = stringResource(R.string.keepalive_watchdog_title),
                    summary = stringResource(R.string.keepalive_watchdog_summary),
                    checked = settings.keepAliveWatchdogEnabled,
                    onCheckedChange = { enabled ->
                        onUpdateSettings { it.copy(keepAliveWatchdogEnabled = enabled) }
                    },
                )
                SwitchPreference(
                    title = stringResource(R.string.keepalive_wakelock_title),
                    summary = stringResource(R.string.keepalive_wakelock_summary),
                    checked = settings.keepScreenOffWakeLock,
                    onCheckedChange = { enabled ->
                        onUpdateSettings { it.copy(keepScreenOffWakeLock = enabled) }
                    },
                )
                SwitchPreference(
                    title = stringResource(R.string.keepalive_boot_title),
                    summary = stringResource(R.string.keepalive_boot_summary),
                    checked = settings.autoStartOnBoot,
                    onCheckedChange = { enabled ->
                        onUpdateSettings { it.copy(autoStartOnBoot = enabled) }
                    },
                )
            }
        }

        // 3. Real System Permission & HyperOS Keepalive Health Check
        item(key = "permissions_card") {
            SmallTitle(text = stringResource(R.string.permissions_section_title))
            Card(modifier = Modifier.fillMaxWidth()) {
                ArrowPreference(
                    title = stringResource(R.string.perm_notification_title),
                    summary = if (hasNotificationPermission) {
                        stringResource(R.string.perm_notification_granted)
                    } else {
                        stringResource(R.string.perm_notification_denied)
                    },
                    onClick = onRequestNotificationPermission,
                )
                ArrowPreference(
                    title = stringResource(R.string.perm_location_title),
                    summary = if (hasLocationPermission) {
                        currentWifiSsid?.let { stringResource(R.string.perm_location_granted_ssid, it) }
                            ?: stringResource(R.string.perm_location_granted_no_ssid)
                    } else {
                        stringResource(R.string.perm_location_denied)
                    },
                    onClick = onRequestLocationPermission,
                )
                ArrowPreference(
                    title = stringResource(R.string.perm_battery_title),
                    summary = if (isIgnoringBatteryOpt) {
                        stringResource(R.string.perm_battery_granted)
                    } else {
                        stringResource(R.string.perm_battery_denied)
                    },
                    onClick = onOpenBatteryOpt,
                )
                ArrowPreference(
                    title = stringResource(R.string.perm_autostart_title, romProfile.family.shortName),
                    summary = stringResource(R.string.perm_autostart_summary, romProfile.fullTitle),
                    onClick = onOpenRomAutoStart,
                )
                ArrowPreference(
                    title = stringResource(R.string.perm_battery_saver_title, romProfile.family.shortName),
                    summary = stringResource(R.string.perm_battery_saver_summary),
                    onClick = onOpenRomBatterySaver,
                )
                ArrowPreference(
                    title = stringResource(R.string.perm_app_details_title),
                    summary = stringResource(R.string.perm_app_details_summary),
                    onClick = onOpenAppDetails,
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.rom_guide_title, romProfile.fullTitle),
                        fontSize = AppType.Footnote,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    romProfile.guideSteps.forEach { step ->
                        Text(
                            text = step,
                            fontSize = AppType.Caption,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }

        // 4. Wi-Fi Auto-Detection Policies
        item(key = "policy_card") {
            SmallTitle(text = stringResource(R.string.policy_section_title))
            Card(modifier = Modifier.fillMaxWidth()) {
                SwitchPreference(
                    title = stringResource(R.string.policy_reauth_title),
                    summary = stringResource(R.string.policy_reauth_summary),
                    checked = settings.reauthOnIpChange,
                    onCheckedChange = { enabled ->
                        onUpdateSettings { it.copy(reauthOnIpChange = enabled) }
                    },
                )
                SwitchPreference(
                    title = stringResource(R.string.policy_ssid_title),
                    summary = if (!hasLocationPermission && settings.ssidFilterEnabled) {
                        stringResource(R.string.policy_ssid_summary_no_perm)
                    } else {
                        stringResource(R.string.policy_ssid_summary)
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
                            onValueChange = {
                                ssidText = it
                                ssidSaved = false
                            },
                            label = stringResource(R.string.policy_ssid_field_label),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TextButton(
                                text = if (ssidSaved) {
                                    stringResource(R.string.common_saved)
                                } else {
                                    stringResource(R.string.policy_ssid_save)
                                },
                                onClick = {
                                    onUpdateSettings { it.copy(allowedSsidsCsv = ssidText.trim()) }
                                    ssidSaved = true
                                },
                                enabled = ssidDirty,
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                            )
                            TextButton(
                                text = if (!currentWifiSsid.isNullOrBlank()) {
                                    stringResource(R.string.policy_ssid_fill_current)
                                } else {
                                    stringResource(R.string.policy_ssid_request_perm)
                                },
                                onClick = {
                                    if (!currentWifiSsid.isNullOrBlank()) {
                                        val existing = ssidText
                                            .split(",", ";", "\n")
                                            .map { it.trim() }
                                            .filter { it.isNotEmpty() }
                                            .toMutableSet()
                                        existing.add(currentWifiSsid)
                                        val merged = existing.joinToString(",")
                                        ssidText = merged
                                        onUpdateSettings { it.copy(allowedSsidsCsv = merged) }
                                        ssidSaved = true
                                    } else {
                                        onRequestLocationPermission()
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (ssidDirty) {
                            Text(
                                text = stringResource(R.string.common_unsaved_hint),
                                fontSize = AppType.Caption,
                                color = appColors.warning,
                            )
                        }
                    }
                }
            }
        }

        // 5. Appearance Settings (protocol & debug internals collapsed behind a toggle)
        item(key = "protocol_appearance_card") {
            SmallTitle(text = stringResource(R.string.appearance_section_title))
            Card(modifier = Modifier.fillMaxWidth()) {
                val themeItems = remember { ThemeModeOption.entries.map { it.label } }
                OverlayDropdownPreference(
                    title = stringResource(R.string.appearance_theme_title),
                    items = themeItems,
                    selectedIndex = ThemeModeOption.entries.indexOf(settings.themeMode),
                    onSelectedIndexChange = { idx ->
                        onUpdateSettings { it.copy(themeMode = ThemeModeOption.entries[idx]) }
                    },
                )
                val navItems = remember { NavBarStyle.entries.map { it.label } }
                OverlayDropdownPreference(
                    title = stringResource(R.string.appearance_navbar_title),
                    items = navItems,
                    selectedIndex = NavBarStyle.entries.indexOf(settings.navBarStyle),
                    onSelectedIndexChange = { idx ->
                        onUpdateSettings { it.copy(navBarStyle = NavBarStyle.entries[idx]) }
                    },
                )
                if (settings.navBarStyle == NavBarStyle.GLASS) {
                    SwitchPreference(
                        title = stringResource(R.string.appearance_blur_title),
                        summary = stringResource(R.string.appearance_blur_summary),
                        checked = settings.enableBlur,
                        onCheckedChange = { enabled ->
                            onUpdateSettings { it.copy(enableBlur = enabled) }
                        },
                    )
                }
                TextButton(
                    text = if (showAdvancedProtocol) {
                        stringResource(R.string.appearance_advanced_collapse)
                    } else {
                        stringResource(R.string.appearance_advanced_expand)
                    },
                    onClick = { showAdvancedProtocol = !showAdvancedProtocol },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                )
                if (showAdvancedProtocol) {
                    val uaValues = remember {
                        listOf(
                            ProtocolConstants.DEFAULT_USER_AGENT,
                            ProtocolConstants.DEFAULT_LEGACY_USER_AGENT,
                        )
                    }
                    val uaLabels = listOf(
                        stringResource(R.string.appearance_ua_option_new),
                        stringResource(R.string.appearance_ua_option_legacy),
                    )
                    val uaSelected = uaValues.indexOf(settings.userAgent).coerceAtLeast(0)
                    OverlayDropdownPreference(
                        title = stringResource(R.string.appearance_ua_title),
                        summary = if (uaSelected == 0) {
                            stringResource(R.string.appearance_ua_summary_new)
                        } else {
                            stringResource(R.string.appearance_ua_summary_legacy)
                        },
                        items = uaLabels,
                        selectedIndex = uaSelected,
                        onSelectedIndexChange = { idx ->
                            onUpdateSettings { it.copy(userAgent = uaValues[idx]) }
                        },
                    )
                    SwitchPreference(
                        title = stringResource(R.string.appearance_debug_log_title),
                        summary = stringResource(R.string.appearance_debug_log_summary),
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
                            onValueChange = {
                                captiveUrlText = it
                                captiveSaved = false
                            },
                            label = stringResource(R.string.appearance_captive_label),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TextButton(
                                text = if (captiveSaved) {
                                    stringResource(R.string.common_saved)
                                } else {
                                    stringResource(R.string.appearance_captive_save)
                                },
                                onClick = {
                                    captiveUrlText = captiveNormalized
                                    onUpdateSettings { it.copy(captiveUrl = captiveNormalized) }
                                    captiveSaved = true
                                },
                                enabled = captiveDirty,
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                            )
                            TextButton(
                                text = stringResource(R.string.appearance_captive_reset),
                                onClick = {
                                    captiveUrlText = ProtocolConstants.DEFAULT_CAPTIVE_URL
                                    onUpdateSettings { it.copy(captiveUrl = ProtocolConstants.DEFAULT_CAPTIVE_URL) }
                                    captiveSaved = true
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (captiveDirty) {
                            Text(
                                text = stringResource(R.string.common_unsaved_hint),
                                fontSize = AppType.Caption,
                                color = appColors.warning,
                            )
                        }
                    }
                }
            }
        }
    }

    pendingDelete?.let { acc ->
        AppConfirmDialog(
            title = stringResource(R.string.accounts_delete_title),
            message = stringResource(
                R.string.accounts_delete_message,
                acc.label.ifBlank { maskAccountId(acc.user) },
            ),
            confirmText = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = {
                onDeleteAccount(acc.id)
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null },
        )
    }
}
