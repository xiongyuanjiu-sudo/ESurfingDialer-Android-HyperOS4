package com.esurfing.dialer.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.os.SystemClock
import com.esurfing.dialer.ESurfingApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Multi-purpose Doze-safe AlarmManager receiver:
 * 1. ACTION_WATCHDOG_TICK: 15-minute periodic guard that revives DialerForegroundService if evicted.
 * 2. ACTION_TASK_REVIVE: 2-second fast revive when the user swipes the app card from Recents.
 * 3. ACTION_HEARTBEAT_WAKE: Exact Doze-safe wakeup for the next CCTP KEEP heartbeat so the engine
 *    can sleep with zero 1-second polling and zero permanent CPU WakeLock while screen is off.
 */
class KeepAliveWatchdogReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != ACTION_WATCHDOG_TICK && action != ACTION_TASK_REVIVE && action != ACTION_HEARTBEAT_WAKE) {
            return
        }
        val pending = goAsync()
        val app = context.applicationContext as ESurfingApp
        val pm = context.getSystemService(PowerManager::class.java)
        val transientWake = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ESurfingDialer:AlarmWake")?.apply {
            setReferenceCounted(false)
            runCatching { acquire(8_000L) }
        }
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val settings = app.settingsRepository.getCurrent()
                val desired = isServiceDesiredRunning(context)
                when (action) {
                    ACTION_HEARTBEAT_WAKE -> {
                        if (desired && settings.activeAccount != null) {
                            if (app.dialerEngine.snapshot.value.running) {
                                app.dialerEngine.wakeLoop()
                            } else {
                                app.logStore.info("心跳定时唤醒检测到后台服务已停止，正在恢复保活服务")
                                DialerForegroundService.start(context)
                            }
                        }
                    }

                    ACTION_TASK_REVIVE -> {
                        if (desired && settings.activeAccount != null) {
                            if (!app.dialerEngine.snapshot.value.running) {
                                app.logStore.info("检测到划掉最近任务卡片，正在自动拉起保活服务并恢复会话")
                                DialerForegroundService.start(context)
                            } else {
                                app.dialerEngine.wakeLoop()
                            }
                        }
                    }

                    ACTION_WATCHDOG_TICK -> {
                        if (desired && settings.keepAliveWatchdogEnabled && settings.activeAccount != null) {
                            if (!app.dialerEngine.snapshot.value.running) {
                                app.logStore.info("看门狗检测到后台认证服务曾被系统回收，正在自动拉起")
                                DialerForegroundService.start(context)
                            }
                            scheduleNext(context)
                        } else {
                            cancel(context)
                        }
                    }
                }
            } finally {
                transientWake?.let { wl -> runCatching { if (wl.isHeld) wl.release() } }
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_WATCHDOG_TICK = "com.esurfing.dialer.action.WATCHDOG_TICK"
        const val ACTION_TASK_REVIVE = "com.esurfing.dialer.action.TASK_REVIVE"
        const val ACTION_HEARTBEAT_WAKE = "com.esurfing.dialer.action.HEARTBEAT_WAKE"

        private const val PREFS_NAME = "esurfing_keepalive_state"
        private const val KEY_DESIRED_RUNNING = "service_desired_running"
        private const val REQUEST_CODE_WATCHDOG = 2048
        private const val REQUEST_CODE_REVIVE = 2049
        private const val REQUEST_CODE_HEARTBEAT = 2050
        private const val INTERVAL_MS = 15L * 60L * 1000L // 15 minutes
        private const val REVIVE_DELAY_MS = 2_000L

        fun setServiceDesiredRunning(context: Context, desired: Boolean) {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_DESIRED_RUNNING, desired)
                .apply()
        }

        fun isServiceDesiredRunning(context: Context): Boolean =
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_DESIRED_RUNNING, false)

        fun scheduleNext(context: Context) {
            val am = context.getSystemService(AlarmManager::class.java) ?: return
            val pi = buildPendingIntent(context, ACTION_WATCHDOG_TICK, REQUEST_CODE_WATCHDOG)
            val triggerAt = SystemClock.elapsedRealtime() + INTERVAL_MS
            runCatching {
                am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
            }
        }

        fun scheduleTaskRevive(context: Context) {
            val am = context.getSystemService(AlarmManager::class.java) ?: return
            val pi = buildPendingIntent(context, ACTION_TASK_REVIVE, REQUEST_CODE_REVIVE)
            val triggerAt = SystemClock.elapsedRealtime() + REVIVE_DELAY_MS
            runCatching {
                am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
            }
        }

        fun scheduleHeartbeatWake(context: Context, delayMs: Long) {
            val am = context.getSystemService(AlarmManager::class.java) ?: return
            val clampedMs = delayMs.coerceAtLeast(5_000L)
            val pi = buildPendingIntent(context, ACTION_HEARTBEAT_WAKE, REQUEST_CODE_HEARTBEAT)
            val triggerAt = SystemClock.elapsedRealtime() + clampedMs
            runCatching {
                am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
            }
        }

        fun cancelHeartbeatWake(context: Context) {
            val am = context.getSystemService(AlarmManager::class.java) ?: return
            runCatching { am.cancel(buildPendingIntent(context, ACTION_HEARTBEAT_WAKE, REQUEST_CODE_HEARTBEAT)) }
        }

        fun cancel(context: Context) {
            val am = context.getSystemService(AlarmManager::class.java) ?: return
            runCatching { am.cancel(buildPendingIntent(context, ACTION_WATCHDOG_TICK, REQUEST_CODE_WATCHDOG)) }
            runCatching { am.cancel(buildPendingIntent(context, ACTION_TASK_REVIVE, REQUEST_CODE_REVIVE)) }
            runCatching { am.cancel(buildPendingIntent(context, ACTION_HEARTBEAT_WAKE, REQUEST_CODE_HEARTBEAT)) }
        }

        private fun buildPendingIntent(context: Context, action: String, requestCode: Int): PendingIntent {
            val intent = Intent(context.applicationContext, KeepAliveWatchdogReceiver::class.java)
                .setAction(action)
            return PendingIntent.getBroadcast(
                context.applicationContext,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
    }
}
