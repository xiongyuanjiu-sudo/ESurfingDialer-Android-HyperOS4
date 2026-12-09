package com.esurfing.dialer.service

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.esurfing.dialer.ESurfingApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * OS-level persistent JobScheduler backup guard alongside AlarmManager.
 * Survives reboots and aggressive domestic ROM alarm throttling; wakes at most every 15 minutes
 * with near-zero battery overhead and only revives DialerForegroundService if it was evicted.
 */
class KeepAliveJobService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartJob(params: JobParameters?): Boolean {
        val app = applicationContext as ESurfingApp
        scope.launch {
            try {
                val desired = KeepAliveWatchdogReceiver.isServiceDesiredRunning(applicationContext)
                val settings = app.settingsRepository.getCurrent()
                if (desired && settings.keepAliveWatchdogEnabled && settings.activeAccount != null) {
                    if (!app.dialerEngine.snapshot.value.running) {
                        app.logStore.info("JobScheduler 守护检测到后台服务被系统回收，正在自动恢复")
                        DialerForegroundService.start(applicationContext)
                    } else {
                        app.dialerEngine.wakeLoop()
                    }
                } else {
                    cancel(applicationContext)
                }
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        return false
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val JOB_ID = 4096
        private const val PERIOD_MS = 15L * 60L * 1000L // Minimum allowed periodic JobScheduler interval (15 min)
        private const val FLEX_MS = 5L * 60L * 1000L

        fun schedule(context: Context) {
            val js = context.getSystemService(JobScheduler::class.java) ?: return
            val existing = js.getPendingJob(JOB_ID)
            if (existing != null) return
            val component = ComponentName(context.applicationContext, KeepAliveJobService::class.java)
            val info = JobInfo.Builder(JOB_ID, component)
                .setPeriodic(PERIOD_MS, FLEX_MS)
                .setPersisted(true)
                .setRequiresBatteryNotLow(false)
                .setRequiresCharging(false)
                .build()
            runCatching { js.schedule(info) }
        }

        fun cancel(context: Context) {
            val js = context.getSystemService(JobScheduler::class.java) ?: return
            runCatching { js.cancel(JOB_ID) }
        }
    }
}
