package com.esurfing.dialer.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.esurfing.dialer.ESurfingApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val isBoot = action == Intent.ACTION_BOOT_COMPLETED ||
            action == "android.intent.action.QUICKBOOT_POWERON" ||
            action == "com.htc.intent.action.QUICKBOOT_POWERON"
        val isPackageReplaced = action == Intent.ACTION_MY_PACKAGE_REPLACED
        if (!isBoot && !isPackageReplaced) return

        val pending = goAsync()
        val app = context.applicationContext as ESurfingApp
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val settings = app.settingsRepository.getCurrent()
                if (settings.activeAccount == null) return@launch
                val shouldStart = when {
                    isPackageReplaced -> KeepAliveWatchdogReceiver.isServiceDesiredRunning(context)
                    else -> settings.autoStartOnBoot
                }
                if (shouldStart) {
                    app.logStore.info(
                        if (isPackageReplaced) "应用更新完成，自动恢复后台认证保活服务"
                        else "系统开机完成，自动启动校园网后台保活服务",
                    )
                    DialerForegroundService.start(context)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
