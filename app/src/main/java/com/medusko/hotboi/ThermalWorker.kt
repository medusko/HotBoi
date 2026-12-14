package com.medusko.hotboi

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

class ThermalWorker(
    private val context: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(context, workerParams) {

    override suspend fun doWork(): Result {
        val prefs = context.getSharedPreferences(SshCollector.PREFS_NAME, Context.MODE_PRIVATE)
        val bgEnabled = prefs.getBoolean(SshCollector.KEY_BG_ENABLED, false)
        if (!bgEnabled) {
            return Result.success()
        }

        val mode = prefs.getString(SshCollector.KEY_COLLECTION_MODE, SshCollector.MODE_SSH) ?: SshCollector.MODE_SSH
        if (mode == SshCollector.MODE_SSH) {
            val result = SshCollector.collectViaSsh(context, usePool = false)
            if (result.isSuccess) {
                val sample = result.getOrThrow()
                TelemetryRepository.addSample(context, sample, SshCollector.MODE_SSH)
                NotificationHelper.checkThresholdAndAlert(context, sample)
                HotBoiWidgetProvider.updateAllWidgets(context)
            }
        } else if (mode == SshCollector.MODE_DEMO) {
            val sample = DemoTelemetryGenerator.nextSample()
            TelemetryRepository.addSample(context, sample, SshCollector.MODE_DEMO)
            NotificationHelper.checkThresholdAndAlert(context, sample)
            HotBoiWidgetProvider.updateAllWidgets(context)
        } else if (
            mode == SshCollector.MODE_MAC_SERVER ||
            mode == SshCollector.MODE_WIN_SERVER ||
            mode == SshCollector.MODE_LINUX_SERVER ||
            mode == SshCollector.MODE_SERVER
        ) {
            val serverUrl = CollectorHttpClient.resolveServerUrlForMode(context, mode)
            val fetchRes = CollectorHttpClient.fetchTelemetrySample(context, serverUrl)
            if (fetchRes.isSuccess) {
                val (_, sample) = fetchRes.getOrThrow()
                TelemetryRepository.addSample(context, sample, mode)
                NotificationHelper.checkThresholdAndAlert(context, sample)
                HotBoiWidgetProvider.updateAllWidgets(context)
            }
        }

        // Chain next run when configured for sub-15-minute intervals (1m, 5m, 10m, or custom <15m)
        val intervalMin = prefs.getInt(SshCollector.KEY_BG_INTERVAL_MIN, SshCollector.DEFAULT_BG_INTERVAL_MIN)
            .coerceAtLeast(1)
            .toLong()
        if (intervalMin < 15L && prefs.getBoolean(SshCollector.KEY_BG_ENABLED, false)) {
            HotBoiApp.enqueueNextFastWork(context, intervalMin)
        }

        return Result.success()
    }
}
