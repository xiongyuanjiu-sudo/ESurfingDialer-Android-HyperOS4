package com.esurfing.dialer.ui

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.esurfing.dialer.data.ThemeModeOption
import com.esurfing.dialer.service.LocalKeepAliveVpnService
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()
    private val permissionRefreshTick = mutableIntStateOf(0)

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        permissionRefreshTick.intValue++
    }

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        permissionRefreshTick.intValue++
        viewModel.refreshWifiNow()
    }

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        permissionRefreshTick.intValue++
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.updateSettings { it.copy(keepAliveVpnEnabled = true) }
            if (viewModel.dialerSnapshot.value.running) {
                LocalKeepAliveVpnService.start(this)
            }
        } else {
            viewModel.updateSettings { it.copy(keepAliveVpnEnabled = false) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestNotificationPermissionIfNeeded()

        setContent {
            val themeMode by remember(viewModel) {
                viewModel.settings.map { it.themeMode }.distinctUntilChanged()
            }.collectAsState(initial = ThemeModeOption.SYSTEM)

            val mode = when (themeMode) {
                ThemeModeOption.SYSTEM -> ColorSchemeMode.System
                ThemeModeOption.LIGHT -> ColorSchemeMode.Light
                ThemeModeOption.DARK -> ColorSchemeMode.Dark
                ThemeModeOption.MONET_SYSTEM -> ColorSchemeMode.MonetSystem
            }
            val controller = remember(mode) {
                ThemeController(colorSchemeMode = mode)
            }

            val systemDark = isSystemInDarkTheme()
            val isDark = when (themeMode) {
                ThemeModeOption.LIGHT -> false
                ThemeModeOption.DARK -> true
                ThemeModeOption.SYSTEM, ThemeModeOption.MONET_SYSTEM -> systemDark
            }
            // enableEdgeToEdge() in onCreate only matches the system mode; keep the
            // system bar icons in sync when the in-app theme overrides it.
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !isDark
                    isAppearanceLightNavigationBars = !isDark
                }
            }

            MiuixTheme(controller = controller) {
                CompositionLocalProvider(
                    LocalAppColors provides if (isDark) DarkAppColors else LightAppColors,
                ) {
                    ESurfingRootScreen(
                        viewModel = viewModel,
                        permissionRefreshTick = permissionRefreshTick.intValue,
                        onRequestNotificationPermission = {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        },
                        onRequestLocationPermission = {
                            locationPermissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION,
                                ),
                            )
                        },
                        onToggleVpnKeepAlive = { enabled ->
                            if (!enabled) {
                                viewModel.updateSettings { it.copy(keepAliveVpnEnabled = false) }
                                LocalKeepAliveVpnService.stop(this)
                            } else {
                                val prepareIntent = VpnService.prepare(this)
                                if (prepareIntent != null) {
                                    vpnPermissionLauncher.launch(prepareIntent)
                                } else {
                                    viewModel.updateSettings { it.copy(keepAliveVpnEnabled = true) }
                                    if (viewModel.dialerSnapshot.value.running) {
                                        LocalKeepAliveVpnService.start(this)
                                    }
                                }
                            }
                        },
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.setUiVisible(true)
    }

    override fun onResume() {
        super.onResume()
        permissionRefreshTick.intValue++
        viewModel.refreshWifiNow()
    }

    override fun onStop() {
        viewModel.setUiVisible(false)
        super.onStop()
    }

    private fun requestNotificationPermissionIfNeeded() {
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
