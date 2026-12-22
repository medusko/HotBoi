package com.medusko.hotboi

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.appcompat.app.AppCompatDelegate
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.bouncycastle.jce.provider.BouncyCastleProvider
import java.security.Security
import java.util.concurrent.TimeUnit

class HotBoiApp : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()

        try {
            Security.removeProvider(BouncyCastleProvider.PROVIDER_NAME)
            Security.insertProviderAt(BouncyCastleProvider(), 1)
        } catch (e: Exception) {
            Log.e("HotBoiApp", "Failed to register BouncyCastleProvider", e)
        }

        if (BuildConfig.DEBUG) {
            JSch.setLogger(object : Logger {
                override fun isEnabled(level: Int): Boolean = true
                override fun log(level: Int, message: String?) {
                    Log.d("JSch", "[$level] $message")
                }
            })
        }

        if (BuildConfig.SHOW_ADS) {
            appScope.launch {
                try {
                    com.google.android.gms.ads.MobileAds.initialize(this@HotBoiApp) {}
                } catch (e: Exception) {
                    Log.e("HotBoiApp", "Failed to initialize MobileAds", e)
                }
            }
        }

        val prefs = getSharedPreferences(SshCollector.PREFS_NAME, Context.MODE_PRIVATE)
        val themeMode = prefs.getString(SshCollector.KEY_THEME_MODE, SshCollector.THEME_SYSTEM) ?: SshCollector.THEME_SYSTEM
        when (themeMode) {
            SshCollector.THEME_LIGHT -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
            SshCollector.THEME_DARK, SshCollector.THEME_OLED -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
            else -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        }

        NotificationHelper.createNotificationChannel(this)

        appScope.launch {
            TelemetryRepository.initialize(applicationContext)
        }
        rescheduleBackgroundWork(this)
    }

    companion object {
        private const val UNIQUE_PERIODIC_WORK = "hotboi_thermal_monitor"
        private const val UNIQUE_FAST_WORK = "hotboi_thermal_monitor_fast"

        fun rescheduleBackgroundWork(context: Context) {
            val prefs = context.getSharedPreferences(SshCollector.PREFS_NAME, Context.MODE_PRIVATE)
            val isEnabled = prefs.getBoolean(SshCollector.KEY_BG_ENABLED, false)
            val wm = WorkManager.getInstance(context)

            if (!isEnabled) {
                wm.cancelUniqueWork(UNIQUE_PERIODIC_WORK)
                wm.cancelUniqueWork(UNIQUE_FAST_WORK)
                return
            }

            val intervalMin = prefs.getInt(SshCollector.KEY_BG_INTERVAL_MIN, SshCollector.DEFAULT_BG_INTERVAL_MIN)
                .coerceAtLeast(1)
                .toLong()

            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            if (intervalMin < 15L) {
                // WorkManager PeriodicWorkRequest clamps <15m to 15m; use self-chaining OneTimeWorkRequest for 1m/5m/10m/custom <15m
                wm.cancelUniqueWork(UNIQUE_PERIODIC_WORK)
                enqueueNextFastWork(context, intervalMin)
            } else {
                wm.cancelUniqueWork(UNIQUE_FAST_WORK)
                val flexMin = minOf(15L, intervalMin / 2L).coerceAtLeast(5L)
                val workRequest = PeriodicWorkRequestBuilder<ThermalWorker>(
                    intervalMin, TimeUnit.MINUTES,
                    flexMin, TimeUnit.MINUTES
                )
                    .setConstraints(constraints)
                    .build()

                wm.enqueueUniquePeriodicWork(
                    UNIQUE_PERIODIC_WORK,
                    ExistingPeriodicWorkPolicy.UPDATE,
                    workRequest
                )
            }
        }

        fun enqueueNextFastWork(context: Context, delayMinutes: Long) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val nextReq = OneTimeWorkRequestBuilder<ThermalWorker>()
                .setInitialDelay(delayMinutes.coerceAtLeast(1L), TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_FAST_WORK,
                ExistingWorkPolicy.REPLACE,
                nextReq
            )
        }
    }
}
