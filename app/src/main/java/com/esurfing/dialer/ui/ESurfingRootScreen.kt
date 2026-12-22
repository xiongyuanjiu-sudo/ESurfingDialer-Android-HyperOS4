package com.esurfing.dialer.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.esurfing.dialer.R
import com.esurfing.dialer.data.AccountProfile
import com.esurfing.dialer.data.NavBarStyle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import top.yukonga.miuix.kmp.basic.FloatingNavigationBar
import top.yukonga.miuix.kmp.basic.FloatingNavigationBarItem
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Document
import top.yukonga.miuix.kmp.icon.symbol.Profile
import top.yukonga.miuix.kmp.icon.symbol.Wlan
import top.yukonga.miuix.kmp.symbol.toImageVector

@Composable
fun ESurfingRootScreen(
    viewModel: MainViewModel,
    permissionRefreshTick: Int = 0,
    onRequestNotificationPermission: () -> Unit = {},
    onRequestLocationPermission: () -> Unit = {},
    onToggleVpnKeepAlive: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsState()
    val pendingSms by remember(viewModel) {
        viewModel.dialerSnapshot.map { it.pendingSmsVerification }.distinctUntilChanged()
    }.collectAsState(initial = false)
    val detectedWifiMac by remember(viewModel) {
        viewModel.dialerSnapshot.map { it.wifiMac }.distinctUntilChanged()
    }.collectAsState(initial = null)

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var editingAccount by remember { mutableStateOf(AccountProfile.genericPreset()) }
    var showAccountSheet by remember { mutableStateOf(false) }
    var showHeartbeatSheet by remember { mutableStateOf(false) }

    // Keeps each tab's scroll position and saveable UI state alive across tab switches.
    val saveableStateHolder = rememberSaveableStateHolder()
    // One scroll behavior per tab so a collapsed title on one tab does not leak into another.
    val scrollBehaviors = listOf(MiuixScrollBehavior(), MiuixScrollBehavior(), MiuixScrollBehavior())
    val scrollBehavior = scrollBehaviors[selectedTab.coerceIn(0, scrollBehaviors.lastIndex)]

    val useGlassBlur = settings.navBarStyle == NavBarStyle.GLASS && settings.enableBlur
    val backdrop = rememberLayerBackdrop()
    val activeBackdrop = if (useGlassBlur) backdrop else null

    val tabTitles = listOf(
        stringResource(R.string.app_name),
        stringResource(R.string.tab_accounts_title),
        stringResource(R.string.tab_diagnostics_title),
    )
    val navLabels = listOf(
        stringResource(R.string.nav_status),
        stringResource(R.string.nav_accounts),
        stringResource(R.string.nav_diagnostics),
    )
    val navIcons = remember {
        listOf(
            MiuixIcons.Symbol.Wlan.toImageVector(),
            MiuixIcons.Symbol.Profile.toImageVector(),
            MiuixIcons.Symbol.Document.toImageVector(),
        )
    }

    val openBatteryOpt = remember(context, viewModel) {
        {
            runCatching { context.startActivity(viewModel.buildBatteryOptimizationIntent()) }
            Unit
        }
    }
    val openAppDetails = remember(context, viewModel) {
        {
            runCatching { context.startActivity(viewModel.buildAppDetailsIntent()) }
            Unit
        }
    }
    val shareLogs = remember(context, viewModel) {
        {
            viewModel.buildShareLogsIntent()?.let { intent ->
                runCatching { context.startActivity(intent) }
            }
            Unit
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = tabTitles[selectedTab.coerceIn(0, tabTitles.lastIndex)],
                scrollBehavior = scrollBehavior,
            )
        },
        bottomBar = {
            when (settings.navBarStyle) {
                NavBarStyle.GLASS -> {
                    val glassItems = navIcons.mapIndexed { index, icon ->
                        GlassNavigationItem(icon = icon, label = navLabels[index])
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 36.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        GlassNavigationBar(
                            items = glassItems,
                            selectedIndex = selectedTab,
                            onSelect = { selectedTab = it },
                            backdrop = activeBackdrop,
                            modifier = Modifier.widthIn(max = 280.dp),
                        )
                    }
                }

                NavBarStyle.FLOATING -> {
                    FloatingNavigationBar {
                        navIcons.forEachIndexed { index, icon ->
                            FloatingNavigationBarItem(
                                selected = selectedTab == index,
                                onClick = { selectedTab = index },
                                icon = icon,
                                label = navLabels[index],
                            )
                        }
                    }
                }

                NavBarStyle.ATTACHED -> {
                    NavigationBar {
                        navIcons.forEachIndexed { index, icon ->
                            NavigationBarItem(
                                selected = selectedTab == index,
                                onClick = { selectedTab = index },
                                icon = icon,
                                label = navLabels[index],
                            )
                        }
                    }
                }
            }
        },
    ) { innerPadding: PaddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (useGlassBlur) Modifier.layerBackdrop(backdrop) else Modifier),
        ) {
            saveableStateHolder.SaveableStateProvider(key = selectedTab) {
                when (selectedTab) {
                    0 -> {
                        val snapshot by viewModel.dialerSnapshot.collectAsState()
                        val isBatteryOptimized = remember(selectedTab, permissionRefreshTick) {
                            !viewModel.isIgnoringBatteryOptimizations()
                        }
                        HomeScreen(
                            snapshot = snapshot,
                            settings = settings,
                            romShortName = viewModel.romProfile.family.shortName,
                            contentPadding = innerPadding,
                            onToggleDialer = viewModel::toggleDialer,
                            onReauth = viewModel::triggerReauth,
                            onChangeIp = viewModel::changeIp,
                            onOpenAccounts = { selectedTab = 1 },
                            onOpenDiagnostics = { selectedTab = 2 },
                            onOpenHeartbeatHistory = { showHeartbeatSheet = true },
                            onAddAccount = {
                                editingAccount = AccountProfile.genericPreset()
                                showAccountSheet = true
                            },
                            onOpenBatteryOpt = openBatteryOpt,
                            isBatteryOptimized = isBatteryOptimized,
                        )
                    }

                    1 -> {
                        val currentWifiSsid by remember(viewModel) {
                            viewModel.dialerSnapshot.map { it.wifiSsid }.distinctUntilChanged()
                        }.collectAsState(initial = null)
                        val vpnKeepAliveActive by viewModel.vpnKeepAliveActive.collectAsState()
                        val hasNotificationPerm = remember(permissionRefreshTick) {
                            viewModel.hasNotificationPermission()
                        }
                        val hasLocationPerm = remember(permissionRefreshTick) {
                            viewModel.hasLocationPermission()
                        }
                        val ignoringBatteryOpt = remember(permissionRefreshTick) {
                            viewModel.isIgnoringBatteryOptimizations()
                        }
                        AccountsScreen(
                            settings = settings,
                            romProfile = viewModel.romProfile,
                            currentWifiSsid = currentWifiSsid,
                            vpnKeepAliveActive = vpnKeepAliveActive,
                            hasNotificationPermission = hasNotificationPerm,
                            hasLocationPermission = hasLocationPerm,
                            isIgnoringBatteryOpt = ignoringBatteryOpt,
                            contentPadding = innerPadding,
                            onSelectAccount = viewModel::selectAccount,
                            onAddWuyiAccount = {
                                editingAccount = AccountProfile.wuyiUniversityPreset()
                                showAccountSheet = true
                            },
                            onAddAccount = {
                                editingAccount = AccountProfile.genericPreset()
                                showAccountSheet = true
                            },
                            onEditAccount = { acc ->
                                editingAccount = acc
                                showAccountSheet = true
                            },
                            onDeleteAccount = viewModel::deleteAccount,
                            onUpdateSettings = viewModel::updateSettings,
                            onToggleVpnKeepAlive = onToggleVpnKeepAlive,
                            onRequestNotificationPermission = onRequestNotificationPermission,
                            onRequestLocationPermission = onRequestLocationPermission,
                            onOpenBatteryOpt = openBatteryOpt,
                            onOpenRomAutoStart = viewModel::openRomAutoStart,
                            onOpenRomBatterySaver = viewModel::openRomBatterySaver,
                            onOpenAppDetails = openAppDetails,
                        )
                    }

                    2 -> {
                        val snapshot by viewModel.dialerSnapshot.collectAsState()
                        val logs by viewModel.logs.collectAsState()
                        val vpnKeepAliveActive by viewModel.vpnKeepAliveActive.collectAsState()
                        DiagnosticsScreen(
                            snapshot = snapshot,
                            logs = logs,
                            vpnKeepAliveActive = vpnKeepAliveActive,
                            contentPadding = innerPadding,
                            onProbeNow = viewModel::probeNow,
                            onDumpByodNow = viewModel::dumpByodBundleNow,
                            onKeepNow = viewModel::sendKeepNow,
                            onTermNow = viewModel::forceTermNow,
                            onReauthNow = viewModel::triggerReauth,
                            onOpenHeartbeatHistory = { showHeartbeatSheet = true },
                            onClearLogs = viewModel::clearLogs,
                            onCopyLogs = viewModel::copyLogsToClipboard,
                            onShareLogs = shareLogs,
                        )
                    }
                }
            }
        }

        AccountEditorSheet(
            show = showAccountSheet,
            initial = editingAccount,
            detectedWifiMac = detectedWifiMac,
            backdrop = null,
            onDismiss = { showAccountSheet = false },
            onSave = { saved ->
                // Adding an account makes it active; editing an existing one keeps the current selection.
                val isNewAccount = settings.accounts.none { it.id == saved.id }
                viewModel.upsertAccount(saved, setAsActive = isNewAccount)
                showAccountSheet = false
            },
        )

        if (showHeartbeatSheet) {
            val heartbeatSnapshot by viewModel.dialerSnapshot.collectAsState()
            HeartbeatHistorySheet(
                show = true,
                snapshot = heartbeatSnapshot,
                backdrop = if (useGlassBlur) backdrop else null,
                onDismiss = { showHeartbeatSheet = false },
                onSendKeepNow = viewModel::sendKeepNow,
                onClearHistory = viewModel::clearHeartbeatHistory,
            )
        }

        SmsCodeSheet(
            show = pendingSms,
            backdrop = null,
            onSubmit = viewModel::submitSmsCode,
            onDismiss = { viewModel.submitSmsCode("") },
        )
    }
}
