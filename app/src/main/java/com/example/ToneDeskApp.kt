package com.example

import android.app.Application
import com.example.system.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class ToneDeskApp : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        try {
            AppLogger.installUncaughtExceptionHandler(this)
            AppLogger.info("ToneDeskApp", "Application started (${BuildConfig.APPLICATION_ID} v${BuildConfig.VERSION_NAME})")
            appScope.launch {
                AppLogger.ensureFirebaseInitialized(this@ToneDeskApp, "ToneDeskApp")
            }
        } catch (t: Throwable) {
            AppLogger.error("ToneDeskApp", "Startup error in Application.onCreate", t)
        }
    }
}
