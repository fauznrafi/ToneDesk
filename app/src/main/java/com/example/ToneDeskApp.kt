package com.example

import android.app.Application
import com.example.system.AppLogger

class ToneDeskApp : Application() {
    override fun onCreate() {
        super.onCreate()
        try {
            AppLogger.installUncaughtExceptionHandler(this)
            AppLogger.info("ToneDeskApp", "Application started (${BuildConfig.APPLICATION_ID} v${BuildConfig.VERSION_NAME})")
            AppLogger.ensureFirebaseInitialized(this, "ToneDeskApp")
        } catch (t: Throwable) {
            AppLogger.error("ToneDeskApp", "Startup error in Application.onCreate", t)
        }
    }
}
