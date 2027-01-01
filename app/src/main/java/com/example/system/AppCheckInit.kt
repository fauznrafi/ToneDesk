package com.example.system

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

/**
 * Configures Firebase App Check before any UI rendering, ViewModel creation, or Firebase AI calls.
 * In debug builds, writes the intent-supplied debug token synchronously (.commit()) so
 * DebugAppCheckProviderFactory never races against background persistence.
 *
 * Returns a short diagnostic message if initialization failed, or null on success.
 * Catches Throwable so missing configs, linkage errors, or OEM quirks never force-close startup.
 */
fun configureAppCheck(context: Context, intent: Intent?): String? {
    val appReady = try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context) != null
        } else {
            true
        }
    } catch (t: Throwable) {
        Log.e(TAG, "Failed to initialize FirebaseApp", t)
        return "Firebase init error: ${t.localizedMessage ?: t.javaClass.simpleName}"
    }

    if (!appReady) {
        val msg = "FirebaseApp unavailable (offline mode)"
        Log.w(TAG, msg)
        return msg
    }

    return try {
        if (BuildConfig.DEBUG) {
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            if (!debugToken.isNullOrEmpty()) {
                try {
                    val persistenceKey = FirebaseApp.getInstance().persistenceKey
                    val prefs = context.getSharedPreferences(
                        "$DEBUG_STORE_PREFIX$persistenceKey",
                        Context.MODE_PRIVATE,
                    )
                    // CRITICAL: Synchronous commit() required before DebugAppCheckProviderFactory reads it.
                    prefs.edit()
                        .putString(DEBUG_SECRET_KEY, debugToken)
                        .commit()
                    Log.d(TAG, "App Check debug secret configured successfully.")
                } catch (t: Throwable) {
                    Log.w(TAG, "Could not persist App Check debug secret", t)
                }
            } else {
                Log.w(TAG, "No debug token found in Intent extra.")
            }

            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance(),
            )
            Log.d(TAG, "DebugAppCheckProviderFactory installed.")
            null
        } else {
            val resId = context.resources.getIdentifier(
                RECAPTCHA_SITE_KEY_RES,
                "string",
                context.packageName,
            )
            if (resId != 0) {
                val siteKey = context.getString(resId)
                if (siteKey.isNotBlank()) {
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey),
                    )
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                    null
                } else {
                    val msg = "App Check key blank (AI terbatas)"
                    Log.e(TAG, msg)
                    msg
                }
            } else {
                val msg = "App Check key missing (offline mode)"
                Log.e(TAG, msg)
                msg
            }
        }
    } catch (t: Throwable) {
        Log.e(TAG, "Failed to initialize Firebase App Check", t)
        "App Check error: ${t.localizedMessage ?: t.javaClass.simpleName}"
    }
}

